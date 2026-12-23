package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.core.ReceiptAnalysis
import com.stoky.kyy.core.StockRef
import com.stoky.kyy.core.StokyCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CartScreen(vm: StokViewModel) {
    var scanInvoice by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    var ocrError by remember { mutableStateOf("") }
    var ocrPreview by remember { mutableStateOf<ReceiptAnalysis?>(null) }
    val scope = rememberCoroutineScope()
    val lines = vm.data.items.filter { it.id in vm.cart }
    val totalResult = runCatching {
        lines.fold(0L) { sum, item ->
            Math.addExact(sum, Math.multiplyExact(
                if (vm.cartOut) item.sellPrice else (vm.purchaseUnitCosts[item.id] ?: item.buyPrice),
                vm.cart.getValue(item.id),
            ))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(vm.cartOut, { vm.setMode(true) }, { Text("Keluar / Jual") })
            FilterChip(!vm.cartOut, { vm.setMode(false) }, { Text("Masuk / Pembelian") })
        }
        if (vm.cartOut) {
            OutlinedTextField(
                vm.saleCustomerName,
                vm::setSaleCustomer,
                Modifier.fillMaxWidth(),
                label = { Text("Nama pelanggan (opsional)") },
                singleLine = true,
            )
            Text("Metode pembayaran", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("CASH" to "Tunai", "TRANSFER" to "Transfer", "QRIS" to "QRIS", "CARD" to "Kartu").forEach { (value, label) ->
                    FilterChip(
                        selected = vm.salePaymentMethod == value,
                        onClick = { vm.setSalePaymentMethod(value) },
                        label = { Text(label) },
                    )
                }
            }
            if (vm.salePaymentMethod == "CASH") {
                OutlinedTextField(
                    vm.saleCashReceived,
                    vm::setSaleCashReceived,
                    Modifier.fillMaxWidth(),
                    label = { Text("Uang diterima (kosong = uang pas)") },
                    singleLine = true,
                )
                val total = totalResult.getOrNull() ?: 0L
                val paid = vm.saleCashReceived.toLongOrNull() ?: total
                Text(
                    if (paid >= total) "Kembalian: ${rp(paid - total)}" else "Kurang bayar: ${rp(total - paid)}",
                    color = if (paid >= total) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (!vm.cartOut) {
            OutlinedTextField(
                vm.purchaseSupplierName,
                vm::setPurchaseSupplier,
                Modifier.fillMaxWidth(),
                label = { Text("Nama pemasok (opsional)") },
                singleLine = true,
            )
            OutlinedTextField(
                vm.purchaseInvoiceNumber,
                vm::setPurchaseInvoice,
                Modifier.fillMaxWidth(),
                label = { Text("Nomor faktur pemasok (opsional)") },
                singleLine = true,
            )
            OutlinedButton({ scanInvoice = true }, enabled = !vm.transactionSaving) {
                Text("Pindai faktur dengan kamera")
            }
            val supplierMatches = vm.suppliers.filter {
                vm.purchaseSupplierName.isBlank() || it.name.contains(vm.purchaseSupplierName, ignoreCase = true)
            }.take(6)
            if (supplierMatches.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    supplierMatches.forEach { supplier ->
                        FilterChip(
                            selected = vm.purchaseSupplierName.equals(supplier.name, ignoreCase = true),
                            onClick = { vm.setPurchaseSupplier(supplier.name) },
                            label = { Text(supplier.name) },
                        )
                    }
                }
            }
        }
        if (lines.isEmpty()) Text("Keranjang kosong. Tambahkan barang dari tab Stok.")
        LazyColumn(Modifier.weight(1f)) {
            items(lines, key = { it.id }) { item ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name)
                        Text("${item.sku} · stok ${item.qty} pcs", style = MaterialTheme.typography.bodySmall)
                        if (!vm.cartOut) {
                            Text("Modal/unit: ${rp(vm.purchaseUnitCosts[item.id] ?: item.buyPrice)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (vm.cartOut && vm.cart.getValue(item.id) > item.qty) {
                            Text(
                                "Stok tidak cukup. Kurangi jumlah menjadi maksimal ${item.qty}.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    TextButton({ vm.addToCart(item.id, -1) }) { Text("−") }
                    Text("${vm.cart[item.id]}")
                    TextButton({ vm.addToCart(item.id, 1) }) { Text("+") }
                }
            }
        }
        Text(
            totalResult.fold({ "Total ${rp(it)}" }, { "Total terlalu besar untuk dihitung" }),
            style = MaterialTheme.typography.titleLarge,
        )
        Button(
            { vm.checkout() },
            Modifier.fillMaxWidth(),
            enabled = lines.isNotEmpty() && totalResult.isSuccess && !vm.transactionSaving && (!vm.cartOut || vm.salePaymentMethod != "CASH" || (vm.saleCashReceived.toLongOrNull() ?: totalResult.getOrNull() ?: 0L) >= (totalResult.getOrNull() ?: Long.MAX_VALUE)),
        ) {
            Text(
                if (vm.transactionSaving) "Menyimpan transaksi…"
                else if (vm.cartOut) "Selesaikan Penjualan"
                else "Catat Pembelian & Terima Stok",
            )
        }
    }
    if (scanInvoice) {
        InvoiceOcrDialog(
            onDismiss = { scanInvoice = false },
            onRecognizedText = { rawText ->
                scanInvoice = false
                ocrError = ""
                ocrBusy = true
                val known = vm.data.items.map { StockRef(it.id, it.name, it.sku) }
                scope.launch {
                    val result = withContext(Dispatchers.Default) {
                        runCatching { StokyCore.analyzeReceipt(rawText, known) }
                    }
                    ocrBusy = false
                    result.onSuccess { ocrPreview = it }
                        .onFailure { ocrError = "Analisis OCR gagal: ${it.message}" }
                }
            },
        )
    }
    if (ocrBusy) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Menganalisis faktur") },
            text = { Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Text("Mencocokkan baris faktur dengan stok. Stok belum berubah.")
            } },
            confirmButton = {},
        )
    }
    if (ocrError.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { ocrError = "" },
            title = { Text("OCR tidak dapat diproses") },
            text = { Text(ocrError) },
            confirmButton = { TextButton({ ocrError = "" }) { Text("Tutup") } },
        )
    }
    ocrPreview?.let { analysis ->
        ReceiptPreviewDialog(
            analysis = analysis,
            onDismiss = { ocrPreview = null },
            onConfirm = { selected, invoice ->
                val error = vm.addReceiptLines(selected, invoice)
                if (error == null) ocrPreview = null else vm.message = error
            },
        )
    }
}
