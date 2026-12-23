package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel

@Composable
fun CartScreen(vm: StokViewModel) {
    val lines = vm.data.items.filter { it.id in vm.cart }
    val total = lines.sumOf { (if (vm.cartOut) it.sellPrice else it.buyPrice) * vm.cart.getValue(it.id) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(vm.cartOut, { vm.setMode(true) }, { Text("Keluar / Jual") })
            FilterChip(!vm.cartOut, { vm.setMode(false) }, { Text("Masuk / Restock") })
        }
        if (lines.isEmpty()) Text("Kasir kosong. Tambahkan barang dari tab Stok.")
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
        Text("Total ${rp(total)}", style = MaterialTheme.typography.titleLarge)
        Button({ vm.checkout() }, Modifier.fillMaxWidth(), enabled = lines.isNotEmpty()) { Text("Selesaikan Transaksi") }
    }
}
