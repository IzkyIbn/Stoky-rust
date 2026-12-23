package com.stoky.kyy.data

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class LegacyImportTest {
    private fun storage(items: String) = buildJsonObject {
        put("stok_hp_v4_items", JsonPrimitive(items))
        put("stok_hp_v4_store", JsonPrimitive("Toko Uji"))
        put("stok_hp_v4_logs", JsonPrimitive("""[{"ts":"1/1/26","text":"Tambah LCD","kind":"EDIT","dot":"blue"}]"""))
    }.toString()

    @Test fun duplicateIdentitiesArePreviewedWithoutLosingStock() {
        val raw = storage("""[
            {"id":"1","sku":"A","name":"LCD","qty":4},
            {"id":"1","sku":"a","name":"Baterai","qty":"2"},
            {"id":"","sku":"LEGACY-000001","name":"Kamera","qty":1}
        ]""")
        val preview = LegacyImport.preview(raw)
        assertEquals(3, preview.data.items.size)
        assertEquals(listOf(4L, 2L, 1L), preview.data.items.map { it.qty })
        assertEquals(3, preview.data.items.map { it.id }.distinct().size)
        assertEquals(listOf("A", "LEGACY-000002", "LEGACY-000001"), preview.data.items.map { it.sku })
        assertEquals(3, preview.warnings.size)
        assertEquals(preview.data.items, LegacyImport.preview(raw).data.items)
        assertEquals("Toko Uji", preview.data.storeName)
        assertEquals(1, preview.data.logs.size)
    }

    @Test fun invalidRowsAndNegativeStockAreRejected() {
        assertFails { LegacyImport.preview(storage("""[{"id":"1","sku":"A","name":"","qty":2}]""")) }
        assertFails { LegacyImport.preview(storage("""[{"id":"1","sku":"A","name":"LCD","qty":-1}]""")) }
        assertFails { LegacyImport.preview(storage("{rusak")) }
    }

    @Test fun missingSkuIsExplicitlyReported() {
        val result = LegacyImport.preview(storage("""[{"name":"LCD","qty":0}]"""))
        assertTrue(result.warnings.any { it.contains("SKU") })
        assertEquals(0L, result.data.items.single().qty)
    }
}