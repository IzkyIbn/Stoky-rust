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

@Entity(
    tableName = "recovery_journal",
    indices = [Index(value = ["operationId"], unique = true), Index("status"), Index("createdAt")],
)
@Serializable
data class RecoveryJournalEntry(
    @PrimaryKey val journalId: String,
    val operationId: String,
    val operationType: String,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val summary: String,
    val errorMessage: String = "",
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

@Entity(tableName = "sales", indices = [Index("createdAt"), Index(value = ["receiptNumber"], unique = true)])
@Serializable
data class SaleRecord(
    @PrimaryKey val saleId: String,
    val receiptNumber: String,
    val customerName: String,
    val subtotal: Long,
    val discount: Long,
    val totalAmount: Long,
    val paymentMethod: String,
    val paidAmount: Long,
    val changeAmount: Long,
    val createdAt: String,
    val note: String = "",
)

@Entity(tableName = "sale_lines", foreignKeys = [ForeignKey(entity = SaleRecord::class, parentColumns = ["saleId"], childColumns = ["saleId"], onDelete = ForeignKey.CASCADE)], indices = [Index("saleId"), Index("itemId")])
@Serializable
data class SaleLineRecord(
    @PrimaryKey val lineId: String,
    val saleId: String,
    val itemId: String,
    val sku: String,
    val itemName: String,
    val quantity: Long,
    val unitPrice: Long,
    val lineTotal: Long,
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
@Entity(tableName = "service_jobs", indices = [Index(value = ["ticketNumber"], unique = true), Index("customerPhone"), Index("status"), Index("receivedAt")])
@Serializable
data class ServiceJob(
    @PrimaryKey val jobId: String,
    val ticketNumber: String,
    val customerName: String,
    val customerPhone: String,
    val deviceBrand: String,
    val deviceModel: String,
    val issueDescription: String,
    val diagnosis: String = "",
    val status: String = "RECEIVED",
    val technicianName: String = "",
    val estimatedCost: Long = 0,
    val finalCost: Long = 0,
    val receivedAt: String,
    val updatedAt: String,
    val notes: String = "",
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
    suspend fun insertSupplier(supplier: Supplier): Long

    @Query("SELECT * FROM suppliers WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun getSupplierByName(name: String): Supplier?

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

    @Query("SELECT * FROM sales ORDER BY rowid DESC LIMIT :limit")
    suspend fun getSales(limit: Int = 500): List<SaleRecord>
    @Query("SELECT * FROM sales ORDER BY rowid DESC")
    suspend fun getAllSales(): List<SaleRecord>
    @Query("SELECT * FROM sale_lines ORDER BY rowid")
    suspend fun getAllSaleLines(): List<SaleLineRecord>
    @Query("SELECT * FROM sale_lines WHERE saleId = :saleId ORDER BY rowid")
    suspend fun getSaleLines(saleId: String): List<SaleLineRecord>
    @Insert suspend fun insertSale(sale: SaleRecord)
    @Insert suspend fun insertSales(sales: List<SaleRecord>)
    @Insert suspend fun insertSaleLines(lines: List<SaleLineRecord>)
    @Query("DELETE FROM sale_lines") suspend fun clearSaleLines()
    @Query("DELETE FROM sales") suspend fun clearSales()

    @Query("SELECT * FROM service_jobs ORDER BY rowid DESC")
    suspend fun getServiceJobs(): List<ServiceJob>

    @Insert
    suspend fun insertServiceJob(job: ServiceJob)

    @androidx.room.Update
    suspend fun updateServiceJob(job: ServiceJob): Int

    @Query("DELETE FROM service_jobs")
    suspend fun clearServiceJobs()

    @Insert
    suspend fun insertServiceJobs(jobs: List<ServiceJob>)

    @Query("SELECT * FROM recovery_journal WHERE operationId = :operationId LIMIT 1")
    suspend fun getJournalEntry(operationId: String): RecoveryJournalEntry?

    @Insert
    suspend fun insertJournalEntry(entry: RecoveryJournalEntry)

    @Query("UPDATE recovery_journal SET status = :status, updatedAt = :updatedAt, errorMessage = :errorMessage WHERE operationId = :operationId")
    suspend fun updateJournalStatus(operationId: String, status: String, updatedAt: String, errorMessage: String)

    @Query("SELECT * FROM recovery_journal WHERE status = 'PREPARED' ORDER BY rowid")
    suspend fun getPendingJournalEntries(): List<RecoveryJournalEntry>

    @Query("SELECT * FROM recovery_journal ORDER BY rowid DESC LIMIT :limit")
    suspend fun getJournalEntries(limit: Int = 200): List<RecoveryJournalEntry>
}

@Database(
    entities = [Item::class, StoreSettings::class, LogRecord::class, StockMovement::class, Supplier::class, PurchaseRecord::class, PurchaseLineRecord::class, SaleRecord::class, SaleLineRecord::class, ServiceJob::class, RecoveryJournalEntry::class],
    version = 6,
    exportSchema = true,
)
abstract class StokyDatabase : RoomDatabase() {
    abstract fun stokyDao(): StokyDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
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

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS recovery_journal (journalId TEXT NOT NULL, operationId TEXT NOT NULL, operationType TEXT NOT NULL, status TEXT NOT NULL, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL, summary TEXT NOT NULL, errorMessage TEXT NOT NULL, PRIMARY KEY(journalId))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_recovery_journal_operationId ON recovery_journal(operationId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recovery_journal_status ON recovery_journal(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recovery_journal_createdAt ON recovery_journal(createdAt)")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS service_jobs (jobId TEXT NOT NULL, ticketNumber TEXT NOT NULL, customerName TEXT NOT NULL, customerPhone TEXT NOT NULL, deviceBrand TEXT NOT NULL, deviceModel TEXT NOT NULL, issueDescription TEXT NOT NULL, diagnosis TEXT NOT NULL, status TEXT NOT NULL, technicianName TEXT NOT NULL, estimatedCost INTEGER NOT NULL, finalCost INTEGER NOT NULL, receivedAt TEXT NOT NULL, updatedAt TEXT NOT NULL, notes TEXT NOT NULL, PRIMARY KEY(jobId))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_service_jobs_ticketNumber ON service_jobs(ticketNumber)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_service_jobs_customerPhone ON service_jobs(customerPhone)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_service_jobs_status ON service_jobs(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_service_jobs_receivedAt ON service_jobs(receivedAt)")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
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

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS sales (saleId TEXT NOT NULL, receiptNumber TEXT NOT NULL, customerName TEXT NOT NULL, subtotal INTEGER NOT NULL, discount INTEGER NOT NULL, totalAmount INTEGER NOT NULL, paymentMethod TEXT NOT NULL, paidAmount INTEGER NOT NULL, changeAmount INTEGER NOT NULL, createdAt TEXT NOT NULL, note TEXT NOT NULL, PRIMARY KEY(saleId))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sales_createdAt ON sales(createdAt)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sales_receiptNumber ON sales(receiptNumber)")
        db.execSQL("CREATE TABLE IF NOT EXISTS sale_lines (lineId TEXT NOT NULL, saleId TEXT NOT NULL, itemId TEXT NOT NULL, sku TEXT NOT NULL, itemName TEXT NOT NULL, quantity INTEGER NOT NULL, unitPrice INTEGER NOT NULL, lineTotal INTEGER NOT NULL, PRIMARY KEY(lineId), FOREIGN KEY(saleId) REFERENCES sales(saleId) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_lines_saleId ON sale_lines(saleId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_lines_itemId ON sale_lines(itemId)")
    }
}

class RoomStore internal constructor(
    private val database: StokyDatabase,
    private val legacyStore: Store?,
) {
    constructor(context: Context) : this(
        Room.databaseBuilder(context.applicationContext, StokyDatabase::class.java, "stoky-room.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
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
        recoverPendingOperations()
        return readSnapshot() ?: Data()
    }

    private suspend fun prepareJournal(operationId: String, operationType: String, summary: String): Boolean {
        require(operationId.isNotBlank()) { "ID operasi wajib diisi." }
        val dao = database.stokyDao()
        val existing = dao.getJournalEntry(operationId)
        if (existing != null) {
            if (existing.status == "COMMITTED") return false
            throw IllegalStateException("Operasi $operationId sudah tercatat dengan status ${existing.status}; gunakan ID operasi baru.")
        }
        val now = System.currentTimeMillis().toString()
        dao.insertJournalEntry(
            RecoveryJournalEntry(
                journalId = UUID.randomUUID().toString(),
                operationId = operationId,
                operationType = operationType,
                status = "PREPARED",
                createdAt = now,
                updatedAt = now,
                summary = summary,
            ),
        )
        return true
    }

    private suspend fun markJournalFailed(operationId: String, error: Throwable) {
        val now = System.currentTimeMillis().toString()
        runCatching {
            database.withTransaction {
                database.stokyDao().updateJournalStatus(
                    operationId, "FAILED", now, error.message ?: "Operasi gagal sebelum commit.",
                )
            }
        }
    }

    suspend fun recoverPendingOperations(): List<RecoveryJournalEntry> {
        val dao = database.stokyDao()
        val pending = dao.getPendingJournalEntries()
        if (pending.isEmpty()) return emptyList()
        val now = System.currentTimeMillis().toString()
        val reason = "Aplikasi berhenti sebelum transaksi commit; perubahan data tidak diterapkan sebagian."
        database.withTransaction {
            pending.forEach { dao.updateJournalStatus(it.operationId, "INTERRUPTED", now, reason) }
        }
        return pending.map { it.copy(status = "INTERRUPTED", updatedAt = now, errorMessage = reason) }
    }

    suspend fun journalEntries(limit: Int = 200): List<RecoveryJournalEntry> =
        database.stokyDao().getJournalEntries(limit.coerceIn(1, 1000))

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

    suspend fun sales(limit: Int = 500): List<SaleRecord> = database.stokyDao().getSales(limit.coerceIn(1, 5000))
    suspend fun allSales(): List<SaleRecord> = database.stokyDao().getAllSales()
    suspend fun allSaleLines(): List<SaleLineRecord> = database.stokyDao().getAllSaleLines()
    suspend fun saleLines(saleId: String): List<SaleLineRecord> = database.stokyDao().getSaleLines(saleId)

    suspend fun serviceJobs(): List<ServiceJob> = database.stokyDao().getServiceJobs()

    suspend fun saveServiceJob(job: ServiceJob) {
        validateServiceJob(job)
        if (!prepareJournal(job.jobId, "SERVICE_CREATE", "Buat tiket ${job.ticketNumber}")) return
        try {
            database.withTransaction {
                val dao = database.stokyDao()
                dao.insertServiceJob(job)
                dao.updateJournalStatus(job.jobId, "COMMITTED", System.currentTimeMillis().toString(), "")
            }
        } catch (e: Exception) {
            markJournalFailed(job.jobId, e)
            throw e
        }
    }

    suspend fun updateServiceJob(job: ServiceJob) {
        validateServiceJob(job)
        val operationId = "SERVICE-UPDATE:${job.jobId}:${job.updatedAt}"
        if (!prepareJournal(operationId, "SERVICE_UPDATE", "Ubah tiket ${job.ticketNumber}")) return
        try {
            database.withTransaction {
                val dao = database.stokyDao()
                check(dao.updateServiceJob(job) == 1) { "Tiket servis tidak ditemukan." }
                dao.updateJournalStatus(operationId, "COMMITTED", System.currentTimeMillis().toString(), "")
            }
        } catch (e: Exception) {
            markJournalFailed(operationId, e)
            throw e
        }
    }

    suspend fun saveSupplier(supplier: Supplier) {
        require(supplier.name.isNotBlank()) { "Nama pemasok wajib diisi." }
        if (!prepareJournal(supplier.supplierId, "SUPPLIER_CREATE", "Tambah pemasok ${supplier.name}")) return
        try {
            database.withTransaction {
                val dao = database.stokyDao()
                require(dao.getSupplierByName(supplier.name) == null) { "Pemasok dengan nama itu sudah ada." }
                check(dao.insertSupplier(supplier) != -1L) { "Pemasok tidak berhasil disimpan." }
                dao.updateJournalStatus(supplier.supplierId, "COMMITTED", System.currentTimeMillis().toString(), "")
            }
        } catch (e: Exception) {
            markJournalFailed(supplier.supplierId, e)
            throw e
        }
    }

    /** Simpan stok, ledger, pemasok dan rincian pembelian dalam satu transaksi SQLite. */
    suspend fun savePurchase(
        data: Data,
        purchase: PurchaseRecord,
        lines: List<PurchaseLineRecord>,
        supplier: Supplier?,
    ) {
        require(purchase.purchaseId.isNotBlank() && purchase.totalAmount >= 0) {
            "Identitas atau total pembelian tidak valid."
        }
        require(lines.isNotEmpty()) { "Pembelian harus memiliki minimal satu barang." }
        require(lines.map { it.lineId }.distinct().size == lines.size) { "ID rincian pembelian duplikat." }
        require(lines.all { it.purchaseId == purchase.purchaseId }) { "Referensi detail pembelian tidak cocok." }
        require(lines.all {
            it.quantity > 0 && it.unitCost >= 0 &&
                it.lineTotal == Math.multiplyExact(it.quantity, it.unitCost)
        }) { "Rincian pembelian tidak valid." }
        require(lines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) } == purchase.totalAmount) {
            "Total pembelian tidak cocok dengan rincian."
        }
        if (!prepareJournal(
                purchase.purchaseId,
                "PURCHASE_RECEIVE",
                "Terima pembelian ${purchase.invoiceNumber.ifBlank { purchase.purchaseId }}",
            )
        ) return

        try {
            database.withTransaction {
                val dao = database.stokyDao()
                if (purchase.invoiceNumber.isNotBlank()) {
                    val duplicateInvoice = dao.getAllPurchases().any {
                        it.invoiceNumber.equals(purchase.invoiceNumber.trim(), ignoreCase = true) &&
                            it.supplierName.equals(purchase.supplierName.trim(), ignoreCase = true)
                    }
                    require(!duplicateInvoice) {
                        "Nomor faktur ${purchase.invoiceNumber} sudah pernah dicatat untuk pemasok ${purchase.supplierName}."
                    }
                }
                val before = dao.getItems().associateBy { it.id }
                val after = data.items.associateBy { it.id }
                require(after.size == data.items.size && after.keys.containsAll(before.keys)) {
                    "Pembelian tidak boleh menghapus atau menduplikasi barang."
                }
                val receivedByItem = lines.groupBy { it.itemId }.mapValues { (_, rows) ->
                    rows.fold(0L) { total, row -> Math.addExact(total, row.quantity) }
                }
                require(lines.all { line ->
                    val item = after[line.itemId]
                    item != null && item.sku == line.sku && item.name == line.itemName && item.buyPrice == line.unitCost
                }) { "Rincian pembelian mengacu ke barang yang tidak cocok." }
                require(after.all { (id, item) ->
                    val oldQty = before[id]?.qty ?: 0L
                    Math.subtractExact(item.qty, oldQty) == (receivedByItem[id] ?: 0L)
                }) { "Perubahan stok tidak cocok dengan jumlah penerimaan pembelian." }

                if (supplier != null) {
                    require(supplier.supplierId == purchase.supplierId && supplier.name == purchase.supplierName) {
                        "Data pemasok tidak cocok dengan transaksi pembelian."
                    }
                    require(dao.getSupplierByName(supplier.name) == null) {
                        "Pemasok dengan nama itu sudah ada."
                    }
                    check(dao.insertSupplier(supplier) != -1L) { "Pemasok tidak berhasil disimpan." }
                }
                if (purchase.supplierId != null) {
                    val storedSupplier = dao.getSuppliers().firstOrNull { it.supplierId == purchase.supplierId }
                    require(storedSupplier != null || supplier?.supplierId == purchase.supplierId) {
                        "Pemasok pembelian tidak ditemukan."
                    }
                }

                writeSnapshot(dao, data, recordMovements = true, referenceId = purchase.purchaseId)
                dao.insertPurchase(purchase)
                dao.insertPurchaseLines(lines)
                dao.updateJournalStatus(
                    purchase.purchaseId, "COMMITTED", System.currentTimeMillis().toString(), "",
                )
            }
        } catch (e: Exception) {
            markJournalFailed(purchase.purchaseId, e)
            throw e
        }
    }

    /** Simpan penjualan, rincian, perubahan stok, ledger, dan jurnal secara atomik. */
    suspend fun saveSale(data: Data, sale: SaleRecord, lines: List<SaleLineRecord>) {
        require(sale.saleId.isNotBlank() && sale.receiptNumber.isNotBlank()) { "ID dan nomor struk wajib diisi." }
        require(sale.discount >= 0 && sale.subtotal >= 0 && sale.totalAmount >= 0 && sale.paidAmount >= 0 && sale.changeAmount >= 0) { "Nilai pembayaran tidak valid." }
        require(sale.totalAmount == Math.subtractExact(sale.subtotal, sale.discount)) { "Total penjualan tidak cocok dengan subtotal dan diskon." }
        require(sale.paidAmount >= sale.totalAmount && sale.changeAmount == Math.subtractExact(sale.paidAmount, sale.totalAmount)) { "Pembayaran belum mencukupi atau kembalian tidak cocok." }
        require(sale.paymentMethod in setOf("CASH", "TRANSFER", "QRIS", "CARD")) { "Metode pembayaran tidak dikenal." }
        require(sale.paymentMethod == "CASH" || sale.changeAmount == 0L) { "Pembayaran non-tunai tidak boleh memiliki kembalian." }
        require(lines.isNotEmpty() && lines.map { it.lineId }.distinct().size == lines.size) { "Rincian penjualan kosong atau memiliki ID duplikat." }
        require(lines.all { it.saleId == sale.saleId && it.quantity > 0 && it.unitPrice >= 0 && it.lineTotal == Math.multiplyExact(it.quantity, it.unitPrice) }) { "Rincian penjualan tidak valid." }
        require(lines.fold(0L) { total, line -> Math.addExact(total, line.lineTotal) } == sale.subtotal) { "Subtotal tidak cocok dengan rincian penjualan." }
        if (!prepareJournal(sale.saleId, "SALE_CHECKOUT", "Penjualan " + sale.receiptNumber)) return
        try {
            database.withTransaction {
                val dao = database.stokyDao()
                val before = dao.getItems().associateBy { it.id }
                val after = data.items.associateBy { it.id }
                require(after.size == data.items.size && after.keys == before.keys) { "Penjualan tidak boleh menambah, menghapus, atau menduplikasi barang." }
                val sold = lines.groupBy { it.itemId }.mapValues { (_, rows) -> rows.fold(0L) { total, row -> Math.addExact(total, row.quantity) } }
                require(lines.all { line ->
                    val item = before[line.itemId]
                    item != null && item.sku == line.sku && item.name == line.itemName && item.sellPrice == line.unitPrice
                }) { "Rincian penjualan mengacu ke barang atau harga yang tidak cocok." }
                require(after.all { (id, item) -> Math.subtractExact(before.getValue(id).qty, item.qty) == (sold[id] ?: 0L) }) { "Perubahan stok tidak cocok dengan jumlah pada rincian penjualan." }
                require(dao.getAllSales().none { it.receiptNumber.equals(sale.receiptNumber, ignoreCase = true) }) { "Nomor struk " + sale.receiptNumber + " sudah digunakan." }
                writeSnapshot(dao, data, recordMovements = true, referenceId = sale.saleId)
                dao.insertSale(sale)
                dao.insertSaleLines(lines)
                dao.updateJournalStatus(sale.saleId, "COMMITTED", System.currentTimeMillis().toString(), "")
            }
        } catch (e: Exception) {
            markJournalFailed(sale.saleId, e)
            throw e
        }
    }

    /** Restore ekstensi backup native: ganti catatan pembelian/pemasok/ledger secara atomik. */
    suspend fun restoreNativeBackup(data: Data, extension: NativeBackupExtension) {
        validateNativeBackupExtension(extension)
        val operationId = "RESTORE-" + UUID.randomUUID().toString()
        if (!prepareJournal(operationId, "BACKUP_RESTORE", "Pulihkan backup native")) return
        try {
            database.withTransaction {
                val dao = database.stokyDao()
                writeSnapshot(dao, data, recordMovements = false)
                dao.clearPurchaseLines()
                dao.clearPurchases()
                dao.clearSuppliers()
                dao.clearStockMovements()
                if (extension.version >= 2) dao.clearServiceJobs()
                if (extension.version >= 3) { dao.clearSaleLines(); dao.clearSales() }
                if (extension.suppliers.isNotEmpty()) dao.insertSuppliers(extension.suppliers)
                if (extension.purchases.isNotEmpty()) dao.insertPurchases(extension.purchases.asReversed())
                if (extension.purchaseLines.isNotEmpty()) dao.insertPurchaseLines(extension.purchaseLines)
                if (extension.stockMovements.isNotEmpty()) dao.insertAllStockMovements(extension.stockMovements.asReversed())
                if (extension.version >= 2 && extension.serviceJobs.isNotEmpty()) dao.insertServiceJobs(extension.serviceJobs.asReversed())
                if (extension.version >= 3 && extension.sales.isNotEmpty()) dao.insertSales(extension.sales.asReversed())
                if (extension.version >= 3 && extension.saleLines.isNotEmpty()) dao.insertSaleLines(extension.saleLines)
                dao.updateJournalStatus(operationId, "COMMITTED", System.currentTimeMillis().toString(), "")
            }
        } catch (e: Exception) {
            markJournalFailed(operationId, e)
            throw e
        }
    }

    /** Seluruh tabel snapshot dan ledger ditulis dalam satu transaksi SQLite. */
    suspend fun save(data: Data, operationId: String = UUID.randomUUID().toString()) {
        if (!prepareJournal(operationId, "STOCK_SNAPSHOT", "Simpan snapshot inventaris")) return
        try {
            database.withTransaction {
                val dao = database.stokyDao()
                writeSnapshot(dao, data, recordMovements = true)
                dao.updateJournalStatus(operationId, "COMMITTED", System.currentTimeMillis().toString(), "")
            }
        } catch (e: Exception) {
            markJournalFailed(operationId, e)
            throw e
        }
    }

    private suspend fun writeSnapshot(
        dao: StokyDao,
        data: Data,
        recordMovements: Boolean,
        referenceId: String = UUID.randomUUID().toString(),
    ) {
        require(data.low >= 0 && data.safe > data.low) {
            "Pengaturan batas stok tidak valid."
        }
        require(data.items.map { it.id }.distinct().size == data.items.size) {
            "Data barang memiliki ID duplikat; snapshot ditolak agar tidak ada barang tertimpa."
        }
        require(data.items.all { it.id.isNotBlank() && it.sku.isNotBlank() && it.name.isNotBlank() }) {
            "Setiap barang harus memiliki ID, SKU, dan nama."
        }
        require(data.items.all { it.qty >= 0 && it.minQty >= 0 && it.safeQty > it.minQty && it.buyPrice >= 0 && it.sellPrice >= 0 }) {
            "Snapshot memiliki stok, batas stok, atau harga yang tidak valid."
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
