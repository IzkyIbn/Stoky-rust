package com.stoky.kyy.data

import kotlinx.serialization.json.*
import java.util.UUID

data class LegacyPreview(val data: Data, val warnings: List<String>)

object LegacyImport {
    fun theme(raw: String): String? = runCatching {
        backupJson.parseToJsonElement(raw).jsonObject["stok_hp_v4_theme_mode"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()?.takeIf { it in listOf("light", "dark", "system") }

    fun suggestionIds(raw: String): Set<String> = runCatching {
        val storage = backupJson.parseToJsonElement(raw).jsonObject
        val saved = storage["stok_hp_v4_suggestion_restock_list"]?.jsonPrimitive?.contentOrNull ?: return emptySet()
        backupJson.parseToJsonElement(saved).jsonArray.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.toSet()
    }.getOrDefault(emptySet())

    fun decode(raw: String): Data = preview(raw).data

    /** Perbaikan identitas ditampilkan sebelum konfirmasi. Arsip sumber tetap disimpan saat impor. */
    fun preview(raw: String): LegacyPreview {
        require(raw.length <= 20 * 1024 * 1024) { "Data lama melebihi batas ukuran." }
        val storage = backupJson.parseToJsonElement(raw).jsonObject
        fun value(key: String) = (storage[key] as? JsonPrimitive)?.contentOrNull
        val items = value("stok_hp_v4_items") ?: error("Data WebView lama tidak ditemukan.")
        val settings = value("stok_hp_v4_stock_settings")?.let { backupJson.parseToJsonElement(it) } ?: buildJsonObject {
            put("low", 3); put("safe", 6)
        }
        val logs = value("stok_hp_v4_logs")?.let { backupJson.parseToJsonElement(it) } ?: JsonArray(emptyList())
        val defaults = settings.jsonObject
        val low = defaults["low"]?.jsonPrimitive?.intOrNull ?: 3
        val safe = defaults["safe"]?.jsonPrimitive?.intOrNull ?: 6
        val warnings = mutableListOf<String>()
        val usedIds = mutableSetOf<String>()
        val usedSkus = mutableSetOf<String>()
        val rows = backupJson.parseToJsonElement(items).jsonArray
        // Hindari memakai SKU pengganti yang sudah dimiliki baris berikutnya.
        val reservedSkus = rows.mapNotNull { (it as? JsonObject)?.get("sku")?.let { v ->
            (v as? JsonPrimitive)?.contentOrNull?.trim()?.uppercase()
        } }.toSet()
        var nextSku = 1
        val normalized = rows.mapIndexed { index, row ->
            val obj = (row as? JsonObject)?.toMutableMap() ?: error("Baris ${index + 1} bukan barang yang valid.")
            fun field(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            require(field("name").isNotBlank()) { "Nama barang pada baris ${index + 1} kosong." }
            var id = field("id")
            if (id.isEmpty() || !usedIds.add(id)) {
                var attempt = 0
                do {
                    id = UUID.nameUUIDFromBytes("stoky-legacy:${index}:${attempt++}:${row}".toByteArray()).toString()
                } while (!usedIds.add(id))
                warnings += "Baris ${index + 1}: ID kosong atau duplikat diganti."
            }
            obj["id"] = JsonPrimitive(id)
            var sku = field("sku")
            if (sku.isEmpty() || !usedSkus.add(sku.uppercase())) {
                do { sku = "LEGACY-${(nextSku++).toString().padStart(6, '0')}" }
                while (sku.uppercase() in reservedSkus || !usedSkus.add(sku.uppercase()))
                warnings += "Baris ${index + 1}: SKU kosong atau duplikat diganti menjadi $sku."
            }
            obj["sku"] = JsonPrimitive(sku)
            val min = obj["min_qty"]?.jsonPrimitive?.longOrNull?.takeIf { it >= 0 } ?: low.toLong()
            val threshold = obj["safe_qty"]?.jsonPrimitive?.longOrNull?.takeIf { it > min }
                ?: maxOf(safe.toLong(), Math.addExact(min, 1))
            obj["min_qty"] = JsonPrimitive(min); obj["safe_qty"] = JsonPrimitive(threshold)
            JsonObject(obj)
        }
        val backup = buildJsonObject {
            put("meta", buildJsonObject { put("storeName", value("stok_hp_v4_store") ?: "Toko Sparepart") })
            put("items", JsonArray(normalized)); put("stockSettings", settings); put("logs", logs)
        }
        return LegacyPreview(decodeBackup(backup.toString()), warnings)
    }
}