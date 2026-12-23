package com.stoky.kyy.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "categories")
data class CategoryRow(@PrimaryKey val name: String)

@Entity(tableName = "products", indices = [Index(value = ["skuKey"], unique = true), Index(value = ["barcodeKey"], unique = true), Index("category")],
    foreignKeys = [ForeignKey(entity = CategoryRow::class, parentColumns = ["name"], childColumns = ["category"])])
data class ProductRow(
    @PrimaryKey val id: String, val sku: String, val skuKey: String, val name: String, val category: String,
    val phoneBrand: String, val partBrand: String, val brand: String, val qty: Long, val minQty: Long, val safeQty: Long,
    val buyPrice: Long, val sellPrice: Long, val notes: String, val barcode: String, val barcodeKey: String?,
    val quality: String, val variant: String, val location: String, val active: Boolean,
    val createdAt: String, val updatedAt: String, val supplierId: String = "",
)

@Entity(tableName = "compatibility", primaryKeys = ["productId", "brand", "model", "code", "variant"],
    foreignKeys = [ForeignKey(entity = ProductRow::class, parentColumns = ["id"], childColumns = ["productId"])])
data class CompatibilityRow(val productId: String, val brand: String, val model: String, val code: String, val variant: String)

@Entity(tableName = "app_config")
data class ConfigRow(@PrimaryKey val id: Int = 0, val storeName: String = "Toko Sparepart", val low: Int = 3, val safe: Int = 6)

fun Item.row() = ProductRow(id, sku, sku.trim().uppercase(), name, category, phoneBrand, partBrand, brand, qty, minQty,
    safeQty, buyPrice, sellPrice, notes, barcode, barcode.trim().uppercase().ifEmpty { null }, quality, variant, location, active, createdAt, updatedAt, supplierId)
fun ProductRow.item(compat: List<CompatibilityRow>) = Item(id, sku, name, category, phoneBrand, partBrand, brand, qty, minQty,
    safeQty, buyPrice, sellPrice, notes, barcode, quality, variant, location, active, createdAt, updatedAt,
    compat.map { Compatibility(it.brand, it.model, it.code, it.variant) }, supplierId)

@Dao
interface StokyDao {
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE") suspend fun products(): List<ProductRow>
    @Query("SELECT * FROM products WHERE id = :id") suspend fun product(id: String): ProductRow?
    @Query("SELECT * FROM products WHERE skuKey = :key") suspend fun sku(key: String): ProductRow?
    @Query("SELECT * FROM products WHERE barcodeKey = :key") suspend fun barcode(key: String): ProductRow?
    @Query("SELECT * FROM compatibility") suspend fun compatibility(): List<CompatibilityRow>
    @Query("DELETE FROM compatibility WHERE productId = :id") suspend fun clearCompatibility(id: String)
    @Query("SELECT * FROM categories ORDER BY name") suspend fun categories(): List<CategoryRow>
    @Query("DELETE FROM categories WHERE name = :name") suspend fun deleteCategory(name: String)
    @Query("SELECT * FROM app_config WHERE id = 0") suspend fun config(): ConfigRow?
    @Query("SELECT * FROM movements ORDER BY timestamp DESC, id DESC") suspend fun movements(): List<Movement>
    @Query("SELECT * FROM movements WHERE requestId = :id") suspend fun request(id: String): Movement?
    @Query("SELECT * FROM movements WHERE id = :id") suspend fun movement(id: String): Movement?
    @Query("SELECT * FROM price_history ORDER BY timestamp DESC") suspend fun prices(): List<PriceEvent>
    @Query("SELECT * FROM activity_logs ORDER BY ts DESC") suspend fun logs(): List<LogEntry>
    @Query("SELECT * FROM suppliers") suspend fun suppliers(): List<Supplier>
    @Query("SELECT * FROM cargos") suspend fun cargos(): List<Cargo>
    @Query("SELECT * FROM cargo_lines") suspend fun cargoLines(): List<CargoLine>
    @Query("SELECT * FROM purchases") suspend fun purchases(): List<Purchase>
    @Query("SELECT * FROM purchase_lines") suspend fun purchaseLines(): List<PurchaseLine>
    @Query("SELECT * FROM service_jobs") suspend fun jobs(): List<ServiceJob>
    @Query("SELECT * FROM returns") suspend fun returns(): List<ReturnRecord>
    @Query("SELECT * FROM returns WHERE movementId = :id") suspend fun snapshotReturnsFor(id: String): List<ReturnRecord>
    @Query("SELECT * FROM count_sessions") suspend fun counts(): List<CountSession>
    @Query("SELECT * FROM count_lines") suspend fun countLines(): List<CountLine>
    @Query("SELECT * FROM supplier_aliases") suspend fun aliases(): List<SupplierAlias>
    @Query("SELECT * FROM parties ORDER BY name") suspend fun parties(): List<Party>
    @Query("SELECT * FROM party_links") suspend fun partyLinks(): List<PartyLink>
    @Query("SELECT * FROM expenses ORDER BY date DESC") suspend fun expenses(): List<Expense>
    @Query("SELECT * FROM sales ORDER BY date DESC") suspend fun sales(): List<SaleRecord>
    @Query("SELECT * FROM sales WHERE id = :id") suspend fun sale(id: String): SaleRecord?
    @Upsert suspend fun sale(row: SaleRecord)
    @Upsert suspend fun party(row: Party)
    @Insert suspend fun partyLink(row: PartyLink)
    @Insert suspend fun expense(row: Expense)
    @Upsert suspend fun product(row: ProductRow)
    @Insert suspend fun compatibility(rows: List<CompatibilityRow>)
    @Upsert suspend fun categories(rows: List<CategoryRow>)
    @Upsert suspend fun config(row: ConfigRow)
    @Insert suspend fun movement(row: Movement)
    @Insert suspend fun price(row: PriceEvent)
    @Insert suspend fun log(row: LogEntry)
    @Upsert suspend fun supplier(row: Supplier)
    @Upsert suspend fun cargo(row: Cargo)
    @Upsert suspend fun cargoLine(row: CargoLine)
    @Insert suspend fun purchase(row: Purchase)
    @Upsert suspend fun upsertPurchase(row: Purchase)
    @Insert suspend fun purchaseLines(rows: List<PurchaseLine>)
    @Upsert suspend fun job(row: ServiceJob)
    @Insert suspend fun returned(row: ReturnRecord)
    @Upsert suspend fun count(row: CountSession)
    @Upsert suspend fun countLines(rows: List<CountLine>)
    @Upsert suspend fun alias(row: SupplierAlias)
}

