package com.stoky.kyy

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.core.StokyCore
import com.stoky.kyy.core.ReceiptLine
import com.stoky.kyy.data.Data
import com.stoky.kyy.data.Item
import com.stoky.kyy.data.RoomStore
import com.stoky.kyy.data.StockMovement
import com.stoky.kyy.data.Supplier
import com.stoky.kyy.data.PurchaseRecord
import com.stoky.kyy.data.PurchaseLineRecord
import com.stoky.kyy.data.ServiceJob
import com.stoky.kyy.data.RecoveryJournalEntry
import com.stoky.kyy.data.validateServiceJob
import com.stoky.kyy.data.NativeBackupExtension
import com.stoky.kyy.data.encodeNativeBackup
import com.stoky.kyy.data.decodeNativeBackupExtension
import com.stoky.kyy.data.validateNativeBackupExtension
import com.stoky.kyy.data.applyCart
import com.stoky.kyy.data.applyStockOpname as applyStockOpnameBatch
import com.stoky.kyy.data.decodeItems
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class StokViewModel(app: Application) : AndroidViewModel(app) {
    private val store = RoomStore(app)
    private val writeMutex = Mutex()
    private var commitInProgress = false

    var data by mutableStateOf(Data()); private set
    var stockMovements by mutableStateOf<List<StockMovement>>(emptyList()); private set
    var suppliers by mutableStateOf<List<Supplier>>(emptyList()); private set
    var purchases by mutableStateOf<List<PurchaseRecord>>(emptyList()); private set
    var sales by mutableStateOf<List<SaleRecord>>(emptyList()); private set
    var saleLines by mutableStateOf<List<SaleLineRecord>>(emptyList()); private set
    var purchaseLines by mutableStateOf<List<PurchaseLineRecord>>(emptyList()); private set
    var serviceJobs by mutableStateOf<List<ServiceJob>>(emptyList()); private set
    var recoveryJournal by mutableStateOf<List<RecoveryJournalEntry>>(emptyList()); private set
    var serviceJobSaving by mutableStateOf(false); private set
    private var pendingNativeBackup: NativeBackupExtension? = null
    var restoreIncludesNativeData by mutableStateOf(false); private set
    var restoreIncludesServiceJobs by mutableStateOf(false); private set
    var purchaseSupplierName by mutableStateOf("")
    var purchaseInvoiceNumber by mutableStateOf("")
    var saleCustomerName by mutableStateOf("")
    var salePaymentMethod by mutableStateOf("CASH"); private set
    var saleCashReceived by mutableStateOf("")
    var cart by mutableStateOf(mapOf<String, Long>()); private set
    var purchaseUnitCosts by mutableStateOf<Map<String, Long>>(emptyMap()); private set
    var cartOut by mutableStateOf(true); private set
    var transactionSaving by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var locked by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set

    init {
        viewModelScope.launch {
            try {
                data = store.loadOrMigrate()
                stockMovements = store.allStockMovements()
                suppliers = store.suppliers()
                purchases = store.allPurchases()
                sales = store.allSales()
                saleLines = store.allSaleLines()
                purchaseLines = store.allPurchaseLines()
                serviceJobs = store.serviceJobs()
                recoveryJournal = store.journalEntries()
                val interrupted = recoveryJournal.count { it.status == "INTERRUPTED" }
                val failed = recoveryJournal.count { it.status == "FAILED" }
                if (interrupted > 0 || failed > 0) {
                    message = "Jurnal pemulihan: $interrupted operasi terputus dan $failed operasi gagal. Periksa Pengaturan."
                }
            } catch (e: Exception) {
                // JSON lama yang rusak tidak boleh diganti dengan data kosong.
                // Pengguna masih dapat memulihkan melalui fitur Restore Backup.
                locked = true
                message = "Data lama tidak dapat dibaca. Penulisan dikunci agar data tidak tertimpa. Pulihkan dari backup JSON."
            } finally {
                ready = true
            }
        }
    }

    /**
     * Optimistic UI update followed by a serialized SQLite transaction.
     * If persistence fails, lock further writes and reload the last committed snapshot.
     */
    private fun commit(
        next: Data,
        purchase: PurchaseRecord? = null,
        purchaseLines: List<PurchaseLineRecord> = emptyList(),
        supplier: Supplier? = null,
        sale: SaleRecord? = null,
        saleLines: List<SaleLineRecord> = emptyList(),
        nativeBackup: NativeBackupExtension? = null,
        onSuccess: (() -> Unit)? = null,
        onFailure: (() -> Unit)? = null,
    ): Boolean {
        if (!ready) {
            message = "Data masih dimuat. Coba lagi sebentar."
            return false
        }
        if (locked) {
            message = "Perubahan diblokir karena data tersimpan perlu dipulihkan."
            return false
        }
        if (commitInProgress) {
            message = "Penyimpanan sebelumnya masih berlangsung. Tunggu sebelum menyimpan perubahan berikutnya."
            return false
        }

        commitInProgress = true
        data = next
        viewModelScope.launch {
            try {
                writeMutex.withLock {
                    if (locked) {
                        runCatching { store.readSnapshot() }.getOrNull()?.let { data = it }
                        onFailure?.invoke()
                        return@withLock
                    }
                    try {
                        when {
                            nativeBackup != null -> store.restoreNativeBackup(next, nativeBackup)
                            purchase != null -> store.savePurchase(next, purchase, purchaseLines, supplier)
                            sale != null -> store.saveSale(next, sale, saleLines)
                            else -> store.save(next)
                        }
                        stockMovements = store.allStockMovements()
                        suppliers = store.suppliers()
                        purchases = store.allPurchases()
                        sales = store.allSales()
                        this@StokViewModel.saleLines = store.allSaleLines()
                        this@StokViewModel.purchaseLines = store.allPurchaseLines()
                        serviceJobs = store.serviceJobs()
                        recoveryJournal = store.journalEntries()
                        onSuccess?.invoke()
                    } catch (e: Exception) {
                        locked = true
                        runCatching { store.readSnapshot() }.getOrNull()?.let { data = it }
                        stockMovements = runCatching { store.allStockMovements() }.getOrDefault(stockMovements)
                        suppliers = runCatching { store.suppliers() }.getOrDefault(suppliers)
                        purchases = runCatching { store.allPurchases() }.getOrDefault(purchases)
                        sales = runCatching { store.allSales() }.getOrDefault(sales)
                        this@StokViewModel.saleLines = runCatching { store.allSaleLines() }.getOrDefault(this@StokViewModel.saleLines)
                        this@StokViewModel.purchaseLines = runCatching { store.allPurchaseLines() }.getOrDefault(this@StokViewModel.purchaseLines)
                        serviceJobs = runCatching { store.serviceJobs() }.getOrDefault(serviceJobs)
                        recoveryJournal = runCatching { store.journalEntries() }.getOrDefault(recoveryJournal)
                        message = "Gagal menyimpan ke database. Penulisan dikunci untuk melindungi data: ${e.message}"
                        onFailure?.invoke()
                    }
                }
            } finally {
                commitInProgress = false
            }
        }
        return true
    }

    private fun Data.log(text: String, kind: String) =
        logged(text, kind, LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yy HH.mm")))

    fun status(item: Item): StockStatus = StokyCore.statusOf(
        Json { encodeDefaults = true }.encodeToJsonElement(Item.serializer(), item).jsonObject, data.low, data.safe,
    )

    /** null = diterima untuk disimpan; selain itu pesan validasi. */
    fun saveItem(draft: Item): String? = try {
        require(draft.name.isNotBlank()) { "Nama barang wajib diisi." }
        require(draft.category.isNotBlank()) { "Kategori barang wajib diisi." }
        require(draft.qty >= 0) { "Stok tidak boleh negatif." }
        require(draft.minQty >= 0 && draft.safeQty > draft.minQty) {
            "Batas stok harus valid dan batas aman harus lebih tinggi dari batas menipis."
        }
        require(draft.buyPrice >= 0 && draft.sellPrice >= 0) { "Harga tidak boleh negatif." }
        val others = data.items.filter { it.id != draft.id }.map { it.sku }
        val current = data.items.firstOrNull { it.id == draft.id }?.sku ?: ""
        val item = draft.copy(
            id = draft.id.ifEmpty { UUID.randomUUID().toString() },
            sku = StokyCore.resolveSku(others, draft.sku, current),
            name = draft.name.trim(), category = draft.category.trim(), brand = draft.phoneBrand,
        )
        val items = if (draft.id.isEmpty()) listOf(item) + data.items else data.items.map { if (it.id == item.id) item else it }
        commit(data.copy(items = items).log("${if (draft.id.isEmpty()) "Tambah" else "Edit"} ${item.name}", if (draft.id.isEmpty()) "RESTOCK" else "EDIT"))
            .let { saved -> if (saved) null else message ?: "Gagal menyimpan." }
    } catch (e: Exception) { e.message ?: "Gagal menyimpan." }

    fun delete(id: String) {
        val name = data.items.firstOrNull { it.id == id }?.name ?: return
        if (commit(data.copy(items = data.items.filter { it.id != id }).log("Hapus $name", "EDIT"))) cart = cart - id
    }

    fun addToCart(id: String, delta: Long) {
        val current = cart[id] ?: 0L
        val next = try { Math.addExact(current, delta) } catch (_: ArithmeticException) {
            message = "Jumlah keranjang terlalu besar."
            return
        }
        cart = if (next <= 0) {
            purchaseUnitCosts = purchaseUnitCosts - id
            cart - id
        } else cart + (id to next)
    }

    fun setMode(out: Boolean) {
        if (cartOut == out) return
        cartOut = out
        cart = emptyMap()
        purchaseUnitCosts = emptyMap()
        saleCashReceived = ""
        message = if (out) {
            "Mode penjualan aktif. Keranjang pembelian sebelumnya dikosongkan."
        } else {
            "Mode pembelian aktif. Keranjang penjualan sebelumnya dikosongkan."
        }
    }

    /** Tambahkan hanya baris OCR yang sudah dicocokkan ke produk dan dipilih pengguna. */
    fun addReceiptLines(lines: List<ReceiptLine>, invoiceNumber: String = ""): String? = try {
        require(ready && !locked) { "Data belum siap atau sedang dikunci." }
        require(lines.isNotEmpty()) { "Pilih minimal satu baris faktur." }
        val byId = data.items.associateBy { it.id }
        val additions = mutableMapOf<String, Long>()
        val costs = mutableMapOf<String, Long>()
        lines.forEach { line ->
            val idValue = runCatching { line.stockMatchId?.jsonPrimitive?.content }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            val id = idValue ?: throw IllegalArgumentException(
                "Baris '${line.name}' belum cocok dengan barang stok. Cocokkan manual sebelum menambahkannya.",
            )
            require(id in byId) { "Barang hasil OCR '${line.name}' tidak ditemukan di stok." }
            require(line.stockMatchAmbiguous != true) { "Pemetaan barang '${line.name}' masih ambigu." }
            require(line.qty > 0 && line.buyPrice >= 0) { "Jumlah atau harga OCR untuk '${line.name}' tidak valid." }
            require(line.lineTotal == Math.multiplyExact(line.qty, line.buyPrice)) {
                "Total baris '${line.name}' tidak cocok dengan jumlah × harga."
            }
            val existingCost = costs[id] ?: purchaseUnitCosts[id] ?: byId.getValue(id).buyPrice
            require(existingCost == line.buyPrice || (id !in costs && id !in purchaseUnitCosts)) {
                "Ada beberapa harga modal berbeda untuk barang ${line.name}; pisahkan dan periksa manual."
            }
            additions[id] = Math.addExact(additions[id] ?: 0L, line.qty)
            costs[id] = line.buyPrice
        }
        cart = additions.entries.fold(cart) { current, (id, qty) ->
            current + (id to Math.addExact(current[id] ?: 0L, qty))
        }
        purchaseUnitCosts = purchaseUnitCosts + costs
        cartOut = false
        if (invoiceNumber.isNotBlank()) purchaseInvoiceNumber = invoiceNumber.trim()
        message = "${lines.size} baris OCR ditambahkan ke keranjang pembelian. Periksa jumlah dan harga sebelum menerima stok."
        null
    } catch (e: Exception) {
        e.message ?: "Hasil OCR tidak dapat dimasukkan."
    }

    fun setPurchaseSupplier(value: String) { purchaseSupplierName = value }
    fun setPurchaseInvoice(value: String) { purchaseInvoiceNumber = value }
    fun setSaleCustomer(value: String) { saleCustomerName = value }
    fun setSalePaymentMethod(value: String) { if (value in setOf("CASH", "TRANSFER", "QRIS", "CARD")) { salePaymentMethod = value; if (value != "CASH") saleCashReceived = "" } }
    fun setSaleCashReceived(value: String) { saleCashReceived = value.filter { it.isDigit() } }

    fun createServiceJob(
        customerName: String,
        customerPhone: String,
        deviceBrand: String,
        deviceModel: String,
        issueDescription: String,
        notes: String = "",
        onSuccess: (() -> Unit)? = null,
    ): String? {
        if (!ready) return "Data masih dimuat. Coba lagi sebentar."
        if (locked) return "Penulisan dikunci sampai data dipulihkan."
        val now = LocalDateTime.now()
        val stamp = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        val ticket = "SRV-" + now.format(DateTimeFormatter.ofPattern("yyMMdd-HHmmss")) + "-" + UUID.randomUUID().toString().take(4).uppercase()
        val job = ServiceJob(
            jobId = UUID.randomUUID().toString(),
            ticketNumber = ticket,
            customerName = customerName.trim(),
            customerPhone = customerPhone.trim(),
            deviceBrand = deviceBrand.trim(),
            deviceModel = deviceModel.trim(),
            issueDescription = issueDescription.trim(),
            receivedAt = stamp,
            updatedAt = stamp,
            notes = notes.trim(),
        )
        return try {
            validateServiceJob(job)
            check(!serviceJobSaving) { "Pembuatan tiket servis sedang diproses." }
            serviceJobSaving = true
            viewModelScope.launch {
                writeMutex.withLock {
                    if (locked) {
                        serviceJobSaving = false
                        return@withLock
                    }
                    try {
                        store.saveServiceJob(job)
                        serviceJobs = store.serviceJobs()
                        recoveryJournal = store.journalEntries()
                        message = "Tiket servis $ticket berhasil dibuat."
                        onSuccess?.invoke()
                    } catch (e: Exception) {
                        locked = true
                        recoveryJournal = runCatching { store.journalEntries() }.getOrDefault(recoveryJournal)
                        message = "Gagal menyimpan tiket servis. Penulisan dikunci untuk melindungi data: ${e.message}"
                    } finally {
                        serviceJobSaving = false
                    }
                }
            }
            null
        } catch (e: Exception) { e.message ?: "Tiket servis tidak valid." }
    }

    fun updateServiceJob(
        job: ServiceJob,
        status: String,
        technician: String = job.technicianName,
        diagnosis: String = job.diagnosis,
        estimatedCost: Long = job.estimatedCost,
        finalCost: Long = job.finalCost,
        onSuccess: (() -> Unit)? = null,
    ): String? {
        if (!ready || locked) return "Data belum siap atau penulisan sedang dikunci."
        val updated = job.copy(
            status = status,
            technicianName = technician.trim(),
            diagnosis = diagnosis.trim(),
            estimatedCost = estimatedCost,
            finalCost = finalCost,
            updatedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")),
        )
        return try {
            validateServiceJob(updated)
            viewModelScope.launch {
                writeMutex.withLock {
                    if (locked) return@withLock
                    runCatching {
                        store.updateServiceJob(updated)
                        serviceJobs = store.serviceJobs()
                        recoveryJournal = store.journalEntries()
                        message = "Tiket ${updated.ticketNumber} diperbarui."
                        onSuccess?.invoke()
                    }.onFailure {
                        locked = true
                        serviceJobs = runCatching { store.serviceJobs() }.getOrDefault(serviceJobs)
                        recoveryJournal = runCatching { store.journalEntries() }.getOrDefault(recoveryJournal)
                        message = "Gagal memperbarui tiket servis. Penulisan dikunci: ${it.message}"
                    }
                }
            }
            null
        } catch (e: Exception) { e.message ?: "Perubahan tiket tidak valid." }
    }

    fun addSupplier(
        name: String,
        phone: String = "",
        address: String = "",
        notes: String = "",
        onSuccess: (() -> Unit)? = null,
    ): String? {
        if (!ready) return "Data masih dimuat. Coba lagi sebentar."
        if (locked) return "Penulisan dikunci sampai data dipulihkan."
        val clean = name.trim()
        if (clean.isBlank()) return "Nama pemasok wajib diisi."
        if (suppliers.any { it.name.equals(clean, ignoreCase = true) }) return "Pemasok dengan nama itu sudah ada."
        val supplier = Supplier(UUID.randomUUID().toString(), clean, phone.trim(), address.trim(), notes.trim(), LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
        viewModelScope.launch {
            writeMutex.withLock {
                if (locked) return@withLock
                runCatching {
                    store.saveSupplier(supplier)
                    suppliers = store.suppliers()
                    recoveryJournal = store.journalEntries()
                    message = "Pemasok ${supplier.name} berhasil disimpan."
                    onSuccess?.invoke()
                }.onFailure {
                    locked = true
                    recoveryJournal = runCatching { store.journalEntries() }.getOrDefault(recoveryJournal)
                    message = "Gagal menyimpan pemasok. Penulisan dikunci untuk melindungi data: ${it.message}"
                }
            }
        }
        return null
    }

    fun checkout() {
        if (!ready) { message = "Data masih dimuat. Coba lagi sebentar."; return }
        if (locked) { message = "Transaksi diblokir karena data tersimpan perlu dipulihkan."; return }
        if (transactionSaving) { message = "Transaksi sebelumnya masih disimpan."; return }
        transactionSaving = true
        try {
            val pcs = cart.values.fold(0L) { total, amount -> Math.addExact(total, amount) }
            val purchaseBaseItems = if (!cartOut && purchaseUnitCosts.isNotEmpty()) {
                data.items.map { item -> purchaseUnitCosts[item.id]?.let { item.copy(buyPrice = it) } ?: item }
            } else data.items
            val updatedItems = applyCart(purchaseBaseItems, cart, cartOut)
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yy HH.mm"))
            val next = data.copy(items = updatedItems)
                .log("${if (cartOut) "Jual" else "Pembelian"} $pcs pcs", if (cartOut) "SALE" else "PURCHASE")
            var purchase: PurchaseRecord? = null
            var purchaseLines = emptyList<PurchaseLineRecord>()
            var supplier: Supplier? = null
            var sale: SaleRecord? = null
            var saleDetailLines = emptyList<SaleLineRecord>()
            if (cartOut) {
                val saleId = UUID.randomUUID().toString()
                val receipt = "TRX-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyMMdd-HHmmss")) + "-" + UUID.randomUUID().toString().take(4).uppercase()
                saleDetailLines = cart.map { (id, quantity) ->
                    val item = data.items.first { it.id == id }
                    SaleLineRecord(
                        lineId = UUID.randomUUID().toString(), saleId = saleId, itemId = item.id,
                        sku = item.sku, itemName = item.name, quantity = quantity,
                        unitPrice = item.sellPrice, lineTotal = Math.multiplyExact(quantity, item.sellPrice),
                    )
                }
                val subtotal = saleDetailLines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) }
                val paid = if (salePaymentMethod == "CASH") {
                    if (saleCashReceived.isBlank()) subtotal else saleCashReceived.trim().toLongOrNull()
                        ?: throw IllegalArgumentException("Nominal uang diterima terlalu besar.")
                } else subtotal
                val change = Math.subtractExact(paid, subtotal)
                sale = SaleRecord(
                    saleId = saleId, receiptNumber = receipt, customerName = saleCustomerName.trim(),
                    subtotal = subtotal, discount = 0L, totalAmount = subtotal,
                    paymentMethod = salePaymentMethod, paidAmount = paid, changeAmount = change,
                    createdAt = stamp, note = "Penjualan $pcs pcs",
                )
            } else {
                val purchaseId = UUID.randomUUID().toString()
                val cleanSupplier = purchaseSupplierName.trim()
                val existingSupplier = suppliers.firstOrNull { it.name.equals(cleanSupplier, ignoreCase = true) }
                supplier = if (cleanSupplier.isBlank() || existingSupplier != null) null else Supplier(
                    supplierId = UUID.randomUUID().toString(),
                    name = cleanSupplier,
                    createdAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                )
                val supplierId = existingSupplier?.supplierId ?: supplier?.supplierId
                val supplierSnapshot = existingSupplier?.name ?: supplier?.name ?: "Tanpa pemasok"
                purchaseLines = cart.map { (id, quantity) ->
                    val item = data.items.first { it.id == id }
                    val unitCost = purchaseUnitCosts[id] ?: item.buyPrice
                    val lineTotal = Math.multiplyExact(quantity, unitCost)
                    PurchaseLineRecord(
                        lineId = UUID.randomUUID().toString(),
                        purchaseId = purchaseId,
                        itemId = item.id,
                        sku = item.sku,
                        itemName = item.name,
                        quantity = quantity,
                        unitCost = unitCost,
                        lineTotal = lineTotal,
                    )
                }
                val totalAmount = purchaseLines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) }
                purchase = PurchaseRecord(
                    purchaseId = purchaseId,
                    supplierId = supplierId,
                    supplierName = supplierSnapshot,
                    invoiceNumber = purchaseInvoiceNumber.trim(),
                    totalAmount = totalAmount,
                    createdAt = stamp,
                    note = "Penerimaan barang $pcs pcs",
                )
            }
            if (purchase != null && purchase.invoiceNumber.isNotBlank()) {
                val duplicate = purchases.firstOrNull {
                    it.invoiceNumber.equals(purchase.invoiceNumber, ignoreCase = true) &&
                        it.supplierName.equals(purchase.supplierName, ignoreCase = true)
                }
                if (duplicate != null) {
                    transactionSaving = false
                    message = "Nomor faktur ${purchase.invoiceNumber} sudah pernah dicatat untuk pemasok ${purchase.supplierName}."
                    return
                }
            }
            val accepted = commit(
                next, purchase, purchaseLines, supplier, sale, saleDetailLines,
                onSuccess = {
                    transactionSaving = false
                    message = if (cartOut) "Penjualan $pcs pcs berhasil disimpan" else "Pembelian ${purchase?.totalAmount ?: 0L} rupiah berhasil disimpan"
                    cart = emptyMap()
                    purchaseUnitCosts = emptyMap()
                    if (!cartOut) { purchaseInvoiceNumber = ""; purchaseSupplierName = "" }
                    else { saleCustomerName = ""; saleCashReceived = "" }
                },
                onFailure = { transactionSaving = false },
            )
            if (!accepted) transactionSaving = false
        } catch (e: Exception) {
            transactionSaving = false
            message = e.message ?: "Transaksi ditolak. Periksa kembali jumlah dan stok."
        }
    }

    /** Terapkan hasil hitung fisik sebagai satu penyesuaian stok yang terlacak. */
    fun applyStockOpname(counts: Map<String, Long>, note: String): String? = try {
        require(ready && !locked) { "Data belum siap atau sedang dikunci." }
        val byId = data.items.associateBy { it.id }
        val updatedItems = applyStockOpnameBatch(data.items, counts)
        val changed = counts.filter { (id, qty) -> byId.getValue(id).qty != qty }
        if (changed.isEmpty()) {
            "Tidak ada selisih stok. Data tidak diubah."
        } else {
            val items = updatedItems
            val summary = changed.entries.joinToString(", ") { (id, qty) ->
                val item = byId.getValue(id)
                "${item.name}: ${item.qty}→$qty"
            }
            val description = note.trim().ifBlank { "Hitung fisik stok" }
            val next = data.copy(items = items).log("Stock opname: $summary. Catatan: $description", "OPNAME")
            if (commit(next, onSuccess = { message = "Stock opname ${changed.size} barang berhasil disimpan." })) {
                "Stock opname sedang disimpan."
            } else message ?: "Stock opname gagal."
        }
    } catch (e: Exception) {
        e.message ?: "Stock opname gagal."
    }

    fun rename(name: String) { commit(data.copy(storeName = name.trim().ifEmpty { "Toko Sparepart" })) }

    /** Baca CSV menjadi baris pratinjau; stok belum berubah. */
    fun readCsv(text: String): JsonArray? = try {
        StokyCore.importCsv(text, data.low, data.safe).also { require(it.isNotEmpty()) { "Tidak ada baris barang di CSV." } }
    } catch (e: Exception) { message = e.message; null }

    fun commitImport(rows: JsonArray, mode: String) {
        try {
            val current = JsonArray(data.items.map { Json { encodeDefaults = true }.encodeToJsonElement(Item.serializer(), it) })
            val result = StokyCore.mergeImport(current, rows, mode, data.low, data.safe, System.currentTimeMillis())
            val count = { key: String -> result[key]!!.jsonPrimitive.content }
            val text = "Impor +${count("added")}, digabung ${count("merged")}, dilewati ${count("skipped")}"
            val next = data.copy(items = decodeItems(result["items"]!!.jsonArray)).log(text, "IMPORT")
            if (!commit(next, onSuccess = { message = text })) message = message ?: "Impor gagal disimpan."
        } catch (e: Exception) { message = e.message }
    }

    fun csvTemplate(): String = "\uFEFF" + StokyCore.csvTemplate()

    fun backupText(): String = encodeNativeBackup(data, suppliers, purchases, purchaseLines, stockMovements, serviceJobs, sales, saleLines)

    /** Membaca backup lewat inti Rust; belum mengubah apa pun sampai [apply] dipanggil. */
    fun readBackup(text: String): Data? = try {
        pendingNativeBackup = null
        restoreIncludesNativeData = false
        restoreIncludesServiceJobs = false
        pendingNativeBackup = decodeNativeBackupExtension(text)
        pendingNativeBackup?.let(::validateNativeBackupExtension)
        restoreIncludesNativeData = pendingNativeBackup != null
        restoreIncludesServiceJobs = (pendingNativeBackup?.version ?: 0) >= 2

        val rawRoot = Json { ignoreUnknownKeys = true }.parseToJsonElement(text).jsonObject
        val rawItems = rawRoot["items"]?.jsonArray ?: throw IllegalArgumentException("Daftar barang tidak ditemukan.")
        if (rawItems.isEmpty() && pendingNativeBackup != null) {
            val meta = rawRoot["meta"]?.jsonObject
            val settings = rawRoot["stockSettings"]?.jsonObject
            val low = settings?.get("low")?.jsonPrimitive?.content?.toIntOrNull() ?: data.low
            val safe = settings?.get("safe")?.jsonPrimitive?.content?.toIntOrNull() ?: data.safe
            require(low >= 0 && safe > low) { "Pengaturan batas stok di backup tidak valid." }
            Data(
                storeName = meta?.get("storeName")?.jsonPrimitive?.content?.ifEmpty { data.storeName } ?: data.storeName,
                items = emptyList(),
                low = low,
                safe = safe,
            )
        } else {
            val parsed = StokyCore.parseBackup(text, data.low, data.safe)
            val settings = parsed["stockSettings"] as? JsonObject
            Data(
                storeName = parsed["storeName"]!!.jsonPrimitive.content.ifEmpty { data.storeName },
                items = decodeItems(parsed["items"]!!.jsonArray),
                low = settings?.get("low")?.jsonPrimitive?.content?.toInt() ?: data.low,
                safe = settings?.get("safe")?.jsonPrimitive?.content?.toInt() ?: data.safe,
            )
        }
    } catch (e: Exception) {
        pendingNativeBackup = null
        restoreIncludesNativeData = false
        restoreIncludesServiceJobs = false
        message = e.message
        null
    }

    /** Backup restore can recover from a corrupt legacy JSON file without deleting it. */
    fun apply(restored: Data) {
        locked = false
        val snapshot = restored.copy(logs = data.logs).log("Restore JSON (${restored.items.size} barang)", "BACKUP")
        val extension = pendingNativeBackup
        if (commit(snapshot, nativeBackup = extension)) {
            pendingNativeBackup = null
            restoreIncludesNativeData = false
            restoreIncludesServiceJobs = false
            cart = emptyMap()
            message = "Restore diproses: ${restored.items.size} barang"
        }
    }
}
