package com.stoky.kyy.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * Jembatan Kotlin -> inti Rust (libstoky_core.so). Semua fungsi murni; data lewat JSON.
 * Balasan selalu {"ok": ...} atau {"err": "pesan"}; [unwrap] mengubahnya menjadi hasil/exception.
 */
object StokyCore {
    private val json = Json { ignoreUnknownKeys = true }

    init { System.loadLibrary("stoky_core") }

    @JvmStatic private external fun nativeAnalyzeReceipt(raw: String, known: String): String
    @JvmStatic private external fun nativeAnalyzeAi(photos: String, known: String): String
    @JvmStatic private external fun nativeScoreCandidate(text: String, known: String, confidence: Double): String
    @JvmStatic private external fun nativeParseCsv(text: String, delimiter: String): String
    @JvmStatic private external fun nativeDetectDelimiter(text: String): String
    @JvmStatic private external fun nativeSanitizeFilename(name: String): String
    @JvmStatic private external fun nativeCsvTemplate(unused: String): String
    @JvmStatic private external fun nativeDetectCategory(raw: String, name: String): String
    @JvmStatic private external fun nativeParseBackup(text: String, low: Int, safe: Int): String
    @JvmStatic private external fun nativeStatusOf(item: String, low: Int, safe: Int): String
    @JvmStatic private external fun nativeVersion(unused: String): String

    @JvmStatic private external fun nativeResolveSku(others: String, typed: String, current: String): String

    @JvmStatic private external fun nativeImportCsv(text: String, options: String): String
    @JvmStatic private external fun nativeMergeImport(items: String, rows: String, options: String): String

    class CoreException(message: String) : Exception(message)

    private fun unwrap(reply: String): JsonElement {
        val obj = json.parseToJsonElement(reply).jsonObject
        obj["err"]?.let { throw CoreException((it as JsonPrimitive).content) }
        return obj["ok"] ?: throw CoreException("Balasan inti tidak valid")
    }

    fun resolveSku(otherSkus: List<String>, typed: String, current: String): String {
        val others = JsonArray(otherSkus.map { JsonPrimitive(it) }).toString()
        return (unwrap(nativeResolveSku(others, typed, current)) as JsonPrimitive).content
    }

    fun importCsv(text: String, low: Int, safe: Int): JsonArray =
        unwrap(nativeImportCsv(text, "{\"low\":$low,\"safe\":$safe}")) as JsonArray

    fun mergeImport(items: JsonArray, rows: JsonArray, mode: String, low: Int, safe: Int, idBase: Long): JsonObject =
        unwrap(nativeMergeImport(items.toString(), rows.toString(), "{\"mode\":\"$mode\",\"low\":$low,\"safe\":$safe,\"idBase\":$idBase}")).jsonObject

    fun version(): String = nativeVersion("")
    fun csvTemplate(): String = nativeCsvTemplate("")
    fun detectDelimiter(text: String): Char = nativeDetectDelimiter(text).first()
    fun sanitizeFilename(name: String): String = nativeSanitizeFilename(name)
    fun detectCategory(rawCategory: String, name: String): String = nativeDetectCategory(rawCategory, name)

    fun parseCsv(text: String, delimiter: Char = detectDelimiter(text)): List<List<String>> =
        unwrap(nativeParseCsv(text, delimiter.toString())).let { el ->
            (el as JsonArray).map { row -> (row as JsonArray).map { (it as JsonPrimitive).content } }
        }

    fun analyzeReceipt(rawOcrText: String, knownStock: List<StockRef> = emptyList()): ReceiptAnalysis =
        json.decodeFromJsonElement(ReceiptAnalysis.serializer(), unwrap(nativeAnalyzeReceipt(rawOcrText, StockRef.toJson(knownStock))))

    fun analyzeAi(photos: JsonElement, knownStock: List<StockRef> = emptyList()): ReceiptAnalysis =
        json.decodeFromJsonElement(ReceiptAnalysis.serializer(), unwrap(nativeAnalyzeAi(photos.toString(), StockRef.toJson(knownStock))))

    fun parseBackup(text: String, low: Int = 3, safe: Int = 6): JsonObject = unwrap(nativeParseBackup(text, low, safe)).jsonObject

    fun statusOf(item: JsonObject, low: Int = 3, safe: Int = 6): StockStatus =
        StockStatus.valueOf(nativeStatusOf(item.toString(), low, safe))

    fun scoreCandidate(text: String, known: List<StockRef> = emptyList(), confidence: Double = 0.0): JsonObject =
        unwrap(nativeScoreCandidate(text, StockRef.toJson(known), confidence)).jsonObject
}
