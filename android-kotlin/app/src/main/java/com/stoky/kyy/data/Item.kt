package com.stoky.kyy.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Bentuk sama dengan barang pada backup JSON Stoky lama. */
@Entity(tableName = "items")
@Serializable
data class Item(
    @PrimaryKey val id: String,
    val sku: String,
    val name: String,
    val category: String = "Lainnya",
    @SerialName("phone_brand") val phoneBrand: String = "",
    @SerialName("part_brand") val partBrand: String = "",
    val brand: String = "",
    val qty: Long = 0,
    @SerialName("min_qty") val minQty: Long = 3,
    @SerialName("safe_qty") val safeQty: Long = 6,
    @SerialName("buy_price") val buyPrice: Long = 0,
    @SerialName("sell_price") val sellPrice: Long = 0,
    val notes: String = "",
) {
    fun matches(query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || listOf(name, sku, brand, phoneBrand, partBrand, notes).any { it.contains(q, ignoreCase = true) }
    }
}
