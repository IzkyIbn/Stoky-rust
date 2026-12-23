package com.stoky.kyy.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ReportsScreen(vm: StokViewModel) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf("Stok") }
    var from by remember { mutableStateOf("") }; var to by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }; var supplier by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("csv") }
    val validDates = listOf(from, to).all { it.isBlank() || runCatching { java.time.LocalDate.parse(it) }.isSuccess } &&
        (from.isBlank() || to.isBlank() || from <= to)
    val rows = remember(vm.data, type, from, to, category, supplier, validDates) {
        if (validDates) InventoryReports.rows(vm.data, type, from, to, category, supplier) else emptyList()
    }
    val summaryText = remember(vm.data, type, from, to, category, supplier, validDates) {
        if (validDates) InventoryReports.summary(vm.data, type, from, to, category, supplier) else ""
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Laporan", style = MaterialTheme.typography.headlineSmall)
        Pick("laporan", type, InventoryReports.types.map { it to it }) { type = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Entry("Dari YYYY-MM-DD", from) { from = it } }
            Box(Modifier.weight(1f)) { Entry("Sampai YYYY-MM-DD", to) { to = it } }
        }
        if (!validDates) Text("Rentang tanggal tidak valid.", color = MaterialTheme.colorScheme.error)
        if (type in listOf("Stok", "Riwayat stok", "Penjualan"))
            Pick("kategori", category, listOf("" to "Semua kategori") + vm.data.categories.map { it to it }) { category = it }
        if (type == "Pembelian")
            Pick("supplier", supplier, listOf("" to "Semua supplier") + vm.data.suppliers.map { it.id to it.name }) { supplier = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("csv", "xlsx", "pdf").forEach { FilterChip(format == it, { format = it }, { Text(it.uppercase()) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ export.launch("stoky-$type.$format") }, Modifier.weight(1f), enabled = validDates && rows.size > 1) {
                Text("Simpan")
            }
            OutlinedButton(::shareReport, Modifier.weight(1f), enabled = validDates && rows.size > 1) {
                Text("Bagikan")
            }
        }
        if (summaryText.isNotBlank()) {
            StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                Text("Ringkasan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(summaryText, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text("${(rows.size - 1).coerceAtLeast(0)} baris", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(rows) { row ->
                StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
                    Text(row.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
