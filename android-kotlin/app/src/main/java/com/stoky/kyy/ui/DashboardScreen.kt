package com.stoky.kyy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.core.StockStatus
import com.stoky.kyy.data.InventoryRules
import com.stoky.kyy.data.restockPlan
import java.time.LocalDate

@Composable
fun DashboardScreen(
    vm: StokViewModel,
    openOperations: () -> Unit,
    openSuggestions: () -> Unit,
    openStockFilter: (String?) -> Unit = {},
    openPhoneScanner: () -> Unit = {},
    openScanner: () -> Unit = {},
    openHistory: () -> Unit = {},
    openService: () -> Unit = {},
    openReports: () -> Unit = {},
) {
    val today = LocalDate.now()
    val todayStr = today.toString()
    val yesterdayStr = today.minusDays(1).toString()
    val items = remember(vm.data.items) { vm.data.items.filter { it.active } }
    val counts = remember(items, vm.data) { items.groupingBy { vm.status(it) }.eachCount() }
    val okCount = counts[StockStatus.OK] ?: 0
    val lowCount = counts[StockStatus.LOW] ?: 0
    val watchCount = counts[StockStatus.WATCH] ?: 0
    val outCount = counts[StockStatus.OUT] ?: 0
    val warnTotal = lowCount + watchCount + outCount
    val plan = remember(items) { restockPlan(items) }

    val todaySales = remember(vm.data.movements, todayStr) {
        vm.data.movements.filter { it.type == "SALE" && it.timestamp.take(10) == todayStr }
    }
    val yesterdayRev = remember(vm.data.movements, yesterdayStr) {
        vm.data.movements.filter { it.type == "SALE" && it.timestamp.take(10) == yesterdayStr }
            .sumOf { -it.delta * it.unitPrice }
    }
    val revenueToday = todaySales.sumOf { -it.delta * it.unitPrice }
    val grossToday = todaySales.sumOf { -it.delta * (it.unitPrice - it.unitCost) }
    val expensesToday = remember(vm.data.expenses, todayStr) {
        vm.data.expenses.filter { it.date.take(10) == todayStr }.sumOf { it.amount }
    }
    val netProfitToday = grossToday - expensesToday
    val unpaidDebt = remember(vm.data.purchases) { vm.data.purchases.sumOf { InventoryRules.remainingDebt(it) } }
    val activeJobs = vm.data.jobs.count { it.status !in listOf("Diambil", "Dibatalkan") }

    // 7 hari terakhir omzet nyata untuk mini bar chart
    val last7Values = remember(vm.data.movements, today) {
        (6 downTo 0).map { back ->
            val day = today.minusDays(back.toLong()).toString()
            vm.data.movements.filter { it.type == "SALE" && it.timestamp.take(10) == day }
                .sumOf { -it.delta * it.unitPrice }.toFloat()
        }
    }

    val trendText = when {
        yesterdayRev > 0L -> {
            val pct = (((revenueToday - yesterdayRev) * 100.0) / yesterdayRev).toInt()
            if (pct >= 0) "↑ $pct% vs kemarin" else "↓ ${-pct}% vs kemarin"
        }
        revenueToday > 0L -> "${todaySales.sumOf { -it.delta }} pcs terjual"
        else -> "Belum ada penjualan hari ini"
    }
    val c = StokyTheme.colors

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        // Sapaan bersih (tanpa login!)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Halo, Teknisi!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                Text("Semangat bekerja hari ini!", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Hero Omzet Hari Ini + Mini Bar Chart 7 Hari Nyata
        item {
            StokyCard(Modifier.fillMaxWidth(), onClick = openReports, contentPadding = PaddingValues(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Omzet Hari Ini", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            rp(revenueToday),
                            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                        Text(
                            trendText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (revenueToday >= yesterdayRev && revenueToday > 0L) c.success
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BarSparkline(last7Values, Modifier.width(104.dp).height(62.dp))
                }
            }
        }

        // Grid 2 kartu sejajar: Laba Bersih & Utang Supplier
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StokyCard(Modifier.weight(1f), onClick = openReports, contentPadding = PaddingValues(14.dp)) {
                    Text("Laba Bersih", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        rp(netProfitToday),
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        color = if (netProfitToday < 0) c.danger else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text("Hari ini", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StokyCard(Modifier.weight(1f), onClick = openOperations, contentPadding = PaddingValues(14.dp)) {
                    Text("Utang Supplier", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        rp(unpaidDebt),
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        color = if (unpaidDebt > 0) c.warning else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(if (unpaidDebt > 0) "Perlu dilunasi" else "Lunas semua", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Aksi cepat teknisi
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientPillButton("Scan HP", openPhoneScanner, Modifier.weight(1f), icon = Icons.Default.Phone)
                SoftPillButton("Pindai Nota", openScanner, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftPillButton("Saran Part", openSuggestions, Modifier.weight(1f))
                SoftPillButton("Stok Kritis ($warnTotal)", { openStockFilter("CRITICAL") }, Modifier.weight(1f))
            }
        }

        // Ringkasan kesehatan stok (donut chart animasi)
        item {
            HealthDonutCard(ok = okCount, warn = lowCount + watchCount, out = outCount)
        }

        // Status servis aktif + restock ringkas
        if (activeJobs > 0 || plan.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Servis Aktif", "$activeJobs unit", Modifier.weight(1f),
                        tone = PillTone.INFO, sublabel = "Pantau progres HP", onClick = openService)
                    KpiCard("Perlu Restock", "${plan.size} SKU", Modifier.weight(1f),
                        tone = if (outCount > 0) PillTone.DANGER else PillTone.WARNING,
                        sublabel = "Est. ${rp(plan.sumOf { it.spend })}",
                        onClick = { openStockFilter("CRITICAL") })
                }
            }
        }

        // Aktivitas Terbaru (icon-badged rows seperti mockup)
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Aktivitas Terbaru", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                TextButton(openHistory, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text("Lihat Semua", style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                }
            }
        }

        item {
            if (vm.data.logs.isEmpty()) {
                EmptyStateCard(
                    title = "Belum ada aktivitas",
                    message = "Transaksi kasir, pembelian, dan servis HP akan muncul otomatis di sini.",
                    icon = Icons.Default.ShoppingCart,
                )
            } else {
                StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(6.dp)) {
                    vm.data.logs.take(5).forEachIndexed { idx, log ->
                        if (idx > 0) HorizontalDivider(color = c.cardBorder, modifier = Modifier.padding(horizontal = 12.dp))
                        val (icon, tint) = when {
                            log.kind.contains("SERV", true) -> Icons.Default.Build to Color(0xFF38BDF8)
                            log.kind.contains("BELI", true) || log.kind.contains("PURCH", true) -> Icons.Default.ShoppingCart to Color(0xFF06B6D4)
                            log.kind.contains("JUAL", true) || log.kind.contains("SALE", true) -> Icons.Default.Star to Color(0xFFA78BFA)
                            log.kind.contains("OPN", true) -> Icons.Default.CheckCircle to Color(0xFF22C55E)
                            else -> Icons.Default.Info to Color(0xFF818CF8)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = openHistory)
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(log.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${log.kind} · ${log.ts.take(16).replace('T', ' ')}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
