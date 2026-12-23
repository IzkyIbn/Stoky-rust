package com.stoky.kyy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class StokViewModel @Inject constructor(private val repository: InventoryRepository, private val preferences: ThemePreferences,
    private val alertsScheduler: StockAlertScheduler) : ViewModel() {
    private val _message = MutableStateFlow<String?>(null)
    val messages = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    val state = flow {
        repository.initialize()
        emitAll(repository.data)
    }.catch { _message.value = "Data tidak dapat dibuka. Salinan lama dipertahankan. ${it.message}" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val data: Data get() = state.value ?: Data()
    val theme = preferences.theme.stateIn(viewModelScope, SharingStarted.Eagerly, "dark")
    val accentPreset = preferences.accentPreset.stateIn(viewModelScope, SharingStarted.Eagerly, "cyber")
    val accentHex = preferences.accentHex.stateIn(viewModelScope, SharingStarted.Eagerly, "#4F6EFF")
    val glassLevel = preferences.glassLevel.stateIn(viewModelScope, SharingStarted.Eagerly, "sedang")
    val logoPath = preferences.logoPath.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val cloudOcrFallback = preferences.cloudOcrFallback.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val savedSuggestions = preferences.savedSuggestions.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val alerts = preferences.alerts.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setAlerts(enabled: Boolean) = run("Pengingat diperbarui") { alertsScheduler.setEnabled(enabled) }
    fun setAccent(preset: String, hex: String) = run("Warna tema diperbarui") { preferences.setAccentPreset(preset, hex) }
    fun setGlassLevel(level: String) = run("Tampilan kaca diperbarui") { preferences.setGlassLevel(level) }
    fun setLogoPath(path: String) = run(if (path.isBlank()) "Logo dikembalikan ke default" else "Logo toko diperbarui") { preferences.setLogoPath(path) }
    fun setCloudOcrFallback(enabled: Boolean) = run(
        if (enabled) "Bantuan awan OCR diaktifkan" else "Bantuan awan OCR dimatikan"
    ) { preferences.setCloudOcrFallback(enabled) }
    fun toggleSuggestion(id: String) = run("Daftar saran diperbarui") { preferences.toggleSuggestion(id) }
    private val _cart = MutableStateFlow<Map<String, Long>>(emptyMap())
    val cartState = _cart.asStateFlow()
    val cart get() = _cart.value
    private val _out = MutableStateFlow(true)
    val mode = _out.asStateFlow()
    val cartOut get() = _out.value
    private var checkoutKey = UUID.randomUUID().toString()

    fun clearMessage() { _message.value = null }
    fun notify(text: String) { _message.value = text }
    private fun run(success: String, onDone: ((String?) -> Unit)? = null, action: suspend () -> Unit) {
        if (_busy.value) { onDone?.invoke("Sedang memproses transaksi lain."); return }
        _busy.value = true
        viewModelScope.launch {
            try { action(); _message.value = success; onDone?.invoke(null) }
            catch (e: Exception) {
                val msg = e.message ?: "Operasi gagal."
                _message.value = msg
                onDone?.invoke(msg)
            }
            finally { _busy.value = false }
        }
    }
    fun status(item: Item): StockStatus = when {
        item.qty <= 0 -> StockStatus.OUT
        item.qty <= item.minQty -> StockStatus.LOW
        item.qty < item.safeQty -> StockStatus.WATCH
        else -> StockStatus.OK
    }
    fun saveItem(draft: Item, onResult: ((String?) -> Unit)? = null): String? {
        if (draft.name.isBlank() || draft.safeQty <= draft.minQty || draft.minQty < 0) return "Nama dan ambang stok wajib valid."
        if (draft.qty < 0 || draft.buyPrice < 0 || draft.sellPrice < 0) return "Jumlah dan harga tidak boleh negatif."
        if (draft.compatibility.any { it.brand.isBlank() || it.model.isBlank() }) return "Merek dan model kompatibilitas wajib diisi."
        if (draft.barcode.isNotBlank() && data.items.any { it.id != draft.id && it.barcode.equals(draft.barcode.trim(), true) })
            return "Barcode sudah digunakan."
        val sku = draft.sku.trim().ifEmpty {
            var n = 1
            while (data.items.any { it.sku.equals("SKU-%03d".format(n), true) }) n++
            "SKU-%03d".format(n)
        }
        if (data.items.any { it.id != draft.id && it.sku.equals(sku, true) }) return "SKU sudah digunakan."
        run("Barang tersimpan", onResult) { repository.saveProduct(draft.copy(sku = sku)) }
        return null
    }
    fun delete(id: String) = run("Barang diarsipkan") { repository.archiveProduct(id); _cart.value = cart - id }
    fun restoreItem(id: String) = run("Barang dipulihkan") { repository.restoreProduct(id) }
    fun addToCart(id: String, delta: Long) {
        val n = (cart[id] ?: 0) + delta
        _cart.value = if (n <= 0) cart - id else cart + (id to n)
        checkoutKey = UUID.randomUUID().toString()
    }
    fun setMode(out: Boolean) { _out.value = out; checkoutKey = UUID.randomUUID().toString() }
    fun checkout(customerId: String = "") {
        val lines = cart.toMap(); val out = cartOut; val key = checkoutKey
        run("Transaksi selesai") { repository.checkout(lines, out, key, customerId); _cart.value = emptyMap(); checkoutKey = UUID.randomUUID().toString() }
    }
    fun checkoutSale(
        itemDiscounts: Map<String, Long>, txDiscount: Long, taxAmount: Long,
        paymentMethod: String, cashReceived: Long, customerId: String, note: String,
        onResult: ((String?) -> Unit)? = null,
    ) {
        val lines = cart.toMap(); val key = checkoutKey
        run("Penjualan tersimpan", onResult) {
            repository.checkoutSale(lines, itemDiscounts, txDiscount, taxAmount, paymentMethod, cashReceived, key, customerId, note)
            _cart.value = emptyMap()
            checkoutKey = UUID.randomUUID().toString()
        }
    }
    fun voidSale(saleId: String, reason: String) = run("Penjualan dibatalkan, stok dikembalikan") {
        repository.voidSale(saleId, reason)
    }
    fun saveSettings(name: String, low: Int, safe: Int) = run("Pengaturan tersimpan") { repository.saveSettings(name, low, safe) }
    fun rename(name: String) = saveSettings(name, data.low, data.safe)
    fun setTheme(mode: String) = run("Tema tersimpan") { preferences.set(mode) }
    fun backupText() = encodeBackup(data.copy(savedSuggestions = savedSuggestions.value))
    fun readBackup(text: String): Data? = try { decodeBackup(text) } catch (e: Exception) { notify(e.message ?: "Backup tidak valid."); null }
    fun apply(restored: Data) = run("Restore selesai") {
        repository.restore(restored); preferences.mergeSuggestions(restored.savedSuggestions); _cart.value = emptyMap()
    }
    fun migrateLegacy(data: Data, raw: String) = run("Migrasi WebView selesai") {
        repository.migrateLegacy(data, raw)
        preferences.mergeSuggestions(LegacyImport.suggestionIds(raw))
        LegacyImport.theme(raw)?.let { preferences.set(it) }
    }
    fun csvTemplate() = CsvInventory.template
    fun readCsv(text: String): List<Item>? = try { CsvInventory.parse(text, data.low.toLong(), data.safe.toLong()) }
        catch (e: Exception) { notify(e.message ?: "CSV tidak valid."); null }
    fun commitImport(rows: List<Item>, mode: String, fields: Set<String> = CsvInventory.fields.toSet()) =
        run("Impor selesai") { repository.importProducts(rows, mode, fields) }
    fun category(name: String) = run("Kategori tersimpan") { repository.saveCategory(name) }
    fun renameCategory(old: String, name: String) = run("Kategori diperbarui") { repository.renameCategory(old, name) }
    fun deleteCategory(name: String, moveTo: String = "") = run("Kategori dihapus") { repository.deleteCategory(name, moveTo) }
    fun supplier(name: String, contact: String, phone: String = "", email: String = "", address: String = "", notes: String = "", active: Boolean = true, id: String = "") =
        run("Supplier tersimpan") { repository.saveSupplier(Supplier(id, name, contact, address, notes, active, phone, email)) }
    fun party(kind: String, name: String, phone: String, address: String, notes: String, status: String = "Aktif", id: String = "") =
        run("Kontak tersimpan") { repository.saveParty(Party(id, kind, name, phone, address, status, notes)) }
    fun expense(date: String, category: String, amount: Long, notes: String) = run("Biaya tercatat") {
        repository.saveExpense(Expense("", date, category, amount, notes))
    }
    fun cargo(name: String, supplier: String, lines: Map<String, Long>, reference: String = "", sentAt: String = "", notes: String = "", cost: Long = 0, courier: String = "", eta: String = "") = run("Kargo dibuat") {
        val id = UUID.randomUUID().toString()
        repository.saveCargo(Cargo(id, name, supplier, reference = reference, sentAt = sentAt, notes = notes, cost = cost, courier = courier, eta = eta), lines.map { CargoLine(id, it.key, it.value) })
    }
    fun cargoStatus(id: String, status: String) = run("Status kargo diperbarui") { repository.updateCargoStatus(id, status) }
    fun purchase(supplier: String, invoice: String, lines: Map<String, Pair<Long, Long>>, cargo: String,
                 discount: Long, tax: Long, shipping: Long, fees: Long, aliases: Map<String, String> = emptyMap(),
                 date: String = "", payment: String = "Belum dibayar", notes: String = "", paidAmount: Long = 0) = run("Pembelian diterima") {
        val id = UUID.randomUUID().toString()
        repository.purchase(Purchase(id, supplier, invoice, date.ifBlank { java.time.OffsetDateTime.now().toString() }, cargo, discount, tax, shipping, fees, payment = payment, notes = notes, paidAmount = paidAmount),
            lines.map { PurchaseLine(id, it.key, it.value.first, it.value.second) }, aliases)
    }
    fun updatePurchasePayment(purchaseId: String, paidAmount: Long, note: String = "") = run("Pembayaran pembelian diperbarui") {
        repository.updatePurchasePayment(purchaseId, paidAmount, note)
    }
    fun job(customer: String, phone: String, brand: String, model: String, complaint: String, technician: String, fee: Long,
            deviceCondition: String = "", notes: String = "", customerId: String = "", technicianId: String = "",
            estimatedCost: Long = 0, warrantyDays: Int = 0, paymentStatus: String = "Belum dibayar") = run("Servis dibuat") {
        repository.saveJob(ServiceJob(UUID.randomUUID().toString(), customer, phone, brand, model, complaint, technician, "Diterima", fee,
            java.time.OffsetDateTime.now().toString(), notes, deviceCondition, estimatedCost, warrantyDays, paymentStatus), customerId, technicianId)
    }
    fun updateJob(job: ServiceJob) = run("Servis diperbarui") { repository.saveJob(job) }
    fun usePart(job: String, product: String, qty: Long) = run("Pemakaian tercatat") {
        repository.useForService(job, product, qty, UUID.randomUUID().toString())
    }
    fun jobStatus(job: ServiceJob, status: String) = run("Status servis diperbarui") { repository.saveJob(job.copy(status = status)) }
    fun returnPart(movement: String, qty: Long, reason: String, condition: String) = run("Retur tercatat") {
        repository.returnItem(movement, qty, reason, condition, UUID.randomUUID().toString())
    }
    fun inspectReturn(id: String, condition: String) = run("Pemeriksaan retur tercatat") {
        repository.inspectReturn(id, condition)
    }
    fun startCount(scope: String, selected: Set<String> = emptySet()) = run("Sesi opname dibuat") { repository.startCount(scope, selected) }
    fun finishCount(id: String, actual: Map<String, Long>, notes: Map<String, String> = emptyMap()) = run("Opname dikonfirmasi") {
        repository.finishCount(id, actual, notes)
    }
}
