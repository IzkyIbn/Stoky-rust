package com.stoky.kyy.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class DataTest {
    private val item = Item(id = "1", sku = "SKU-001", name = "LCD", qty = 2, buyPrice = 1000)

    @Test fun cartRejectsOversellingAndAcceptsValidMovements() {
        assertFails { applyCart(listOf(item), mapOf("1" to 5L), out = true) }
        assertEquals(0, applyCart(listOf(item), mapOf("1" to 2L), out = true).single().qty)
        assertEquals(7, applyCart(listOf(item), mapOf("1" to 5L), out = false).single().qty)
    }

    @Test fun cartRejectsEmptyUnknownAndOverflowingMovements() {
        assertFails { applyCart(listOf(item), emptyMap(), out = true) }
        assertFails { applyCart(listOf(item), mapOf("missing" to 1L), out = true) }
        val full = item.copy(qty = Long.MAX_VALUE)
        assertFails { applyCart(listOf(full), mapOf("1" to 1L), out = false) }
    }

    @Test fun stockOpnameAppliesBatchAndRejectsInvalidCounts() {
        val second = item.copy(id = "2", qty = 8)
        val updated = applyStockOpname(listOf(item, second), mapOf("1" to 0L, "2" to 10L))
        assertEquals(listOf(0L, 10L), updated.map { it.qty })
        assertFails { applyStockOpname(listOf(item), emptyMap()) }
        assertFails { applyStockOpname(listOf(item), mapOf("missing" to 1L)) }
        assertFails { applyStockOpname(listOf(item), mapOf("1" to -1L)) }
    }

    @Test fun restockPlanPutsEmptyFirstAndLogsAreCapped() {
        val low = item.copy(id = "2", qty = 1, safeQty = 20)
        val empty = item.copy(id = "3", qty = 0, safeQty = 6)
        val full = item.copy(id = "4", qty = 50)
        assertEquals(listOf("3", "2", "1"), restockPlan(listOf(item, low, empty, full)).map { it.item.id })
        var data = Data()
        repeat(130) { data = data.logged("t$it", "EDIT", "x") }
        assertEquals(120, data.logs.size)
        assertEquals("t129", data.logs.first().text)
    }

    @Test fun restockPlanSaturatesCostInsteadOfOverflowing() {
        val huge = item.copy(
            id = "huge",
            qty = 0,
            minQty = Long.MAX_VALUE - 1,
            safeQty = Long.MAX_VALUE,
            buyPrice = 2,
        )
        val plan = restockPlan(listOf(huge))
        assertEquals(1, plan.size)
        assertEquals(Long.MAX_VALUE, plan.single().need)
        assertEquals(Long.MAX_VALUE, plan.single().spend)
    }

    @Test fun nativeBackupExtensionRoundTripsPurchasesSuppliersAndLedger() {
        val supplier = Supplier("s1", "Supplier A", createdAt = "2026-12-23 10:00:00")
        val purchase = PurchaseRecord("p1", "s1", "Supplier A", "INV-1", 2000, "23/12/26 10.00")
        val line = PurchaseLineRecord("l1", "p1", "1", "SKU-001", "LCD", 2, 1000, 2000)
        val movement = StockMovement("m1", "p1", "1", "SKU-001", "LCD", "PURCHASE", 2, 0, 2, 1000, "23/12/26 10.00", "Penerimaan")
        val serviceJob = ServiceJob(
            jobId = "job1", ticketNumber = "SRV-261223-001",
            customerName = "Pelanggan A", customerPhone = "0812",
            deviceBrand = "Samsung", deviceModel = "A52",
            issueDescription = "Tidak bisa mengisi daya",
            status = "DIAGNOSIS", technicianName = "Teknisi 1",
            estimatedCost = 150000, receivedAt = "2026-12-23 10:00:00",
            updatedAt = "2026-12-23 10:15:00",
        )
        val data = Data("Toko", listOf(item), 2, 5)
        val encoded = encodeNativeBackup(data, listOf(supplier), listOf(purchase), listOf(line), listOf(movement), listOf(serviceJob))
        val extension = requireNotNull(decodeNativeBackupExtension(encoded))
        validateNativeBackupExtension(extension)
        assertEquals(listOf(supplier), extension?.suppliers)
        assertEquals(listOf(purchase), extension?.purchases)
        assertEquals(listOf(line), extension?.purchaseLines)
        assertEquals(listOf(movement), extension.stockMovements)
        assertEquals(listOf(serviceJob), extension.serviceJobs)
        assertFails { validateNativeBackupExtension(extension.copy(purchaseLines = listOf(line.copy(lineTotal = 199)))) }
        assertFails { validateNativeBackupExtension(extension.copy(serviceJobs = listOf(serviceJob.copy(status = "UNKNOWN")))) }
    }

    @Test fun legacyBackupWithoutNativeExtensionRemainsSupported() {
        val data = Data("Toko lama", listOf(item), 2, 5)
        assertNull(decodeNativeBackupExtension(encodeBackup(data)))
    }

    @Test fun saveLoadRoundTripAndCorruptFileThrows() {
        val file = File.createTempFile("stoky", ".json").apply { delete() }
        val store = Store(file)
        assertNull(store.load())
        val data = Data("Toko A", listOf(item), 2, 5, listOf(LogEntry("x", "Tambah LCD", "RESTOCK")))
        store.save(data)
        store.save(data)
        assertEquals(data, store.load())
        file.writeText("{rusak")
        assertFails { store.load() }
        file.delete()
    }
}
