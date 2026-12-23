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

@Composable
fun CartScreen(vm: StokViewModel) {
    var scanInvoice by remember { mutableStateOf(false) }
    val lines = vm.data.items.filter { it.id in vm.cart }
    val totalResult = runCatching {
        lines.fold(0L) { sum, item ->
            Math.addExact(sum, Math.multiplyExact(if (vm.cartOut) item.sellPrice else item.buyPrice, vm.cart.getValue(item.id)))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(vm.cartOut, { vm.setMode(true) }, { Text("Keluar / Jual") })
            FilterChip(!vm.cartOut, { vm.setMode(false) }, { Text("Masuk / Pembelian") })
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
            enabled = lines.isNotEmpty() && totalResult.isSuccess && !vm.transactionSaving,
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
            onUseInvoiceNumber = {
                vm.setPurchaseInvoice(it)
                vm.message = "Nomor faktur hasil OCR dimasukkan. Periksa kembali sebelum menyimpan pembelian."
                scanInvoice = false
            },
        )
    }
}
