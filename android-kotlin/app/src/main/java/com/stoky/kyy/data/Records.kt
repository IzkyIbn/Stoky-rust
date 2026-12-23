package com.stoky.kyy.data

import kotlinx.serialization.Serializable
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index
import androidx.room.ColumnInfo

@Serializable
data class Compatibility(val brand: String = "", val model: String = "", val code: String = "", val variant: String = "")

@Serializable
@Entity(tableName = "movements", indices = [Index("productId"), Index(value = ["requestId"], unique = true)])
data class Movement(
    @PrimaryKey val id: String, val productId: String, val sku: String, val productName: String,
    val type: String, val before: Long, val delta: Long, val after: Long,
    val unitPrice: Long, val unitCost: Long, val reference: String, val note: String,
    val timestamp: String, val requestId: String,
)

@Serializable
@Entity(tableName = "price_history", indices = [Index("productId")])
data class PriceEvent(@PrimaryKey val id: String, val productId: String, val oldCost: Long, val newCost: Long,
    val oldSell: Long, val newSell: Long, val source: String, val timestamp: String)

@Serializable
@Entity(tableName = "suppliers")
data class Supplier(@PrimaryKey val id: String, val name: String, val contact: String = "", val address: String = "",
    val notes: String = "", val active: Boolean = true,
    @ColumnInfo(defaultValue = "''") val phone: String = "",
    @ColumnInfo(defaultValue = "''") val email: String = "")

@Serializable
@Entity(tableName = "cargos")
data class Cargo(@PrimaryKey val id: String, val name: String, val supplierId: String = "", val reference: String = "",
    val sentAt: String = "", val receivedAt: String = "", val status: String = "Dibuat", val notes: String = "",
    @ColumnInfo(defaultValue = "0") val cost: Long = 0,
    @ColumnInfo(defaultValue = "''") val courier: String = "",
    @ColumnInfo(defaultValue = "''") val eta: String = "")

@Serializable
@Entity(tableName = "cargo_lines", primaryKeys = ["cargoId", "productId"])
data class CargoLine(val cargoId: String, val productId: String, val planned: Long, val received: Long = 0)

@Serializable
@Entity(tableName = "purchases", indices = [Index(value = ["supplierId", "invoice"], unique = true)])
data class Purchase(@PrimaryKey val id: String, val supplierId: String, val invoice: String, val date: String,
    val cargoId: String = "", val discount: Long = 0, val tax: Long = 0, val shipping: Long = 0,
    val fees: Long = 0, val total: Long = 0, val payment: String = "Belum dibayar", val notes: String = "",
    @ColumnInfo(defaultValue = "0") val paidAmount: Long = 0,
    @ColumnInfo(defaultValue = "'Diterima penuh'") val status: String = "Diterima penuh")

@Serializable
@Entity(tableName = "purchase_lines", primaryKeys = ["purchaseId", "productId"])
data class PurchaseLine(val purchaseId: String, val productId: String, val qty: Long, val unitCost: Long)

@Serializable
@Entity(tableName = "service_jobs")
data class ServiceJob(@PrimaryKey val id: String, val customer: String, val phone: String, val brand: String,
    val model: String, val complaint: String, val technician: String, val status: String,
    val fee: Long, val createdAt: String, val notes: String = "", @ColumnInfo(defaultValue = "''") val deviceCondition: String = "",
    @ColumnInfo(defaultValue = "0") val estimatedCost: Long = 0,
    @ColumnInfo(defaultValue = "0") val warrantyDays: Int = 0,
    @ColumnInfo(defaultValue = "'Belum dibayar'") val paymentStatus: String = "Belum dibayar")

@Serializable
@Entity(tableName = "returns")
data class ReturnRecord(@PrimaryKey val id: String, val movementId: String, val productId: String, val qty: Long,
    val reason: String, val condition: String, val timestamp: String)

@Serializable
@Entity(tableName = "count_sessions")
data class CountSession(@PrimaryKey val id: String, val scope: String, val createdAt: String, val status: String = "Draft")

@Serializable
@Entity(tableName = "count_lines", primaryKeys = ["sessionId", "productId"])
data class CountLine(val sessionId: String, val productId: String, val expected: Long,
    val actual: Long? = null, val unitCost: Long = 0,
    @ColumnInfo(defaultValue = "''") val note: String = "")

@Serializable
@Entity(tableName = "sales", indices = [Index("date"), Index("status")])
data class SaleRecord(
    @PrimaryKey val id: String, val date: String, val customerId: String = "",
    val subtotal: Long, val itemDiscount: Long = 0, val txDiscount: Long = 0,
    val tax: Long = 0, val total: Long, val paymentMethod: String = "Tunai",
    val cashReceived: Long = 0, val changeAmount: Long = 0,
    val status: String = "Selesai", val note: String = "",
    val voidReason: String = "", val voidedAt: String = "",
)

@Serializable
@Entity(tableName = "supplier_aliases", primaryKeys = ["supplierId", "alias"])
data class SupplierAlias(val supplierId: String, val alias: String, val productId: String)

@Serializable
@Entity(tableName = "parties")
data class Party(@PrimaryKey val id: String, val kind: String, val name: String, val phone: String = "",
    val address: String = "", val status: String = "Aktif", val notes: String = "")

@Serializable
@Entity(tableName = "party_links", primaryKeys = ["type", "reference", "partyId"], indices = [Index("partyId")])
data class PartyLink(val type: String, val reference: String, val partyId: String)

@Serializable
@Entity(tableName = "expenses")
data class Expense(@PrimaryKey val id: String, val date: String, val category: String, val amount: Long, val notes: String = "")
