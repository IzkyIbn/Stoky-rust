package com.stoky.kyy.data

import android.content.Context
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.File
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private fun id() = UUID.randomUUID().toString()
private fun now() = OffsetDateTime.now().toString()

data class IntegrityReport(
    val ok: Boolean,
    val quickCheck: String,
    val negativeStockCount: Int,
    val driftProducts: List<String>,
    val orphanLinks: Int,
    val checkedAt: String,
) {
    fun summary(): String = buildString {
        append(if (ok) "Integritas OK" else "Perlu pemeriksaan")
        append(" · quick_check: $quickCheck")
        if (negativeStockCount > 0) append(" · Stok negatif: $negativeStockCount")
        if (driftProducts.isNotEmpty()) append(" · Selisih jurnal: ${driftProducts.size} (${driftProducts.take(3).joinToString()})")
        if (orphanLinks > 0) append(" · Tautan yatim: $orphanLinks")
    }
}

@Singleton
class InventoryRepository @Inject constructor(
    private val db: StokyDatabase, @ApplicationContext private val context: Context,
) {
    private val dao = db.dao()
    private val tables = arrayOf("products", "compatibility", "categories", "app_config", "movements", "price_history",
        "activity_logs", "suppliers", "cargos", "cargo_lines", "purchases", "purchase_lines", "service_jobs",
        "returns", "count_sessions", "count_lines", "supplier_aliases", "parties", "party_links", "expenses", "sales")

    /** Hanya tabel yang berubah dibaca ulang. Snapshot penuh tetap dipakai untuk backup dan restore. */
    val data: Flow<Data> = flow {
        var previous: Data? = null
        db.invalidationTracker.createFlow(*tables).collect { changed ->
            val next = db.withTransaction {
                val old = previous
                if (old == null) snapshot() else refresh(old, changed)
            }
            previous = next
            emit(next)
        }
    }

    private suspend fun refresh(old: Data, changed: Set<String>): Data {
        fun has(vararg names: String) = names.any { it in changed }
        val config = if (has("app_config")) dao.config() ?: ConfigRow() else null
        val items = if (has("products", "compatibility")) {
            val compatibility = dao.compatibility().groupBy { it.productId }
            dao.products().map { it.item(compatibility[it.id].orEmpty()) }
        } else old.items
        return old.copy(
            storeName = config?.storeName ?: old.storeName,
            low = config?.low ?: old.low, safe = config?.safe ?: old.safe,
            items = items,
            categories = if (has("categories")) dao.categories().map { it.name } else old.categories,
            logs = if (has("activity_logs")) dao.logs() else old.logs,
            movements = if (has("movements")) dao.movements() else old.movements,
            prices = if (has("price_history")) dao.prices() else old.prices,
            suppliers = if (has("suppliers")) dao.suppliers() else old.suppliers,
            cargos = if (has("cargos")) dao.cargos() else old.cargos,
            cargoLines = if (has("cargo_lines")) dao.cargoLines() else old.cargoLines,
            purchases = if (has("purchases")) dao.purchases() else old.purchases,
            purchaseLines = if (has("purchase_lines")) dao.purchaseLines() else old.purchaseLines,
            jobs = if (has("service_jobs")) dao.jobs() else old.jobs,
            returns = if (has("returns")) dao.returns() else old.returns,
            counts = if (has("count_sessions")) dao.counts() else old.counts,
            countLines = if (has("count_lines")) dao.countLines() else old.countLines,
            aliases = if (has("supplier_aliases")) dao.aliases() else old.aliases,
            parties = if (has("parties")) dao.parties() else old.parties,
            partyLinks = if (has("party_links")) dao.partyLinks() else old.partyLinks,
            expenses = if (has("expenses")) dao.expenses() else old.expenses,
            sales = if (has("sales")) dao.sales() else old.sales,
        )
    }

    private suspend fun snapshot(): Data {
        val config = dao.config() ?: ConfigRow()
        val compatibility = dao.compatibility().groupBy { it.productId }
        return Data(config.storeName, dao.products().map { it.item(compatibility[it.id].orEmpty()) }, config.low, config.safe,
            dao.logs(), dao.categories().map { it.name }, dao.movements(), dao.prices(), dao.suppliers(), dao.cargos(),
            dao.cargoLines(), dao.purchases(), dao.purchaseLines(), dao.jobs(), dao.returns(), dao.counts(), dao.countLines(), dao.aliases(),
            parties = dao.parties(), partyLinks = dao.partyLinks(), expenses = dao.expenses(), sales = dao.sales())
    }

    /** Berkas eksperimen lama disalin sebelum dibaca. WebView lama dipindahkan lewat backup JSON. */
    suspend fun initialize() = withContext(Dispatchers.IO) {
        db.withTransaction {
            if (dao.config() != null) return@withTransaction
            val legacy = File(context.filesDir, "stoky.json")
            val old = if (legacy.exists()) {
                val copy = File(context.filesDir, "stoky-pre-room.json")
                if (!copy.exists()) legacy.copyTo(copy)
                decodeBackup(legacy.readText())
            } else Data()
            importSnapshot(old)
        }
    }

    /** Sumber WebView tetap utuh. Arsip dibuat sebelum transaksi impor. */
    suspend fun migrateLegacy(data: Data, raw: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            require(dao.products().isEmpty()) { "Migrasi hanya tersedia untuk database native yang masih kosong." }
            val archive = File(context.filesDir, "legacy-webview-${System.currentTimeMillis()}.json")
            archive.writeText(raw)
            require(archive.readText() == raw) { "Arsip sumber gagal diverifikasi." }
            importSnapshot(data)
            require(dao.products().size == data.items.size) { "Jumlah barang hasil migrasi berbeda." }
            log("Migrasi WebView · ${data.items.size} barang", "IMPORT")
        }
    }

    private suspend fun putProduct(item: Item) {
        dao.categories(listOf(CategoryRow(item.category)))
        dao.product(item.row())
        dao.clearCompatibility(item.id)
        dao.compatibility(item.compatibility.distinct().map { CompatibilityRow(item.id, it.brand, it.model, it.code, it.variant) })
    }

    private fun validate(item: Item) {
        require(item.name.isNotBlank() && item.sku.isNotBlank() && item.category.isNotBlank()) { "Nama, SKU, dan kategori wajib diisi." }
        require(item.qty >= 0 && item.minQty >= 0 && item.safeQty > item.minQty && item.buyPrice >= 0 && item.sellPrice >= 0) {
            "Jumlah, harga, atau ambang stok tidak valid."
        }
        require(item.compatibility.all { it.brand.isNotBlank() && it.model.isNotBlank() }) { "Merek dan model kompatibilitas wajib diisi." }
    }

    private suspend fun movement(item: Item, after: Long, type: String, reference: String, note: String, request: String) {
        require(after >= 0) { "Stok tidak boleh negatif." }
        require(dao.request(request) == null) { "Transaksi sudah diproses." }
        dao.movement(Movement(id(), item.id, item.sku, item.name, type, item.qty, Math.subtractExact(after, item.qty),
            after, item.sellPrice, item.buyPrice, reference, note, now(), request))
    }

    suspend fun saveProduct(draft: Item) = db.withTransaction {
        val old = dao.product(draft.id)
        val item = draft.copy(id = draft.id.ifBlank { id() }, name = draft.name.trim(), sku = draft.sku.trim(),
            createdAt = old?.createdAt ?: now(), updatedAt = now())
        validate(item)
        require(item.supplierId.isEmpty() || dao.suppliers().any { it.id == item.supplierId }) { "Supplier tidak ditemukan." }
        require(dao.sku(item.sku.uppercase())?.id.let { it == null || it == item.id }) { "SKU sudah digunakan." }
        if (item.barcode.isNotBlank()) require(dao.barcode(item.barcode.trim().uppercase())?.id.let { it == null || it == item.id }) { "Barcode sudah digunakan." }
        require(old == null || old.qty == item.qty) { "Gunakan opname untuk mengubah jumlah barang lama." }
        if (old == null) movement(item.copy(qty = 0), item.qty, "OPENING", item.sku, "", id())
        if (old != null && (old.buyPrice != item.buyPrice || old.sellPrice != item.sellPrice))
            dao.price(PriceEvent(id(), item.id, old.buyPrice, item.buyPrice, old.sellPrice, item.sellPrice, "EDIT", now()))
        putProduct(item)
        log("Simpan ${item.name}", "EDIT")
    }

    private suspend fun log(text: String, kind: String) = dao.log(LogEntry(now(), text, kind))

    suspend fun archiveProduct(productId: String) = db.withTransaction {
        val p = dao.product(productId) ?: error("Barang tidak ditemukan.")
        require(p.qty == 0L) { "Barang dengan stok tersisa tidak dapat diarsipkan." }
        dao.product(p.copy(active = false, updatedAt = now()))
        log("Arsip ${p.name}", "EDIT")
    }

    suspend fun restoreProduct(productId: String) = db.withTransaction {
        val p = dao.product(productId) ?: error("Barang tidak ditemukan.")
        require(!p.active) { "Barang sudah aktif." }
        dao.product(p.copy(active = true, updatedAt = now()))
        log("Pulihkan ${p.name}", "EDIT")
    }

    suspend fun checkout(cart: Map<String, Long>, out: Boolean, request: String, customerId: String = "") {
        if (out) checkoutSale(cart, emptyMap(), 0L, 0L, "Tunai", Long.MAX_VALUE, request, customerId, "")
        else checkoutRestock(cart, request)
    }

    suspend fun checkoutRestock(cart: Map<String, Long>, request: String, note: String = "") = db.withTransaction {
        require(cart.isNotEmpty()) { "Keranjang kosong." }
        require(dao.request("$request:done") == null) { "Transaksi sudah diproses." }
        val lines = cart.map { (pid, qty) ->
            val p = dao.product(pid) ?: error("Barang tidak ditemukan.")
            require(p.active && qty > 0) { "Jumlah tidak valid atau barang tidak aktif." }
            p to qty
        }
        lines.forEachIndexed { i, (p, qty) ->
            val item = p.item(emptyList())
            val after = StockMath.after(p.qty, qty)
            movement(item, after, "RECEIVE", request, note, if (i == 0) "$request:done" else "$request:$i")
            dao.product(p.copy(qty = after, updatedAt = now()))
        }
        log("Restock ${cart.values.sum()} pcs", "RESTOCK")
    }

    suspend fun checkoutSale(
        cart: Map<String, Long>,
        itemDiscounts: Map<String, Long>,
        txDiscount: Long,
        taxAmount: Long,
        paymentMethod: String,
        cashReceived: Long,
        request: String,
        customerId: String = "",
        note: String = "",
    ) = db.withTransaction {
        require(cart.isNotEmpty()) { "Keranjang kosong." }
        require(dao.sale(request) == null && dao.request("$request:done") == null) { "Transaksi sudah diproses." }
        if (customerId.isNotBlank()) {
            require(dao.parties().any { it.id == customerId && it.kind == "Pelanggan" && it.status == "Aktif" }) { "Pelanggan tidak aktif." }
            dao.partyLink(PartyLink("SALE", request, customerId))
        }
        val lines = cart.map { (pid, qty) ->
            val p = dao.product(pid) ?: error("Barang tidak ditemukan.")
            require(p.active && qty > 0 && qty <= p.qty) { "Jumlah melebihi stok atau barang tidak aktif." }
            val lineTotal = Math.multiplyExact(p.sellPrice, qty)
            val disc = itemDiscounts[pid] ?: 0L
            require(disc in 0..lineTotal) { "Diskon item ${p.name} melebihi subtotal baris." }
            Triple(p, qty, disc)
        }
        val subtotal = lines.fold(0L) { sum, (p, qty, _) -> Math.addExact(sum, Math.multiplyExact(p.sellPrice, qty)) }
        val totalItemDisc = lines.fold(0L) { sum, (_, _, d) -> Math.addExact(sum, d) }
        val effectiveCash = if (paymentMethod == "Tunai" && cashReceived == Long.MAX_VALUE) subtotal - totalItemDisc - txDiscount + taxAmount else cashReceived
        val totals = InventoryRules.saleTotals(subtotal, totalItemDisc, txDiscount, taxAmount, paymentMethod, effectiveCash)
        val ts = now()
        dao.sale(SaleRecord(
            id = request, date = ts, customerId = customerId,
            subtotal = totals.subtotal, itemDiscount = totals.itemDiscount, txDiscount = totals.txDiscount,
            tax = totals.tax, total = totals.total, paymentMethod = paymentMethod,
            cashReceived = if (paymentMethod == "Tunai") effectiveCash else totals.total,
            changeAmount = totals.change, status = "Selesai", note = note.trim(),
        ))
        lines.forEachIndexed { i, (p, qty, disc) ->
            val item = p.item(emptyList())
            val after = StockMath.after(p.qty, -qty)
            val lineNote = buildString {
                if (note.isNotBlank()) append(note.trim())
                if (disc > 0) { if (isNotEmpty()) append(" · "); append("Diskon Rp$disc") }
            }
            movement(item, after, "SALE", request, lineNote, if (i == 0) "$request:done" else "$request:$i")
            dao.product(p.copy(qty = after, updatedAt = ts))
        }
        log("Jual ${cart.values.sum()} pcs · $paymentMethod", "SALE")
    }

    suspend fun voidSale(saleId: String, reason: String) = db.withTransaction {
        require(reason.isNotBlank()) { "Alasan pembatalan wajib diisi." }
        val sale = dao.sale(saleId) ?: error("Transaksi penjualan tidak ditemukan.")
        require(sale.status == "Selesai") { "Transaksi sudah dibatalkan." }
        val saleMovements = dao.movements().filter { it.type == "SALE" && it.reference == saleId }
        require(saleMovements.isNotEmpty()) { "Rincian jurnal penjualan tidak ditemukan." }
        val existingReturns = dao.returns().filter { r -> saleMovements.any { it.id == r.movementId } }
        require(existingReturns.isEmpty()) { "Transaksi yang sudah memiliki retur tidak dapat dibatalkan penuh." }
        val ts = now()
        saleMovements.forEach { m ->
            val reqId = "void:$saleId:${m.productId}"
            require(dao.request(reqId) == null) { "Pembatalan sudah diproses." }
            val p = dao.product(m.productId) ?: error("Barang ${m.productName} tidak ditemukan.")
            val qty = kotlin.math.abs(m.delta)
            val after = StockMath.after(p.qty, qty)
            movement(p.item(emptyList()), after, "VOID_SALE", saleId, "Batal: ${reason.trim()}", reqId)
            dao.product(p.copy(qty = after, updatedAt = ts))
        }
        dao.sale(sale.copy(status = "Dibatalkan", voidReason = reason.trim(), voidedAt = ts))
        log("Batalkan penjualan ${saleId.take(8)} · ${reason.trim()}", "VOID")
    }

    suspend fun verifyIntegrity(): IntegrityReport = withContext(Dispatchers.IO) {
        db.withTransaction {
            val quickCheck = db.openHelper.readableDatabase.query("PRAGMA quick_check").use {
                if (it.moveToFirst()) it.getString(0) else "error"
            }
            val products = dao.products()
            val productIds = products.map { it.id }.toSet()
            val negative = products.count { it.qty < 0 }
            val deltasByProduct = dao.movements().groupBy { it.productId }.mapValues { (_, list) -> list.sumOf { it.delta } }
            val drift = products.filter { p ->
                val sum = deltasByProduct[p.id]
                sum != null && sum != p.qty
            }.map { it.sku }
            val partyIds = dao.parties().map { it.id }.toSet()
            val purchaseIds = dao.purchases().map { it.id }.toSet()
            val cargoIds = dao.cargos().map { it.id }.toSet()
            val countIds = dao.counts().map { it.id }.toSet()
            val orphans = dao.partyLinks().count { it.partyId !in partyIds } +
                dao.purchaseLines().count { it.purchaseId !in purchaseIds || it.productId !in productIds } +
                dao.cargoLines().count { it.cargoId !in cargoIds || it.productId !in productIds } +
                dao.countLines().count { it.sessionId !in countIds || it.productId !in productIds }
            val ok = quickCheck == "ok" && negative == 0 && drift.isEmpty() && orphans == 0
            IntegrityReport(ok, quickCheck, negative, drift, orphans, now())
        }
    }

    suspend fun saveSettings(name: String, low: Int, safe: Int) = db.withTransaction {
        require(name.isNotBlank() && low >= 0 && safe > low) { "Pengaturan tidak valid." }
        dao.config(ConfigRow(storeName = name.trim(), low = low, safe = safe))
        log("Pengaturan diperbarui", "EDIT")
    }

    suspend fun saveCategory(name: String) = db.withTransaction {
        require(name.isNotBlank() && name.trim().length <= 40) { "Nama kategori tidak valid." }
        require(dao.categories().none { it.name.equals(name.trim(), true) }) { "Kategori sudah ada." }
        dao.categories(listOf(CategoryRow(name.trim())))
    }
    suspend fun renameCategory(old: String, name: String) = db.withTransaction {
        val next = name.trim()
        require(next.isNotBlank() && next.length <= 40 && dao.categories().any { it.name == old }) { "Kategori tidak valid." }
        if (old == next) return@withTransaction
        require(dao.categories().none { it.name.equals(next, true) }) { "Kategori sudah ada." }
        dao.categories(listOf(CategoryRow(next)))
        dao.products().filter { it.category == old }.forEach { dao.product(it.copy(category = next, updatedAt = now())) }
        dao.deleteCategory(old)
        log("Ubah kategori $old ke $next", "EDIT")
    }

    suspend fun deleteCategory(name: String, moveTo: String = "") = db.withTransaction {
        require(dao.categories().any { it.name == name }) { "Kategori tidak ditemukan." }
        val affected = dao.products().filter { it.category == name }
        require(dao.categories().size > 1) { "Minimal satu kategori harus tersedia." }
        if (affected.isNotEmpty()) {
            require(moveTo.isNotBlank() && moveTo != name && dao.categories().any { it.name == moveTo }) {
                "Pilih kategori tujuan untuk memindahkan ${affected.size} barang."
            }
            affected.forEach { dao.product(it.copy(category = moveTo, updatedAt = now())) }
        }
        dao.deleteCategory(name)
        log("Hapus kategori $name" + if (moveTo.isNotBlank()) " → $moveTo" else "", "EDIT")
    }

    suspend fun importProducts(rows: List<Item>, mode: String, fields: Set<String> = CsvInventory.fields.toSet()) = db.withTransaction {
        if (mode == "COUNT") {
            require("Stok" in fields && rows.isNotEmpty()) { "Petakan kolom Stok untuk opname." }
            require(rows.map { it.sku.uppercase() }.distinct().size == rows.size) { "SKU duplikat." }
            val products = rows.map { row ->
                val product = dao.sku(row.sku.trim().uppercase()) ?: error("SKU ${row.sku} tidak ditemukan.")
                require(product.active && row.qty >= 0) { "Barang opname tidak valid." }
                product to row.qty
            }
            val session = CountSession(id(), "Impor CSV", now())
            dao.count(session)
            dao.countLines(products.map { (p, _) -> CountLine(session.id, p.id, p.qty, unitCost = p.buyPrice) })
            finishCount(session.id, products.associate { it.first.id to it.second })
            return@withTransaction
        }
        require(mode in listOf("ADD", "UPDATE", "SYNC", "ADJUST")) { "Mode impor tidak valid." }
        require(mode != "ADJUST" || "Stok" in fields) { "Petakan kolom Stok untuk penyesuaian." }
        require(rows.map { it.sku.trim().uppercase() }.distinct().size == rows.size) { "SKU duplikat." }
        val batch = id()
        rows.forEach { row ->
            val old = dao.sku(row.sku.trim().uppercase())
            if ((mode == "ADD" && old != null) || (mode in listOf("UPDATE", "ADJUST") && old == null)) return@forEach
            val next = if (old == null) row.copy(id = id(), createdAt = now(), updatedAt = now())
                else if (mode == "ADJUST") old.item(emptyList()).copy(qty = row.qty, updatedAt = now())
                else old.item(dao.compatibility().filter { it.productId == old.id }).copy(
                    name = if ("Nama" in fields) row.name else old.name,
                    category = if ("Kategori" in fields) row.category else old.category,
                    phoneBrand = if ("Merek HP" in fields) row.phoneBrand else old.phoneBrand,
                    partBrand = if ("Merek Part" in fields) row.partBrand else old.partBrand,
                    quality = if ("Kualitas" in fields) row.quality else old.quality,
                    buyPrice = if ("Modal" in fields) row.buyPrice else old.buyPrice,
                    sellPrice = if ("Jual" in fields) row.sellPrice else old.sellPrice,
                    location = if ("Lokasi" in fields) row.location else old.location,
                    barcode = if ("Barcode" in fields) row.barcode else old.barcode, updatedAt = now())
            validate(next)
            if (next.barcode.isNotBlank()) require(dao.barcode(next.barcode.trim().uppercase())?.id.let { it == null || it == next.id }) { "Barcode sudah digunakan." }
            if (old == null) movement(next.copy(qty = 0), next.qty, "OPENING", batch, "Impor CSV", "$batch:${next.id}")
            else {
                if (old.qty != next.qty) movement(old.item(emptyList()), next.qty, "ADJUST", batch, "Impor CSV", "$batch:${next.id}")
                if (old.buyPrice != next.buyPrice || old.sellPrice != next.sellPrice)
                    dao.price(PriceEvent(id(), old.id, old.buyPrice, next.buyPrice, old.sellPrice, next.sellPrice, batch, now()))
            }
            putProduct(next)
        }
        log("Impor CSV · $mode", "IMPORT")
    }

    suspend fun saveSupplier(supplier: Supplier) = db.withTransaction {
        require(supplier.name.isNotBlank()) { "Nama supplier wajib diisi." }
        dao.supplier(supplier.copy(id = supplier.id.ifBlank { id() }, name = supplier.name.trim()))
        log("Simpan supplier ${supplier.name}", "EDIT")
    }

    suspend fun saveParty(party: Party) = db.withTransaction {
        require(party.kind in listOf("Pelanggan", "Teknisi") && party.name.isNotBlank() && party.status in listOf("Aktif", "Nonaktif")) { "Data kontak tidak valid." }
        val old = dao.parties().firstOrNull { it.id == party.id }
        require(old == null || old.kind == party.kind) { "Jenis kontak tidak dapat diubah." }
        dao.party(party.copy(id = party.id.ifBlank { id() }, name = party.name.trim()))
        log("Simpan ${party.kind}", "EDIT")
    }

    suspend fun saveExpense(expense: Expense) = db.withTransaction {
        require(expense.category.isNotBlank() && expense.amount > 0 && runCatching { java.time.LocalDate.parse(expense.date) }.isSuccess) { "Biaya tidak valid." }
        dao.expense(expense.copy(id = expense.id.ifBlank { id() }, category = expense.category.trim()))
        log("Catat biaya operasional", "EXPENSE")
    }

    suspend fun saveCargo(cargo: Cargo, lines: List<CargoLine>) = db.withTransaction {
        require(cargo.name.isNotBlank() && lines.isNotEmpty() && lines.all { it.planned > 0 && it.received == 0L }) {
            "Nama dan jumlah barang kargo wajib valid."
        }
        require(cargo.supplierId.isEmpty() || dao.suppliers().any { it.id == cargo.supplierId && it.active }) { "Supplier kargo tidak ditemukan." }
        require(cargo.cost >= 0) { "Biaya kargo tidak valid." }
        require(cargo.sentAt.isBlank() || runCatching { java.time.LocalDate.parse(cargo.sentAt) }.isSuccess) { "Tanggal kirim tidak valid." }
        require(lines.map { it.productId }.distinct().size == lines.size) { "Barang kargo duplikat." }
        lines.forEach { require(dao.product(it.productId)?.active == true) { "Barang tidak aktif." } }
        require(dao.cargos().none { it.id == cargo.id }) { "Kargo sudah ada." }
        dao.cargo(cargo)
        lines.forEach { dao.cargoLine(it.copy(cargoId = cargo.id)) }
        log("Buat kargo ${cargo.name}", "EDIT")
    }

    suspend fun updateCargoStatus(id: String, status: String) = db.withTransaction {
        require(status in listOf("Dibuat", "Dikirim", "Dalam perjalanan", "Bermasalah", "Dibatalkan")) { "Status tidak valid." }
        val cargo = dao.cargos().firstOrNull { it.id == id } ?: error("Kargo tidak ditemukan.")
        require(status != "Dibatalkan" || dao.cargoLines().none { it.cargoId == id && it.received > 0 }) {
            "Kargo yang sudah diterima tidak dapat dibatalkan."
        }
        dao.cargo(cargo.copy(status = status))
        log("Status kargo ${cargo.name} · $status", "EDIT")
    }

    suspend fun updatePurchasePayment(purchaseId: String, paidAmount: Long, note: String = "") = db.withTransaction {
        val purchase = dao.purchases().firstOrNull { it.id == purchaseId } ?: error("Pembelian tidak ditemukan.")
        require(purchase.status != "Dibatalkan") { "Pembelian yang dibatalkan tidak dapat dibayar." }
        val status = InventoryRules.purchasePaymentStatus(purchase.total, paidAmount)
        val mergedNote = if (note.isBlank()) purchase.notes else listOf(purchase.notes, note.trim()).filter { it.isNotBlank() }.joinToString(" · ")
        dao.upsertPurchase(purchase.copy(paidAmount = paidAmount, payment = status, notes = mergedNote))
        log("Pembayaran ${purchase.invoice} · $status", "PURCHASE")
    }

    suspend fun purchase(purchase: Purchase, lines: List<PurchaseLine>, confirmedAliases: Map<String, String> = emptyMap()) = db.withTransaction {
        require(runCatching { java.time.LocalDate.parse(purchase.date.take(10)) }.isSuccess) { "Tanggal pembelian tidak valid." }
        require(purchase.payment in listOf("Belum dibayar", "Dibayar sebagian", "Lunas")) { "Status pembayaran tidak valid." }
        require(purchase.invoice.isNotBlank() && dao.suppliers().any { it.id == purchase.supplierId && it.active }) { "Supplier dan invoice wajib valid." }
        require(lines.isNotEmpty() && lines.all { it.qty > 0 && it.unitCost >= 0 } && lines.map { it.productId }.distinct().size == lines.size) {
            "Baris pembelian tidak valid atau duplikat."
        }
        require(listOf(purchase.discount, purchase.tax, purchase.shipping, purchase.fees).all { it >= 0 }) { "Biaya tidak valid." }
        require(dao.purchases().none { it.supplierId == purchase.supplierId && it.invoice.equals(purchase.invoice.trim(), true) }) { "Invoice sudah diterima." }
        val total = InventoryRules.purchaseTotal(lines.map { it.qty to it.unitCost }, purchase.discount, purchase.tax, purchase.shipping, purchase.fees)
        val paid = when {
            purchase.paidAmount > 0L -> purchase.paidAmount
            purchase.payment == "Lunas" -> total
            else -> 0L
        }
        val paymentStatus = InventoryRules.purchasePaymentStatus(total, paid)
        if (purchase.cargoId.isNotEmpty()) {
            val cargo = dao.cargos().firstOrNull { it.id == purchase.cargoId } ?: error("Kargo tidak ditemukan.")
            require(cargo.supplierId.isEmpty() || cargo.supplierId == purchase.supplierId) { "Supplier kargo berbeda." }
            require(cargo.status != "Dibatalkan") { "Kargo dibatalkan." }
        }
        dao.purchase(purchase.copy(total = total, paidAmount = paid, payment = paymentStatus, status = "Diterima penuh"))
        dao.purchaseLines(lines.map { it.copy(purchaseId = purchase.id) })
        lines.forEach { l ->
            val p = dao.product(l.productId) ?: error("Barang tidak ditemukan.")
            require(p.active) { "Barang tidak aktif." }
            val after = StockMath.after(p.qty, l.qty)
            movement(p.item(emptyList()).copy(buyPrice = l.unitCost), after, "PURCHASE", purchase.id, purchase.invoice, "${purchase.id}:${p.id}")
            if (p.buyPrice != l.unitCost) dao.price(PriceEvent(id(), p.id, p.buyPrice, l.unitCost, p.sellPrice, p.sellPrice, purchase.id, now()))
            dao.product(p.copy(qty = after, buyPrice = l.unitCost, supplierId = purchase.supplierId, updatedAt = now()))
            if (purchase.cargoId.isNotEmpty()) {
                val line = dao.cargoLines().firstOrNull { it.cargoId == purchase.cargoId && it.productId == p.id } ?: error("Barang tidak ada dalam kargo.")
                val received = Math.addExact(line.received, l.qty)
                require(received <= line.planned) { "Penerimaan melebihi rencana kargo." }
                dao.cargoLine(line.copy(received = received))
            }
        }
        if (purchase.cargoId.isNotEmpty()) {
            val cargo = dao.cargos().first { it.id == purchase.cargoId }
            val complete = dao.cargoLines().filter { it.cargoId == cargo.id }.all { it.received == it.planned }
            dao.cargo(cargo.copy(status = if (complete) "Diterima lengkap" else "Diterima sebagian", receivedAt = now()))
        }
        confirmedAliases.forEach { (alias, productId) ->
            require(alias.isNotBlank() && lines.any { it.productId == productId }) { "Alias tidak valid." }
            dao.alias(SupplierAlias(purchase.supplierId, alias.trim().lowercase(), productId))
        }
        log("Pembelian ${purchase.invoice}", "PURCHASE")
    }

    suspend fun saveJob(job: ServiceJob, customerId: String = "", technicianId: String = "") = db.withTransaction {
        require(job.customer.isNotBlank() && job.model.isNotBlank() && job.fee >= 0) { "Data servis tidak valid." }
        if (customerId.isNotBlank() || technicianId.isNotBlank()) {
            require(dao.jobs().none { it.id == job.id }) { "Kontak servis hanya dapat dipilih saat membuat pekerjaan." }
            val parties = dao.parties().filter { it.status == "Aktif" }
            if (customerId.isNotBlank()) {
                require(parties.any { it.id == customerId && it.kind == "Pelanggan" }) { "Pelanggan tidak aktif." }
                dao.partyLink(PartyLink("SERVICE_CUSTOMER", job.id, customerId))
            }
            if (technicianId.isNotBlank()) {
                require(parties.any { it.id == technicianId && it.kind == "Teknisi" }) { "Teknisi tidak aktif." }
                dao.partyLink(PartyLink("SERVICE_TECHNICIAN", job.id, technicianId))
            }
        }
        require(job.status in listOf("Diterima", "Pemeriksaan", "Menunggu persetujuan", "Menunggu sparepart", "Dikerjakan", "Selesai", "Diambil", "Dibatalkan"))
        if (job.status == "Dibatalkan") {
            val used = dao.movements().filter { it.type == "SERVICE" && it.reference == job.id }
            val returns = dao.returns()
            val acceptedInspections = dao.movements().filter { it.type == "RETURN_INSPECTION" && it.note == "Layak jual" }.map { it.reference }.toSet()
            require(used.all { m ->
                returns.filter { r -> r.movementId == m.id && (r.condition == "Layak jual" ||
                    r.id in acceptedInspections) }
                    .sumOf { it.qty } >= -m.delta
            }) {
                "Kembalikan sparepart servis ke stok setelah pemeriksaan sebelum membatalkan."
            }
        }
        dao.job(job)
        log("Servis ${job.id} · ${job.status}", "SERVICE")
    }

    suspend fun useForService(jobId: String, productId: String, qty: Long, request: String) = db.withTransaction {
        val job = dao.jobs().firstOrNull { it.id == jobId } ?: error("Servis tidak ditemukan.")
        require(job.status !in listOf("Dibatalkan", "Diambil")) { "Servis sudah ditutup." }
        val p = dao.product(productId) ?: error("Barang tidak ditemukan.")
        require(p.active && qty > 0 && qty <= p.qty) { "Stok tidak cukup." }
        val after = StockMath.after(p.qty, -qty)
        movement(p.item(emptyList()), after, "SERVICE", jobId, "Pemakaian servis", request)
        dao.product(p.copy(qty = after, updatedAt = now()))
        log("Pemakaian servis $jobId · ${p.name}", "SERVICE")
    }

    suspend fun returnItem(sourceId: String, qty: Long, reason: String, condition: String, request: String) = db.withTransaction {
        val source = dao.movement(sourceId) ?: error("Transaksi asal tidak ditemukan.")
        require(source.type in listOf("SALE", "SERVICE", "PURCHASE", "RECEIVE") && qty > 0 && reason.isNotBlank()) { "Retur tidak valid." }
        require(condition in listOf("Layak jual", "Rusak", "Karantina", "Garansi")) { "Kondisi tidak valid." }
        val prior = dao.snapshotReturnsFor(sourceId)
        require(InventoryRules.returnAllowed(kotlin.math.abs(source.delta), prior.sumOf { it.qty }, qty)) { "Jumlah retur melebihi transaksi asal." }
        val p = dao.product(source.productId) ?: error("Barang tidak ditemukan.")
        val restock = condition == "Layak jual" && source.delta < 0
        val supplier = source.type in listOf("PURCHASE", "RECEIVE")
        require(!supplier || condition != "Layak jual") { "Retur supplier harus dicatat sebagai pengeluaran." }
        require(!supplier || condition != "Karantina") { "Selesaikan pemeriksaan sebelum retur ke supplier." }
        val after = when {
            supplier -> { require(qty <= p.qty) { "Stok tidak cukup." }; p.qty - qty }
            restock -> Math.addExact(p.qty, qty)
            else -> p.qty
        }
        movement(p.item(emptyList()), after, "RETURN", sourceId, reason, request)
        dao.returned(ReturnRecord(id(), sourceId, p.id, qty, reason, condition, now()))
        dao.product(p.copy(qty = after, updatedAt = now()))
        log("Retur ${p.name} · $condition", "RETURN")
    }

    /** Pemeriksaan mencatat hasil terpisah agar riwayat retur awal tetap utuh. */
    suspend fun inspectReturn(returnId: String, condition: String) = db.withTransaction {
        require(condition in listOf("Layak jual", "Rusak", "Garansi")) { "Hasil pemeriksaan tidak valid." }
        val record = dao.returns().firstOrNull { it.id == returnId } ?: error("Retur tidak ditemukan.")
        require(record.condition == "Karantina") { "Retur tidak berada dalam karantina." }
        val source = dao.movement(record.movementId) ?: error("Transaksi asal tidak ditemukan.")
        require(source.type in listOf("SALE", "SERVICE") && source.delta < 0) { "Jenis retur tidak dapat diperiksa." }
        val product = dao.product(record.productId) ?: error("Barang tidak ditemukan.")
        val after = if (condition == "Layak jual") Math.addExact(product.qty, record.qty) else product.qty
        movement(product.item(emptyList()), after, "RETURN_INSPECTION", record.id, condition, "inspection:$returnId")
        dao.product(product.copy(qty = after, updatedAt = now()))
        log("Pemeriksaan retur ${product.name} · $condition", "RETURN")
    }
    suspend fun startCount(scope: String, selected: Set<String> = emptySet()) = db.withTransaction {
        val rows = dao.products().filter { it.active && if (scope == "Sebagian") it.id in selected
            else (scope == "Semua" || it.category == scope || it.location == scope) }
        require(rows.isNotEmpty()) { "Tidak ada barang dalam cakupan." }
        val session = CountSession(id(), scope, now())
        dao.count(session)
        dao.countLines(rows.map { CountLine(session.id, it.id, it.qty, unitCost = it.buyPrice) })
        log("Buat opname $scope", "COUNT")
    }

    suspend fun finishCount(sessionId: String, actual: Map<String, Long>, notes: Map<String, String> = emptyMap()) = db.withTransaction {
        val session = dao.counts().firstOrNull { it.id == sessionId } ?: error("Sesi tidak ditemukan.")
        require(session.status in listOf("Draft", "Sebagian")) { "Opname sudah dikonfirmasi." }
        val lines = dao.countLines().filter { it.sessionId == sessionId }
        require(actual.isNotEmpty() && actual.keys.all { key -> lines.any { it.productId == key } } && actual.values.all { it >= 0 }) { "Hasil hitung tidak valid." }
        actual.forEach { (pid, qty) ->
            val line = lines.first { it.productId == pid }
            require(line.actual == null) { "Baris opname sudah dikonfirmasi." }
            val p = dao.product(pid) ?: error("Barang tidak ditemukan.")
            require(InventoryRules.countIsCurrent(line.expected, p.qty)) { "Stok ${p.name} berubah sejak snapshot. Buat sesi baru." }
            val reason = notes[pid]?.trim().orEmpty().ifEmpty { "Opname" }
            movement(p.item(emptyList()), qty, "COUNT", sessionId, reason, "$sessionId:$pid")
            dao.product(p.copy(qty = qty, updatedAt = now()))
            dao.countLines(listOf(line.copy(actual = qty, note = reason)))
        }
        dao.count(session.copy(status = if (lines.count { it.actual != null } + actual.size == lines.size) "Selesai" else "Sebagian"))
        log("Konfirmasi opname $sessionId", "COUNT")
    }

    private suspend fun importSnapshot(data: Data) {
        dao.categories((data.categories + data.items.map { it.category } + DEFAULT_CATEGORIES).distinct().map(::CategoryRow))
        data.items.forEach {
            validate(it); putProduct(it)
            if (data.movements.none { movement -> movement.productId == it.id })
                movement(it.copy(qty = 0), it.qty, "OPENING", "MIGRATION", "Saldo awal data lama", id())
        }
        data.suppliers.forEach { dao.supplier(it) }; data.cargos.forEach { dao.cargo(it) }
        data.parties.forEach { dao.party(it) }; data.partyLinks.forEach { dao.partyLink(it) }; data.expenses.forEach { dao.expense(it) }
        data.sales.forEach { dao.sale(it) }
        data.cargoLines.forEach { dao.cargoLine(it) }; data.purchases.forEach { dao.purchase(it) }
        dao.purchaseLines(data.purchaseLines); data.jobs.forEach { dao.job(it) }
        data.movements.forEach { dao.movement(it) }; data.prices.forEach { dao.price(it) }
        data.returns.forEach { dao.returned(it) }; data.counts.forEach { dao.count(it) }
        dao.countLines(data.countLines); data.aliases.forEach { dao.alias(it) }; data.logs.forEach { dao.log(it) }
        dao.config(ConfigRow(storeName = data.storeName, low = data.low, safe = data.safe))
    }

    /** Restore mengganti snapshot dalam satu transaksi, dengan salinan pemulihan sebelum perubahan. */
    suspend fun restore(data: Data) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val current = snapshot()
            val backup = File(context.filesDir, "pre-restore-${System.currentTimeMillis()}.json")
            backup.writeText(encodeBackup(current))
            require(decodeBackup(backup.readText()).items.size == current.items.size) { "Salinan pemulihan gagal diverifikasi." }
            // Riwayat lama tetap disimpan. Konflik ID ditolak sebelum perubahan.
            fun <T> merge(a: List<T>, b: List<T>, key: (T) -> String): List<T> {
                val byId = a.associateBy(key).toMutableMap()
                b.forEach { row -> val old = byId[key(row)]; require(old == null || old == row) { "Konflik riwayat ${key(row)}." }; byId[key(row)] = row }
                return byId.values.toList()
            }
            val merged = data.copy(
                items = (data.items + current.items.filter { old -> data.items.none { it.id == old.id } }.map { it.copy(active = false) }),
                movements = merge(current.movements, data.movements) { it.id }, prices = merge(current.prices, data.prices) { it.id },
                logs = merge(current.logs, data.logs) { it.id }, returns = merge(current.returns, data.returns) { it.id },
                purchases = merge(current.purchases, data.purchases) { it.id },
                purchaseLines = merge(current.purchaseLines, data.purchaseLines) { "${it.purchaseId}:${it.productId}" },
                jobs = merge(current.jobs, data.jobs) { it.id }, suppliers = merge(current.suppliers, data.suppliers) { it.id },
                cargos = merge(current.cargos, data.cargos) { it.id }, cargoLines = merge(current.cargoLines, data.cargoLines) { "${it.cargoId}:${it.productId}" },
                counts = merge(current.counts, data.counts) { it.id }, countLines = merge(current.countLines, data.countLines) { "${it.sessionId}:${it.productId}" },
                aliases = merge(current.aliases, data.aliases) { "${it.supplierId}:${it.alias}" },
                parties = merge(current.parties, data.parties) { it.id },
                partyLinks = (current.partyLinks + data.partyLinks).distinct(),
                expenses = merge(current.expenses, data.expenses) { it.id },
                sales = merge(current.sales, data.sales) { it.id })
            require(merged.items.map { it.sku.uppercase() }.distinct().size == merged.items.size) { "Konflik SKU dengan data lokal." }
            // Histori identik dilewati, perubahan stok restore dicatat tersendiri.
            merged.items.forEach { item ->
                val old = dao.product(item.id)
                validate(item)
                if (old != null && old.qty != item.qty) movement(old.item(emptyList()), item.qty, "RESTORE", backup.name, "", id())
                if (old == null && data.movements.none { it.productId == item.id })
                    movement(item.copy(qty = 0), item.qty, "OPENING", backup.name, "Saldo awal restore", id())
                if (old != null && (old.buyPrice != item.buyPrice || old.sellPrice != item.sellPrice))
                    dao.price(PriceEvent(id(), item.id, old.buyPrice, item.buyPrice, old.sellPrice, item.sellPrice, backup.name, now()))
                putProduct(item)
            }
            importHistoryMissing(merged)
            dao.config(ConfigRow(storeName = merged.storeName, low = merged.low, safe = merged.safe))
            log("Restore JSON", "BACKUP")
        }
    }

    private suspend fun importHistoryMissing(data: Data) {
        val current = snapshot()
        dao.categories(data.categories.map(::CategoryRow))
        data.movements.filter { m -> current.movements.none { it.id == m.id } }.forEach { dao.movement(it) }
        data.prices.filter { p -> current.prices.none { it.id == p.id } }.forEach { dao.price(it) }
        data.logs.filter { l -> current.logs.none { it.id == l.id } }.forEach { dao.log(it) }
        data.suppliers.forEach { dao.supplier(it) }; data.cargos.forEach { dao.cargo(it) }; data.cargoLines.forEach { dao.cargoLine(it) }
        data.jobs.forEach { dao.job(it) }; data.counts.forEach { dao.count(it) }; dao.countLines(data.countLines)
        data.purchases.filter { p -> current.purchases.none { it.id == p.id } }.forEach { dao.purchase(it) }
        dao.purchaseLines(data.purchaseLines.filter { p -> current.purchaseLines.none { it.purchaseId == p.purchaseId && it.productId == p.productId } })
        data.returns.filter { r -> current.returns.none { it.id == r.id } }.forEach { dao.returned(it) }
        data.aliases.forEach { dao.alias(it) }
        data.parties.forEach { dao.party(it) }
        data.partyLinks.filter { it !in current.partyLinks }.forEach { dao.partyLink(it) }
        data.expenses.filter { e -> current.expenses.none { it.id == e.id } }.forEach { dao.expense(it) }
        data.sales.filter { s -> current.sales.none { it.id == s.id } }.forEach { dao.sale(it) }
    }
}
