package com.stoky.kyy.data

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

object InventoryReports {
    val types = listOf("Stok", "Riwayat stok", "Pembelian", "Penjualan", "Retur", "Opname", "Supplier", "Keuangan", "Servis", "Biaya operasional", "Laba kotor", "Barang rusak")

    fun summary(data: Data, type: String, from: String = "", to: String = "", category: String = "", supplier: String = ""): String {
        fun date(s: String) = (from.isBlank() || s.take(10) >= from) && (to.isBlank() || s.take(10) <= to)
        val products = data.items.associateBy { it.id }
        return when (type) {
            "Stok" -> {
                val list = data.items.filter { it.active && (category.isBlank() || it.category == category) }
                "Total ${list.size} SKU · ${list.sumOf { it.qty }} pcs · Nilai modal Rp ${list.sumOf { it.qty * it.buyPrice }}"
            }
            "Pembelian" -> {
                val list = data.purchases.filter { date(it.date) && (supplier.isBlank() || it.supplierId == supplier) }
                val total = list.sumOf { it.total }
                val debt = list.sumOf { InventoryRules.remainingDebt(it) }
                "${list.size} invoice · Total Rp $total · Sisa utang Rp $debt"
            }
            "Penjualan" -> {
                val list = data.movements.filter { date(it.timestamp) && it.type == "SALE" && (category.isBlank() || products[it.productId]?.category == category) }
                "Terjual ${list.sumOf { -it.delta }} pcs · Pendapatan Rp ${list.sumOf { -it.delta * it.unitPrice }}"
            }
            "Laba kotor" -> {
                val list = data.movements.filter { it.type == "SALE" && date(it.timestamp) }
                val rev = list.sumOf { -it.delta * it.unitPrice }
                val cost = list.sumOf { -it.delta * it.unitCost }
                "Pendapatan Rp $rev · Modal Rp $cost · Laba kotor Rp ${rev - cost}"
            }
            "Biaya operasional" -> {
                val list = data.expenses.filter { date(it.date) }
                "${list.size} catatan · Total biaya Rp ${list.sumOf { it.amount }}"
            }
            "Retur" -> {
                val list = data.returns.filter { date(it.timestamp) }
                "${list.size} retur · ${list.sumOf { it.qty }} pcs"
            }
            "Barang rusak" -> {
                val list = data.returns.filter { date(it.timestamp) && it.condition == "Rusak" }
                "${list.size} kasus · ${list.sumOf { it.qty }} pcs"
            }
            "Servis" -> {
                val list = data.jobs.filter { date(it.createdAt) }
                "${list.size} servis · Total jasa Rp ${list.sumOf { it.fee }}"
            }
            "Supplier" -> "${data.suppliers.count { it.active }} aktif · ${data.suppliers.size} total"
            "Opname" -> {
                val list = data.countLines.filter { l -> data.counts.find { it.id == l.sessionId }?.let { date(it.createdAt) } == true }
                "${list.size} baris · ${list.count { it.actual != null }} terhitung"
            }
            "Riwayat stok" -> {
                val list = data.movements.filter { date(it.timestamp) && (category.isBlank() || products[it.productId]?.category == category) }
                "${list.size} mutasi stok"
            }
            "Keuangan" -> {
                val sales = data.movements.filter { it.type == "SALE" && date(it.timestamp) }.sumOf { -it.delta * it.unitPrice }
                val buy = data.purchases.filter { date(it.date) }.sumOf { it.total }
                val exp = data.expenses.filter { date(it.date) }.sumOf { it.amount }
                "Masuk Rp $sales · Pembelian Rp $buy · Biaya Rp $exp · Arus bersih Rp ${sales - buy - exp}"
            }
            else -> ""
        }
    }

