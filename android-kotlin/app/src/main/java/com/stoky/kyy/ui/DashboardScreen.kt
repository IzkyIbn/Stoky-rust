package com.stoky.kyy.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.data.InventoryRules
import com.stoky.kyy.data.restockPlan

@Composable
fun DashboardScreen(vm: StokViewModel, openOperations: () -> Unit, openSuggestions: () -> Unit) {
    var period by remember { mutableStateOf("Hari ini") }
    var from by remember { mutableStateOf("") }; var to by remember { mutableStateOf("") }
    val today = java.time.LocalDate.now()
    val start = when (period) {
        "Minggu ini" -> today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).toString()
        "Bulan ini" -> today.withDayOfMonth(1).toString()
        "Rentang tanggal" -> from
        else -> today.toString()
    }
    val end = if (period == "Rentang tanggal") to else today.toString()
    val valid = runCatching { java.time.LocalDate.parse(start) <= java.time.LocalDate.parse(end) }.getOrDefault(false)
    val items = remember(vm.data.items) { vm.data.items.filter { it.active } }
    val counts = remember(items, vm.data) { items.groupingBy { vm.status(it) }.eachCount() }
    val plan = remember(items) { restockPlan(items) }
    val asset = remember(items) { items.sumOf { it.qty * it.buyPrice } }
    val potential = remember(items) { items.sumOf { it.qty * it.sellPrice } }
    val periodMovements = remember(vm.data.movements, start, end, valid) {
        if (valid) vm.data.movements.filter { it.timestamp.take(10) in start..end } else emptyList()
    }
    val sales = remember(periodMovements) { periodMovements.filter { it.type == "SALE" } }
    val purchasesIn = remember(periodMovements) { periodMovements.filter { it.type == "PURCHASE" || it.type == "RECEIVE" } }
    val periodExpenses = remember(vm.data.expenses, start, end, valid) {
        if (valid) vm.data.expenses.filter { it.date.take(10) in start..end }.sumOf { it.amount } else 0L
    }
    val revenue = sales.sumOf { -it.delta * it.unitPrice }
    val grossProfit = sales.sumOf { -it.delta * (it.unitPrice - it.unitCost) }
    val netProfit = grossProfit - periodExpenses
    val purchaseValue = vm.data.purchases.filter { valid && it.date.take(10) in start..end }.sumOf { it.total }
    val transit = vm.data.cargoLines.sumOf { (it.planned - it.received).coerceAtLeast(0L) }
    val unpaidDebt = remember(vm.data.purchases) { vm.data.purchases.sumOf { InventoryRules.remainingDebt(it) } }
    val activeJobs = vm.data.jobs.count { it.status !in listOf("Diambil", "Dibatalkan") }
    val bestSellers = remember(sales) {
        sales.groupBy { it.productId }
            .map { (id, rows) -> Triple(id, rows.first().productName, rows.sumOf { -it.delta }) }
            .sortedByDescending { it.third }.take(5)
    }
    val slowMovers = remember(items, sales) {
        val soldQty = sales.groupBy { it.productId }.mapValues { (_, rows) -> rows.sumOf { -it.delta } }
        items.filter { it.qty > 0 }.sortedBy { soldQty[it.id] ?: 0L }.take(5)
            .map { Triple(it.id, it.name, soldQty[it.id] ?: 0L) }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ringkasan toko", style = MaterialTheme.typography.headlineSmall)
                        Text("Kondisi inventaris dan transaksi aktual", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(period, PillTone.INFO)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickToolTile("Operasional", Icons.Default.Build, openOperations, Modifier.weight(1f), emphasized = true)
                    QuickToolTile("Saran part", Icons.Default.Star, openSuggestions, Modifier.weight(1f))
                }
                Pick("periode", period, listOf("Hari ini", "Minggu ini", "Bulan ini", "Rentang tanggal").map { it to it }) { period = it }
                if (period == "Rentang tanggal") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Entry("Dari YYYY-MM-DD", from) { from = it } }
                        Box(Modifier.weight(1f)) { Entry("Sampai YYYY-MM-DD", to) { to = it } }
                    }
                    if (!valid) Text("Rentang tanggal tidak valid.", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            HeroProfitCard(
                title = "Laba bersih periode · $period",
                amount = rp(netProfit),
                subtitle = "Laba kotor ${rp(grossProfit)} − Biaya ops ${rp(periodExpenses)}",
                stats = listOf(
                    "Pendapatan" to rp(revenue),
                    "Pembelian" to rp(purchaseValue),
                    "Terjual" to "${sales.sumOf { -it.delta }} pcs",
                ),
            )
        }

        item {
            SectionTitle("Arus & kewajiban")
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Barang masuk", "${purchasesIn.sumOf { it.delta }} pcs", Modifier.weight(1f), Icons.Default.Add, PillTone.SUCCESS)
                    KpiCard("Sisa kargo", "$transit pcs", Modifier.weight(1f), Icons.Default.DateRange, PillTone.INFO)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Utang supplier", rp(unpaidDebt), Modifier.weight(1f), Icons.Default.Warning,
                        if (unpaidDebt > 0) PillTone.WARNING else PillTone.SUCCESS)
                    KpiCard("Servis aktif", "$activeJobs unit", Modifier.weight(1f), Icons.Default.Build, PillTone.INFO)
                }
            }
        }

        item {
            SectionTitle("Kesehatan stok", "${items.size} SKU aktif · ${items.sumOf { it.qty }} pcs")
            Spacer(Modifier.height(6.dp))
            StokyCard(Modifier.fillMaxWidth()) {
                StockStatus.entries.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { st ->
                            val tone = when (st) {
                                StockStatus.OUT -> PillTone.DANGER
                                StockStatus.LOW -> PillTone.WARNING
                                StockStatus.WATCH -> PillTone.INFO
                                StockStatus.OK -> PillTone.SUCCESS
                            }
                            Surface(
                                Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(st.label, style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    StatusPill("${counts[st] ?: 0}", tone)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = StokyTheme.colors.cardBorder)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Modal tertanam", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(rp(asset), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Margin potensial", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(rp(potential - asset), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            color = StokyTheme.colors.success)
                    }
                }
            }
        }

        item { SectionTitle("Paling laku", period) }
        if (bestSellers.isEmpty()) {
            item {
                EmptyStateCard("Belum ada penjualan", "Transaksi di tab Kasir akan tampil otomatis di sini.", Icons.Default.ShoppingCart)
            }
        } else {
            item {
                StokyCard(Modifier.fillMaxWidth()) {
                    bestSellers.forEachIndexed { idx, (_, name, qty) ->
                        if (idx > 0) HorizontalDivider(color = StokyTheme.colors.cardBorder)
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${idx + 1}. $name", style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            StatusPill("$qty pcs", PillTone.SUCCESS)
                        }
                    }
                }
            }
        }

        item { SectionTitle("Lambat bergerak", period) }
        if (slowMovers.isEmpty()) {
            item {
                EmptyStateCard("Belum ada stok aktif", "Tambahkan produk di tab Stok untuk mulai melacak pergerakan barang.",
                    Icons.AutoMirrored.Filled.List)
            }
        } else {
            item {
                StokyCard(Modifier.fillMaxWidth()) {
                    slowMovers.forEachIndexed { idx, (_, name, qty) ->
                        if (idx > 0) HorizontalDivider(color = StokyTheme.colors.cardBorder)
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            StatusPill("terjual $qty", PillTone.NEUTRAL)
                        }
                    }
                }
            }
        }

        item { SectionTitle("Aktivitas terbaru") }
        if (vm.data.logs.isEmpty()) {
            item {
                Text("Belum ada aktivitas tercatat.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            item {
                StokyCard(Modifier.fillMaxWidth()) {
                    vm.data.logs.take(5).forEachIndexed { idx, log ->
                        if (idx > 0) HorizontalDivider(color = StokyTheme.colors.cardBorder)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(log.text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(log.ts.take(19).replace('T', ' '), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(log.kind, PillTone.NEUTRAL)
                        }
                    }
                }
            }
        }

        if (plan.isNotEmpty()) {
            item {
                SectionTitle("Rekomendasi restock", "${plan.sumOf { it.need }} pcs · ${rp(plan.sumOf { it.spend })}")
            }
            items(plan, key = { it.item.id }) {
                StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(it.item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Sisa ${it.item.qty} pcs · Est. ${rp(it.spend)}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill("+${it.need} pcs", PillTone.WARNING)
                    }
                }
            }
        }
    }
}
