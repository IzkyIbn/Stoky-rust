package com.stoky.kyy.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoomStoreTest {
    private fun database(context: Context) =
        Room.inMemoryDatabaseBuilder(context, StokyDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    @Test
    fun importsLegacyJsonOnceAndKeepsOriginalFile() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "stoky-legacy-test.json")
        val original = Data(
            storeName = "Toko Uji",
            items = listOf(
                Item(id = "1", sku = "A", name = "LCD", qty = 5),
                Item(id = "2", sku = "B", name = "Baterai", qty = 3, sellPrice = 100),
            ),
            low = 2,
            safe = 7,
            logs = listOf(
                LogEntry("t2", "Jual 1", "SALE"),
                LogEntry("t1", "Tambah LCD", "RESTOCK"),
            ),
        )
        val legacy = Store(file)
        legacy.save(original)
        val db = database(context)
        try {
            val room = RoomStore(db, legacy)
            assertEquals(original, room.loadOrMigrate())
            assertTrue(file.exists())

            // A failed snapshot must roll back every table, not leave partial writes.
            var duplicateRejected = false
            try {
                room.save(original.copy(items = original.items + original.items.first()))
            } catch (_: Exception) {
                duplicateRejected = true
            }
            assertTrue("Duplicate item IDs must be rejected", duplicateRejected)
            assertEquals(original, room.readSnapshot())

            // Quantity changes create an immutable ledger row in the same Room transaction.
            val sold = original.copy(
                items = original.items.map { if (it.id == "1") it.copy(qty = 4) else it },
                logs = listOf(LogEntry("t3", "Jual 1 LCD", "SALE")) + original.logs,
            )
            room.save(sold)
            val movement = room.stockMovements().first()
            assertEquals("1", movement.itemId)
            assertEquals("SALE", movement.movementType)
            assertEquals(-1L, movement.quantityDelta)
            assertEquals(5L, movement.quantityBefore)
            assertEquals(4L, movement.quantityAfter)

            val supplier = Supplier("s1", "Pusat Sparepart", phone = "0812", createdAt = "2026-12-23 10:00:00")
            val purchase = PurchaseRecord(
                purchaseId = "p1",
                supplierId = supplier.supplierId,
                supplierName = supplier.name,
                invoiceNumber = "INV-001",
                totalAmount = 200,
                createdAt = "23/12/26 10.05",
            )
            val line = PurchaseLineRecord(
                lineId = "pl1", purchaseId = "p1", itemId = "1",
                sku = "A", itemName = "LCD", quantity = 2, unitCost = 100, lineTotal = 200,
            )
            val received = sold.copy(
                items = sold.items.map { if (it.id == "1") it.copy(qty = 6, buyPrice = 100) else it },
                logs = listOf(LogEntry("t4", "Pembelian LCD 2 pcs", "PURCHASE")) + sold.logs,
            )
            var invalidPurchaseRejected = false
            try {
                room.savePurchase(received, purchase, listOf(line.copy(lineTotal = 199)), supplier)
            } catch (_: Exception) {
                invalidPurchaseRejected = true
            }
            assertTrue("Purchase total mismatch must be rejected", invalidPurchaseRejected)
            assertEquals(sold, room.readSnapshot())

            var mismatchedStockRejected = false
            try {
                val wrongReceived = received.copy(
                    items = received.items.map { if (it.id == "1") it.copy(qty = 7) else it },
                )
                val invalidPurchase = purchase.copy(purchaseId = "p-invalid")
                room.savePurchase(
                    wrongReceived,
                    invalidPurchase,
                    listOf(line.copy(purchaseId = invalidPurchase.purchaseId)),
                    supplier,
                )
            } catch (_: Exception) {
                mismatchedStockRejected = true
            }
            assertTrue("Received quantity must match purchase lines", mismatchedStockRejected)
            assertEquals(sold, room.readSnapshot())
            assertEquals(emptyList<Supplier>(), room.suppliers())

            room.savePurchase(received, purchase, listOf(line), supplier)
            // Replaying the same purchase ID must not apply its stock delta twice.
            val duplicateReceive = received.copy(
                items = received.items.map { if (it.id == "1") it.copy(qty = 8) else it },
            )
            room.savePurchase(duplicateReceive, purchase, listOf(line), supplier)
            assertEquals(received, room.readSnapshot())
            assertEquals(1, room.purchases().size)
            assertEquals(purchase, room.purchases().first())
            assertEquals(line, room.purchaseLines("p1").first())
            assertEquals(supplier, room.suppliers().first())

            val duplicateInvoice = purchase.copy(purchaseId = "p2")
            val duplicateInvoiceLine = line.copy(lineId = "pl2", purchaseId = "p2", quantity = 1, lineTotal = 100)
            val duplicateInvoiceStock = received.copy(
                items = received.items.map { if (it.id == "1") it.copy(qty = 7) else it },
            )
            var duplicateInvoiceRejected = false
            try {
                room.savePurchase(duplicateInvoiceStock, duplicateInvoice, listOf(duplicateInvoiceLine), null)
            } catch (_: Exception) {
                duplicateInvoiceRejected = true
            }
            assertTrue("Duplicate invoice per supplier must be rejected", duplicateInvoiceRejected)
            assertEquals(received, room.readSnapshot())
            assertEquals(1, room.purchases().size)

            var duplicateSupplierRejected = false
            try {
                room.saveSupplier(Supplier("s2", "pusat sparepart", createdAt = "2026-12-23 11:00:00"))
            } catch (_: Exception) {
                duplicateSupplierRejected = true
            }
            assertTrue("Supplier names must be unique ignoring case", duplicateSupplierRejected)
            assertEquals(1, room.suppliers().size)
            assertEquals("p1", room.stockMovements().first().referenceId)
            assertEquals(received, room.loadOrMigrate())

            val job = ServiceJob(
                jobId = "job1", ticketNumber = "SRV-261223-001",
                customerName = "Pelanggan A", customerPhone = "0812",
                deviceBrand = "Samsung", deviceModel = "A52",
                issueDescription = "Tidak bisa mengisi daya",
                receivedAt = "2026-12-23 10:00:00", updatedAt = "2026-12-23 10:00:00",
            )
            room.saveServiceJob(job)
            val readyJob = job.copy(status = "READY", finalCost = 150000, updatedAt = "2026-12-23 11:00:00")
            room.updateServiceJob(readyJob)
            assertEquals(readyJob, room.serviceJobs().first())
            val secondJob = job.copy(
                jobId = "job2",
                ticketNumber = "SRV-261223-002",
                customerName = "Pelanggan B",
            )
            room.saveServiceJob(secondJob)
            assertEquals(secondJob, room.serviceJobs().first())
            var duplicateTicketRejected = false
            try {
                room.saveServiceJob(job.copy(jobId = "job3"))
            } catch (_: Exception) {
                duplicateTicketRejected = true
            }
            assertTrue("Ticket numbers must be unique", duplicateTicketRejected)
            assertEquals(2, room.serviceJobs().size)

            val saleId = "sale-1"
            val sale = SaleRecord(
                saleId = saleId, receiptNumber = "TRX-TEST-001", customerName = "Pelanggan A",
                subtotal = 100, discount = 0, totalAmount = 100, paymentMethod = "CASH",
                paidAmount = 150, changeAmount = 50, createdAt = "23/12/26 12.00",
            )
            val saleLine = SaleLineRecord(
                lineId = "sl-1", saleId = saleId, itemId = "2", sku = "B",
                itemName = "Baterai", quantity = 1, unitPrice = 100, lineTotal = 100,
            )
            val soldSnapshot = received.copy(
                items = received.items.map { if (it.id == "2") it.copy(qty = 2) else it },
                logs = listOf(LogEntry("t5", "Jual 1 Baterai", "SALE")) + received.logs,
            )
            room.saveSale(soldSnapshot, sale, listOf(saleLine))
            assertEquals(sale, room.sales().first())
            assertEquals(saleLine, room.saleLines(saleId).first())
            assertEquals(2L, room.readSnapshot()!!.items.first { it.id == "2" }.qty)
            val saleMovement = room.stockMovements().first()
            assertEquals(saleId, saleMovement.referenceId)
            assertEquals("SALE", saleMovement.movementType)
            assertEquals(-1L, saleMovement.quantityDelta)
            val replayedSaleSnapshot = soldSnapshot.copy(
                items = soldSnapshot.items.map { if (it.id == "2") it.copy(qty = 1) else it },
            )
            room.saveSale(replayedSaleSnapshot, sale, listOf(saleLine))
            assertEquals("A committed sale ID must not decrement stock twice", 2L, room.readSnapshot()!!.items.first { it.id == "2" }.qty)

            val nativeBackup = NativeBackupExtension(
                suppliers = room.suppliers(),
                purchases = room.purchases(),
                purchaseLines = room.allPurchaseLines(),
                stockMovements = room.allStockMovements(),
                serviceJobs = room.serviceJobs(),
                sales = room.allSales(),
                saleLines = room.allSaleLines(),
            )
            val encodedNativeBackup = encodeNativeBackup(
                room.readSnapshot()!!,
                room.suppliers(),
                room.purchases(),
                room.allPurchaseLines(),
                room.allStockMovements(),
                room.serviceJobs(),
                room.allSales(),
                room.allSaleLines(),
            )
            assertEquals(nativeBackup, decodeNativeBackupExtension(encodedNativeBackup))
            var invalidRestoreRejected = false
            try {
                room.restoreNativeBackup(received, nativeBackup.copy(purchaseLines = listOf(line.copy(lineTotal = 199))))
            } catch (_: Exception) {
                invalidRestoreRejected = true
            }
            assertTrue("Invalid native backup relationships must be rejected", invalidRestoreRejected)
            assertEquals(purchase, room.purchases().first())
            assertEquals(sale, room.sales().first())
            room.updateServiceJob(readyJob.copy(status = "CANCELLED"))
            // Version-1 native backups predate service jobs and must not erase them.
            room.restoreNativeBackup(received, nativeBackup.copy(version = 1, serviceJobs = emptyList()))
            assertEquals("CANCELLED", room.serviceJobs().last().status)
            room.restoreNativeBackup(received, nativeBackup)
            assertEquals(secondJob, room.serviceJobs().first())
            assertEquals(readyJob, room.serviceJobs().last())
            assertEquals(sale, room.sales().first())
            assertEquals(saleLine, room.saleLines(saleId).first())
            assertEquals(purchase, room.purchases().first())
            assertEquals(line, room.purchaseLines("p1").first())
            assertEquals("p1", room.stockMovements().first().referenceId)

            // Subsequent loads read Room; edits to the legacy file are not re-imported.
            file.writeText("{corrupt-after-success")
            assertEquals(received, room.loadOrMigrate())
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun sequentialRoomMigrationsAddLedgerPurchasesAndServiceJobsWithoutDroppingData() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        val db = helper.writableDatabase
        try {
            db.execSQL("CREATE TABLE legacy_data (value TEXT NOT NULL)")
            db.execSQL("INSERT INTO legacy_data(value) VALUES ('preserved')")
            MIGRATION_1_2.migrate(db)
            MIGRATION_2_3.migrate(db)
            MIGRATION_3_4.migrate(db)
            MIGRATION_4_5.migrate(db)
            MIGRATION_5_6.migrate(db)

            val expectedTables = setOf("legacy_data", "stock_movements", "suppliers", "purchases", "purchase_lines", "service_jobs", "recovery_journal", "sales", "sale_lines")
            val cursor = db.query("SELECT name FROM sqlite_master WHERE type = 'table'")
            val actualTables = mutableSetOf<String>()
            cursor.use { while (it.moveToNext()) actualTables += it.getString(0) }
            assertTrue("All additive tables must exist", actualTables.containsAll(expectedTables))

            val legacy = db.query("SELECT value FROM legacy_data")
            legacy.use {
                assertTrue(it.moveToFirst())
                assertEquals("preserved", it.getString(0))
            }
            val ticketIndex = db.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_service_jobs_ticketNumber'",
            )
            ticketIndex.use { assertTrue("Ticket number index must exist", it.moveToFirst()) }
        } finally {
            helper.close()
        }
    }

    @Test
    fun recoveryJournalMarksInterruptedWritesAndPreventsReplayingCommittedOperations() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = database(context)
        try {
            val store = RoomStore(db, null)
            val now = "1000"
            db.stokyDao().insertJournalEntry(
                RecoveryJournalEntry(
                    journalId = "journal-pending",
                    operationId = "operation-pending",
                    operationType = "STOCK_SNAPSHOT",
                    status = "PREPARED",
                    createdAt = now,
                    updatedAt = now,
                    summary = "Simulasi proses terputus",
                ),
            )

            store.loadOrMigrate()
            assertEquals("INTERRUPTED", store.journalEntries().first().status)
            assertTrue(store.recoverPendingOperations().isEmpty())

            val original = Data(storeName = "Toko Original")
            store.save(original, operationId = "operation-committed")
            store.save(original.copy(storeName = "Tidak boleh menimpa"), operationId = "operation-committed")
            assertEquals(original, store.readSnapshot())

            var invalidRejected = false
            try {
                val duplicate = Item(id = "duplicate", sku = "DUP", name = "Barang")
                store.save(original.copy(items = listOf(duplicate, duplicate)), operationId = "operation-failed")
            } catch (_: Exception) {
                invalidRejected = true
            }
            assertTrue(invalidRejected)
            assertEquals("FAILED", store.journalEntries().first().status)
        } finally {
            db.close()
        }
    }

    @Test
    fun corruptLegacyJsonDoesNotSeedAnEmptyDatabase() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "stoky-corrupt-test.json")
        file.writeText("{broken")
        val db = database(context)
        try {
            val room = RoomStore(db, Store(file))
            var failed = false
            try {
                room.loadOrMigrate()
            } catch (_: Exception) {
                failed = true
            }
            assertTrue("Corrupt legacy JSON must stop migration", failed)
            assertEquals(null, db.stokyDao().getSettings())
            assertTrue(file.exists())
        } finally {
            db.close()
            file.delete()
        }
    }
}
