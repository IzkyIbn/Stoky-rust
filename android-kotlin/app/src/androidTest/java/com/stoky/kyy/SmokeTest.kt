package com.stoky.kyy

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.stoky.kyy.core.StokyCore
import com.stoky.kyy.data.decodeItems
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.Test

/** Menjalankan aplikasi sungguhan beserta pustaka Rust: tambah barang, SKU otomatis, checkout. */
class SmokeTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val rule get() = compose

    /** Data dikosongkan sebelum activity dibuka agar tiap tes mulai dari nol. */
    @get:Rule val chain: RuleChain = RuleChain.outerRule(SeedData(null)).around(compose)

    @Test fun duplicateSkuErrorIsShownInsideForm() {
        repeat(2) { n ->
            rule.onNodeWithTag("tambah").performClick()
            rule.onNodeWithTag("Nama").performTextInput("Barang $n")
            rule.onNodeWithTag("SKU (kosong = otomatis)").performTextInput("A-1")
            rule.onNodeWithTag("simpan").performClick()
        }
        rule.onNodeWithTag("galat").assertIsDisplayed().assertTextContains("sudah dipakai", substring = true)
    }

    @Test fun addItemThenSellIt() {
        rule.onNodeWithTag("tambah").performClick()
        rule.onNodeWithTag("Nama").performTextInput("LCD Oppo A57")
        rule.onNodeWithTag("simpan").performClick()
        rule.onNodeWithText("LCD Oppo A57").assertIsDisplayed()
        rule.onNodeWithText("SKU-001", substring = true).assertIsDisplayed()
        rule.onNodeWithText("+ Kasir").performClick()
        rule.onNodeWithTag("tab2").performClick()
        rule.onNodeWithText("Selesaikan Transaksi").performClick()
        rule.onNodeWithTag("tab1").performClick()
        rule.onNodeWithText("0 pcs", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("tab3").performClick()
        rule.onNodeWithText("Jual 1 pcs").assertIsDisplayed()
        rule.onNodeWithTag("tab0").performClick()
        rule.onNodeWithText("1 SKU").assertIsDisplayed()
    }

    @Test fun csvImportThroughRustBridge() {
        val rows = StokyCore.importCsv("sku,nama,kategori,merek,stok,modal\n,Baterai BN59,,,4,\"Rp 75.000\"\n", 3, 6)
        val result = StokyCore.mergeImport(JsonArray(emptyList()), rows, "MERGE", 3, 6, 1000)
        val item = decodeItems(result["items"]!!.jsonArray).single()
        assertEquals(75000L, item.buyPrice)
        assertEquals("SKU-001", item.sku)
    }
}
