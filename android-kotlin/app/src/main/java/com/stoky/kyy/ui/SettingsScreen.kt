package com.stoky.kyy.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.stoky.kyy.DatabaseCheckWorker
import com.stoky.kyy.LegacyStorageReader
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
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
    val accentPreset by vm.accentPreset.collectAsStateWithLifecycle()
    val accentHex by vm.accentHex.collectAsStateWithLifecycle()
    val glassLevel by vm.glassLevel.collectAsStateWithLifecycle()
    val logoPath by vm.logoPath.collectAsStateWithLifecycle()
    val cloudOcr by vm.cloudOcrFallback.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setAlerts(true) else vm.notify("Izin notifikasi tidak diberikan.")
    }
    var name by remember(vm.data.storeName) { mutableStateOf(vm.data.storeName) }
    var lowInput by remember(vm.data.low) { mutableStateOf(vm.data.low.toString()) }
    var safeInput by remember(vm.data.safe) { mutableStateOf(vm.data.safe.toString()) }
    var hexInput by remember(accentHex) { mutableStateOf(accentHex) }
    var pending by remember { mutableStateOf<Data?>(null) }
    var legacy by remember { mutableStateOf<Pair<LegacyPreview, String>?>(null) }
    var rows by remember { mutableStateOf<List<Item>?>(null) }
    var table by remember { mutableStateOf<List<List<String>>?>(null) }
    var mappedFields by remember { mutableStateOf<Set<String>>(emptySet()) }
    var mode by remember { mutableStateOf("ADD") }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Gambar tidak dapat dibaca.")
                    require(bytes.size <= 8 * 1024 * 1024) { "Logo maksimal 8 MB." }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Format gambar tidak valid." }
                    val sample = (maxOf(bounds.outWidth, bounds.outHeight) / 256).coerceAtLeast(1)
                    val decoded = BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    ) ?: error("Gagal memproses logo.")
                    val target = Bitmap.createScaledBitmap(decoded, 256, 256, true)
                    if (target != decoded) decoded.recycle()
                    val file = File(context.filesDir, "store-logo.png")
                    file.outputStream().use { target.compress(Bitmap.CompressFormat.PNG, 92, it) }
                    target.recycle()
                    file.absolutePath
                }
                vm.setLogoPath(savedPath)
            } catch (e: Exception) { vm.notify(e.message ?: "Gagal menyimpan logo.") }
        }
    }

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
            try { table = withContext(Dispatchers.IO) { Spreadsheet.read(readBytes(it)) } }
            catch (e: Exception) { vm.notify(e.message ?: "XLSX gagal dibaca") }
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
        val dataRows = listOf(listOf("SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Kualitas", "Stok", "Modal", "Jual", "Lokasi", "Barcode")) +
            vm.data.items.filter { p -> p.active }.map { p -> listOf(p.sku, p.name, p.category, p.phoneBrand, p.partBrand, p.quality,
                p.qty.toString(), p.buyPrice.toString(), p.sellPrice.toString(), p.location, p.barcode) }
        write(it, "\uFEFF" + CsvInventory.export(dataRows))
    }

    val c = StokyTheme.colors
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            EyebrowText("PREFERENSI APLIKASI")
            Text("Pengaturan", style = MaterialTheme.typography.headlineSmall)
            Text("Kelola profil toko, Color Studio, tampilan kaca, dan pemulihan data.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Profil Toko + Ubah Logo Lokal
        StokyCard(Modifier.fillMaxWidth()) {
            EyebrowText("IDENTITAS")
            Text("Profil Toko", style = MaterialTheme.typography.titleLarge)
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, c.cardBorder),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BrandBadge(52.dp, logoPath)
                    Column(Modifier.weight(1f)) {
                        Text(vm.data.storeName, style = MaterialTheme.typography.titleMedium)
                        Text("Profil & logo disimpan hanya di perangkat ini", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftPillButton("Ubah logo", { logoPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) }, Modifier.weight(1f))
                if (logoPath.isNotBlank()) {
                    SoftPillButton("Reset logo", {
                        runCatching { File(logoPath).delete() }
                        vm.setLogoPath("")
                    }, Modifier.weight(1f))
                }
            }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nama toko") }, singleLine = true,
                shape = RoundedCornerShape(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(lowInput, { lowInput = it }, Modifier.weight(1f), label = { Text("Batas menipis") }, singleLine = true,
                    shape = RoundedCornerShape(12.dp))
                OutlinedTextField(safeInput, { safeInput = it }, Modifier.weight(1f), label = { Text("Batas aman") }, singleLine = true,
                    shape = RoundedCornerShape(12.dp))
            }
            GradientPillButton("Simpan pengaturan toko", {
                val l = lowInput.trim().toIntOrNull()
                val s = safeInput.trim().toIntOrNull()
                if (name.isBlank() || l == null || s == null || l < 0 || s <= l) vm.notify("Nama dan ambang stok tidak valid (aman > menipis).")
                else vm.saveSettings(name, l, s)
            }, Modifier.fillMaxWidth())
        }

        // Tema Terang / Gelap / Sistem (memiliki semantics.selected untuk aksesibilitas)
        StokyCard(Modifier.fillMaxWidth()) {
            EyebrowText("TAMPILAN")
            Text("Tema aplikasi", style = MaterialTheme.typography.titleLarge)
            listOf(
                Triple("system", "Sistem", "Ikuti tema perangkat"),
                Triple("light", "Terang", "Selalu gunakan tema terang"),
                Triple("dark", "Gelap", "Selalu gunakan tema gelap"),
            ).forEach { (key, title, desc) ->
                val isSelected = theme == key
                Surface(
                    Modifier.fillMaxWidth()
                        .testTag("theme-$key")
                        .semantics { this.selected = isSelected }
                        .clickable { vm.setTheme(key) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) c.softAccentBg else MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else c.cardBorder),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isSelected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Ruang Tampilan · Color Studio & Glass Lab (peningkatan native dari Stoky v1.7.50.1)
        StokyCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(13.dp))
                        .background(Brush.linearGradient(listOf(c.btnGradStart, c.btnGradEnd))),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.onPrimary) }
                Column(Modifier.weight(1f)) {
                    EyebrowText("STOKY STUDIO")
                    Text("Color Studio & Kaca", style = MaterialTheme.typography.titleLarge)
                }
                StatusPill("LIVE", PillTone.SUCCESS)
            }
            Text("Pilih karakter warna atau masukkan kode HEX. Kontras WCAG AA dijaga otomatis.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            // Grid 5 preset warna
            AccentPreset.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { preset ->
                        val active = accentPreset == preset.id
                        val swatchColor = ColorContrast.toColor(preset.hex)
                        Surface(
                            Modifier.weight(1f).semantics { this.selected = active }.clickable {
                                hexInput = preset.hex
                                vm.setAccent(preset.id, preset.hex)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) c.softAccentBg else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) MaterialTheme.colorScheme.primary else c.cardBorder),
                        ) {
                            Row(Modifier.padding(horizontal = 9.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(swatchColor))
                                Column(Modifier.weight(1f)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(preset.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (active) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                    }
                                    Text(preset.subtitle, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // Custom HEX input (rapi tanpa terpotong!)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    hexInput, { hexInput = it.take(7) },
                    Modifier.weight(1f),
                    label = { Text("Warna HEX kustom") },
                    placeholder = { Text("#9A6700") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                GradientPillButton("Terapkan", {
                    val normalized = ColorContrast.normalizeHex(hexInput)
                    if (normalized == null) vm.notify("Format HEX tidak valid. Contoh: #9A6700")
                    else { hexInput = normalized; vm.setAccent("manual", normalized) }
                })
            }
            if (c.wasAdjusted) {
                Text("Warna disesuaikan otomatis ke ${c.accentHex} agar kontras tetap terbaca.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            HorizontalDivider(color = c.cardBorder)
            Text("Tingkat kaca kartu", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("tinggi" to "Tinggi", "sedang" to "Sedang", "solid" to "Solid").forEach { (id, label) ->
                    FilterChip(
                        glassLevel == id, { vm.setGlassLevel(id) }, { Text(label) },
                        shape = RoundedCornerShape(999.dp),
                    )
                }
            }
        }

        // Notifikasi & OCR Pintar
        StokyCard(Modifier.fillMaxWidth()) {
            EyebrowText("CERDAS & OTOMATIS")
            Text("Pengingat & OCR", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pengingat stok minimum", style = MaterialTheme.typography.titleSmall)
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
            HorizontalDivider(color = c.cardBorder)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Bantuan awan OCR (opsional)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (cloudOcr) "Aktif: tampilkan saran AI daring bila hasil ML Kit lokal belum menemukan baris."
                        else "Nonaktif: semua foto nota hanya dibaca di perangkat (ML Kit).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = cloudOcr, onCheckedChange = { vm.setCloudOcrFallback(it) })
            }
            SoftPillButton("Reset sesi AI daring", {
                scope.launch {
                    OnlineReceiptClient.clearSession()
                    vm.notify("Sesi AI anonim dibersihkan.")
                }
            }, Modifier.fillMaxWidth())
        }

        StokyCard(Modifier.fillMaxWidth()) {
            EyebrowText("INTEGRITAS & PEMULIHAN")
            Text("Data dan pemulihan", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientPillButton("Backup JSON", { backup.launch("backup-stoky-${LocalDate.now()}.json") }, Modifier.weight(1f))
                SoftPillButton("Pulihkan JSON", { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, Modifier.weight(1f))
            }
            SoftPillButton("Periksa integritas database", {
                val request = OneTimeWorkRequestBuilder<DatabaseCheckWorker>().build()
                WorkManager.getInstance(context).enqueue(request); checkId = request.id
            }, Modifier.fillMaxWidth())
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
            SoftPillButton("Impor data aplikasi lama", {
                LegacyStorageReader(context).read { raw ->
                    if (raw == null) vm.notify("Data WebView lama tidak ditemukan atau tidak dapat dibaca.")
                    else try { legacy = LegacyImport.preview(raw) to raw }
                    catch (e: Exception) { vm.notify(e.message ?: "Data lama tidak valid.") }
                }
            }, Modifier.fillMaxWidth(), enabled = vm.data.items.isEmpty())
        }

        StokyCard(Modifier.fillMaxWidth()) {
            EyebrowText("IMPOR & EKSPOR")
            Text("CSV, XLSX & Riwayat", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftPillButton("Impor CSV", { csv.launch(arrayOf("text/*", "application/octet-stream", "application/vnd.ms-excel")) }, Modifier.weight(1f))
                SoftPillButton("Impor XLSX", { xlsx.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftPillButton("Template CSV", { template.launch("template-stoky.csv") }, Modifier.weight(1f))
                SoftPillButton("Ekspor CSV", { export.launch("stoky-stok-${LocalDate.now()}.csv") }, Modifier.weight(1f))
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
