package com.stoky.kyy.data

import kotlinx.serialization.Serializable

@Serializable
data class CatalogModel(val name: String = "", val code: String = "")

@Serializable
data class CatalogSource(val label: String = "", val url: String = "")

@Serializable
data class CatalogEntry(
    val id: String,
    val category: String = "",
    val brand: String = "",
    val deviceName: String = "",
    val seriesName: String = "",
    val models: List<CatalogModel> = emptyList(),
    val component: String = "",
    val partModel: String = "",
    val batteryModel: String = "",
    val reason: String = "",
    val caution: String = "",
    val confidence: String = "",
    val confidenceNote: String = "",
    val sources: List<String> = emptyList(),
    val inventoryCategories: List<String> = emptyList(),
    val inventoryTerms: List<String> = emptyList(),
)

@Serializable
data class DeviceCatalog(
    val items: List<CatalogEntry> = emptyList(),
    val sources: Map<String, CatalogSource> = emptyMap(),
    val date: String = "",
)

enum class StockAvailability(val label: String) {
    TERSEDIA("TERSEDIA"),
    TIDAK_TERSEDIA("TIDAK TERSEDIA"),
    BELUM_TERDAFTAR("BELUM TERDAFTAR"),
}

data class CatalogMatch(
    val entry: CatalogEntry,
    val matchedItems: List<Item>,
    val availability: StockAvailability,
    val totalQty: Long,
    val matchScore: Int = 0,
)

data class PhoneDetection(
    val rawText: String,
    val detectedBrands: List<String>,
    val detectedCodes: List<String>,
    val catalogMatches: List<CatalogMatch>,
    val stockMatches: List<Item>,
    val overallAvailability: StockAvailability = StockAvailability.BELUM_TERDAFTAR,
    val totalStockQty: Long = 0L,
    val overallMatchScore: Int = 0,
)

/**
 * Pencocok perangkat HP dan komponen stok secara lokal (tanpa mengirim data keluar).
 * Dipakai oleh Smart Phone Scanner untuk menghubungkan hasil OCR belakang HP ke katalog & stok Room.
 */
object PhoneMatcher {
    private val knownBrands = listOf(
        "Samsung", "Oppo", "Vivo", "Xiaomi", "Redmi", "POCO", "Realme",
        "Infinix", "Tecno", "Itel", "Apple", "iPhone", "Huawei", "Honor",
        "Motorola", "Lenovo", "Nokia", "Asus", "Google", "Pixel", "Sony",
    )

    // Pola kode model fisik umum pada bagian belakang HP (Samsung SM-*, Oppo CPH*, Vivo V*, Realme RMX*, Infinix X*, Xiaomi 2xxx/M2xxx, iPhone Axxxx)
    private val codePattern = Regex(
        """\b(?:SM-[A-Z0-9]{4,7}|CPH\d{4}|RMX\d{4}|V\d{4}|X\d{4}[A-Z]?|2[1-9]\d{2}[A-Z0-9]{3,6}|M\d{4}[A-Z0-9]{3,6}|A\d{4}|PD\d{4}[A-Z]?)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val shortModelPattern = Regex(
        """\b(?:A\d{2}[A-Z]?|Y\d{2}[A-Z]?|C\d{2}[A-Z]?|Note\s?\d{1,2}(?:\s?Pro|\s?5G|\s?S)?|Hot\s?\d{1,2}[A-Z]?|Smart\s?\d{1,2})\b""",
        RegexOption.IGNORE_CASE,
    )

    fun detectBrands(text: String): List<String> = knownBrands.filter { brand ->
        Regex("""\b${Regex.escape(brand)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }.map { if (it.equals("iPhone", true)) "Apple" else it }.distinct()

    fun detectCodes(text: String): List<String> {
        val primary = codePattern.findAll(text).map { it.value.uppercase() }.toList()
        val secondary = shortModelPattern.findAll(text).map { it.value.replace(Regex("\\s+"), " ").uppercase() }.toList()
        return (primary + secondary).distinct().take(12)
    }

    fun availabilityOf(items: List<Item>): StockAvailability = when {
        items.isEmpty() -> StockAvailability.BELUM_TERDAFTAR
        items.any { it.qty > 0L } -> StockAvailability.TERSEDIA
        else -> StockAvailability.TIDAK_TERSEDIA
    }

    fun analyze(rawText: String, catalog: DeviceCatalog, inventory: List<Item>): PhoneDetection {
        val clean = rawText.trim()
        if (clean.isEmpty()) return PhoneDetection("", emptyList(), emptyList(), emptyList(), emptyList())
        val activeInventory = inventory.filter { it.active }
        val brands = detectBrands(clean)
        val codes = detectCodes(clean)
        val tokens = clean.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()

        val rankedEntries = catalog.items.mapNotNull { entry ->
            var score = 0
            if (brands.any { it.equals(entry.brand, ignoreCase = true) }) score += 20
            val codeText = (entry.models.map { "${it.name} ${it.code}" } + entry.inventoryTerms + entry.partModel + entry.batteryModel)
                .joinToString(" ").uppercase()
            val matchedCodes = codes.count { code ->
                val stem = code.take(6)
                codeText.contains(code) || (stem.length >= 5 && codeText.contains(stem))
            }
            score += matchedCodes * 40
            val termHits = entry.inventoryTerms.count { term ->
                val t = term.trim().lowercase()
                t.length >= 2 && (clean.lowercase().contains(t) || t in tokens)
            }
            score += termHits * 25
            if (score >= 40) entry to score else null
        }.sortedByDescending { it.second }.take(10)

        val catalogMatches = rankedEntries.map { (entry, rawScore) ->
            val entryTerms = buildSet {
                entry.inventoryTerms.forEach { if (it.isNotBlank()) add(it.trim().lowercase()) }
                entry.models.forEach { if (it.code.isNotBlank()) add(it.code.trim().lowercase()) }
                if (entry.batteryModel.isNotBlank()) add(entry.batteryModel.trim().lowercase())
            }
            val items = if (entryTerms.isEmpty()) emptyList() else activeInventory.filter { item ->
                entryTerms.any { term -> item.matches(term) }
            }
            CatalogMatch(
                entry = entry,
                matchedItems = items,
                availability = availabilityOf(items),
                totalQty = items.sumOf { it.qty.coerceAtLeast(0L) },
                matchScore = rawScore.coerceIn(0, 99),
            )
        }

        val searchTerms = buildSet {
            addAll(codes.map { it.lowercase() })
            rankedEntries.forEach { (entry, _) ->
                entry.inventoryTerms.forEach { if (it.isNotBlank()) add(it.trim().lowercase()) }
            }
            if (isEmpty() && clean.length in 2..40) add(clean.lowercase())
        }

        val stockMatches = activeInventory.filter { item ->
            searchTerms.any { term -> item.matches(term) } ||
                (brands.isNotEmpty() && searchTerms.isEmpty() && brands.any { item.matches(it) })
        }.sortedByDescending { it.qty }.take(20)

        val totalQty = stockMatches.sumOf { it.qty.coerceAtLeast(0L) }
        return PhoneDetection(
            rawText = clean,
            detectedBrands = brands,
            detectedCodes = codes,
            catalogMatches = catalogMatches,
            stockMatches = stockMatches,
            overallAvailability = availabilityOf(stockMatches),
            totalStockQty = totalQty,
            overallMatchScore = catalogMatches.maxOfOrNull { it.matchScore } ?: 0,
        )
    }
}
