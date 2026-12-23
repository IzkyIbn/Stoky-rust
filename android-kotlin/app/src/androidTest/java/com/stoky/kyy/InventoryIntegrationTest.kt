package com.stoky.kyy

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.stoky.kyy.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class InventoryIntegrationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: StokyDatabase
    private lateinit var repo: InventoryRepository
    private val item = Item("p1", "SKU-1", "LCD", "LCD", qty = 5, buyPrice = 100)

    @Before fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, StokyDatabase::class.java).build()
        repo = InventoryRepository(db, context)
        repo.initialize()
        repo.saveProduct(item)
    }
    @After fun close() { db.close() }

    @Test fun saleReturnAndDuplicateRequest() = runBlocking {
        repo.checkout(mapOf("p1" to 2L), true, "sale-1")
        assertEquals(3L, db.dao().product("p1")!!.qty)
        assertTrue(runCatching { repo.checkout(mapOf("p1" to 2L), true, "sale-1") }.isFailure)
        val sale = db.dao().movements().first { it.type == "SALE" }
        repo.returnItem(sale.id, 1, "Batal", "Layak jual", "return-1")
        assertEquals(4L, db.dao().product("p1")!!.qty)
        assertTrue(runCatching { repo.returnItem(sale.id, 2, "Batal", "Layak jual", "return-2") }.isFailure)
    }

    @Test fun quarantineInspectionRestocksOnlyOnce() = runBlocking {
        repo.checkout(mapOf("p1" to 2L), true, "sale-quarantine")
        val sale = db.dao().movements().first { it.type == "SALE" }
        repo.returnItem(sale.id, 1, "Periksa", "Karantina", "return-quarantine")
        val record = db.dao().returns().single()
        assertEquals(3L, db.dao().product("p1")!!.qty)
        repo.inspectReturn(record.id, "Layak jual")
        assertEquals(4L, db.dao().product("p1")!!.qty)
        assertTrue(runCatching { repo.inspectReturn(record.id, "Layak jual") }.isFailure)
        assertEquals(4L, db.dao().product("p1")!!.qty)
        assertEquals(1, db.dao().movements().count { it.type == "RETURN_INSPECTION" })
    }
    @Test fun purchaseRollbackAndService() = runBlocking {
        repo.saveSupplier(Supplier("s1", "Supplier"))
        val purchase = Purchase("b1", "s1", "INV-1", "2026-01-01", discount = 10, tax = 5)
        val bad = listOf(PurchaseLine("b1", "p1", 2, 100), PurchaseLine("b1", "missing", 1, 50))
        assertTrue(runCatching { repo.purchase(purchase, bad) }.isFailure)
        assertEquals(5L, db.dao().product("p1")!!.qty)
        assertTrue(db.dao().purchases().isEmpty())
        repo.purchase(purchase, listOf(PurchaseLine("b1", "p1", 2, 100)))
        assertEquals(195L, db.dao().purchases().single().total)
        repo.saveJob(ServiceJob("j1", "Pelanggan", "", "", "A12", "", "", "Diterima", 0, "2026-01-01"))
        repo.useForService("j1", "p1", 1, "service-1")
        assertEquals(6L, db.dao().product("p1")!!.qty)
    }

    @Test fun cargoAndPurchaseMetadataAreRetained() = runBlocking {
        repo.saveSupplier(Supplier("s1", "Supplier"))
        val cargo = Cargo("c1", "Kargo", "s1", reference = "RESI-1", sentAt = "2026-01-01", notes = "Fragile")
        val lines = listOf(CargoLine("c1", "p1", 2))
        assertTrue(runCatching { repo.saveCargo(cargo.copy(sentAt = "invalid"), lines) }.isFailure)
        repo.saveCargo(cargo, lines)
        val purchase = Purchase("b1", "s1", "INV-1", "2026-01-03", cargoId = "c1", payment = "Lunas", notes = "Tunai")
        assertTrue(runCatching { repo.purchase(purchase.copy(payment = "invalid"), listOf(PurchaseLine("b1", "p1", 2, 100))) }.isFailure)
        repo.purchase(purchase, listOf(PurchaseLine("b1", "p1", 2, 100)))
        assertEquals("RESI-1", db.dao().cargos().single().reference)
        assertEquals("2026-01-03", db.dao().purchases().single().date)
        assertEquals("Lunas", db.dao().purchases().single().payment)
        assertEquals("Tunai", db.dao().purchases().single().notes)
        assertEquals(7L, db.dao().product("p1")!!.qty)
    }

    @Test fun countRejectsStaleSnapshot() = runBlocking {
        repo.startCount("Semua")
        val session = db.dao().counts().single()
        repo.checkout(mapOf("p1" to 1L), true, "sale-2")
        assertTrue(runCatching { repo.finishCount(session.id, mapOf("p1" to 7L)) }.isFailure)
        assertEquals(4L, db.dao().product("p1")!!.qty)
        repo.startCount("Semua")
        val fresh = db.dao().counts().first { it.id != session.id }
        repo.finishCount(fresh.id, mapOf("p1" to 7L))
        assertEquals(7L, db.dao().product("p1")!!.qty)
    }

    @Test fun updatesRefreshChangedTablesAndKeepOtherSnapshots() = runBlocking {
        val updates = Channel<Data>(Channel.UNLIMITED)
        val collector = launch { repo.data.collect { updates.send(it) } }
        try {
            val before = withTimeout(10_000) { updates.receive() }
            repo.saveProduct(item.copy(name = "LCD baru"))
            val after = withTimeout(10_000) {
                var data = updates.receive()
                while (data.items.none { it.id == "p1" && it.name == "LCD baru" }) data = updates.receive()
                data
            }
            assertEquals("LCD baru", after.items.single().name)
            assertSame(before.suppliers, after.suppliers)
            assertSame(before.movements, after.movements)
            assertTrue(after.logs.size > before.logs.size)
        } finally { collector.cancel(); updates.close() }
    }
    @Test fun legacyMigrationKeepsArchiveAndRollsBackInvalidData() = runBlocking {
        val folder = java.io.File(context.cacheDir, "migration-test-${java.util.UUID.randomUUID()}").apply { mkdir() }
        val isolated = object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): java.io.File = folder
        }
        val other = Room.inMemoryDatabaseBuilder(context, StokyDatabase::class.java).build()
        try {
            val migration = InventoryRepository(other, isolated)
            val raw = """{"stok_hp_v4_items":"[{\"id\":\"1\",\"sku\":\"A\",\"name\":\"LCD\",\"qty\":4}]"}"""
            val preview = LegacyImport.preview(raw).data
            val invalid = preview.copy(items = preview.items.map { it.copy(qty = -1) })
            assertTrue(runCatching { migration.migrateLegacy(invalid, raw) }.isFailure)
            assertTrue(other.dao().products().isEmpty())
            migration.migrateLegacy(preview, raw)
            assertEquals(4L, other.dao().products().single().qty)
            assertTrue(folder.listFiles()!!.any { it.readText() == raw })
            assertTrue(runCatching { migration.migrateLegacy(preview, raw) }.isFailure)
        } finally {
            other.close()
            folder.listFiles()?.forEach { it.delete() }
            folder.delete()
        }
    }
    @Test fun importCountAndRestoreKeepJournal() = runBlocking {
        val backup = decodeBackup(encodeBackup(Data(items = listOf(item))))
        repo.importProducts(listOf(item.copy(qty = 8)), "COUNT", setOf("SKU", "Nama", "Stok"))
        assertEquals(8L, db.dao().product("p1")!!.qty)
        assertTrue(db.dao().movements().any { it.type == "COUNT" && it.delta == 3L })
        repo.restore(backup)
        assertEquals(5L, db.dao().product("p1")!!.qty)
        assertTrue(db.dao().movements().any { it.type == "RESTORE" && it.delta == -3L })
    }

    @Test fun saleVoidRestoresStockOnceAndIntegrityPasses() = runBlocking {
        repo.saveProduct(item.copy(sellPrice = 200))
        repo.checkoutSale(mapOf("p1" to 2L), mapOf("p1" to 20L), 10L, 5L, "Tunai", 400L, "sale-pos-1", note = "Tes")
        assertEquals(3L, db.dao().product("p1")!!.qty)
        val sale = db.dao().sale("sale-pos-1")!!
        assertEquals(375L, sale.total)
        assertEquals(25L, sale.changeAmount)
        assertTrue(repo.verifyIntegrity().ok)

        repo.voidSale("sale-pos-1", "Salah input")
        assertEquals(5L, db.dao().product("p1")!!.qty)
        assertEquals("Dibatalkan", db.dao().sale("sale-pos-1")!!.status)
        assertTrue(runCatching { repo.voidSale("sale-pos-1", "Ulang") }.isFailure)
        assertEquals(5L, db.dao().product("p1")!!.qty)
        assertTrue(repo.verifyIntegrity().ok)
    }

    @Test fun purchasePaymentArchiveRestoreAndCategoryMove() = runBlocking {
        repo.saveSupplier(Supplier("s1", "Supplier A"))
        repo.purchase(Purchase("b1", "s1", "INV-PAY", "2026-01-01", payment = "Belum dibayar"),
            listOf(PurchaseLine("b1", "p1", 2, 100)))
        assertEquals(200L, InventoryRules.remainingDebt(db.dao().purchases().single()))
        repo.updatePurchasePayment("b1", 80L, "DP")
        assertEquals("Dibayar sebagian", db.dao().purchases().single().payment)
        assertEquals(120L, InventoryRules.remainingDebt(db.dao().purchases().single()))
        repo.updatePurchasePayment("b1", 200L, "Pelunasan")
        assertEquals("Lunas", db.dao().purchases().single().payment)

        repo.saveCategory("Cadangan")
        repo.deleteCategory("LCD", "Cadangan")
        assertEquals("Cadangan", db.dao().product("p1")!!.category)

        repo.saveProduct(Item("p2", "SKU-2", "Arsip", "Cadangan", qty = 0))
        repo.archiveProduct("p2")
        assertFalse(db.dao().product("p2")!!.active)
        repo.restoreProduct("p2")
        assertTrue(db.dao().product("p2")!!.active)
    }
}
