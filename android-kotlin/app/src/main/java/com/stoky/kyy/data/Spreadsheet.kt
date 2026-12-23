package com.stoky.kyy.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** XLSX satu lembar. Formula dan external entity ditolak, ukuran hasil dekompresi dibatasi. */
object Spreadsheet {
    private fun xml(bytes: ByteArray, handler: DefaultHandler) {
        val source = bytes.toString(Charsets.UTF_8)
        require('\u0000' !in source && !source.contains("<!DOCTYPE", true) && !source.contains("<!ENTITY", true)) { "Deklarasi XML ditolak." }
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { isXIncludeAware = false }
        }
        factory.newSAXParser().parse(ByteArrayInputStream(bytes), handler)
    }
    fun read(bytes: ByteArray): List<List<String>> {
        require(bytes.size <= 20 * 1024 * 1024) { "XLSX terlalu besar." }
        val entries = mutableMapOf<String, ByteArray>()
        var total = 0; var count = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= 500) { "Terlalu banyak bagian XLSX." }
                val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) {
                    val n = zip.read(buffer); if (n < 0) break
                    total += n; require(total <= 40 * 1024 * 1024) { "XLSX terurai terlalu besar." }
                    out.write(buffer, 0, n)
                }
                if (entry.name in listOf("xl/sharedStrings.xml", "xl/worksheets/sheet1.xml")) {
                    require(entry.name !in entries) { "Bagian XLSX duplikat." }; entries[entry.name] = out.toByteArray()
                }
            }
        }
        val shared = mutableListOf<String>()
        entries["xl/sharedStrings.xml"]?.let { bytesPart ->
            xml(bytesPart, object : DefaultHandler() {
                var inString = false; var inText = false; val value = StringBuilder()
                override fun startElement(uri: String?, local: String?, name: String, a: Attributes) {
                    if (name == "si") { inString = true; value.setLength(0) }
                    if (inString && name == "t") inText = true
                }
                override fun characters(ch: CharArray, start: Int, length: Int) { if (inText) value.append(ch, start, length) }
                override fun endElement(uri: String?, local: String?, name: String) {
                    if (name == "t") inText = false
                    if (name == "si") { shared.add(value.toString()); inString = false }
                }
            })
        }
        val rows = mutableListOf<List<String>>()
        xml(entries["xl/worksheets/sheet1.xml"] ?: error("Lembar pertama tidak ditemukan."), object : DefaultHandler() {
            var row = mutableListOf<String>(); var type = ""; var index = 0; var reading = false
            val value = StringBuilder()
            override fun startElement(uri: String?, local: String?, name: String, a: Attributes) {
                when (name) {
                    "row" -> row = mutableListOf()
                    "c" -> {
                        type = a.getValue("t").orEmpty(); value.setLength(0)
                        val ref = a.getValue("r").orEmpty().takeWhile { it in 'A'..'Z' }
                        require(ref.isNotEmpty() && ref.length <= 3) { "Referensi sel tidak valid." }
                        index = ref.fold(0) { acc, c -> acc * 26 + c.code - 64 } - 1
                        require(index in 0..255) { "Kolom terlalu banyak." }
                    }
                    "f" -> error("Formula XLSX tidak didukung. Simpan nilai sebagai teks.")
                    "v", "t" -> reading = true
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (reading) { require(value.length + length <= 10000) { "Sel terlalu panjang." }; value.append(ch, start, length) }
            }
            override fun endElement(uri: String?, local: String?, name: String) {
                when (name) {
                    "v", "t" -> reading = false
                    "c" -> {
                        while (row.size <= index) row.add("")
                        row[index] = if (type == "s") shared.getOrNull(value.toString().toIntOrNull() ?: -1)
                            ?: error("Referensi teks XLSX tidak valid.") else value.toString()
                    }
                    "row" -> { require(rows.size < 100000) { "Baris terlalu banyak." }; if (row.any { it.isNotBlank() }) rows.add(row) }
                }
            }
        })
        return rows
    }
    fun write(rows: List<List<String>>): ByteArray {
        fun escape(s: String) = s.filter { it == '\n' || it == '\t' || it == '\r' || it.code >= 32 }
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun column(i: Int): String = if (i < 26) ('A'.code + i).toChar().toString()
            else column(i / 26 - 1) + ('A'.code + i % 26).toChar()
        val sheet = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            rows.forEachIndexed { r, row ->
                append("<row r=\"").append(r + 1).append("\">")
                row.forEachIndexed { c, value ->
                    append("<c r=\"").append(column(c)).append(r + 1).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    append(escape(value)).append("</t></is></c>")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        val parts = mapOf(
            "[Content_Types].xml" to """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
            "_rels/.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Stoky" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to sheet)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip -> parts.forEach { (name, value) ->
            zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry()
        } }
        return out.toByteArray()
    }
}
