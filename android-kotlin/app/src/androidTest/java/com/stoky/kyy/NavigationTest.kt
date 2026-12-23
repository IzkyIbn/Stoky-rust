package com.stoky.kyy

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun navigateInventoryAndSettings() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Omzet Hari Ini").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Inventaris", useUnmergedTree = true).assertExists().performClick()
        compose.onNodeWithTag("tambah").assertExists()
        compose.onNodeWithTag("tambah").performClick()
        compose.onNodeWithText("Tambah Barang").assertIsDisplayed()
        compose.onNodeWithText("Batal").performClick()
        compose.onNodeWithText("Servis", useUnmergedTree = true).assertExists().performClick()
        compose.onNodeWithText("Servis HP").assertExists()
        compose.onNodeWithText("Lainnya", useUnmergedTree = true).assertExists().performClick()
        compose.onNodeWithText("Pengaturan").performScrollTo().performClick()
        compose.onNodeWithText("Backup JSON").assertExists()
    }

    @Test fun searchAndChangeTheme() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Omzet Hari Ini").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Inventaris", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("stock-search").performTextInput("LCD")
        compose.onNodeWithTag("stock-search").assertTextContains("LCD")
        compose.onNodeWithTag("stock-search").performTextClearance()
        compose.onNodeWithText("Lainnya", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Pengaturan").performScrollTo().performClick()
        compose.onNodeWithTag("theme-light").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("theme-light") and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("theme-dark").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("theme-dark") and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
