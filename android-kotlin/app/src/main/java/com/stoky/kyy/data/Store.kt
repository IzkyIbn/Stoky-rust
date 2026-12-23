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
    val version: Int = 3,
    val suppliers: List<Supplier> = emptyList(),
    val purchases: List<PurchaseRecord> = emptyList(),
    val purchaseLines: List<PurchaseLineRecord> = emptyList(),
    val stockMovements: List<StockMovement> = emptyList(),
    val serviceJobs: List<ServiceJob> = emptyList(),
    val sales: List<SaleRecord> = emptyList(),
    val saleLines: List<SaleLineRecord> = emptyList(),
)

fun validateNativeBackupExtension(extension: NativeBackupExtension) {
    require(extension.version in 1..3) { "Versi ekstensi backup native tidak didukung." }
    require(extension.suppliers.all { it.name.isNotBlank() }) { "Backup memiliki nama pemasok kosong." }
    require(extension.suppliers.map { it.supplierId }.distinct().size == extension.suppliers.size) {
        "Backup memiliki ID pemasok duplikat."
    }
    require(extension.suppliers.map { it.name.trim().lowercase() }.distinct().size == extension.suppliers.size) {
        "Backup memiliki nama pemasok duplikat."
    }
    require(extension.purchases.map { it.purchaseId }.distinct().size == extension.purchases.size) {
        "Backup memiliki ID pembelian duplikat."
    }
    require(extension.purchaseLines.map { it.lineId }.distinct().size == extension.purchaseLines.size) {
        "Backup memiliki ID rincian pembelian duplikat."
    }
    require(extension.stockMovements.map { it.movementId }.distinct().size == extension.stockMovements.size) {
        "Backup memiliki ID ledger duplikat."
    }
    val purchaseIds = extension.purchases.map { it.purchaseId }.toSet()
    val supplierIds = extension.suppliers.map { it.supplierId }.toSet()
    require(extension.purchases.all { it.supplierId == null || it.supplierId in supplierIds }) {
        "Backup memiliki pembelian dengan pemasok yang tidak ditemukan."
    }
    require(extension.purchaseLines.all { it.purchaseId in purchaseIds }) {
        "Backup memiliki rincian tanpa transaksi pembelian."
    }
    require(extension.purchaseLines.all {
        it.quantity > 0 && it.unitCost >= 0 && it.lineTotal == Math.multiplyExact(it.quantity, it.unitCost)
    }) { "Backup memiliki rincian pembelian tidak valid." }
    val linesByPurchase = extension.purchaseLines.groupBy { it.purchaseId }
    require(extension.purchases.all { purchase ->
        val lines = linesByPurchase[purchase.purchaseId].orEmpty()
        lines.isNotEmpty() && lines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) } == purchase.totalAmount
    }) { "Total pembelian di backup tidak cocok dengan rincian." }
    require(extension.stockMovements.all {
        it.quantityBefore >= 0 && it.quantityAfter >= 0 && it.unitPrice >= 0 &&
            Math.addExact(it.quantityBefore, it.quantityDelta) == it.quantityAfter
    }) { "Backup memiliki ledger stok tidak valid." }
    require(extension.serviceJobs.map { it.jobId }.distinct().size == extension.serviceJobs.size) {
        "Backup memiliki ID servis duplikat."
    }
    require(extension.serviceJobs.map { it.ticketNumber }.distinct().size == extension.serviceJobs.size) {
        "Backup memiliki nomor tiket servis duplikat."
    }
    require(extension.sales.map { it.saleId }.distinct().size == extension.sales.size) { "Backup memiliki ID penjualan duplikat." }
    require(extension.sales.map { it.receiptNumber }.distinct().size == extension.sales.size) { "Backup memiliki nomor struk duplikat." }
    require(extension.saleLines.map { it.lineId }.distinct().size == extension.saleLines.size) { "Backup memiliki ID rincian penjualan duplikat." }
    val saleIds = extension.sales.map { it.saleId }.toSet()
    require(extension.saleLines.all { it.saleId in saleIds }) { "Backup memiliki rincian tanpa transaksi penjualan." }
    require(extension.sales.all { sale ->
        sale.subtotal >= 0 && sale.discount >= 0 && sale.totalAmount == Math.subtractExact(sale.subtotal, sale.discount) &&
            sale.paidAmount >= sale.totalAmount && sale.changeAmount == Math.subtractExact(sale.paidAmount, sale.totalAmount) &&
            sale.paymentMethod in setOf("CASH", "TRANSFER", "QRIS", "CARD") &&
            (sale.paymentMethod == "CASH" || sale.changeAmount == 0L)
    }) { "Backup memiliki pembayaran penjualan tidak valid." }
    val saleLinesBySale = extension.saleLines.groupBy { it.saleId }
    require(extension.sales.all { sale ->
        val lines = saleLinesBySale[sale.saleId].orEmpty()
        lines.isNotEmpty() && lines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) } == sale.subtotal
    }) { "Subtotal penjualan di backup tidak cocok dengan rincian." }
    require(extension.saleLines.all {
        it.quantity > 0 && it.unitPrice >= 0 && it.lineTotal == Math.multiplyExact(it.quantity, it.unitPrice)
    }) { "Backup memiliki rincian penjualan tidak valid." }
    extension.serviceJobs.forEach(::validateServiceJob)
}

fun validateServiceJob(job: ServiceJob) {
    require(job.jobId.isNotBlank() && job.ticketNumber.isNotBlank()) { "ID dan nomor tiket servis wajib diisi." }
    require(job.customerName.isNotBlank() && job.deviceModel.isNotBlank() && job.issueDescription.isNotBlank()) {
        "Nama pelanggan, model perangkat, dan keluhan wajib diisi."
    }
    require(job.status in setOf("RECEIVED", "DIAGNOSIS", "WAITING_PART", "IN_PROGRESS", "READY", "DELIVERED", "CANCELLED")) {
        "Status servis tidak dikenal."
    }
    require(job.estimatedCost >= 0 && job.finalCost >= 0) { "Biaya servis tidak boleh negatif." }
}

/** Backup tetap mempertahankan struktur Stoky lama dan menambahkan ekstensi native opsional. */
fun encodeNativeBackup(
    data: Data,
    suppliers: List<Supplier>,
    purchases: List<PurchaseRecord>,
    purchaseLines: List<PurchaseLineRecord>,
    stockMovements: List<StockMovement>,
    serviceJobs: List<ServiceJob> = emptyList(),
    sales: List<SaleRecord> = emptyList(),
    saleLines: List<SaleLineRecord> = emptyList(),
): String {
    val root = json.parseToJsonElement(encodeBackup(data, withLogs = true)).jsonObject.toMutableMap()
    root["nativeExtension"] = json.encodeToJsonElement(
        NativeBackupExtension.serializer(),
        NativeBackupExtension(
            suppliers = suppliers,
            purchases = purchases,
            purchaseLines = purchaseLines,
            stockMovements = stockMovements,
            serviceJobs = serviceJobs,
            sales = sales,
            saleLines = saleLines,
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
