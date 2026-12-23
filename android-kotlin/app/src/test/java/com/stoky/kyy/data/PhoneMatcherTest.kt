package com.stoky.kyy.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhoneMatcherTest {
    private val catalog = DeviceCatalog(
        items = listOf(
            CatalogEntry(
                id = "lcd-samsung-a15",
                category = "lcd",
                brand = "Samsung",
                deviceName = "Samsung Galaxy A15",
                models = listOf(CatalogModel("Galaxy A15 4G", "SM-A155F")),
                component = "Rakitan LCD",
                inventoryTerms = listOf("A15", "SM-A155"),
            ),
            CatalogEntry(
                id = "bat-oppo-a57",
                category = "battery",
                brand = "Oppo",
                deviceName = "Oppo A57",
                models = listOf(CatalogModel("Oppo A57", "CPH2387")),
                component = "Baterai",
                batteryModel = "BLP923",
                inventoryTerms = listOf("A57", "CPH2387"),
            ),
        ),
    )

    @Test fun detectsBrandModelAndMatchesStock() {
        val stock = listOf(
            Item("p1", "SKU-1", "LCD Samsung A15 Incell", "LCD", phoneBrand = "Samsung", qty = 3,
                compatibility = listOf(Compatibility("Samsung", "Galaxy A15", "SM-A155F"))),
            Item("p2", "SKU-2", "Baterai Oppo A57", "Baterai", phoneBrand = "Oppo", qty = 5),
        )
        val result = PhoneMatcher.analyze("SAMSUNG\nModel: SM-A155F/DSN\nMade in Vietnam", catalog, stock)
        assertTrue("Samsung" in result.detectedBrands)
        assertTrue("SM-A155F" in result.detectedCodes)
        assertEquals("lcd-samsung-a15", result.catalogMatches.first().entry.id)
        assertEquals(StockAvailability.TERSEDIA, result.catalogMatches.first().availability)
        assertEquals(3L, result.catalogMatches.first().totalQty)
        assertEquals(StockAvailability.TERSEDIA, result.overallAvailability)
        assertEquals(3L, result.totalStockQty)
        assertEquals("p1", result.stockMatches.single().id)
    }

    @Test fun reportsUnavailableWhenZeroQtyAndUnregisteredWhenMissing() {
        val zeroStock = listOf(
            Item("p2", "SKU-2", "Baterai Oppo A57", "Baterai", phoneBrand = "Oppo", qty = 0),
        )
        val outOfStock = PhoneMatcher.analyze("OPPO CPH2387", catalog, zeroStock)
        assertEquals(StockAvailability.TIDAK_TERSEDIA, outOfStock.overallAvailability)
        assertEquals(0L, outOfStock.totalStockQty)
        assertEquals(StockAvailability.TIDAK_TERSEDIA, outOfStock.catalogMatches.first().availability)

        val missing = PhoneMatcher.analyze("Samsung SM-A155F", catalog, zeroStock)
        assertEquals(StockAvailability.BELUM_TERDAFTAR, missing.overallAvailability)
        assertEquals(0L, missing.totalStockQty)
        assertEquals(StockAvailability.BELUM_TERDAFTAR, missing.catalogMatches.first().availability)
    }

    @Test fun normalizesIphoneToApple() {
        assertEquals(listOf("Apple"), PhoneMatcher.detectBrands("Designed by Apple iPhone A2633"))
        assertTrue("A2633" in PhoneMatcher.detectCodes("Model A2633"))
    }
}
