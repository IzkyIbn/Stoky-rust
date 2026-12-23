package com.stoky.kyy.data

import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** kind: EDIT, SALE, RESTOCK, IMPORT, BACKUP (sama dengan aplikasi lama). */
@Serializable
data class LogEntry(val ts: String, val text: String, val kind: String)

data class Data(
    val storeName: String = "Toko Sparepart", val items: List<Item> = emptyList(), val low: Int = 3, val safe: Int = 6,
    val logs: List<LogEntry> = emptyList(),
) {
    fun logged(text: String, kind: String, ts: String): Data = copy(logs = (listOf(LogEntry(ts, text, kind)) + logs).take(120))
}

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private val NUMBERS = listOf("qty", "min_qty", "safe_qty", "buy_price", "sell_price")

/** Angka dari inti bisa berupa desimal; dibulatkan sebelum diubah menjadi [Item]. */
fun decodeItems(array: JsonArray): List<Item> = array.map { element ->
    val obj = element.jsonObject.toMutableMap()
    NUMBERS.forEach { key -> obj[key]?.jsonPrimitive?.doubleOrNull?.let { obj[key] = JsonPrimitive(it.roundToLong()) } }
    json.decodeFromJsonElement(Item.serializer(), JsonObject(obj))
}

@Serializable
data class NativeBackupExtension(
    val version: Int = 1,
    val suppliers: List<Supplier> = emptyList(),
    val purchases: List<PurchaseRecord> = emptyList(),
    val purchaseLines: List<PurchaseLineRecord> = emptyList(),
    val stockMovements: List<StockMovement> = emptyList(),
)

/** Backup tetap mempertahankan struktur Stoky lama dan menambahkan ekstensi native opsional. */
fun encodeNativeBackup(
    data: Data,
    suppliers: List<Supplier>,
    purchases: List<PurchaseRecord>,
    purchaseLines: List<PurchaseLineRecord>,
    stockMovements: List<StockMovement>,
): String {
    val root = json.parseToJsonElement(encodeBackup(data, withLogs = true)).jsonObject.toMutableMap()
    root["nativeExtension"] = json.encodeToJsonElement(
        NativeBackupExtension.serializer(),
        NativeBackupExtension(
            suppliers = suppliers,
            purchases = purchases,
            purchaseLines = purchaseLines,
            stockMovements = stockMovements,
        ),
    )
    return JsonObject(root).toString()
}

fun decodeNativeBackupExtension(text: String): NativeBackupExtension? {
    val root = json.parseToJsonElement(text).jsonObject
    val extension = root["nativeExtension"] ?: return null
    return json.decodeFromJsonElement(NativeBackupExtension.serializer(), extension)
}

/** Format backup Stoky, sehingga berkasnya bisa dipulihkan kembali di aplikasi lama. */
fun encodeBackup(data: Data, withLogs: Boolean = false): String = buildJsonObject {
    if (withLogs) put("logs", json.encodeToJsonElement(ListSerializer(LogEntry.serializer()), data.logs))
    put("meta", buildJsonObject {
        put("app", "Stoky"); put("format", "stoky-backup"); put("schema", 2); put("version", "4.0")
        put("storeName", data.storeName); put("exportedAt", Instant.now().toString()); put("itemCount", data.items.size)
    })
    put("stockSettings", buildJsonObject { put("low", data.low); put("safe", data.safe) })
    put("items", json.encodeToJsonElement(ListSerializer(Item.serializer()), data.items))
}.toString()

class Store(private val file: File) {
    /** null = belum ada data. Berkas rusak melempar exception agar tidak tertimpa data kosong. */
    fun load(): Data? {
        if (!file.exists()) return null
        val root = json.parseToJsonElement(file.readText()).jsonObject
        val settings = root.getValue("stockSettings").jsonObject
        return Data(
            storeName = root.getValue("meta").jsonObject.getValue("storeName").jsonPrimitive.content,
            items = decodeItems(root.getValue("items").jsonArray),
            low = settings.getValue("low").jsonPrimitive.content.toInt(),
            safe = settings.getValue("safe").jsonPrimitive.content.toInt(),
            logs = root["logs"]?.let { json.decodeFromJsonElement(ListSerializer(LogEntry.serializer()), it) } ?: emptyList(),
        )
    }

    /** Tulis ke berkas sementara lalu ganti nama, agar tidak ada berkas setengah jadi. */
    fun save(data: Data) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { it.write(encodeBackup(data, withLogs = true).toByteArray()); it.fd.sync() }
        check(tmp.renameTo(file)) { "Gagal menyimpan data" }
    }
}
