package com.stoky.kyy.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@Composable
fun ReportsScreen(vm: StokViewModel) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf("Penjualan") }
    var rangeDays by remember { mutableStateOf(7) }
    var customDates by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("pdf") }

    val today = LocalDate.now()
    val effectiveFrom = if (customDates) from else today.minusDays((rangeDays - 1).toLong()).toString()
    val effectiveTo = if (customDates) to else today.toString()
    val validDates = listOf(effectiveFrom, effectiveTo).all { it.isBlank() || runCatching { LocalDate.parse(it) }.isSuccess } &&
        (effectiveFrom.isBlank() || effectiveTo.isBlank() || effectiveFrom <= effectiveTo)

    val rows = remember(vm.data, type, effectiveFrom, effectiveTo, category, supplier, validDates) {
        if (validDates) InventoryReports.rows(vm.data, type, effectiveFrom, effectiveTo, category, supplier) else emptyList()
    }
    val summaryText = remember(vm.data, type, effectiveFrom, effectiveTo, category, supplier, validDates) {
        if (validDates) InventoryReports.summary(vm.data, type, effectiveFrom, effectiveTo, category, supplier) else ""
    }

    // Data grafik garis nyata sesuai tab & rentang periode
    val chartData = remember(vm.data, type, rangeDays, today) {
        val buckets = when (rangeDays) {
            7 -> 7
            30 -> 6
            90 -> 6
            else -> 6
        }
        val bucketLen = (rangeDays.toFloat() / buckets).coerceAtLeast(1f)
        val pts = mutableListOf<Float>()
        val labels = mutableListOf<String>()
        for (i in buckets - 1 downTo 0) {
            val endD = today.minusDays((i * bucketLen).toLong())
            val startD = today.minusDays((((i + 1) * bucketLen).toLong() - 1).coerceAtLeast(i * bucketLen.toLong()))
            val s = startD.toString()
            val e = endD.toString()
            val value = when (type) {
                "Servis" -> vm.data.jobs.count { it.createdAt.take(10) in s..e }.toFloat()
                "Stok" -> vm.data.movements.filter { it.timestamp.take(10) in s..e }.sumOf { kotlin.math.abs(it.delta) }.toFloat()
                "Pembelian" -> vm.data.purchases.filter { it.date.take(10) in s..e }.sumOf { it.total }.toFloat()
                else -> vm.data.movements.filter { it.type == "SALE" && it.timestamp.take(10) in s..e }
                    .sumOf { -it.delta * it.unitPrice }.toFloat()
            }
            pts += value
            labels += "${endD.dayOfMonth}/${endD.monthValue}"
        }
        pts to labels
    }

    val salesInPeriod = remember(vm.data.movements, effectiveFrom, effectiveTo, validDates) {
        if (!validDates) emptyList()
        else vm.data.movements.filter {
            it.type == "SALE" && (effectiveFrom.isBlank() || it.timestamp.take(10) >= effectiveFrom) &&
                (effectiveTo.isBlank() || it.timestamp.take(10) <= effectiveTo)
        }
    }
    val totalSales = salesInPeriod.sumOf { -it.delta * it.unitPrice }
    val grossProfit = salesInPeriod.sumOf { -it.delta * (it.unitPrice - it.unitCost) }
    val expensesPeriod = remember(vm.data.expenses, effectiveFrom, effectiveTo, validDates) {
        if (!validDates) 0L
        else vm.data.expenses.filter {
            (effectiveFrom.isBlank() || it.date.take(10) >= effectiveFrom) &&
                (effectiveTo.isBlank() || it.date.take(10) <= effectiveTo)
        }.sumOf { it.amount }
    }
    val netProfit = grossProfit - expensesPeriod
    val stockAsset = remember(vm.data.items) { vm.data.items.filter { it.active }.sumOf { it.qty * it.buyPrice } }
    val serviceInPeriod = remember(vm.data.jobs, effectiveFrom, effectiveTo, validDates) {
        if (!validDates) emptyList()
        else vm.data.jobs.filter {
            (effectiveFrom.isBlank() || it.createdAt.take(10) >= effectiveFrom) &&
                (effectiveTo.isBlank() || it.createdAt.take(10) <= effectiveTo)
        }
    }

    fun buildBytes(): ByteArray = when (format) {
        "xlsx" -> Spreadsheet.write(rows)
        "pdf" -> InventoryReports.pdf(type, rows, summaryText)
        else -> ("\uFEFF" + CsvInventory.export(rows)).toByteArray()
    }
    fun mimeType(): String = when (format) {
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "pdf" -> "application/pdf"
        else -> "text/csv"
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = buildBytes()
                    resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("File tidak dapat ditulis.")
                }
                vm.notify("Laporan disimpan")
            } catch (e: Exception) { vm.notify(e.message ?: "Ekspor gagal") }
        }
    }
    fun shareReport() {
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "reports").apply { mkdirs() }
                    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
                    val safeName = type.lowercase().replace(Regex("[^a-z0-9]+"), "-")
                    val target = File(dir, "stoky-$safeName.$format")
                    target.writeBytes(buildBytes())
                    target
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    this.type = mimeType()
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Laporan Stoky · $type")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Bagikan laporan"))
            } catch (e: Exception) { vm.notify(e.message ?: "Gagal membagikan laporan.") }
        }
    }
    val c = StokyTheme.colors

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        // Tab segmented Penjualan | Stok | Servis (seperti Screen 9!)
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Penjualan", "Stok", "Servis").forEach { tab ->
                    FilterChip(
                        selected = type == tab,
                        onClick = { type = tab },
                        label = { Text(tab) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                    )
                }
            }
        }

        // Grafik garis bezier halus + selector 7D / 30D / 90D / 1Y
        item {
            StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (type) {
                            "Servis" -> "Tren Servis Masuk"
                            "Stok" -> "Aktivitas Mutasi Stok"
                            "Pembelian" -> "Tren Pembelian"
                            else -> "Tren Penjualan"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("${rangeDays}D", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                SmoothLineChart(chartData.first, chartData.second)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7 to "7D", 30 to "30D", 90 to "90D", 365 to "1Y").forEach { (days, lbl) ->
                        FilterChip(
                            selected = !customDates && rangeDays == days,
                            onClick = { customDates = false; rangeDays = days },
                            label = { Text(lbl) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(999.dp),
                        )
                    }
                }
            }
        }

        // KPI Utama sesuai tab
        item {
            when (type) {
                "Stok" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Total SKU Aktif", "${vm.data.items.count { it.active }}", Modifier.weight(1f), PillTone.INFO,
                        sublabel = "${vm.data.items.filter { it.active }.sumOf { it.qty }} pcs")
                    KpiCard("Nilai Aset Modal", rp(stockAsset), Modifier.weight(1f), PillTone.SUCCESS,
                        sublabel = "Stok aktif")
                }
                "Servis" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard("Total Servis", "${serviceInPeriod.size}", Modifier.weight(1f), PillTone.INFO,
                        sublabel = "Periode aktif")
                    KpiCard("Pendapatan Jasa", rp(serviceInPeriod.sumOf { it.fee }), Modifier.weight(1f), PillTone.SUCCESS,
                        sublabel = "Total jasa servis")
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Text("Total Penjualan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(rp(totalSales), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                        Text("${salesInPeriod.sumOf { -it.delta }} pcs terjual dalam periode",
                            style = MaterialTheme.typography.bodySmall, color = c.success)
                    }
                    StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Text("Laba Bersih", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(rp(netProfit), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold,
                            color = if (netProfit < 0) c.danger else MaterialTheme.colorScheme.onSurface)
                        Text("Laba kotor ${rp(grossProfit)} − Biaya ops ${rp(expensesPeriod)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Pengaturan lanjutan: jenis laporan lengkap, tanggal kustom, format & export
        item {
            StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Pick("jenis laporan", type, InventoryReports.types.map { it to it }) { type = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(customDates, { customDates = !customDates }, { Text("Rentang manual") }, shape = RoundedCornerShape(999.dp))
                }
                if (customDates) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Entry("Dari YYYY-MM-DD", from) { from = it } }
                        Box(Modifier.weight(1f)) { Entry("Sampai YYYY-MM-DD", to) { to = it } }
                    }
                    if (!validDates) Text("Rentang tanggal tidak valid.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (type in listOf("Stok", "Riwayat stok", "Penjualan"))
                    Pick("kategori", category, listOf("" to "Semua kategori") + vm.data.categories.map { it to it }) { category = it }
                if (type == "Pembelian")
                    Pick("supplier", supplier, listOf("" to "Semua supplier") + vm.data.suppliers.map { it.id to it.name }) { supplier = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("pdf", "xlsx", "csv").forEach {
                        FilterChip(format == it, { format = it }, { Text(it.uppercase()) }, Modifier.weight(1f), shape = RoundedCornerShape(999.dp))
                    }
                }
                GradientPillButton(
                    "Export Laporan (${format.uppercase()})",
                    { export.launch("stoky-$type.$format") },
                    Modifier.fillMaxWidth(),
                    enabled = validDates && rows.size > 1,
                )
                SoftPillButton(
                    "Bagikan lewat Sharesheet",
                    ::shareReport,
                    Modifier.fillMaxWidth(),
                    enabled = validDates && rows.size > 1,
                )
            }
        }

        if (summaryText.isNotBlank()) {
            item {
                Text("${(rows.size - 1).coerceAtLeast(0)} baris · $summaryText",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        items(rows.take(40)) { row ->
            StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
                Text(row.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
