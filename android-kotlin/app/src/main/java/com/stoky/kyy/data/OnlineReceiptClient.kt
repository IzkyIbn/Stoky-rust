package com.stoky.kyy.data

import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

data class OnlineReceiptLine(val name: String, val qty: Long, val unitPrice: Long, val subtotal: Long?)
data class OnlineReceipt(val lines: List<OnlineReceiptLine>, val printedTotal: Long?, val warnings: List<String>)
internal class OnlineHttpError(val status: Int) : Exception("Layanan daring tidak tersedia (HTTP $status).")

/** Hanya dipanggil setelah pengguna menyetujui pengiriman satu foto. Token disimpan di memori proses. */
object OnlineReceiptClient {
    private const val MAX_IMAGE = 8 * 1024 * 1024
    private const val MAX_RESPONSE = 2 * 1024 * 1024
    private val session = OnlineReceiptSession(::request)

    private fun request(url: String, body: String? = null, bearer: String? = null): String {
        val parsed = URL(url)
        require(parsed.protocol.equals("https", ignoreCase = true)) { "Koneksi harus menggunakan HTTPS." }
        val connection = parsed.openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 180_000
        connection.setRequestProperty("Accept", "application/json")
        if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
        try {
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw OnlineHttpError(status)
            return connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= MAX_RESPONSE) { "Balasan layanan terlalu besar." }
                    out.write(buffer, 0, n)
                }
                out.toString("UTF-8")
            }
        } finally { connection.disconnect() }
    }

    suspend fun read(file: File): OnlineReceipt = withContext(Dispatchers.IO) {
        require(file.isFile && file.length() in 1..MAX_IMAGE.toLong()) { "Foto daring maksimal 8 MB." }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val mime = bounds.outMimeType?.lowercase()
        require(mime in listOf("image/jpeg", "image/png")) { "Gunakan foto JPEG atau PNG." }
        val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        session.read("data:$mime;base64,$encoded")
    }

    suspend fun clearSession() = session.clearSession()
}

internal class OnlineReceiptSession(private val send: (String, String?, String?) -> String) {
    private val base = "https://divine-river-db90.ibnusholeh152.workers.dev"
    private val authLock = Mutex()
    private var token: String? = null
    private var expiresAt = 0L

    private suspend fun idToken(): String = authLock.withLock {
        token?.takeIf { System.currentTimeMillis() + 60_000 < expiresAt }?.let { return@withLock it }
        val config = Json.parseToJsonElement(send("$base/client-config", null, null)).jsonObject
        require(config["projectId"]?.jsonPrimitive?.contentOrNull == "stoky-ff1be") { "Konfigurasi layanan tidak sesuai." }
        val key = config["firebaseApiKey"]?.jsonPrimitive?.contentOrNull.orEmpty()
        require(key.matches(Regex("[A-Za-z0-9_-]{20,100}"))) { "Konfigurasi Firebase tidak valid." }
        val auth = Json.parseToJsonElement(send(
            "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$key",
            """{"returnSecureToken":true}""", null
        )).jsonObject
        val id = auth["idToken"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: error("Sesi Firebase tidak tersedia.")
        val seconds = auth["expiresIn"]?.jsonPrimitive?.longOrNull?.takeIf { it in 1..86400 } ?: 3600
        token = id
        expiresAt = System.currentTimeMillis() + seconds * 1000
        id
    }

    suspend fun clearSession() = authLock.withLock {
        token = null
        expiresAt = 0L
    }

    suspend fun read(imageData: String): OnlineReceipt {
        val id = idToken()
        val body = buildJsonObject { put("imageData", imageData) }.toString()
        return try {
            decodeOnlineReceipt(send("$base/analyze", body, id))
        } catch (e: OnlineHttpError) {
            if (e.status == 401) authLock.withLock {
                if (token == id) { token = null; expiresAt = 0 }
            }
            // Pengiriman ulang memerlukan persetujuan baru dari pengguna.
            throw e
        }
    }
}

internal fun decodeOnlineReceipt(raw: String): OnlineReceipt {
    val root = Json.parseToJsonElement(raw).jsonObject
    require(root["ok"]?.jsonPrimitive?.booleanOrNull == true) { "Pembacaan daring gagal." }
    val rows = root["items"]?.jsonArray ?: error("Hasil barang tidak tersedia.")
    require(rows.size in 1..200) { "Hasil barang kosong atau terlalu banyak." }
    val lines = rows.map { element ->
        val row = element.jsonObject
        val name = row["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it.length <= 1000 }
            ?: error("Nama barang hasil daring tidak valid.")
        val qty = row["qty"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0 } ?: error("Jumlah hasil daring tidak valid.")
        val price = row["buy_price"]?.jsonPrimitive?.longOrNull?.takeIf { it >= 0 } ?: error("Harga hasil daring tidak valid.")
        val subtotal = row["line_total"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0 }
        OnlineReceiptLine(name, qty, price, subtotal)
    }
    val total = root["photos"]?.jsonArray?.firstOrNull()?.jsonObject?.get("printedTotal")?.jsonPrimitive?.longOrNull?.takeIf { it > 0 }
    val warnings = root["warnings"]?.jsonArray?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.take(300) }.orEmpty()
    return OnlineReceipt(lines, total, warnings)
}
