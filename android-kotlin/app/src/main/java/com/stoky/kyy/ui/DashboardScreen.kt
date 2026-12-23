package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.data.restockPlan

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
fun DashboardScreen(vm: StokViewModel) {
    val items = vm.data.items
    val counts = remember(vm.data) { items.groupingBy { vm.status(it) }.eachCount() }
    val plan = remember(vm.data) { restockPlan(items) }
    val asset = items.sumOf { it.qty * it.buyPrice }
    val potential = items.sumOf { it.qty * it.sellPrice }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Barang", "${items.size} SKU", Modifier.weight(1f))
                Stat("Total stok", "${items.sumOf { it.qty }} pcs", Modifier.weight(1f))
            }
        }
        item {
            // Dua kolom agar label status tidak terpotong di layar sempit.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StockStatus.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { Stat(it.label, "${counts[it] ?: 0}", Modifier.weight(1f)) }
                    }
                }
            }
        }
        item { Stat("Modal tertanam", rp(asset), Modifier.fillMaxWidth()) }
        item { Stat("Margin potensial", rp(potential - asset), Modifier.fillMaxWidth()) }
        item {
            Text("Perlu top-up: ${plan.sumOf { it.need }} pcs · ${rp(plan.sumOf { it.spend })}", style = MaterialTheme.typography.titleMedium)
        }
        items(plan, key = { it.item.id }) {
            Column {
                Text(it.item.name)
                Text("${it.item.qty} pcs, perlu +${it.need} · ${rp(it.spend)}", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
            }
        }
    }
}
