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
import java.util.UUID
import kotlinx.serialization.json.Json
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

    fun status(item: Item): StockStatus = StokyCore.statusOf(
        Json.encodeToJsonElement(Item.serializer(), item).jsonObject, data.low, data.safe,
    )

    /** Mengembalikan true bila tersimpan; SKU kembar ditolak oleh inti Rust. */
    fun saveItem(draft: Item): Boolean = try {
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
        commit(data.copy(items = items))
    } catch (e: Exception) { message = e.message; false }

    fun delete(id: String) { if (commit(data.copy(items = data.items.filter { it.id != id }))) cart = cart - id }

    fun addToCart(id: String, delta: Long) {
        val n = (cart[id] ?: 0) + delta
        cart = if (n <= 0) cart - id else cart + (id to n)
    }

    fun setMode(out: Boolean) { cartOut = out }

    fun checkout() {
        val pcs = cart.values.sum()
        if (commit(data.copy(items = applyCart(data.items, cart, cartOut)))) {
            message = "${if (cartOut) "Jual" else "Restock"} $pcs pcs selesai"
            cart = emptyMap()
        }
    }

    fun rename(name: String) { commit(data.copy(storeName = name.trim().ifEmpty { "Toko Sparepart" })) }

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
        if (commit(restored)) { cart = emptyMap(); message = "Restore berhasil: ${restored.items.size} barang" }
    }
}
