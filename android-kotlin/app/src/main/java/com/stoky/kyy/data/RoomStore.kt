package com.stoky.kyy.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.withTransaction
import java.io.File
import java.util.UUID

@Entity(tableName = "store_settings")
data class StoreSettings(
    @PrimaryKey val id: Int = 1,
    val storeName: String,
    val low: Int,
    val safe: Int,
)

@Entity(tableName = "stock_logs")
data class LogRecord(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val ts: String,
    val text: String,
    val kind: String,
)

/** Immutable audit record for one product's quantity change. */
@Entity(
    tableName = "stock_movements",
    indices = [Index("itemId"), Index("referenceId"), Index("timestamp")],
)
data class StockMovement(
    @PrimaryKey val movementId: String,
    val referenceId: String,
    val itemId: String,
    val sku: String,
    val itemName: String,
    val movementType: String,
    val quantityDelta: Long,
    val quantityBefore: Long,
    val quantityAfter: Long,
    val unitPrice: Long,
    val timestamp: String,
    val note: String,
)

@Dao
interface StokyDao {
    @Query("SELECT * FROM items ORDER BY rowid DESC")
    suspend fun getItems(): List<Item>

    @Insert
    suspend fun insertItems(items: List<Item>)

    @Query("DELETE FROM items")
    suspend fun clearItems()

    @Query("SELECT * FROM store_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettings(): StoreSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSettings(settings: StoreSettings)

    @Query("SELECT * FROM stock_logs ORDER BY rowId DESC LIMIT 120")
    suspend fun getLogs(): List<LogRecord>

    @Insert
    suspend fun insertLogs(logs: List<LogRecord>)

    @Query("DELETE FROM stock_logs")
    suspend fun clearLogs()

    @Query("SELECT * FROM stock_movements ORDER BY rowid DESC LIMIT :limit")
    suspend fun getStockMovements(limit: Int = 500): List<StockMovement>

    @Insert
    suspend fun insertStockMovements(movements: List<StockMovement>)
}

@Database(
    entities = [Item::class, StoreSettings::class, LogRecord::class, StockMovement::class],
    version = 2,
    exportSchema = true,
)
abstract class StokyDatabase : RoomDatabase() {
    abstract fun stokyDao(): StokyDao
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS stock_movements (" +
                "movementId TEXT NOT NULL, referenceId TEXT NOT NULL, itemId TEXT NOT NULL, " +
                "sku TEXT NOT NULL, itemName TEXT NOT NULL, movementType TEXT NOT NULL, " +
                "quantityDelta INTEGER NOT NULL, quantityBefore INTEGER NOT NULL, " +
                "quantityAfter INTEGER NOT NULL, unitPrice INTEGER NOT NULL, " +
                "timestamp TEXT NOT NULL, note TEXT NOT NULL, PRIMARY KEY(movementId))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_movements_itemId ON stock_movements(itemId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_movements_referenceId ON stock_movements(referenceId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_movements_timestamp ON stock_movements(timestamp)")
    }
}

class RoomStore internal constructor(
    private val database: StokyDatabase,
    private val legacyStore: Store?,
) {
    constructor(context: Context) : this(
        Room.databaseBuilder(context.applicationContext, StokyDatabase::class.java, "stoky-room.db")
            .addMigrations(MIGRATION_1_2)
            .build(),
        Store(File(context.filesDir, "stoky.json")),
    )

    /**
     * Impor satu kali dari JSON lama jika Room belum memiliki settings.
     * File JSON asli tidak dihapus atau diubah. Jika JSON rusak, error diteruskan
     * agar aplikasi mengunci penulisan alih-alih menimpa data yang belum pulih.
     */
    suspend fun loadOrMigrate(): Data {
        val dao = database.stokyDao()
        if (dao.getSettings() == null) {
            val legacy = legacyStore?.load() ?: Data()
            database.withTransaction {
                if (dao.getSettings() == null) writeSnapshot(dao, legacy, recordMovements = false)
            }
        }
        return readSnapshot() ?: Data()
    }

    suspend fun readSnapshot(): Data? {
        val dao = database.stokyDao()
        val settings = dao.getSettings() ?: return null
        return Data(
            storeName = settings.storeName,
            items = dao.getItems(),
            low = settings.low,
            safe = settings.safe,
            logs = dao.getLogs().map { LogEntry(it.ts, it.text, it.kind) },
        )
    }

    /** Returns immutable stock history, newest first. */
    suspend fun stockMovements(limit: Int = 500): List<StockMovement> =
        database.stokyDao().getStockMovements(limit.coerceIn(1, 5000))

    /** Seluruh tabel snapshot dan ledger ditulis dalam satu transaksi SQLite. */
    suspend fun save(data: Data) {
        database.withTransaction { writeSnapshot(database.stokyDao(), data, recordMovements = true) }
    }

    private suspend fun writeSnapshot(dao: StokyDao, data: Data, recordMovements: Boolean) {
        require(data.items.map { it.id }.distinct().size == data.items.size) {
            "Data barang memiliki ID duplikat; snapshot ditolak agar tidak ada barang tertimpa."
        }
        val previousItems = if (recordMovements) dao.getItems().associateBy { it.id } else emptyMap()
        if (recordMovements) {
            val nextItems = data.items.associateBy { it.id }
            val changedIds = (previousItems.keys + nextItems.keys).filter { id ->
                (previousItems[id]?.qty ?: 0L) != (nextItems[id]?.qty ?: 0L)
            }
            if (changedIds.isNotEmpty()) {
                val latestLog = data.logs.firstOrNull()
                val referenceId = UUID.randomUUID().toString()
                val timestamp = latestLog?.ts ?: System.currentTimeMillis().toString()
                val note = latestLog?.text ?: "Perubahan stok"
                val loggedType = latestLog?.kind ?: "ADJUSTMENT"
                val movements = changedIds.map { id ->
                    val before = previousItems[id]
                    val after = nextItems[id]
                    val oldQty = before?.qty ?: 0L
                    val newQty = after?.qty ?: 0L
                    val item = after ?: before!!
                    val delta = Math.subtractExact(newQty, oldQty)
                    val movementType = when {
                        before == null && loggedType !in setOf("IMPORT", "BACKUP") -> "OPENING_BALANCE"
                        after == null -> "ITEM_REMOVED"
                        loggedType == "EDIT" -> "ADJUSTMENT"
                        else -> loggedType
                    }
                    StockMovement(
                        movementId = UUID.randomUUID().toString(),
                        referenceId = referenceId,
                        itemId = id,
                        sku = item.sku,
                        itemName = item.name,
                        movementType = movementType,
                        quantityDelta = delta,
                        quantityBefore = oldQty,
                        quantityAfter = newQty,
                        unitPrice = if (delta < 0) item.sellPrice else item.buyPrice,
                        timestamp = timestamp,
                        note = note,
                    )
                }
                dao.insertStockMovements(movements)
            }
        }
        dao.putSettings(StoreSettings(storeName = data.storeName, low = data.low, safe = data.safe))
        dao.clearItems()
        // Query memakai rowid DESC agar urutan list terbaru di depan tetap konsisten.
        dao.insertItems(data.items.asReversed())
        dao.clearLogs()
        // LogEntry lama sudah newest-first; rowId DESC mempertahankan urutan tersebut.
        dao.insertLogs(data.logs.asReversed().map { LogRecord(ts = it.ts, text = it.text, kind = it.kind) })
    }

    suspend fun close() = database.close()
}
