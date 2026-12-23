package com.stoky.kyy.data

/** CSV RFC-style dengan dukungan kutip, baris baru, BOM, koma dan titik koma. */
object CsvInventory {
    const val template = "SKU;Nama;Kategori;Merek HP;Merek Part;Kualitas;Stok;Modal;Jual;Lokasi\nSKU-001;LCD contoh;LCD;Samsung;Generic;Incell;5;120000;180000;Rak A\n"
    private fun rows(text: String, delimiter: Char): List<List<String>> {
        val result = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun cell() { row.add(field.toString()); field.setLength(0) }
        fun line() { cell(); if (row.any { it.isNotBlank() }) result.add(row); row = mutableListOf() }
        while (i < text.length) {
            val c = text[i++]
            when {
                c == '"' && quoted && i < text.length && text[i] == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                quoted -> field.append(c)
                c == delimiter -> cell()
                c == '\n' || c == '\r' -> { if (c == '\r' && i < text.length && text[i] == '\n') i++; line() }
                else -> field.append(c)
            }
        }
        require(!quoted) { "Kutip CSV tidak ditutup." }
        if (field.isNotEmpty() || row.isNotEmpty()) line()
        return result
    }
    fun table(raw: String): List<List<String>> {
        require(raw.length <= 20 * 1024 * 1024) { "CSV terlalu besar." }
        val text = raw.removePrefix("\uFEFF")
        val delimiter = if (text.substringBefore('\n').count { it == ';' } >= text.substringBefore('\n').count { it == ',' }) ';' else ','
        return rows(text, delimiter).also { require(it.size >= 2) { "CSV harus berisi header dan barang." } }
    }
    val fields = listOf("SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Kualitas", "Stok", "Modal", "Jual", "Lokasi", "Barcode")
    fun suggestedMapping(headers: List<String>): Map<String, Int> {
        val aliases = mapOf("SKU" to listOf("sku", "kode", "kodebarang"), "Nama" to listOf("nama", "name", "namabarang"),
            "Kategori" to listOf("kategori", "category"), "Merek HP" to listOf("merekhp", "brandhp"),
            "Merek Part" to listOf("merekpart", "brandpart"), "Kualitas" to listOf("kualitas"),
            "Stok" to listOf("stok", "qty", "jumlah"), "Modal" to listOf("modal", "hargabeli"),
            "Jual" to listOf("jual", "hargajual"), "Lokasi" to listOf("lokasi"), "Barcode" to listOf("barcode"))
        return fields.mapNotNull { field ->
            val index = headers.indexOfFirst { it.lowercase().filter(Char::isLetterOrDigit) in aliases.getValue(field) }
            if (index < 0) null else field to index
        }.toMap()
    }
    fun mapped(table: List<List<String>>, mapping: Map<String, Int>): String {
        require(mapping["SKU"] != null && mapping["Nama"] != null) { "Petakan SKU dan Nama." }
        require(mapping.values.distinct().size == mapping.size) { "Kolom sumber tidak boleh dipakai dua kali." }
        fun quote(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        return (listOf(fields.filter { it in mapping }) + table.drop(1).map { row ->
            fields.filter { it in mapping }.map { row.getOrNull(mapping.getValue(it)).orEmpty() }
        }).joinToString("\n") { row -> row.joinToString(";") { quote(it) } }
    }
    fun parse(raw: String, low: Long, safe: Long): List<Item> {
        require(raw.length <= 20 * 1024 * 1024) { "CSV terlalu besar." }
        val text = raw.removePrefix("\uFEFF")
        val delimiter = if (text.substringBefore('\n').count { it == ';' } >= text.substringBefore('\n').count { it == ',' }) ';' else ','
        val rows = rows(text, delimiter)
        require(rows.size >= 2) { "CSV harus berisi header dan barang." }
        val headers = rows.first().map { it.lowercase().filter(Char::isLetterOrDigit) }
        fun col(vararg names: String) = headers.indexOfFirst { it in names }
        val sku = col("sku", "kode", "kodebarang"); val name = col("nama", "name", "namabarang")
        require(sku >= 0 && name >= 0) { "Kolom SKU dan Nama wajib tersedia." }
        fun number(value: String): Long {
            if (value.isBlank()) return 0
            val cleaned = value.trim().replace(Regex("(?i)^rp\\s*"), "").replace(Regex("[.,]00$"), "").replace(".", "").replace(",", "")
            return cleaned.toLongOrNull()?.takeIf { it >= 0 } ?: error("Angka tidak valid: $value")
        }
        val items = rows.drop(1).mapIndexed { i, r ->
            fun v(index: Int) = r.getOrNull(index)?.trim().orEmpty()
            val code = v(sku); val title = v(name)
            require(code.isNotBlank() && title.isNotBlank()) { "Baris ${i + 2}: SKU dan nama wajib diisi." }
            Item("", code, title, v(col("kategori", "category")).ifEmpty { "Lainnya" },
                phoneBrand = v(col("merekhp", "brandhp")), partBrand = v(col("merekpart", "brandpart")),
                qty = number(v(col("stok", "qty", "jumlah"))), minQty = low, safeQty = safe,
                buyPrice = number(v(col("modal", "hargabeli"))), sellPrice = number(v(col("jual", "hargajual"))),
                quality = v(col("kualitas")), location = v(col("lokasi")), barcode = v(col("barcode")))
        }
        require(items.map { it.sku.uppercase() }.distinct().size == items.size) { "SKU duplikat dalam CSV." }
        val barcodes = items.map { it.barcode.uppercase() }.filter { it.isNotBlank() }
        require(barcodes.distinct().size == barcodes.size) { "Barcode duplikat dalam CSV." }
        return items
    }
    fun export(rows: List<List<String>>): String = rows.joinToString("\n") { row -> row.joinToString(";") { value ->
        val safe = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
        "\"" + safe.replace("\"", "\"\"") + "\""
    } }
}
