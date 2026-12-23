package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel

@Composable
fun HistoryScreen(vm: StokViewModel) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val movements = vm.stockMovements.filter {
        q.isEmpty() || listOf(it.itemName, it.sku, it.movementType, it.note, it.referenceId)
            .any { value -> value.contains(q, ignoreCase = true) }
    }
    val purchaseLinesById = remember(vm.purchaseLines) { vm.purchaseLines.groupBy { it.purchaseId } }
    val purchases = vm.purchases.filter {
        q.isEmpty() || listOf(it.supplierName, it.invoiceNumber, it.note, it.purchaseId)
            .any { value -> value.contains(q, ignoreCase = true) }
    }
    val saleLinesById = remember(vm.saleLines) { vm.saleLines.groupBy { it.saleId } }
    val sales = vm.sales.filter {
        q.isEmpty() || listOf(it.receiptNumber, it.customerName, it.paymentMethod, it.note, it.saleId)
            .any { value -> value.contains(q, ignoreCase = true) }
    }
    val logs = vm.data.logs.filter {
        q.isEmpty() || it.text.contains(q, ignoreCase = true) || it.kind.contains(q, ignoreCase = true)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            query,
            { query = it },
            Modifier.fillMaxWidth(),
            label = { Text("Cari riwayat") },
            singleLine = true,
        )
        LazyColumn(Modifier.weight(1f)) {
            item { Text("Pergerakan stok", style = MaterialTheme.typography.titleMedium) }
            if (movements.isEmpty()) {
                item { Text("Belum ada perubahan stok yang tercatat.") }
            } else {
                items(movements, key = { it.movementId }) { movement ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(movement.itemName, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                (if (movement.quantityDelta > 0) "+" else "") + movement.quantityDelta,
                                color = if (movement.quantityDelta < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text(
                            "${movement.sku} · ${movement.movementType} · ${movement.quantityBefore} → ${movement.quantityAfter}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text("${movement.timestamp} · ${movement.note}", style = MaterialTheme.typography.bodySmall)
                        Text("Ref: ${movement.referenceId}", style = MaterialTheme.typography.labelSmall)
                    }
                    HorizontalDivider()
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                Text("Pembelian pemasok", style = MaterialTheme.typography.titleMedium)
            }
            if (purchases.isEmpty()) {
                item { Text("Belum ada pembelian yang tercatat.") }
            } else {
                items(purchases, key = { it.purchaseId }) { purchase ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                        Text(purchase.supplierName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${purchase.invoiceNumber.ifBlank { "Tanpa nomor faktur" }} · ${rp(purchase.totalAmount)}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text("${purchase.createdAt} · ${purchase.note}", style = MaterialTheme.typography.bodySmall)
                        purchaseLinesById[purchase.purchaseId].orEmpty().forEach { line ->
                            Text(
                                "• ${line.itemName} (${line.sku}) · ${line.quantity} × ${rp(line.unitCost)} = ${rp(line.lineTotal)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text("Ref: ${purchase.purchaseId}", style = MaterialTheme.typography.labelSmall)
                    }
                    HorizontalDivider()
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                Text("Penjualan", style = MaterialTheme.typography.titleMedium)
            }
            if (sales.isEmpty()) {
                item { Text("Belum ada transaksi penjualan.") }
            } else {
                items(sales, key = { it.saleId }) { sale ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                        Text(sale.receiptNumber, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${sale.customerName.ifBlank { "Pelanggan umum" }} · ${rp(sale.totalAmount)}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "${sale.createdAt} · ${when (sale.paymentMethod) { "CASH" -> "Tunai"; "TRANSFER" -> "Transfer"; "QRIS" -> "QRIS"; "CARD" -> "Kartu"; else -> sale.paymentMethod }}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        saleLinesById[sale.saleId].orEmpty().forEach { line ->
                            Text(
                                "• ${line.itemName} (${line.sku}) · ${line.quantity} × ${rp(line.unitPrice)} = ${rp(line.lineTotal)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (sale.discount > 0) Text("Diskon: ${rp(sale.discount)}", style = MaterialTheme.typography.bodySmall)
                        Text("Dibayar: ${rp(sale.paidAmount)} · Kembalian: ${rp(sale.changeAmount)}", style = MaterialTheme.typography.bodySmall)
                        Text("Ref: ${sale.saleId}", style = MaterialTheme.typography.labelSmall)
                    }
                    HorizontalDivider()
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                Text("Log aktivitas", style = MaterialTheme.typography.titleMedium)
            }
            if (logs.isEmpty()) {
                item { Text("Belum ada log aktivitas.") }
            } else {
                items(logs) { entry ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(entry.text)
                        Text("${entry.ts} · ${entry.kind}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
