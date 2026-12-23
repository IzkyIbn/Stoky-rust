package com.stoky.kyy.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class DataTest {
    private val item = Item(id = "1", sku = "SKU-001", name = "LCD", qty = 2, buyPrice = 1000)

    @Test fun stockRejectsNegativeAndOverflow() {
        assertFails { StockMath.after(2, -5) }
        assertFails { StockMath.after(Long.MAX_VALUE, 1) }
        assertEquals(7L, StockMath.after(2, 5))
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

    @Test fun backupRejectsBrokenReferencesAndDuplicateBarcodes() {
        val duplicate = Data(items = listOf(item.copy(barcode = "123"), item.copy(id = "2", sku = "B", barcode = "123")))
        assertFails { decodeBackup(encodeBackup(duplicate)) }
        val orphan = Data(items = listOf(item), returns = listOf(ReturnRecord("r", "missing", item.id, 1, "Retur", "Rusak", "now")))
        assertFails { decodeBackup(encodeBackup(orphan)) }
        val missingSupplier = Data(items = listOf(item.copy(supplierId = "missing")))
        assertFails { decodeBackup(encodeBackup(missingSupplier)) }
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
