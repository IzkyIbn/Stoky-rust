package com.stoky.kyy.data

object StockMath {
    fun after(before: Long, delta: Long): Long {
        require(before >= 0) { "Stok awal tidak valid." }
        val result = Math.addExact(before, delta)
        require(result >= 0) { "Stok tidak cukup." }
        return result
    }
}
