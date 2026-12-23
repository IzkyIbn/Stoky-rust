package com.stoky.kyy.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.*

val DEFAULT_CATEGORIES = listOf("LCD", "Baterai", "Fleksibel", "Papan Cas", "Tombol Luar", "Kamera",
    "Speaker", "Mikrofon", "Konektor", "Casing", "Backdoor", "Touchscreen", "IC", "Aksesoris", "Lainnya")

@Serializable
@Entity(tableName = "activity_logs")
data class LogEntry(val ts: String, val text: String, val kind: String, @PrimaryKey val id: String = UUID.randomUUID().toString())

data class Data(
    val storeName: String = "Toko Sparepart", val items: List<Item> = emptyList(), val low: Int = 3, val safe: Int = 6,
    val logs: List<LogEntry> = emptyList(), val categories: List<String> = DEFAULT_CATEGORIES,
    val movements: List<Movement> = emptyList(), val prices: List<PriceEvent> = emptyList(),
    val suppliers: List<Supplier> = emptyList(), val cargos: List<Cargo> = emptyList(),
    val cargoLines: List<CargoLine> = emptyList(), val purchases: List<Purchase> = emptyList(),
    val purchaseLines: List<PurchaseLine> = emptyList(), val jobs: List<ServiceJob> = emptyList(),
    val returns: List<ReturnRecord> = emptyList(), val counts: List<CountSession> = emptyList(),
    val countLines: List<CountLine> = emptyList(), val aliases: List<SupplierAlias> = emptyList(),
    val savedSuggestions: Set<String> = emptySet(),
    val parties: List<Party> = emptyList(), val partyLinks: List<PartyLink> = emptyList(), val expenses: List<Expense> = emptyList(),
    val sales: List<SaleRecord> = emptyList(),
) {
    fun logged(text: String, kind: String, ts: String): Data =
        copy(logs = (listOf(LogEntry(ts, text, kind)) + logs).take(120))
}

val backupJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Format pertukaran dengan backup Stoky lama. Database Room tetap menjadi sumber data utama. */
fun encodeBackup(data: Data, withLogs: Boolean = true): String = buildJsonObject {
    put("meta", buildJsonObject {
        put("app", "Stoky"); put("format", "stoky-backup"); put("schema", 5); put("version", "2.1")
        put("storeName", data.storeName); put("exportedAt", Instant.now().toString()); put("itemCount", data.items.size)
    })
    put("stockSettings", buildJsonObject { put("low", data.low); put("safe", data.safe) })
    put("items", backupJson.encodeToJsonElement(ListSerializer(Item.serializer()), data.items))
    put("categories", backupJson.encodeToJsonElement(data.categories))
    put("movements", backupJson.encodeToJsonElement(data.movements)); put("prices", backupJson.encodeToJsonElement(data.prices))
    put("suppliers", backupJson.encodeToJsonElement(data.suppliers)); put("cargos", backupJson.encodeToJsonElement(data.cargos))
    put("cargoLines", backupJson.encodeToJsonElement(data.cargoLines)); put("purchases", backupJson.encodeToJsonElement(data.purchases))
    put("purchaseLines", backupJson.encodeToJsonElement(data.purchaseLines)); put("jobs", backupJson.encodeToJsonElement(data.jobs))
    put("returns", backupJson.encodeToJsonElement(data.returns)); put("counts", backupJson.encodeToJsonElement(data.counts))
    put("countLines", backupJson.encodeToJsonElement(data.countLines)); put("aliases", backupJson.encodeToJsonElement(data.aliases))
    put("savedSuggestions", backupJson.encodeToJsonElement(data.savedSuggestions))
    put("parties", backupJson.encodeToJsonElement(data.parties)); put("partyLinks", backupJson.encodeToJsonElement(data.partyLinks))
    put("expenses", backupJson.encodeToJsonElement(data.expenses))
    put("sales", backupJson.encodeToJsonElement(data.sales))
    if (withLogs) put("logs", backupJson.encodeToJsonElement(data.logs))
}.toString()

