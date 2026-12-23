package com.stoky.kyy.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import java.io.File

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
}

@Database(
    entities = [Item::class, StoreSettings::class, LogRecord::class],
    version = 1,
    exportSchema = true,
)
abstract class StokyDatabase : RoomDatabase() {
    abstract fun stokyDao(): StokyDao
}

class RoomStore internal constructor(
    private val database: StokyDatabase,
    private val legacyStore: Store?,
) {
    constructor(context: Context) : this(
        Room.databaseBuilder(context.applicationContext, StokyDatabase::class.java, "stoky-room.db").build(),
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
                if (dao.getSettings() == null) writeSnapshot(dao, legacy)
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

    /** Seluruh tabel diganti dalam satu transaksi SQLite. */
    suspend fun save(data: Data) {
        database.withTransaction { writeSnapshot(database.stokyDao(), data) }
    }

    private suspend fun writeSnapshot(dao: StokyDao, data: Data) {
        require(data.items.map { it.id }.distinct().size == data.items.size) {
            "Data barang memiliki ID duplikat; snapshot ditolak agar tidak ada barang tertimpa."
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
