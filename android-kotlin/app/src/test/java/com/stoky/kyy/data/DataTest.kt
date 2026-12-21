package com.stoky.kyy.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class DataTest {
    private val item = Item(id = "1", sku = "SKU-001", name = "LCD", qty = 2, buyPrice = 1000)

    @Test fun cartNeverGoesNegative() {
        assertEquals(0, applyCart(listOf(item), mapOf("1" to 5L), out = true).single().qty)
        assertEquals(7, applyCart(listOf(item), mapOf("1" to 5L), out = false).single().qty)
    }

    @Test fun saveLoadRoundTripAndCorruptFileThrows() {
        val file = File.createTempFile("stoky", ".json").apply { delete() }
        val store = Store(file)
        assertNull(store.load())
        val data = Data("Toko A", listOf(item), 2, 5)
        store.save(data)
        store.save(data)
        assertEquals(data, store.load())
        file.writeText("{rusak")
        assertFails { store.load() }
        file.delete()
    }
}
