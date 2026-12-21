package com.stoky.kyy

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Menjalankan aplikasi sungguhan beserta pustaka Rust: tambah barang, SKU otomatis, checkout. */
class SmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun addItemThenSellIt() {
        rule.onNodeWithTag("tambah").performClick()
        rule.onNodeWithTag("Nama").performTextInput("LCD Oppo A57")
        rule.onNodeWithTag("simpan").performClick()
        rule.onNodeWithText("LCD Oppo A57").assertIsDisplayed()
        rule.onNodeWithText("SKU-001", substring = true).assertIsDisplayed()
        rule.onNodeWithText("+ Kasir").performClick()
        rule.onNodeWithText("Kasir (1)").performClick()
        rule.onNodeWithText("Selesaikan Transaksi").performClick()
        rule.onNodeWithText("Stok").performClick()
        rule.onNodeWithText("0 pcs", substring = true).assertIsDisplayed()
    }
}
