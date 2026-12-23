package com.stoky.kyy

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.stoky.kyy.data.StokyDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DatabaseMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), StokyDatabase::class.java)

    @Test fun cargoAndServiceMetadataMigrationPreservesRows() {
        val name = "stoky-migration-1-2.db"
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO cargos (id, name, supplierId, reference, sentAt, receivedAt, status, notes) VALUES ('c1', 'Kargo', '', '', '', '', 'Dibuat', 'catatan')")
            execSQL("INSERT INTO service_jobs (id, customer, phone, brand, model, complaint, technician, status, fee, createdAt, notes) VALUES ('j1', 'Pelanggan', '', '', 'A12', '', '', 'Diterima', 10, '2026-01-01', '')")
            close()
        }
        helper.runMigrationsAndValidate(name, 2, true, StokyDatabase.MIGRATION_1_2).apply {
            query("SELECT cost, notes FROM cargos WHERE id = 'c1'").use {
                check(it.moveToFirst()); assertEquals(0L, it.getLong(0)); assertEquals("catatan", it.getString(1))
            }
            query("SELECT deviceCondition, fee FROM service_jobs WHERE id = 'j1'").use {
                check(it.moveToFirst()); assertEquals("", it.getString(0)); assertEquals(10L, it.getLong(1))
            }
            close()
        }
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
    }

    @Test fun fullMigrationFrom1To4PreservesDataAndDefaults() {
        val name = "stoky-migration-1-4.db"
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO suppliers (id, name, contact, address, notes, active) VALUES ('s1', 'Part Jaya', 'Budi', '', '', 1)")
            execSQL("INSERT INTO purchases (id, supplierId, invoice, date, cargoId, discount, tax, shipping, fees, total, payment, notes) VALUES ('b1', 's1', 'INV-1', '2026-01-01', '', 0, 0, 0, 0, 50000, 'Lunas', '')")
            close()
        }
        helper.runMigrationsAndValidate(name, 4, true,
            StokyDatabase.MIGRATION_1_2, StokyDatabase.MIGRATION_2_3, StokyDatabase.MIGRATION_3_4).apply {
            query("SELECT paidAmount, status FROM purchases WHERE id = 'b1'").use {
                check(it.moveToFirst())
                assertEquals(50000L, it.getLong(0))
                assertEquals("Diterima penuh", it.getString(1))
            }
            query("SELECT phone, email FROM suppliers WHERE id = 's1'").use {
                check(it.moveToFirst())
                assertEquals("", it.getString(0))
                assertEquals("", it.getString(1))
            }
            query("SELECT COUNT(*) FROM sales").use {
                check(it.moveToFirst())
                assertEquals(0L, it.getLong(0))
            }
            close()
        }
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
    }
}
