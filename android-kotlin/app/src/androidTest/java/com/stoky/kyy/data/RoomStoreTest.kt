package com.stoky.kyy.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoomStoreTest {
    private fun database(context: Context) =
        Room.inMemoryDatabaseBuilder(context, StokyDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    @Test
    fun importsLegacyJsonOnceAndKeepsOriginalFile() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "stoky-legacy-test.json")
        val original = Data(
            storeName = "Toko Uji",
            items = listOf(
                Item(id = "1", sku = "A", name = "LCD", qty = 5),
                Item(id = "2", sku = "B", name = "Baterai", qty = 3),
            ),
            low = 2,
            safe = 7,
            logs = listOf(
                LogEntry("t2", "Jual 1", "SALE"),
                LogEntry("t1", "Tambah LCD", "RESTOCK"),
            ),
        )
        val legacy = Store(file)
        legacy.save(original)
        val db = database(context)
        try {
            val room = RoomStore(db, legacy)
            assertEquals(original, room.loadOrMigrate())
            assertTrue(file.exists())

            // A failed snapshot must roll back every table, not leave partial writes.
            var duplicateRejected = false
            try {
                room.save(original.copy(items = original.items + original.items.first()))
            } catch (_: Exception) {
                duplicateRejected = true
            }
            assertTrue("Duplicate item IDs must be rejected", duplicateRejected)
            assertEquals(original, room.readSnapshot())

            // Quantity changes create an immutable ledger row in the same Room transaction.
            val sold = original.copy(
                items = original.items.map { if (it.id == "1") it.copy(qty = 4) else it },
                logs = listOf(LogEntry("t3", "Jual 1 LCD", "SALE")) + original.logs,
            )
            room.save(sold)
            val movement = room.stockMovements().first()
            assertEquals("1", movement.itemId)
            assertEquals("SALE", movement.movementType)
            assertEquals(-1L, movement.quantityDelta)
            assertEquals(5L, movement.quantityBefore)
            assertEquals(4L, movement.quantityAfter)

            // Subsequent loads read Room; edits to the legacy file are not re-imported.
            file.writeText("{corrupt-after-success")
            assertEquals(original, room.loadOrMigrate())
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun corruptLegacyJsonDoesNotSeedAnEmptyDatabase() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "stoky-corrupt-test.json")
        file.writeText("{broken")
        val db = database(context)
        try {
            val room = RoomStore(db, Store(file))
            var failed = false
            try {
                room.loadOrMigrate()
            } catch (_: Exception) {
                failed = true
            }
            assertTrue("Corrupt legacy JSON must stop migration", failed)
            assertEquals(null, db.stokyDao().getSettings())
            assertTrue(file.exists())
        } finally {
            db.close()
            file.delete()
        }
    }
}
