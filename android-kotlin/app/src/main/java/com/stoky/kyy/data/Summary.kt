package com.stoky.kyy.data

/** Rencana top-up: barang di bawah batas aman; yang habis didahulukan, lalu kebutuhan terbesar. */
data class Restock(val item: Item, val need: Long, val spend: Long)

fun restockPlan(items: List<Item>): List<Restock> = items.mapNotNull { item ->
    val target = maxOf(item.minQty + 1, item.safeQty)
    val need = target - item.qty
    if (need > 0) Restock(item, need, need * item.buyPrice) else null
}.sortedWith(compareByDescending<Restock> { it.item.qty <= 0 }.thenByDescending { it.need }.thenByDescending { it.spend })
