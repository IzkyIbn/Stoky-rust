package com.stoky.kyy

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.stoky.kyy.data.Data
import com.stoky.kyy.data.Item
import com.stoky.kyy.data.LogEntry
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/** Memotret tiap layar untuk pemeriksaan desain. */
class ScreenshotTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val sample = Data(
        "Toko Sparepart",
        listOf(
            Item("1", "SKU-001", "LCD Oppo A57 Original Meetoo Fullset Frame", "LCD", qty = 1, buyPrice = 135000, sellPrice = 220000),
            Item("2", "SKU-002", "Baterai Xiaomi BN59", "Baterai", qty = 0, buyPrice = 75000, sellPrice = 130000),
            Item("3", "SKU-003", "Fleksibel Vivo Y17", "Fleksibel", qty = 25, buyPrice = 8000, sellPrice = 25000),
        ),
        logs = listOf(LogEntry("22/12/26 10.00", "Jual 2 pcs", "SALE")),
    )
    @get:Rule val chain: RuleChain = RuleChain.outerRule(SeedData(sample)).around(compose)

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(700)
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun captureScreens() {
        shot("2-stok")
        compose.onNodeWithTag("tambah").performClick()
        shot("6-form")
        compose.onNodeWithText("Batal").performClick()
        compose.onAllNodesWithText("+ Kasir").onFirst().performClick()
        compose.onAllNodesWithText("+ Kasir").onFirst().performClick()
        listOf(0 to "1-dasbor", 2 to "3-kasir", 3 to "4-riwayat", 4 to "5-atur").forEach { (tab, name) ->
            compose.onNodeWithTag("tab$tab").performClick()
            shot(name)
        }
    }
}
