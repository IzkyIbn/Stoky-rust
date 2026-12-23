package com.stoky.kyy.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.withTransaction
import kotlinx.serialization.Serializable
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

@Entity(tableName = "suppliers", indices = [Index(value = ["name"], unique = true)])
@Serializable
data class Supplier(
    @PrimaryKey val supplierId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val createdAt: String,
)

@Entity(tableName = "purchases", indices = [Index("createdAt"), Index("supplierId")])
@Serializable
data class PurchaseRecord(
    @PrimaryKey val purchaseId: String,
    val supplierId: String?,
    val supplierName: String,
    val invoiceNumber: String,
    val totalAmount: Long,
    val createdAt: String,
    val note: String = "",
)

@Entity(
    tableName = "purchase_lines",
    foreignKeys = [ForeignKey(
        entity = PurchaseRecord::class,
        parentColumns = ["purchaseId"],
        childColumns = ["purchaseId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("purchaseId"), Index("itemId")],
)
@Serializable
data class PurchaseLineRecord(
    @PrimaryKey val lineId: String,
    val purchaseId: String,
    val itemId: String,
    val sku: String,
    val itemName: String,
    val quantity: Long,
    val unitCost: Long,
    val lineTotal: Long,
)

/** Immutable audit record for one product's quantity change. */
@Entity(
    tableName = "stock_movements",
    indices = [Index("itemId"), Index("referenceId"), Index("timestamp")],
)
@Serializable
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

    @Query("SELECT * FROM stock_movements ORDER BY rowid DESC")
    suspend fun getAllStockMovements(): List<StockMovement>

    @Query("DELETE FROM stock_movements")
    suspend fun clearStockMovements()

    @Insert
    suspend fun insertAllStockMovements(movements: List<StockMovement>)

    @Insert
    suspend fun insertStockMovements(movements: List<StockMovement>)

    @Query("SELECT * FROM suppliers ORDER BY name COLLATE NOCASE")
    suspend fun getSuppliers(): List<Supplier>

    @Query("DELETE FROM suppliers")
    suspend fun clearSuppliers()

    @Insert
    suspend fun insertSuppliers(suppliers: List<Supplier>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSupplier(supplier: Supplier)

    @Query("SELECT * FROM purchases ORDER BY rowid DESC LIMIT :limit")
    suspend fun getPurchases(limit: Int = 500): List<PurchaseRecord>

    @Query("SELECT * FROM purchases ORDER BY rowid DESC")
    suspend fun getAllPurchases(): List<PurchaseRecord>

    @Query("DELETE FROM purchases")
    suspend fun clearPurchases()

    @Insert
    suspend fun insertPurchases(purchases: List<PurchaseRecord>)

    @Query("SELECT * FROM purchase_lines WHERE purchaseId = :purchaseId ORDER BY rowid")
    suspend fun getPurchaseLines(purchaseId: String): List<PurchaseLineRecord>

    @Query("SELECT * FROM purchase_lines ORDER BY rowid")
    suspend fun getAllPurchaseLines(): List<PurchaseLineRecord>

    @Query("DELETE FROM purchase_lines")
    suspend fun clearPurchaseLines()

    @Insert
    suspend fun insertPurchase(purchase: PurchaseRecord)

    @Insert
    suspend fun insertPurchaseLines(lines: List<PurchaseLineRecord>)
}

@Database(
    entities = [Item::class, StoreSettings::class, LogRecord::class, StockMovement::class, Supplier::class, PurchaseRecord::class, PurchaseLineRecord::class],
    version = 3,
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

private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS suppliers (supplierId TEXT NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL, notes TEXT NOT NULL, createdAt TEXT NOT NULL, PRIMARY KEY(supplierId))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_suppliers_name ON suppliers(name)")
        db.execSQL("CREATE TABLE IF NOT EXISTS purchases (purchaseId TEXT NOT NULL, supplierId TEXT, supplierName TEXT NOT NULL, invoiceNumber TEXT NOT NULL, totalAmount INTEGER NOT NULL, createdAt TEXT NOT NULL, note TEXT NOT NULL, PRIMARY KEY(purchaseId))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_purchases_createdAt ON purchases(createdAt)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_purchases_supplierId ON purchases(supplierId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS purchase_lines (lineId TEXT NOT NULL, purchaseId TEXT NOT NULL, itemId TEXT NOT NULL, sku TEXT NOT NULL, itemName TEXT NOT NULL, quantity INTEGER NOT NULL, unitCost INTEGER NOT NULL, lineTotal INTEGER NOT NULL, PRIMARY KEY(lineId), FOREIGN KEY(purchaseId) REFERENCES purchases(purchaseId) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_lines_purchaseId ON purchase_lines(purchaseId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_lines_itemId ON purchase_lines(itemId)")
    }
}

class RoomStore internal constructor(
    private val database: StokyDatabase,
    private val legacyStore: Store?,
) {
    constructor(context: Context) : this(
        Room.databaseBuilder(context.applicationContext, StokyDatabase::class.java, "stoky-room.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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

    suspend fun allStockMovements(): List<StockMovement> = database.stokyDao().getAllStockMovements()

    suspend fun suppliers(): List<Supplier> = database.stokyDao().getSuppliers()

    suspend fun purchases(limit: Int = 500): List<PurchaseRecord> =
        database.stokyDao().getPurchases(limit.coerceIn(1, 5000))

    suspend fun allPurchases(): List<PurchaseRecord> = database.stokyDao().getAllPurchases()

    suspend fun allPurchaseLines(): List<PurchaseLineRecord> = database.stokyDao().getAllPurchaseLines()

    suspend fun purchaseLines(purchaseId: String): List<PurchaseLineRecord> =
        database.stokyDao().getPurchaseLines(purchaseId)

    suspend fun saveSupplier(supplier: Supplier) {
        database.withTransaction { database.stokyDao().insertSupplier(supplier) }
    }

    /** Simpan stok, ledger, pemasok dan rincian pembelian dalam satu transaksi SQLite. */
    suspend fun savePurchase(
        data: Data,
        purchase: PurchaseRecord,
        lines: List<PurchaseLineRecord>,
        supplier: Supplier?,
    ) {
        require(lines.isNotEmpty()) { "Pembelian harus memiliki minimal satu barang." }
        require(lines.all { it.purchaseId == purchase.purchaseId }) { "Referensi detail pembelian tidak cocok." }
        require(lines.all { it.quantity > 0 && it.unitCost >= 0 && it.lineTotal == Math.multiplyExact(it.quantity, it.unitCost) }) {
            "Rincian pembelian tidak valid."
        }
        require(lines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) } == purchase.totalAmount) {
            "Total pembelian tidak cocok dengan rincian."
        }
        database.withTransaction {
            val dao = database.stokyDao()
            if (supplier != null) dao.insertSupplier(supplier)
            writeSnapshot(dao, data, recordMovements = true, referenceId = purchase.purchaseId)
            dao.insertPurchase(purchase)
            dao.insertPurchaseLines(lines)
        }
    }

    /** Restore ekstensi backup native: ganti catatan pembelian/pemasok/ledger secara atomik. */
    suspend fun restoreNativeBackup(data: Data, extension: NativeBackupExtension) {
        require(extension.version == 1) { "Versi ekstensi backup native tidak didukung." }
        require(extension.suppliers.map { it.supplierId }.distinct().size == extension.suppliers.size) {
            "Backup memiliki ID pemasok duplikat."
        }
        require(extension.purchases.map { it.purchaseId }.distinct().size == extension.purchases.size) {
            "Backup memiliki ID pembelian duplikat."
        }
        require(extension.purchaseLines.map { it.lineId }.distinct().size == extension.purchaseLines.size) {
            "Backup memiliki ID rincian pembelian duplikat."
        }
        require(extension.stockMovements.map { it.movementId }.distinct().size == extension.stockMovements.size) {
            "Backup memiliki ID ledger duplikat."
        }
        val purchaseIds = extension.purchases.map { it.purchaseId }.toSet()
        val supplierIds = extension.suppliers.map { it.supplierId }.toSet()
        require(extension.purchases.all { it.supplierId == null || it.supplierId in supplierIds }) {
            "Backup memiliki pembelian dengan pemasok yang tidak ditemukan."
        }
        require(extension.purchaseLines.all { it.purchaseId in purchaseIds }) {
            "Backup memiliki rincian tanpa transaksi pembelian."
        }
        require(extension.purchaseLines.all {
            it.quantity > 0 && it.unitCost >= 0 && it.lineTotal == Math.multiplyExact(it.quantity, it.unitCost)
        }) { "Backup memiliki rincian pembelian tidak valid." }
        val linesByPurchase = extension.purchaseLines.groupBy { it.purchaseId }
        require(extension.purchases.all { purchase ->
            val lines = linesByPurchase[purchase.purchaseId].orEmpty()
            lines.isNotEmpty() && lines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) } == purchase.totalAmount
        }) { "Total pembelian di backup tidak cocok dengan rincian." }
        require(extension.stockMovements.all {
            it.quantityBefore >= 0 && it.quantityAfter >= 0 && it.unitPrice >= 0 &&
                Math.addExact(it.quantityBefore, it.quantityDelta) == it.quantityAfter
        }) { "Backup memiliki ledger stok tidak valid." }
        database.withTransaction {
            val dao = database.stokyDao()
            writeSnapshot(dao, data, recordMovements = false)
            dao.clearPurchaseLines()
            dao.clearPurchases()
            dao.clearSuppliers()
            dao.clearStockMovements()
            if (extension.suppliers.isNotEmpty()) dao.insertSuppliers(extension.suppliers)
            if (extension.purchases.isNotEmpty()) dao.insertPurchases(extension.purchases)
            if (extension.purchaseLines.isNotEmpty()) dao.insertPurchaseLines(extension.purchaseLines)
            if (extension.stockMovements.isNotEmpty()) dao.insertAllStockMovements(extension.stockMovements)
        }
    }

    /** Seluruh tabel snapshot dan ledger ditulis dalam satu transaksi SQLite. */
    suspend fun save(data: Data) {
        database.withTransaction { writeSnapshot(database.stokyDao(), data, recordMovements = true) }
    }

    private suspend fun writeSnapshot(
        dao: StokyDao,
        data: Data,
        recordMovements: Boolean,
        referenceId: String = UUID.randomUUID().toString(),
    ) {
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
