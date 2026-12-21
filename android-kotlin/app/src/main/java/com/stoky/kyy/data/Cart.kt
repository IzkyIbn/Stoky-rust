package com.stoky.kyy.data

/** Sama dengan checkout lama: keluar tidak pernah membuat stok negatif, masuk menambah stok. */
fun applyCart(items: List<Item>, cart: Map<String, Long>, out: Boolean): List<Item> = items.map { item ->
    val n = cart[item.id] ?: return@map item
    item.copy(qty = if (out) maxOf(0, item.qty - n) else item.qty + n)
}
