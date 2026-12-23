package com.stoky.kyy.data

import kotlin.test.*

class InventoryRulesTest {
    @Test fun purchaseTotalsAndBounds() {
        assertEquals(225L, InventoryRules.purchaseTotal(listOf(2L to 100L, 1L to 20L), 10, 5, 7, 3))
        assertFails { InventoryRules.purchaseTotal(listOf(1L to 10L), 11, 0, 0, 0) }
        assertFails { InventoryRules.purchaseTotal(listOf(Long.MAX_VALUE to 2L), 0, 0, 0, 0) }
    }
    @Test fun saleTotalsAndChangeValidation() {
        val cash = InventoryRules.saleTotals(200_000, 10_000, 15_000, 5_000, "Tunai", 200_000)
        assertEquals(180_000L, cash.total)
        assertEquals(20_000L, cash.change)
        val qris = InventoryRules.saleTotals(100_000, 0, 10_000, 0, "QRIS", 0)
        assertEquals(90_000L, qris.total)
        assertEquals(0L, qris.change)
        assertFails { InventoryRules.saleTotals(100_000, 0, 0, 0, "Tunai", 50_000) }
        assertFails { InventoryRules.saleTotals(100_000, 60_000, 50_000, 0, "Tunai", 0) }
        assertFails { InventoryRules.saleTotals(100_000, 0, 0, 0, "Bitcoin", 100_000) }
    }
    @Test fun purchasePaymentStatusAndRemainingDebt() {
        assertEquals("Belum dibayar", InventoryRules.purchasePaymentStatus(100_000, 0))
        assertEquals("Dibayar sebagian", InventoryRules.purchasePaymentStatus(100_000, 40_000))
        assertEquals("Lunas", InventoryRules.purchasePaymentStatus(100_000, 100_000))
        assertFails { InventoryRules.purchasePaymentStatus(100_000, 120_000) }
        val partial = Purchase("b1", "s1", "INV-1", "2026-01-01", total = 100_000, payment = "Dibayar sebagian", paidAmount = 40_000)
        assertEquals(60_000L, InventoryRules.remainingDebt(partial))
        assertEquals(0L, InventoryRules.remainingDebt(partial.copy(payment = "Lunas", paidAmount = 100_000)))
        assertEquals(0L, InventoryRules.remainingDebt(partial.copy(status = "Dibatalkan")))
    }
    @Test fun reportSummariesMatchRows() {
        val item = Item("p1", "SKU-1", "LCD", "LCD", qty = 4, buyPrice = 50_000, sellPrice = 80_000)
        val mov = Movement("m1", "p1", "SKU-1", "LCD", "SALE", 6, -2, 4, 80_000, 50_000, "sale-1", "", "2026-12-01T10:00:00Z", "sale-1:done")
        val exp = Expense("e1", "2026-12-01", "Listrik", 15_000)
        val data = Data(items = listOf(item), movements = listOf(mov), expenses = listOf(exp))
        assertTrue(InventoryReports.summary(data, "Stok").contains("Rp 200000"))
        assertTrue(InventoryReports.summary(data, "Laba kotor").contains("Laba kotor Rp 60000"))
        assertTrue(InventoryReports.summary(data, "Biaya operasional").contains("Rp 15000"))
    }
    @Test fun returnAndCountGuards() {
        assertTrue(InventoryRules.returnAllowed(5, 2, 3))
        assertFalse(InventoryRules.returnAllowed(5, 2, 4))
        assertFalse(InventoryRules.returnAllowed(5, 5, 1))
        assertTrue(InventoryRules.countIsCurrent(5, 5))
        assertFalse(InventoryRules.countIsCurrent(5, 4))
    }
}
