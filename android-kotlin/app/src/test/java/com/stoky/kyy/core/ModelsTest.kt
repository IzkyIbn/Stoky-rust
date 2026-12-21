package com.stoky.kyy.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** Uji unit JVM (tanpa .so): memastikan model Kotlin cocok dengan bentuk JSON keluaran inti Rust. */
class ModelsTest {
    @Test fun decodesRustAnalysisShape() {
        val sample = """{"items":[{"sku":"OCR-001","name":"LCD+TS A15","category":"LCD","brand":"Oppo","phone_brand":"Oppo",
            "part_brand":"","qty":1,"buy_price":108000,"sell_price":0,"verified":true,"mode":"line","line_total":108000,
            "amounts":[108000],"codes":[],"flag":""}],"groups":[{"items":[],"total":108000,"qtyPrinted":1}],"summary":"1 baris barang"}"""
        val r = Json { ignoreUnknownKeys = true }.decodeFromString(ReceiptAnalysis.serializer(), sample)
        assertEquals(108000, r.items.single().buyPrice)
        assertEquals(1, r.groups.single().qtyPrinted)
    }
}