fun decodeBackup(text: String): Data {
    val root = backupJson.parseToJsonElement(text.removePrefix("\uFEFF")).let {
        if (it is JsonArray) buildJsonObject { put("items", it) } else it.jsonObject
    }
    val rows = root["items"]?.jsonArray ?: error("Daftar barang tidak ditemukan.")
    val meta = root["meta"] as? JsonObject
    val schema = meta?.get("schema")?.jsonPrimitive?.intOrNull
    require(schema == null || schema in 1..5) { "Versi backup belum didukung." }
    meta?.get("itemCount")?.jsonPrimitive?.intOrNull?.let { require(it == rows.size) { "Jumlah barang backup tidak sesuai." } }
    fun <T> read(key: String, serializer: kotlinx.serialization.KSerializer<T>): List<T> =
        root[key]?.let { backupJson.decodeFromJsonElement(ListSerializer(serializer), it) } ?: emptyList()
    val settings = root["stockSettings"] as? JsonObject
    val low = settings?.get("low")?.jsonPrimitive?.intOrNull ?: 3
    val safe = settings?.get("safe")?.jsonPrimitive?.intOrNull ?: 6
    require(low >= 0 && safe > low) { "Ambang stok tidak valid." }
    val items = rows.map { row ->
        val obj = row.jsonObject.toMutableMap()
        listOf("qty", "min_qty", "safe_qty", "buy_price", "sell_price").forEach { key ->
            obj[key]?.let { v ->
                val n = v.jsonPrimitive.content.toLongOrNull() ?: v.jsonPrimitive.content.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it % 1.0 == 0.0 && it >= 0 && it < Long.MAX_VALUE.toDouble() }?.toLong()
                    ?: error("Angka $key tidak valid.")
                require(n >= 0) { "Angka $key tidak boleh negatif." }; obj[key] = JsonPrimitive(n)
            }
        }
        if ("safe_qty" !in obj) {
            val min = obj["min_qty"]?.jsonPrimitive?.longOrNull ?: low.toLong()
            obj["safe_qty"] = JsonPrimitive(maxOf(safe.toLong(), Math.addExact(min, 1L)))
        }
        backupJson.decodeFromJsonElement(Item.serializer(), JsonObject(obj))
    }
    require(items.all { it.id.isNotBlank() && it.sku.isNotBlank() && it.name.isNotBlank() && it.safeQty > it.minQty && it.minQty >= 0 }) {
        "Barang pada backup tidak valid."
    }
    require(items.map { it.id }.distinct().size == items.size &&
        items.map { it.sku.trim().lowercase() }.distinct().size == items.size) { "ID atau SKU duplikat pada backup." }
    val name = meta?.get("storeName")?.jsonPrimitive?.contentOrNull ?: "Toko Sparepart"
    val result = Data(name, items, low, safe, read("logs", LogEntry.serializer()),
        (read("categories", kotlinx.serialization.serializer<String>()).ifEmpty { DEFAULT_CATEGORIES } + items.map { it.category }).distinct(),
        read("movements", Movement.serializer()), read("prices", PriceEvent.serializer()), read("suppliers", Supplier.serializer()),
        read("cargos", Cargo.serializer()), read("cargoLines", CargoLine.serializer()), read("purchases", Purchase.serializer()),
        read("purchaseLines", PurchaseLine.serializer()), read("jobs", ServiceJob.serializer()), read("returns", ReturnRecord.serializer()),
        read("counts", CountSession.serializer()), read("countLines", CountLine.serializer()), read("aliases", SupplierAlias.serializer()),
        read("savedSuggestions", kotlinx.serialization.serializer<String>()).toSet(),
        read("parties", Party.serializer()), read("partyLinks", PartyLink.serializer()), read("expenses", Expense.serializer()),
        read("sales", SaleRecord.serializer()))
    val parties = result.parties.associateBy { it.id }
    val sales = result.movements.filter { it.type == "SALE" }.map { it.reference }.toSet()
    val jobs = result.jobs.map { it.id }.toSet()
    require(parties.size == result.parties.size && result.parties.all { it.id.isNotBlank() && it.name.isNotBlank() && it.kind in listOf("Pelanggan", "Teknisi") } &&
        result.expenses.all { it.amount > 0 && it.category.isNotBlank() && runCatching { java.time.LocalDate.parse(it.date) }.isSuccess } &&
        result.partyLinks.distinct().size == result.partyLinks.size && result.partyLinks.all { link ->
            when (link.type) {
                "SALE" -> parties[link.partyId]?.kind == "Pelanggan" && link.reference in sales
                "SERVICE_CUSTOMER" -> parties[link.partyId]?.kind == "Pelanggan" && link.reference in jobs
                "SERVICE_TECHNICIAN" -> parties[link.partyId]?.kind == "Teknisi" && link.reference in jobs
                else -> false
            }
        }) { "Data pelanggan, teknisi, atau biaya backup tidak valid." }
    val productIds = items.map { it.id }.toSet()
    val supplierIds = result.suppliers.map { it.id }.toSet()
    val purchaseIds = result.purchases.map { it.id }.toSet()
    val cargoIds = result.cargos.map { it.id }.toSet()
    val countIds = result.counts.map { it.id }.toSet()
    require(result.movements.all { it.productId in productIds && it.before >= 0 && it.after >= 0 &&
        Math.subtractExact(it.after, it.before) == it.delta } &&
        result.movements.map { it.id }.distinct().size == result.movements.size &&
        result.movements.map { it.requestId }.distinct().size == result.movements.size) { "Jurnal stok backup tidak valid." }
    require(result.purchaseLines.all { it.purchaseId in purchaseIds && it.productId in productIds && it.qty > 0 && it.unitCost >= 0 } &&
        result.purchases.all { it.supplierId in supplierIds && it.total >= 0 } &&
        result.cargoLines.all { it.cargoId in cargoIds && it.productId in productIds && it.received in 0..it.planned } &&
        result.countLines.all { it.sessionId in countIds && it.productId in productIds && it.expected >= 0 && (it.actual ?: 0) >= 0 } &&
        result.aliases.all { it.supplierId in supplierIds && it.productId in productIds }) { "Relasi backup tidak valid." }
    // Tolak konflik sebelum pengguna menyetujui restore. Room tetap menjalankan restore dalam transaksi.
    fun <T, K> unique(rows: List<T>, key: (T) -> K) = rows.map(key).distinct().size == rows.size
    val movements = result.movements.associateBy { it.id }
    val returnIds = result.returns.map { it.id }.toSet()
    require(unique(items.filter { it.barcode.isNotBlank() }) { it.barcode.trim().uppercase() } &&
        unique(result.suppliers) { it.id } && unique(result.cargos) { it.id } &&
        unique(result.purchases) { it.id } && unique(result.jobs) { it.id } &&
        unique(result.returns) { it.id } && unique(result.counts) { it.id } &&
        unique(result.prices) { it.id } && unique(result.logs) { it.id } &&
        unique(result.purchaseLines) { it.purchaseId to it.productId } &&
        unique(result.cargoLines) { it.cargoId to it.productId } &&
        unique(result.countLines) { it.sessionId to it.productId } &&
        unique(result.aliases) { it.supplierId to it.alias.trim().lowercase() }) { "Identitas atau barcode duplikat pada backup." }
    require(items.all { it.supplierId.isEmpty() || it.supplierId in supplierIds } &&
        result.cargos.all { it.supplierId.isEmpty() || it.supplierId in supplierIds } &&
        result.purchases.all { it.cargoId.isEmpty() || it.cargoId in cargoIds } &&
        result.prices.all { it.productId in productIds && it.oldCost >= 0 && it.newCost >= 0 && it.oldSell >= 0 && it.newSell >= 0 } &&
        result.returns.all { r -> r.productId in productIds && r.qty > 0 &&
            movements[r.movementId]?.let { it.productId == r.productId && it.type in listOf("SALE", "SERVICE", "PURCHASE", "RECEIVE") } == true } &&
        result.movements.filter { it.type == "RETURN_INSPECTION" }.all { it.reference in returnIds }) {
        "Referensi riwayat backup tidak valid."
    }
    require(result.returns.groupBy { it.movementId }.all { (source, rows) ->
        val limit = kotlin.math.abs(movements.getValue(source).delta)
        rows.fold(0L) { total, row -> Math.addExact(total, row.qty) } <= limit
    }) { "Jumlah retur pada backup melebihi transaksi asal." }
    require(unique(result.sales) { it.id } &&
        result.sales.all { s ->
            s.subtotal >= 0 && s.itemDiscount >= 0 && s.txDiscount >= 0 && s.tax >= 0 &&
                s.total >= 0 && s.cashReceived >= 0 && s.changeAmount >= 0 &&
                s.status in listOf("Selesai", "Dibatalkan") &&
                (s.customerId.isEmpty() || parties[s.customerId]?.kind == "Pelanggan")
        }) { "Data penjualan backup tidak valid." }
    require(result.purchases.all { it.paidAmount in 0..it.total }) { "Nominal pembayaran pembelian backup tidak valid." }
    return result
}

/** Pembaca berkas eksperimen lama. Aplikasi native menggunakan Room. */
class Store(private val file: File) {
    fun load(): Data? = if (file.exists()) decodeBackup(file.readText()) else null
    fun save(data: Data) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(encodeBackup(data))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
