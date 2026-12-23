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
import com.stoky.kyy.data.Item
import com.stoky.kyy.data.restockPlan

private fun exactInventoryValue(items: List<Item>, price: (Item) -> Long): Long? = try {
    items.fold(0L) { total, item ->
        Math.addExact(total, Math.multiplyExact(item.qty, price(item)))
    }
} catch (_: ArithmeticException) {
    null
}

private fun exactStockCount(items: List<Item>): Long? = try {
    items.fold(0L) { total, item -> Math.addExact(total, item.qty) }
} catch (_: ArithmeticException) {
    null
}

private fun exactRestockTotal(plan: List<com.stoky.kyy.data.Restock>, selector: (com.stoky.kyy.data.Restock) -> Long): Long? = try {
    plan.fold(0L) { total, row -> Math.addExact(total, selector(row)) }
} catch (_: ArithmeticException) {
    null
}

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
    val asset = exactInventoryValue(items) { it.buyPrice }
    val potential = exactInventoryValue(items) { it.sellPrice }
    val totalStock = exactStockCount(items)
    val plannedUnits = exactRestockTotal(plan) { it.need }
    val plannedSpend = exactRestockTotal(plan) { it.spend }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Barang", "${items.size} SKU", Modifier.weight(1f))
                Stat("Total stok", totalStock?.let { "$it pcs" } ?: "Melebihi batas", Modifier.weight(1f))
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
        item { Stat("Modal tertanam", asset?.let(::rp) ?: "Nilai terlalu besar", Modifier.fillMaxWidth()) }
        item {
            val margin = if (asset != null && potential != null) potential - asset else null
            Stat("Margin potensial", margin?.let(::rp) ?: "Nilai terlalu besar", Modifier.fillMaxWidth())
        }
        item {
            val units = plannedUnits?.toString() ?: "—"
            val spend = plannedSpend?.let(::rp) ?: "Nilai terlalu besar"
            Text("Perlu top-up: $units pcs · $spend", style = MaterialTheme.typography.titleMedium)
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
