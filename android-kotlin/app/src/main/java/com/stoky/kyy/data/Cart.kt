package com.stoky.kyy.data

/**
 * Terapkan keranjang sebagai satu perubahan stok yang tervalidasi.
 *
 * Penjualan yang melebihi stok ditolak seluruhnya; jangan diam-diam mengubah
 * kuantitas menjadi nol karena itu menyembunyikan kesalahan transaksi.
 */
fun applyCart(items: List<Item>, cart: Map<String, Long>, out: Boolean): List<Item> {
    require(cart.isNotEmpty()) { "Keranjang masih kosong." }

    val byId = items.associateBy { it.id }
    require(cart.keys.all { it in byId }) { "Ada barang di keranjang yang sudah tidak tersedia." }

    cart.forEach { (id, amount) ->
        require(amount > 0) { "Jumlah transaksi harus lebih dari 0." }
        val item = byId.getValue(id)
        require(item.qty >= 0) { "Stok ${item.name} tidak valid." }
        if (out) {
            require(amount <= item.qty) {
                "Stok ${item.name} tidak cukup. Tersedia ${item.qty}, diminta $amount."
            }
        } else {
            try {
                Math.addExact(item.qty, amount)
            } catch (_: ArithmeticException) {
                throw IllegalArgumentException("Jumlah restock ${item.name} terlalu besar.")
            }
        }
    }

    return items.map { item ->
        val amount = cart[item.id] ?: return@map item
        item.copy(qty = if (out) item.qty - amount else Math.addExact(item.qty, amount))
    }
}


/** Terapkan hasil hitung fisik sebagai batch tervalidasi; kuantitas lain tetap. */
fun applyStockOpname(items: List<Item>, counts: Map<String, Long>): List<Item> {
    require(counts.isNotEmpty()) { "Tidak ada jumlah stok yang dihitung." }
    val byId = items.associateBy { it.id }
    require(counts.keys.all { it in byId }) { "Ada barang yang sudah tidak tersedia." }
    require(counts.values.all { it >= 0 }) { "Hasil hitung tidak boleh negatif." }
    return items.map { item -> counts[item.id]?.let { item.copy(qty = it) } ?: item }
}
