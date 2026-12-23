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
    var tab by remember { mutableStateOf("Stok") }
    val products = vm.data.items.associateBy { it.id }
    val movements = vm.data.movements.filter {
        listOf(it.productName, it.sku, it.type, it.reference, it.note).any { s -> s.contains(query.trim(), true) }
    }
    val prices = vm.data.prices.filter {
        listOf(products[it.productId]?.name.orEmpty(), it.source).any { s -> s.contains(query.trim(), true) }
    }
    val logs = vm.data.logs.filter { it.text.contains(query.trim(), true) || it.kind.contains(query.trim(), true) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Riwayat", style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Stok", "Harga", "Aktivitas").forEach {
                FilterChip(selected = tab == it, onClick = { tab = it }, label = { Text(it) })
            }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Cari riwayat") }, singleLine = true)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (tab) {
                "Stok" -> items(movements, key = { it.id }) { m ->
                    HistoryRow(m.productName, "${m.before} → ${m.after} · ${m.timestamp.take(19).replace('T', ' ')}\n${m.reference}${if (m.note.isNotBlank()) " · ${m.note}" else ""}", m.type, if (m.delta >= 0) PillTone.SUCCESS else PillTone.WARNING)
                }
                "Harga" -> items(prices, key = { it.id }) { p ->
                    HistoryRow(products[p.productId]?.name ?: p.productId,
                        "Modal ${rp(p.oldCost)} → ${rp(p.newCost)}\nJual ${rp(p.oldSell)} → ${rp(p.newSell)} · ${p.timestamp.take(19).replace('T', ' ')}", "HARGA", PillTone.INFO)
                }
                else -> items(logs, key = { it.id }) { l -> HistoryRow(l.text, l.ts.take(19).replace('T', ' '), l.kind, PillTone.NEUTRAL) }
            }
        }
        if ((tab == "Stok" && movements.isEmpty()) || (tab == "Harga" && prices.isEmpty()) ||
            (tab == "Aktivitas" && logs.isEmpty())) Text("Tidak ada riwayat yang cocok.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HistoryRow(title: String, detail: String, badge: String, tone: PillTone) {
    StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            StatusPill(badge, tone)
        }
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
