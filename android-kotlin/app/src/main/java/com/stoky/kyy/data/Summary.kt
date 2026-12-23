package com.stoky.kyy.data

/** Rencana top-up: barang di bawah batas aman; yang habis didahulukan, lalu kebutuhan terbesar. */
data class Restock(val item: Item, val need: Long, val spend: Long)

fun restockPlan(items: List<Item>): List<Restock> = items.mapNotNull { item ->
    if (item.qty < 0 || item.minQty < 0 || item.safeQty <= item.minQty || item.buyPrice < 0) {
        return@mapNotNull null
    }
    val minTarget = try { Math.addExact(item.minQty, 1L) } catch (_: ArithmeticException) { Long.MAX_VALUE }
    val target = maxOf(minTarget, item.safeQty)
    val need = target - item.qty
    if (need > 0) {
        val spend = try { Math.multiplyExact(need, item.buyPrice) } catch (_: ArithmeticException) { Long.MAX_VALUE }
        Restock(item, need, spend)
    } else null
}.sortedWith(compareByDescending<Restock> { it.item.qty <= 0 }.thenByDescending { it.need }.thenByDescending { it.spend })
