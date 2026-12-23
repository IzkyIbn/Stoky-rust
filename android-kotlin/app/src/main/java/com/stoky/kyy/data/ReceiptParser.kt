package com.stoky.kyy.data

data class ReceiptDraft(val raw: String, val name: String, val qty: Long?, val unitPrice: Long?,
    val printedSubtotal: Long? = null, val warning: String = "Periksa hasil OCR")

data class ReceiptHeader(val invoice: String = "", val date: String = "", val printedTotal: Long? = null)

/** Ekstraksi konservatif. Setiap baris tetap memerlukan pilihan produk dan konfirmasi. */
object ReceiptParser {
    data class Match(val item: Item, val score: Int)
    private val line = Regex("""^\s*(.+?)\s+(?:[xX×])?(\d{1,4})\s+(?:Rp\.?\s*)?([\d.,]+)(?:\s+(?:Rp\.?\s*)?([\d.,]+))?\s*$""", RegexOption.IGNORE_CASE)
    private val invoicePattern = Regex("""(?i)\b(?:no\.?\s*nota|no\.?\s*invoice|invoice|inv|faktur)\s*[:#-]?\s*([A-Z0-9][A-Z0-9/_-]{2,30})""")
    private val isoDatePattern = Regex("""\b(20\d{2}-\d{2}-\d{2})\b""")
    private val dmyDatePattern = Regex("""\b(\d{1,2})[/-](\d{1,2})[/-](20\d{2})\b""")
    private val totalPattern = Regex("""(?i)\b(?:grand\s*total|total\s*bayar|total|jumlah\s*bayar)\s*[:=]?\s*(?:Rp\.?\s*)?([\d.,]+)""")
    private val attachedPrice = Regex("""/(?=\d{1,3}\.\d{3}(?:\s|$))""")
    private val sgFix = Regex("""\bSG\b""")
    private val agFix = Regex("""\bAG\b""")
    private val csFix = Regex("""\b([ACY])S(?=\d)""")
    private val assFix = Regex("""\b([AC])S[S5]\b""")
    private val y0Fix = Regex("""\b([A-Z]\d)O(?=/|\s|$)""")
    private val yoDigitFix = Regex("""\bY[O0](?=\d)""")
    private val xtFix = Regex("""\bxt\b""", RegexOption.IGNORE_CASE)
    private fun normalizeLine(raw: String): String = raw
        .replace("|", " ")
        .replace(attachedPrice, "/ ")
        .replace(sgFix, "5G")
        .replace(agFix, "4G")
        .replace(csFix) { m -> "${m.groupValues[1]}5" }
        .replace(assFix) { m -> "${m.groupValues[1]}55" }
        .replace(y0Fix) { m -> "${m.groupValues[1]}0" }
        .replace(yoDigitFix, "Y0")
        .replace(xtFix, "1")
        .replace(Regex("""\s+"""), " ")
        .trim()
    private fun money(raw: String): Long? {
        val cleaned = raw.replace(Regex("[.,]00$"), "").replace(".", "").replace(",", "")
        return cleaned.toLongOrNull()?.takeIf { it >= 0 }
    }
    fun extractHeader(text: String): ReceiptHeader {
        val invoice = invoicePattern.find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val iso = isoDatePattern.find(text)?.groupValues?.get(1)
        val date = iso ?: dmyDatePattern.find(text)?.let { m ->
            val d = m.groupValues[1].toIntOrNull()
            val mo = m.groupValues[2].toIntOrNull()
            val y = m.groupValues[3].toIntOrNull()
            if (d != null && mo != null && y != null && mo in 1..12 && d in 1..31)
                runCatching { java.time.LocalDate.of(y, mo, d).toString() }.getOrNull()
            else null
        }.orEmpty()
        val printedTotal = totalPattern.findAll(text).lastOrNull()?.groupValues?.get(1)?.let(::money)?.takeIf { it > 0 }
        return ReceiptHeader(invoice, date, printedTotal)
    }
    fun parse(text: String): List<ReceiptDraft> {
        val seen = mutableSetOf<String>()
        return text.lineSequence().map(::normalizeLine)
            .filter { it.isNotBlank() && !Regex("""^(sub\s*total|total|pajak|ongkir|diskon|jumlah bayar)\b""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            .map { raw ->
                val match = line.matchEntire(raw)
                val draft = if (match == null) ReceiptDraft(raw, raw, null, null, warning = "Kolom belum dikenali")
                else {
                    val (name, qty, price, subtotal) = match.destructured
                    val q = qty.toLongOrNull(); val p = money(price); val s = money(subtotal)
                    val valid = q != null && p != null && (s == null || runCatching { Math.multiplyExact(q, p) == s }.getOrDefault(false))
                    ReceiptDraft(raw, name.trim(), q, p, s, if (valid) "Periksa nama dan harga" else "Periksa selisih nominal")
                }
                val dupKey = "${draft.name.lowercase().filter(Char::isLetterOrDigit)}:${draft.qty}:${draft.unitPrice}"
                if (draft.qty != null && !seen.add(dupKey)) draft.copy(warning = "Kemungkinan baris duplikat")
                else draft
            }.take(200).toList()
    }

    fun matches(raw: String, supplierId: String, products: List<Item>, aliases: List<SupplierAlias>): List<Match> {
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        fun closeWord(a: String, b: String): Boolean {
            if (a.length !in 4..24 || b.length !in 4..24 || kotlin.math.abs(a.length - b.length) > 1) return false
            var previous = IntArray(b.length + 1) { it }
            for (i in a.indices) {
                val current = IntArray(b.length + 1); current[0] = i + 1
                for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1,
                    previous[j] + if (a[i] == b[j]) 0 else 1)
                previous = current
            }
            return previous[b.length] <= 1
        }
        val q = key(raw)
        if (q.isEmpty()) return emptyList()
        val mapped = aliases.filter { it.supplierId == supplierId && key(it.alias) == q }.map { it.productId }.toSet()
        val tokens = raw.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()
        return products.asSequence().filter { it.active }.mapNotNull { item ->
            val names = listOf(item.name, item.sku, item.barcode).filter { it.isNotBlank() }.map(::key)
            val context = (listOf(item.category, item.partBrand, item.quality, item.phoneBrand) +
                item.compatibility.flatMap { listOf(it.brand, it.model, it.code, it.variant) })
                .flatMap { it.lowercase().split(Regex("[^a-z0-9]+")) }.filter { it.length >= 2 }.toSet()
            val nameTokens = item.name.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()
            val score = when {
                item.id in mapped || q in names -> 100
                names.any { it.length >= 4 && (it.contains(q) || q.contains(it)) } -> 75
                (tokens intersect nameTokens).isNotEmpty() -> (40 + (tokens intersect nameTokens).size * 8 +
                    (tokens intersect context).size * 4).coerceAtMost(69)
                tokens.any { qWord -> nameTokens.any { closeWord(qWord, it) } } -> 38
                (tokens intersect context).size >= 2 -> 35
                else -> 0
            }
            if (score == 0) null else Match(item, score)
        }.sortedByDescending { it.score }.take(10).toList()
    }
    fun candidates(raw: String, supplierId: String, products: List<Item>, aliases: List<SupplierAlias>) =
        matches(raw, supplierId, products, aliases).map { it.item }
}
