package com.stoky.kyy

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.core.StokyCore
import com.stoky.kyy.data.Data
import com.stoky.kyy.data.Item
import com.stoky.kyy.data.Store
import com.stoky.kyy.data.applyCart
import com.stoky.kyy.data.decodeItems
import com.stoky.kyy.data.encodeBackup
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class StokViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(File(app.filesDir, "stoky.json"))
    var data by mutableStateOf(Data()); private set
    var cart by mutableStateOf(mapOf<String, Long>()); private set
    var cartOut by mutableStateOf(true); private set
    var message by mutableStateOf<String?>(null)
    /** true bila berkas data tidak terbaca: semua penyimpanan diblokir. */
    var locked by mutableStateOf(false); private set

    init {
        try { store.load()?.let { data = it } } catch (e: Exception) {
            locked = true
            message = "Data tersimpan tidak bisa dibaca. Perubahan diblokir agar data tidak tertimpa."
        }
    }

    private fun commit(next: Data): Boolean {
        if (locked) { message = "Perubahan diblokir karena data tidak bisa dibaca."; return false }
        return try { store.save(next); data = next; true } catch (e: Exception) { message = "Gagal menyimpan: ${e.message}"; false }
    }

    private fun Data.log(text: String, kind: String) =
        logged(text, kind, LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yy HH.mm")))

    fun status(item: Item): StockStatus = StokyCore.statusOf(
        Json { encodeDefaults = true }.encodeToJsonElement(Item.serializer(), item).jsonObject, data.low, data.safe,
    )

    /** null = tersimpan; selain itu pesan penolakan untuk ditampilkan di form. */
    fun saveItem(draft: Item): String? = try {
        require(draft.name.isNotBlank()) { "Nama barang wajib diisi." }
        require(draft.safeQty > draft.minQty) { "Batas aman harus lebih tinggi dari batas menipis." }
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
        if (locked) { message = "Transaksi diblokir karena data tersimpan tidak bisa dibaca."; return }
        try {
            val pcs = cart.values.fold(0L) { total, amount -> Math.addExact(total, amount) }
            val updatedItems = applyCart(data.items, cart, cartOut)
            val next = data.copy(items = updatedItems)
                .log("${if (cartOut) "Jual" else "Restock"} $pcs pcs", if (cartOut) "SALE" else "RESTOCK")
            if (commit(next)) {
                message = "${if (cartOut) "Jual" else "Restock"} $pcs pcs selesai"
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

    fun apply(restored: Data) {
        locked = false // pemulihan backup adalah jalan keluar resmi dari data rusak
        if (commit(restored.copy(logs = data.logs).log("Restore JSON (${restored.items.size} barang)", "BACKUP"))) { cart = emptyMap(); message = "Restore berhasil: ${restored.items.size} barang" }
    }
}