    fun rows(data: Data, type: String, from: String = "", to: String = "", category: String = "", supplier: String = ""): List<List<String>> {
        fun date(s: String) = (from.isBlank() || s.take(10) >= from) && (to.isBlank() || s.take(10) <= to)
        val products = data.items.associateBy { it.id }
        val suppliers = data.suppliers.associateBy { it.id }
        fun product(id: String) = products[id]?.name ?: id
        fun movementRows(sales: Boolean) = data.movements.filter { date(it.timestamp) &&
            (!sales || it.type == "SALE") && (category.isBlank() || products[it.productId]?.category == category) }
            .map { listOf(it.timestamp, it.type, it.sku, it.productName, it.before.toString(), it.delta.toString(),
                it.after.toString(), it.unitPrice.toString(), it.reference, it.note) }
        val body: Pair<List<String>, List<List<String>>> = when (type) {
            "Stok" -> listOf("SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Kualitas", "Stok", "Modal", "Jual", "Lokasi", "Barcode") to
                data.items.filter { it.active && (category.isBlank() || it.category == category) }.map {
                    listOf(it.sku, it.name, it.category, it.phoneBrand, it.partBrand, it.quality, it.qty.toString(),
                        it.buyPrice.toString(), it.sellPrice.toString(), it.location, it.barcode) }
            "Riwayat stok", "Penjualan" -> listOf("Waktu", "Jenis", "SKU", "Barang", "Sebelum", "Perubahan", "Sesudah", "Harga", "Referensi", "Catatan") to movementRows(type == "Penjualan")
            "Pembelian" -> listOf("Tanggal", "Invoice", "Supplier", "Diskon", "Pajak", "Ongkir", "Biaya", "Total", "Dibayar", "Sisa", "Pembayaran", "Catatan") to
                data.purchases.filter { date(it.date) && (supplier.isBlank() || it.supplierId == supplier) }.map {
                    listOf(it.date, it.invoice, suppliers[it.supplierId]?.name.orEmpty(), it.discount.toString(),
                        it.tax.toString(), it.shipping.toString(), it.fees.toString(), it.total.toString(),
                        it.paidAmount.toString(), InventoryRules.remainingDebt(it).toString(), it.payment, it.notes) }
            "Retur" -> listOf("Tanggal", "Barang", "Jumlah", "Referensi", "Alasan", "Kondisi") to data.returns.filter { date(it.timestamp) }.map {
                listOf(it.timestamp, product(it.productId), it.qty.toString(), it.movementId, it.reason, it.condition) }
            "Opname" -> listOf("Sesi", "Tanggal", "Barang", "Sistem", "Aktual", "Selisih", "Catatan", "Status") to data.countLines.mapNotNull { l ->
                val s = data.counts.find { it.id == l.sessionId } ?: return@mapNotNull null
                if (!date(s.createdAt)) null else listOf(s.id, s.createdAt, product(l.productId), l.expected.toString(),
                    l.actual?.toString().orEmpty(), l.actual?.minus(l.expected)?.toString().orEmpty(), l.note, s.status)
            }
            "Supplier" -> listOf("Nama", "Kontak", "Telepon", "Email", "Alamat", "Total beli", "Utang", "Catatan", "Aktif") to data.suppliers.map { sup ->
                val purchases = data.purchases.filter { it.supplierId == sup.id }
                listOf(sup.name, sup.contact, sup.phone, sup.email, sup.address,
                    purchases.sumOf { it.total }.toString(), purchases.sumOf { InventoryRules.remainingDebt(it) }.toString(),
                    sup.notes, sup.active.toString())
            }
            "Servis" -> listOf("Tanggal", "Pelanggan", "Perangkat", "Teknisi", "Status", "Estimasi", "Jasa", "Bayar", "Garansi(hr)", "Catatan") to data.jobs.filter { date(it.createdAt) }.map {
                listOf(it.createdAt.take(10), it.customer, "${it.brand} ${it.model}", it.technician, it.status,
                    it.estimatedCost.toString(), it.fee.toString(), it.paymentStatus, it.warrantyDays.toString(), it.notes) }
            "Biaya operasional" -> listOf("Tanggal", "Kategori", "Nominal", "Catatan") to data.expenses.filter { date(it.date) }.map {
                listOf(it.date, it.category, it.amount.toString(), it.notes) }
            "Laba kotor" -> listOf("Tanggal", "Referensi", "Pendapatan", "Modal", "Laba kotor") to
                data.movements.filter { it.type == "SALE" && date(it.timestamp) }.groupBy { it.reference }.map { (ref, lines) ->
                    val revenue = lines.sumOf { -it.delta * it.unitPrice }; val cost = lines.sumOf { -it.delta * it.unitCost }
                    listOf(lines.first().timestamp.take(10), ref, revenue.toString(), cost.toString(), (revenue - cost).toString())
                }
            "Barang rusak" -> listOf("Tanggal", "Barang", "Jumlah", "Alasan", "Kondisi") to data.returns.filter { date(it.timestamp) && it.condition == "Rusak" }.map {
                listOf(it.timestamp.take(10), product(it.productId), it.qty.toString(), it.reason, it.condition) }
            "Keuangan" -> listOf("Tanggal", "Jenis", "Referensi", "Nilai") to (
                data.movements.filter { it.type == "SALE" && date(it.timestamp) }.groupBy { it.reference }.map { (ref, lines) ->
                    listOf(lines.first().timestamp.take(10), "Penjualan", ref, lines.sumOf { -it.delta * it.unitPrice }.toString())
                } + data.purchases.filter { date(it.date) }.map { listOf(it.date.take(10), "Pembelian", it.invoice, it.total.toString()) } +
                    data.expenses.filter { date(it.date) }.map { listOf(it.date, "Biaya", it.category, it.amount.toString()) })
            else -> error("Laporan tidak dikenal.")
        }
        return listOf(body.first) + body.second
    }

    fun pdf(title: String, rows: List<List<String>>, summaryText: String = ""): ByteArray {
        val document = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f }
            val lines = buildList {
                if (summaryText.isNotBlank()) { add(summaryText); add("") }
                rows.drop(1).forEach { row -> addAll(row.joinToString(" · ").chunked(90)); add("") }
            }
            (if (lines.isEmpty()) listOf(emptyList()) else lines.chunked(48)).forEachIndexed { index, pageLines ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
                paint.textSize = 16f; page.canvas.drawText("Stoky · $title", 32f, 36f, paint)
                paint.textSize = 10f
                pageLines.forEachIndexed { i, line -> page.canvas.drawText(line, 32f, 64f + i * 15, paint) }
                page.canvas.drawText("${index + 1}", 550f, 820f, paint)
                document.finishPage(page)
            }
            return ByteArrayOutputStream().also { document.writeTo(it) }.toByteArray()
        } finally { document.close() }
    }
}
