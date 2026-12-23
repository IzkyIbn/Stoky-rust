package com.stoky.kyy.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

enum class StockStatus(val label: String) {
    OUT("Habis"), LOW("Menipis"), WATCH("Belum aman"), OK("Aman")
}

/** Barang yang sudah ada di stok; dipakai mencocokkan nama hasil baca nota. */
@Serializable
data class StockRef(val id: String, val name: String, val sku: String = "") {
    companion object {
        fun toJson(list: List<StockRef>): String = Json.encodeToString(kotlinx.serialization.builtins.ListSerializer(serializer()), list)
    }
}

@Serializable
data class StockMatchCandidate(val name: String, val id: JsonElement? = null, val sku: String = "", val sim: Double? = null)

@Serializable
data class ReceiptLine(
    val sku: String, val name: String, val category: String, val brand: String,
    @SerialName("phone_brand") val phoneBrand: String, @SerialName("part_brand") val partBrand: String,
    val qty: Long, @SerialName("buy_price") val buyPrice: Long, @SerialName("sell_price") val sellPrice: Long,
    val verified: Boolean, val mode: String, @SerialName("line_total") val lineTotal: Long,
    val amounts: List<Long> = emptyList(), val codes: List<String> = emptyList(), val flag: String = "",
    @SerialName("ocr_name") val ocrName: String? = null,
    @SerialName("stock_match_id") val stockMatchId: JsonElement? = null,
    @SerialName("stock_match_name") val stockMatchName: String? = null,
    @SerialName("stock_match_candidates") val stockMatchCandidates: List<StockMatchCandidate>? = null,
    @SerialName("stock_match_ambiguous") val stockMatchAmbiguous: Boolean? = null,
    @SerialName("stock_match_flag") val stockMatchFlag: String? = null,
)

@Serializable
data class ReceiptGroup(val items: List<ReceiptLine>, val total: Long, val qtyPrinted: Long)

@Serializable
data class ReceiptAnalysis(
    val items: List<ReceiptLine>, val groups: List<ReceiptGroup>, val summary: String,
    val droppedRows: Int = 0,
)
