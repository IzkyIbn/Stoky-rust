package com.stoky.kyy

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun navigateInventoryAndSettings() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Ringkasan toko").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Stok", useUnmergedTree = true).assertExists().performClick()
        compose.onNodeWithTag("tambah").assertExists()
        compose.onNodeWithTag("tambah").performClick()
        compose.onNodeWithText("Tambah Barang").assertIsDisplayed()
        compose.onNodeWithText("Batal").performClick()
        compose.onNodeWithText("Atur", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Backup JSON").assertExists()
    }

    @Test fun searchAndChangeTheme() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Ringkasan toko").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Stok", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("stock-search").performTextInput("LCD")
        compose.onNodeWithTag("stock-search").assertTextContains("LCD")
        compose.onNodeWithTag("stock-search").performTextClearance()
        compose.onNodeWithText("Atur", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Gelap").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Gelap") and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Sistem").performClick()
    }
}
