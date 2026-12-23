package com.stoky.kyy

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.core.StokyCore
import com.stoky.kyy.data.Data
import com.stoky.kyy.data.Item
import com.stoky.kyy.data.RoomStore
import com.stoky.kyy.data.StockMovement
import com.stoky.kyy.data.applyCart
import com.stoky.kyy.data.decodeItems
import com.stoky.kyy.data.encodeBackup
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

    var data by mutableStateOf(Data()); private set
    var stockMovements by mutableStateOf<List<StockMovement>>(emptyList()); private set
    var cart by mutableStateOf(mapOf<String, Long>()); private set
    var cartOut by mutableStateOf(true); private set
    var message by mutableStateOf<String?>(null)
    var locked by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set

    init {
        viewModelScope.launch {
            try {
                data = store.loadOrMigrate()
                stockMovements = store.stockMovements()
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
    private fun commit(next: Data): Boolean {
        if (!ready) {
            message = "Data masih dimuat. Coba lagi sebentar."
            return false
        }
        if (locked) {
            message = "Perubahan diblokir karena data tersimpan perlu dipulihkan."
            return false
        }

        data = next
        viewModelScope.launch {
            writeMutex.withLock {
                if (locked) return@withLock
                try {
                    store.save(next)
                    stockMovements = store.stockMovements()
                } catch (e: Exception) {
                    locked = true
                    runCatching { store.readSnapshot() }.getOrNull()?.let { data = it }
                    stockMovements = runCatching { store.stockMovements() }.getOrDefault(stockMovements)
                    message = "Gagal menyimpan ke database. Penulisan dikunci untuk melindungi data: ${e.message}"
                }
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
            name = draft.name.trim(), brand = draft.phoneBrand,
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
        cart = if (next <= 0) cart - id else cart + (id to next)
    }

    fun setMode(out: Boolean) { cartOut = out }

    fun checkout() {
        if (!ready) { message = "Data masih dimuat. Coba lagi sebentar."; return }
        if (locked) { message = "Transaksi diblokir karena data tersimpan perlu dipulihkan."; return }
        try {
            val pcs = cart.values.fold(0L) { total, amount -> Math.addExact(total, amount) }
            val updatedItems = applyCart(data.items, cart, cartOut)
            val next = data.copy(items = updatedItems)
                .log("${if (cartOut) "Jual" else "Restock"} $pcs pcs", if (cartOut) "SALE" else "RESTOCK")
            if (commit(next)) {
                message = "${if (cartOut) "Jual" else "Restock"} $pcs pcs diproses"
                cart = emptyMap()
            }
        } catch (e: Exception) {
            message = e.message ?: "Transaksi ditolak. Periksa kembali jumlah dan stok."
        }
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
            if (commit(data.copy(items = decodeItems(result["items"]!!.jsonArray)).log(text, "IMPORT"))) message = text
        } catch (e: Exception) { message = e.message }
    }

    fun csvTemplate(): String = "\uFEFF" + StokyCore.csvTemplate()

    fun backupText(): String = encodeBackup(data)

    /** Membaca backup lewat inti Rust; belum mengubah apa pun sampai [apply] dipanggil. */
    fun readBackup(text: String): Data? = try {
        val parsed = StokyCore.parseBackup(text, data.low, data.safe)
        val settings = parsed["stockSettings"] as? JsonObject
        Data(
            storeName = parsed["storeName"]!!.jsonPrimitive.content.ifEmpty { data.storeName },
            items = decodeItems(parsed["items"]!!.jsonArray),
            low = settings?.get("low")?.jsonPrimitive?.content?.toInt() ?: data.low,
            safe = settings?.get("safe")?.jsonPrimitive?.content?.toInt() ?: data.safe,
        )
    } catch (e: Exception) { message = e.message; null }

    /** Backup restore can recover from a corrupt legacy JSON file without deleting it. */
    fun apply(restored: Data) {
        locked = false
        val snapshot = restored.copy(logs = data.logs).log("Restore JSON (${restored.items.size} barang)", "BACKUP")
        if (commit(snapshot)) {
            cart = emptyMap()
            message = "Restore diproses: ${restored.items.size} barang"
        }
    }
}
