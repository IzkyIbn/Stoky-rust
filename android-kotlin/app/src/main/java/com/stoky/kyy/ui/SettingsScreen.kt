package com.stoky.kyy.ui

import android.net.Uri
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkInfo
import com.stoky.kyy.DatabaseCheckWorker
import com.stoky.kyy.LegacyStorageReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate

@Composable
fun SettingsScreen(vm: StokViewModel, openHistory: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var checkId by remember { mutableStateOf<java.util.UUID?>(null) }
    val work = remember(checkId) { checkId?.let { WorkManager.getInstance(context).getWorkInfoByIdFlow(it) } }
    val checkInfo = work?.collectAsStateWithLifecycle(initialValue = null)?.value
    val checkState = checkInfo?.state
    val checkSummary = checkInfo?.outputData?.getString("summary")
    val theme by vm.theme.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setAlerts(true) else vm.notify("Izin notifikasi tidak diberikan.")
    }
    var name by remember(vm.data.storeName) { mutableStateOf(vm.data.storeName) }
    var lowInput by remember(vm.data.low) { mutableStateOf(vm.data.low.toString()) }
    var safeInput by remember(vm.data.safe) { mutableStateOf(vm.data.safe.toString()) }
    var pending by remember { mutableStateOf<Data?>(null) }
    var legacy by remember { mutableStateOf<Pair<LegacyPreview, String>?>(null) }
    var rows by remember { mutableStateOf<List<Item>?>(null) }
    var table by remember { mutableStateOf<List<List<String>>?>(null) }
    var mappedFields by remember { mutableStateOf<Set<String>>(emptySet()) }
    var mode by remember { mutableStateOf("ADD") }
    fun readBytes(uri: Uri): ByteArray {
        val out = ByteArrayOutputStream()
        resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer); if (n < 0) break
                require(out.size() + n <= 20 * 1024 * 1024) { "File maksimal 20 MB." }
                out.write(buffer, 0, n)
            }
        } ?: error("File tidak dapat dibaca.")
        return out.toByteArray()
    }
    fun read(uri: Uri) = readBytes(uri).toString(Charsets.UTF_8)
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { scope.launch {
            try { table = withContext(Dispatchers.IO) { CsvInventory.table(read(it)) } }
            catch (e: Exception) { vm.notify(e.message ?: "CSV gagal dibaca") }
        } }
    }
    val xlsx = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { scope.launch {
            try {
                table = withContext(Dispatchers.IO) { Spreadsheet.read(readBytes(it)) }
            } catch (e: Exception) { vm.notify(e.message ?: "XLSX gagal dibaca") }
        } }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { scope.launch {
            try { val content = withContext(Dispatchers.IO) { read(it) }; pending = vm.readBackup(content) }
            catch (e: Exception) { vm.notify(e.message ?: "Backup gagal dibaca") }
        } }
    }
    fun write(uri: Uri?, text: String) {
        if (uri == null) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("File tidak dapat ditulis.")
                }
                vm.notify("File disimpan")
            } catch (e: Exception) { vm.notify(e.message ?: "Gagal menyimpan file") }
        }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { write(uri, withContext(Dispatchers.IO) { vm.backupText() }) }
    }
    val template = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { write(it, "\uFEFF" + CsvInventory.template) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        val table = listOf(listOf("SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Kualitas", "Stok", "Modal", "Jual", "Lokasi", "Barcode")) +
            vm.data.items.filter { p -> p.active }.map { p -> listOf(p.sku, p.name, p.category, p.phoneBrand, p.partBrand, p.quality,
                p.qty.toString(), p.buyPrice.toString(), p.sellPrice.toString(), p.location, p.barcode) }
        write(it, "\uFEFF" + CsvInventory.export(table))
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pengaturan", style = MaterialTheme.typography.headlineSmall)
        StokyCard(Modifier.fillMaxWidth()) {
            Text("Identitas & ambang stok", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nama toko") }, singleLine = true,
                shape = MaterialTheme.shapes.small)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(lowInput, { lowInput = it }, Modifier.weight(1f), label = { Text("Batas menipis") }, singleLine = true,
                    shape = MaterialTheme.shapes.small)
                OutlinedTextField(safeInput, { safeInput = it }, Modifier.weight(1f), label = { Text("Batas aman") }, singleLine = true,
                    shape = MaterialTheme.shapes.small)
            }
            Button({
                val l = lowInput.trim().toIntOrNull()
                val s = safeInput.trim().toIntOrNull()
                if (name.isBlank() || l == null || s == null || l < 0 || s <= l) vm.notify("Nama dan ambang stok tidak valid (aman > menipis).")
                else vm.saveSettings(name, l, s)
            }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) { Text("Simpan pengaturan toko") }
        }
        StokyCard(Modifier.fillMaxWidth()) {
            Text("Tampilan & notifikasi", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "Sistem", "light" to "Terang", "dark" to "Gelap").forEach { (key, label) ->
                    FilterChip(theme == key, { vm.setTheme(key) }, { Text(label) }, shape = MaterialTheme.shapes.small)
                }
            }
            HorizontalDivider(color = StokyTheme.colors.cardBorder)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Pengingat stok", style = MaterialTheme.typography.bodyMedium)
                    Text("Pemeriksaan berkala di perangkat", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = alerts, onCheckedChange = { enabled ->
                    when {
                        !enabled -> vm.setAlerts(false)
                        Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        !NotificationManagerCompat.from(context).areNotificationsEnabled() -> vm.notify("Aktifkan notifikasi melalui pengaturan Android.")
                        else -> vm.setAlerts(true)
                    }
                })
            }
        }
        StokyCard(Modifier.fillMaxWidth()) {
            Text("Data dan pemulihan", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ backup.launch("backup-stoky-${LocalDate.now()}.json") }, Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Text("Backup JSON", maxLines = 1)
                }
                OutlinedButton({ restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    Modifier.weight(1f), shape = MaterialTheme.shapes.medium) { Text("Pulihkan JSON", maxLines = 1) }
            }
            OutlinedButton({
                val request = OneTimeWorkRequestBuilder<DatabaseCheckWorker>().build()
                WorkManager.getInstance(context).enqueue(request); checkId = request.id
            }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) { Text("Periksa integritas database") }
            if (checkState != null) {
                val tone = when (checkState) {
                    WorkInfo.State.SUCCEEDED -> PillTone.SUCCESS
                    WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> PillTone.DANGER
                    else -> PillTone.INFO
                }
                StatusPill(checkSummary?.takeIf { it.isNotBlank() } ?: when (checkState) {
                    WorkInfo.State.SUCCEEDED -> "Database lolos pemeriksaan."
                    WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> "Pemeriksaan database gagal."
                    else -> "Pemeriksaan berjalan."
                }, tone)
            }
            OutlinedButton({
                LegacyStorageReader(context).read { raw ->
                    if (raw == null) vm.notify("Data WebView lama tidak ditemukan atau tidak dapat dibaca.")
                    else try { legacy = LegacyImport.preview(raw) to raw }
                    catch (e: Exception) { vm.notify(e.message ?: "Data lama tidak valid.") }
                }
            }, Modifier.fillMaxWidth(), enabled = vm.data.items.isEmpty(), shape = MaterialTheme.shapes.medium) {
                Text("Impor data aplikasi lama")
            }
        }
        StokyCard(Modifier.fillMaxWidth()) {
            Text("Impor, ekspor & riwayat", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ csv.launch(arrayOf("text/*", "application/octet-stream", "application/vnd.ms-excel")) },
                    Modifier.weight(1f), shape = MaterialTheme.shapes.small) { Text("Impor CSV", maxLines = 1) }
                OutlinedButton({ xlsx.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) },
                    Modifier.weight(1f), shape = MaterialTheme.shapes.small) { Text("Impor XLSX", maxLines = 1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ template.launch("template-stoky.csv") }, Modifier.weight(1f), shape = MaterialTheme.shapes.small) {
                    Text("Template CSV", maxLines = 1)
                }
                OutlinedButton({ export.launch("stoky-stok-${LocalDate.now()}.csv") }, Modifier.weight(1f), shape = MaterialTheme.shapes.small) {
                    Text("Ekspor CSV", maxLines = 1)
                }
            }
            TextButton(openHistory, Modifier.fillMaxWidth()) { Text("Buka riwayat aktivitas") }
        }
    }
    table?.let { source ->
        if (source.size < 2) {
            LaunchedEffect(source) { table = null; vm.notify("Lembar harus memiliki header dan barang.") }
        } else ColumnMapping(source, { table = null }) { mapping ->
            try {
                val parsed = vm.readCsv(CsvInventory.mapped(source, mapping))
                if (parsed != null) { mappedFields = mapping.keys; rows = parsed; mode = "ADD"; table = null }
            } catch (e: Exception) { vm.notify(e.message ?: "Pemetaan gagal.") }
        }
    }
    rows?.let { list ->
        AlertDialog(onDismissRequest = { rows = null }, title = { Text("Pratinjau ${list.size} barang") },
            text = { Column {
                listOf("ADD" to "Tambah baru", "UPDATE" to "Update SKU", "SYNC" to "Tambah dan update", "ADJUST" to "Penyesuaian stok",
                    "COUNT" to "Opname").filter { (key, _) -> key !in listOf("ADJUST", "COUNT") || "Stok" in mappedFields }.forEach { (key, label) ->
                    FilterChip(mode == key, { mode = key }, { Text(label) })
                }
                Text("Update informasi mempertahankan jumlah stok. Penyesuaian dan opname mencatat jurnal stok setelah konfirmasi.")
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(list) { p -> Text("${p.sku} · ${p.name} · ${p.qty} pcs", Modifier.padding(vertical = 4.dp)) }
                }
            } },
            confirmButton = { TextButton({ vm.commitImport(list, mode, mappedFields); rows = null }) { Text("Konfirmasi impor") } },
            dismissButton = { TextButton({ rows = null }) { Text("Batal") } })
    }
    pending?.let { restored ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("Pulihkan backup?") },
            text = { Text("${restored.items.size} barang akan dipulihkan. Barang lokal yang tidak ada dalam backup diarsipkan. Riwayat dipertahankan dan salinan pemulihan dibuat.") },
            confirmButton = { TextButton({ vm.apply(restored); pending = null }) { Text("Pulihkan") } },
            dismissButton = { TextButton({ pending = null }) { Text("Batal") } })
    }
    legacy?.let { (preview, raw) ->
        val data = preview.data
        AlertDialog(onDismissRequest = { legacy = null }, title = { Text("Migrasikan data lama?") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${data.items.size} barang dan ${data.logs.size} log ditemukan. Sumber lama dipertahankan dan arsip lokal dibuat.")
                if (preview.warnings.isNotEmpty()) {
                    Text("Perubahan identitas barang", style = MaterialTheme.typography.titleSmall)
                    preview.warnings.take(20).forEach { Text(it) }
                    if (preview.warnings.size > 20) Text("Dan ${preview.warnings.size - 20} perubahan lainnya.")
                }
            } },
            confirmButton = { TextButton({ vm.migrateLegacy(data, raw); legacy = null }) { Text("Migrasikan") } },
            dismissButton = { TextButton({ legacy = null }) { Text("Batal") } })
    }
}

@Composable
private fun ColumnMapping(table: List<List<String>>, close: () -> Unit, apply: (Map<String, Int>) -> Unit) {
    val headers = table.first()
    var mapping by remember(table) { mutableStateOf(CsvInventory.suggestedMapping(headers)) }
    AlertDialog(onDismissRequest = close, title = { Text("Petakan kolom") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Pilih kolom sumber untuk setiap field. SKU dan Nama wajib dipetakan.")
            CsvInventory.fields.forEach { field ->
                val options = listOf("" to "Abaikan") + headers.mapIndexed { i, h -> i.toString() to "$i · $h" }
                Pick(field, mapping[field]?.toString().orEmpty(), options) { value ->
                    mapping = if (value.isEmpty()) mapping - field else mapping + (field to value.toInt())
                }
            }
        }
    }, confirmButton = { TextButton({ apply(mapping) }, enabled = "SKU" in mapping && "Nama" in mapping) { Text("Pratinjau") } },
        dismissButton = { TextButton(close) { Text("Batal") } })
}
