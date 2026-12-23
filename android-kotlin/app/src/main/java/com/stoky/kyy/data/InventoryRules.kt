package com.stoky.kyy.data

data class SaleTotals(val subtotal: Long, val itemDiscount: Long, val txDiscount: Long, val tax: Long, val total: Long, val change: Long)

object InventoryRules {
    val paymentMethods = listOf("Tunai", "Transfer", "QRIS", "Campuran")
    fun purchaseTotal(lines: List<Pair<Long, Long>>, discount: Long, tax: Long, shipping: Long, fees: Long): Long {
        require(lines.isNotEmpty() && lines.all { it.first > 0 && it.second >= 0 }) { "Baris pembelian tidak valid." }
        require(listOf(discount, tax, shipping, fees).all { it >= 0 }) { "Biaya tidak valid." }
        val subtotal = lines.fold(0L) { sum, (qty, cost) -> Math.addExact(sum, Math.multiplyExact(qty, cost)) }
        require(discount <= subtotal) { "Diskon melebihi subtotal." }
        return listOf(tax, shipping, fees).fold(subtotal - discount, Math::addExact)
    }
    fun saleTotals(
        subtotal: Long,
        itemDiscount: Long,
        txDiscount: Long,
        taxAmount: Long,
        paymentMethod: String,
        cashReceived: Long,
    ): SaleTotals {
        require(subtotal >= 0 && itemDiscount >= 0 && txDiscount >= 0 && taxAmount >= 0 && cashReceived >= 0) {
            "Nominal transaksi tidak boleh negatif."
        }
        require(paymentMethod in paymentMethods) { "Metode pembayaran tidak valid." }
        val totalDiscount = Math.addExact(itemDiscount, txDiscount)
        require(totalDiscount <= subtotal) { "Total diskon melebihi subtotal." }
        val total = Math.addExact(subtotal - totalDiscount, taxAmount)
        val change = if (paymentMethod == "Tunai") {
            require(cashReceived >= total) { "Uang diterima kurang dari total transaksi." }
            cashReceived - total
        } else 0L
        return SaleTotals(subtotal, itemDiscount, txDiscount, taxAmount, total, change)
    }
    fun purchasePaymentStatus(total: Long, paidAmount: Long): String {
        require(total >= 0 && paidAmount in 0..total) { "Nominal pembayaran harus antara 0 dan total pembelian." }
        return when {
            paidAmount == 0L -> "Belum dibayar"
            paidAmount >= total -> "Lunas"
            else -> "Dibayar sebagian"
        }
    }
    fun remainingDebt(purchase: Purchase): Long =
        if (purchase.payment == "Lunas" || purchase.status == "Dibatalkan") 0L
        else (purchase.total - purchase.paidAmount).coerceAtLeast(0L)
    fun returnAllowed(original: Long, alreadyReturned: Long, requested: Long): Boolean =
        original >= 0 && alreadyReturned in 0..original && requested > 0 && requested <= original - alreadyReturned
    fun countIsCurrent(expected: Long, current: Long) = expected == current
}
