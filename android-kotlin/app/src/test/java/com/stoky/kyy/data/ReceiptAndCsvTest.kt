package com.stoky.kyy.data

import kotlin.test.*

class ReceiptAndCsvTest {
    @Test fun parsesIndonesianPricesAndFlagsMismatch() {
        val lines = ReceiptParser.parse("LCD A12 2 Rp 75.000 Rp 150.000\nBAT A57 3 25000 70000\nTOTAL 220000")
        assertEquals(2, lines.size)
        assertEquals(75000L, lines[0].unitPrice)
        assertEquals("Periksa nama dan harga", lines[0].warning)
        assertEquals("Periksa selisih nominal", lines[1].warning)
    }
    @Test fun extractsReceiptHeaderFields() {
        val header = ReceiptParser.extractHeader("No. Nota: INV-2026/009\nTanggal: 23/12/2026\nLCD A12 2 75.000 150.000\nGrand Total: Rp 150.000")
        assertEquals("INV-2026/009", header.invoice)
        assertEquals("2026-12-23", header.date)
        assertEquals(150000L, header.printedTotal)
        val iso = ReceiptParser.extractHeader("Faktur: FK-88\n2026-11-05\nTotal 90.000")
        assertEquals("FK-88", iso.invoice)
        assertEquals("2026-11-05", iso.date)
        assertEquals(90000L, iso.printedTotal)
    }
    @Test fun normalizesOcrModelAndAttachedPrices() {
        val lines = ReceiptParser.parse("LCD Oppo A5S xt 85.000\nLCD ASS 2 90.000\nLCD CSS SG 1 70.000\nLCD Vivo YO2T 1 65.000\nLCD Vivo Y2O AG 1 60.000\nLCD Oppo A5S 1 85.000")
        assertEquals("LCD Oppo A5S", lines[0].name)
        assertEquals(1L, lines[0].qty)
        assertEquals(85000L, lines[0].unitPrice)
        assertEquals("LCD A55", lines[1].name)
        assertEquals("LCD C55 5G", lines[2].name)
        assertEquals("LCD Vivo Y02T", lines[3].name)
        assertEquals("LCD Vivo Y20 4G", lines[4].name)
        assertEquals("Kemungkinan baris duplikat", lines[5].warning)
    }
    @Test fun backupRoundTripsSalesAndValidatesPayments() {
        val p = Item("1", "A", "LCD", qty = 2)
        val s = Supplier("sup1", "Sumber Part")
        val sale = SaleRecord("tx1", "2026-12-01T10:00:00Z", "", 200_000, 10_000, 5_000, 0, 185_000, "Tunai", 200_000, 15_000)
        val pur = Purchase("pur1", "sup1", "INV-1", "2026-12-01", total = 100_000, payment = "Dibayar sebagian", paidAmount = 50_000)
        val decoded = decodeBackup(encodeBackup(Data(items = listOf(p), suppliers = listOf(s), purchases = listOf(pur), sales = listOf(sale))))
        assertEquals(sale, decoded.sales.single())
        assertEquals(50_000L, decoded.purchases.single().paidAmount)
        val invalidSale = Data(items = listOf(p), sales = listOf(sale.copy(status = "Invalid")))
        assertFails { decodeBackup(encodeBackup(invalidSale)) }
        val overpaid = Data(items = listOf(p), suppliers = listOf(s), purchases = listOf(pur.copy(paidAmount = 150_000)))
        assertFails { decodeBackup(encodeBackup(overpaid)) }
    }
    @Test fun matchesSupplierAliasAndKeepsCandidatesSeparate() {
        val products = listOf(Item("1", "A", "LCD Oppo A57"), Item("2", "B", "LCD Oppo A58"))
        val matches = ReceiptParser.matches("LCD A57 INC", "s1", products, listOf(SupplierAlias("s1", "LCD A57 INC", "1")))
        assertEquals("1", matches.first().item.id)
        assertEquals(100, matches.first().score)
        assertTrue(matches.any { it.item.id == "2" })
    }
    @Test fun csvHandlesQuotesAndRejectsDuplicateSku() {
        val rows = CsvInventory.parse("SKU;Nama;Stok;Modal\nA;\"LCD; Oppo\";2;Rp 75.000", 3, 6)
        assertEquals("LCD; Oppo", rows.single().name)
        assertEquals(75000L, rows.single().buyPrice)
        assertFails { CsvInventory.parse("SKU;Nama\nA;Satu\na;Dua", 3, 6) }
    }
    @Test fun backupRejectsCorruptionAndDuplicates() {
        val p = Item("1", "A", "LCD", qty = 2)
        assertEquals(p, decodeBackup(encodeBackup(Data(items = listOf(p)))).items.single())
        assertFails { decodeBackup(encodeBackup(Data(items = listOf(p, p)))) }
        assertFails { decodeBackup("{broken") }
    }
    @Test fun spreadsheetRoundTripAndInvalidInput() {
        val rows = listOf(listOf("SKU", "Nama"), listOf("A", "LCD & <Oppo>"))
        assertEquals(rows, Spreadsheet.read(Spreadsheet.write(rows)))
        assertFails { Spreadsheet.read(byteArrayOf(1, 2, 3)) }
    }
    @Test fun mappingAndLegacyImport() {
        val table = CsvInventory.table("kode;nama barang;jumlah\nA;LCD;4")
        val mapping = CsvInventory.suggestedMapping(table.first())
        val item = CsvInventory.parse(CsvInventory.mapped(table, mapping), 3, 6).single()
        assertEquals("A", item.sku)
        assertEquals(4L, item.qty)
        val raw = kotlinx.serialization.json.buildJsonObject {
            put("stok_hp_v4_items", kotlinx.serialization.json.JsonPrimitive(
                """[{"id":"1","sku":"A","name":"LCD","qty":4,"min_qty":8}]"""))
            put("stok_hp_v4_theme_mode", kotlinx.serialization.json.JsonPrimitive("dark"))
        }.toString()
        val legacy = LegacyImport.decode(raw).items.single()
        assertEquals(9L, legacy.safeQty)
        assertEquals("dark", LegacyImport.theme(raw))
    }
}