@Database(entities = [CategoryRow::class, ProductRow::class, CompatibilityRow::class, ConfigRow::class,
    Movement::class, PriceEvent::class, LogEntry::class, Supplier::class, Cargo::class, CargoLine::class,
    Purchase::class, PurchaseLine::class, ServiceJob::class, ReturnRecord::class, CountSession::class,
    CountLine::class, SupplierAlias::class, Party::class, PartyLink::class, Expense::class, SaleRecord::class], version = 4, exportSchema = true)
abstract class StokyDatabase : RoomDatabase() {
    abstract fun dao(): StokyDao
    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cargos ADD COLUMN cost INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE service_jobs ADD COLUMN deviceCondition TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS parties (id TEXT NOT NULL, kind TEXT NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL, status TEXT NOT NULL, notes TEXT NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS party_links (type TEXT NOT NULL, reference TEXT NOT NULL, partyId TEXT NOT NULL, PRIMARY KEY(type, reference, partyId))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_party_links_partyId ON party_links (partyId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS expenses (id TEXT NOT NULL, date TEXT NOT NULL, category TEXT NOT NULL, amount INTEGER NOT NULL, notes TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE suppliers ADD COLUMN phone TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE suppliers ADD COLUMN email TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cargos ADD COLUMN courier TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cargos ADD COLUMN eta TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE purchases ADD COLUMN paidAmount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE purchases ADD COLUMN status TEXT NOT NULL DEFAULT 'Diterima penuh'")
                db.execSQL("UPDATE purchases SET paidAmount = total WHERE payment = 'Lunas'")
                db.execSQL("ALTER TABLE service_jobs ADD COLUMN estimatedCost INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE service_jobs ADD COLUMN warrantyDays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE service_jobs ADD COLUMN paymentStatus TEXT NOT NULL DEFAULT 'Belum dibayar'")
                db.execSQL("ALTER TABLE count_lines ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                db.execSQL("""CREATE TABLE IF NOT EXISTS sales (
                    id TEXT NOT NULL, date TEXT NOT NULL, customerId TEXT NOT NULL,
                    subtotal INTEGER NOT NULL, itemDiscount INTEGER NOT NULL, txDiscount INTEGER NOT NULL,
                    tax INTEGER NOT NULL, total INTEGER NOT NULL, paymentMethod TEXT NOT NULL,
                    cashReceived INTEGER NOT NULL, changeAmount INTEGER NOT NULL,
                    status TEXT NOT NULL, note TEXT NOT NULL, voidReason TEXT NOT NULL, voidedAt TEXT NOT NULL,
                    PRIMARY KEY(id))""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sales_date ON sales (date)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sales_status ON sales (status)")
            }
        }
    }
}
