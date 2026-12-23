package com.stoky.kyy.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.DeviceCatalog
import com.stoky.kyy.data.PhoneMatcher
import com.stoky.kyy.data.StockAvailability
import com.stoky.kyy.data.backupJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import java.io.File
import java.net.URLEncoder

@Composable
fun PhoneScannerScreen(vm: StokViewModel) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val controller = remember(context) { LifecycleCameraController(context) }
    val busy by vm.busy.collectAsStateWithLifecycle()

    var cameraOpen by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }
    var queryText by remember { mutableStateOf("") }
    var catalog by remember { mutableStateOf(DeviceCatalog()) }

    LaunchedEffect(Unit) {
        catalog = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("sparepart-catalog.json").bufferedReader()
                    .use { backupJson.decodeFromString<DeviceCatalog>(it.readText()) }
            }.getOrDefault(DeviceCatalog())
        }
    }

    fun scanFile(file: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 16_000_000L) {
            file.delete()
            vm.notify("Gambar tidak valid atau melebihi 16 megapiksel.")
            return
        }
        cameraOpen = false
        torchOn = false
        processing = true
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            recognizer.process(InputImage.fromFilePath(context, Uri.fromFile(file)))
                .addOnSuccessListener { result ->
                    if (result.text.isBlank()) vm.notify("Teks model tidak terbaca. Ketik merek atau kode model secara manual.")
                    else queryText = result.text
                }
                .addOnFailureListener { vm.notify("OCR perangkat gagal. Ketik model secara manual.") }
                .addOnCompleteListener {
                    processing = false
                    recognizer.close()
                    file.delete()
                }
        } catch (_: Exception) {
            processing = false
            recognizer.close()
            file.delete()
            vm.notify("Gambar gagal dibaca.")
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraOpen = true else vm.notify("Izin kamera ditolak. Gunakan galeri atau input manual.")
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val file = File.createTempFile("hp-", ".img", context.cacheDir)
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(65536); var size = 0L
                        while (true) {
                            val n = input.read(buffer); if (n < 0) break
                            size += n; require(size <= 10 * 1024 * 1024) { "Gambar maksimal 10 MB." }
                            output.write(buffer, 0, n)
                        }
                    }
                } ?: error("Gambar tidak dapat dibaca.")
                scanFile(file)
            } catch (e: Exception) { file.delete(); vm.notify(e.message ?: "Gambar gagal dibaca.") }
        }
    }

    DisposableEffect(cameraOpen, owner) {
        if (cameraOpen) controller.bindToLifecycle(owner)
        onDispose { controller.enableTorch(false); controller.unbind() }
    }

    val detection = remember(queryText, catalog, vm.data.items) {
        PhoneMatcher.analyze(queryText, catalog, vm.data.items)
    }
    val c = StokyTheme.colors

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Viewfinder futuris dengan bingkai sudut & tombol shutter bulat seperti mockup
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (cameraOpen) 340.dp else 210.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF0E1428), Color(0xFF1A1E3F))))
                .border(1.dp, c.cardBorder, RoundedCornerShape(24.dp)),
        ) {
            if (cameraOpen) {
                AndroidView(
                    factory = { ctx -> PreviewView(ctx).also { it.controller = controller } },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Phone, null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(44.dp))
                    Text("Arahkan kamera ke bagian belakang HP", style = MaterialTheme.typography.titleSmall, color = Color.White)
                    Text("OCR lokal ML Kit · cocokkan katalog & stok STOKY",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.72f))
                }
            }

            // Corner viewfinder brackets
            Canvas(Modifier.fillMaxSize().padding(22.dp)) {
                val len = 28.dp.toPx()
                val sw = 3.dp.toPx()
                val col = Color.White.copy(alpha = 0.85f)
                // top-left
                drawLine(col, Offset(0f, 0f), Offset(len, 0f), sw, StrokeCap.Round)
                drawLine(col, Offset(0f, 0f), Offset(0f, len), sw, StrokeCap.Round)
                // top-right
                drawLine(col, Offset(size.width, 0f), Offset(size.width - len, 0f), sw, StrokeCap.Round)
                drawLine(col, Offset(size.width, 0f), Offset(size.width, len), sw, StrokeCap.Round)
                // bottom-left
                drawLine(col, Offset(0f, size.height), Offset(len, size.height), sw, StrokeCap.Round)
                drawLine(col, Offset(0f, size.height), Offset(0f, size.height - len), sw, StrokeCap.Round)
                // bottom-right
                drawLine(col, Offset(size.width, size.height), Offset(size.width - len, size.height), sw, StrokeCap.Round)
                drawLine(col, Offset(size.width, size.height), Offset(size.width, size.height - len), sw, StrokeCap.Round)
            }

            if (cameraOpen) {
                IconButton(
                    {
                        torchOn = !torchOn
                        controller.enableTorch(torchOn)
                    },
                    Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                ) {
                    Icon(Icons.Default.Star, "Lampu flash", tint = if (torchOn) Color(0xFFFDE047) else Color.White)
                }
            }
        }

        // Bilah kontrol kamera: Galeri | Shutter bulat neon | Tutup/Reset
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                { gallery.launch(arrayOf("image/jpeg", "image/png")) },
                Modifier.size(48.dp).clip(CircleShape).background(c.cardSurface).border(1.dp, c.cardBorder, CircleShape),
                enabled = !processing,
            ) {
                Icon(Icons.Default.Add, "Pilih foto galeri", tint = MaterialTheme.colorScheme.onSurface)
            }
            Box(
                Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFF7C3AED))))
                    .clickable(enabled = !processing) {
                        if (!cameraOpen) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                                cameraOpen = true else permission.launch(Manifest.permission.CAMERA)
                        } else {
                            val file = File.createTempFile("hp-cam-", ".jpg", context.cacheDir)
                            processing = true
                            controller.takePicture(
                                ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(result: ImageCapture.OutputFileResults) { scanFile(file) }
                                    override fun onError(exception: ImageCaptureException) {
                                        file.delete(); processing = false; vm.notify("Kamera gagal mengambil gambar.")
                                    }
                                },
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White))
            }
            IconButton(
                { if (cameraOpen) cameraOpen = false else queryText = "" },
                Modifier.size(48.dp).clip(CircleShape).background(c.cardSurface).border(1.dp, c.cardBorder, CircleShape),
            ) {
                Icon(if (cameraOpen) Icons.Default.Close else Icons.Default.Refresh,
                    if (cameraOpen) "Tutup kamera" else "Bersihkan",
                    tint = MaterialTheme.colorScheme.onSurface)
            }
        }

        if (processing) LinearProgressIndicator(Modifier.fillMaxWidth())

        // Pencarian manual alternatif
        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
            OutlinedTextField(
                queryText, { queryText = it },
                Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                label = { Text("Teks OCR / ketik merek & model (mis. SM-A155F)") },
                minLines = 2,
                shape = RoundedCornerShape(14.dp),
            )
            if (queryText.isNotBlank()) {
                SoftPillButton("Cari info online (HTTPS)", {
                    val q = (detection.detectedBrands + detection.detectedCodes).ifEmpty { listOf(queryText.take(60)) }
                        .joinToString(" ") + " sparepart specs"
                    val encoded = URLEncoder.encode(q, "UTF-8")
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")))
                    }.onFailure { vm.notify("Browser tidak tersedia.") }
                }, Modifier.fillMaxWidth())
            }
        }

        // Hasil Scan: Match % nyata + status TERSEDIA / TIDAK TERSEDIA / BELUM TERDAFTAR
        if (queryText.isNotBlank()) {
            val (statusLabel, statusTone, statusSummary) = when (detection.overallAvailability) {
                StockAvailability.TERSEDIA -> Triple(
                    "TERSEDIA",
                    PillTone.SUCCESS,
                    "${detection.totalStockQty} unit siap pakai dari ${detection.stockMatches.size} item terdaftar.",
                )
                StockAvailability.TIDAK_TERSEDIA -> Triple(
                    "TIDAK TERSEDIA",
                    PillTone.DANGER,
                    "Tercatat ${detection.stockMatches.size} item di STOKY, tetapi stok aktual 0 unit.",
                )
                StockAvailability.BELUM_TERDAFTAR -> Triple(
                    "BELUM TERDAFTAR",
                    PillTone.WARNING,
                    "Model ini belum punya komponen terdaftar di database stok STOKY.",
                )
            }
            StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(18.dp))
                            .background(Brush.verticalGradient(listOf(c.softAccentBg, Color(0xFF1F244A)))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Phone, null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(32.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            detection.catalogMatches.firstOrNull()?.entry?.deviceName
                                ?: listOfNotNull(
                                    detection.detectedBrands.firstOrNull(),
                                    detection.detectedCodes.firstOrNull(),
                                ).joinToString(" ").ifBlank { "Hasil Pemindaian" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        StatusPill(statusLabel, statusTone)
                        Text(statusSummary, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (detection.overallMatchScore > 0) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = c.successContainer,
                            contentColor = c.success,
                            border = BorderStroke(1.dp, c.success.copy(alpha = 0.4f)),
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${detection.overallMatchScore}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                                Text("Match", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (detection.detectedBrands.isNotEmpty() || detection.detectedCodes.isNotEmpty()) {
                    HorizontalDivider(color = c.cardBorder)
                    Text(
                        listOfNotNull(
                            detection.detectedBrands.takeIf { it.isNotEmpty() }?.let { "Merek: ${it.joinToString(", ")}" },
                            detection.detectedCodes.takeIf { it.isNotEmpty() }?.let { "Kode: ${it.joinToString(", ")}" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionTitle("Komponen yang Cocok (Stok)", "${detection.stockMatches.size} item")
        if (detection.stockMatches.isEmpty()) {
            Text(
                if (queryText.isBlank()) "Scan atau ketik model HP untuk mencocokkan stok lokal."
                else "BELUM TERDAFTAR — tidak ada barang stok yang cocok dengan model ini.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            detection.stockMatches.forEach { item ->
                val available = item.qty > 0L
                StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(38.dp).clip(CircleShape)
                                .background(if (available) c.successContainer else c.dangerContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (available) Icons.Default.Check else Icons.Default.Close,
                                null,
                                tint = if (available) c.success else c.danger,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Stok: ${item.qty} unit · ${rp(item.sellPrice)}" +
                                if (item.location.isNotBlank()) " · Rak ${item.location}" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SoftPillButton("+ Kasir", { vm.addToCart(item.id, 1) }, enabled = !busy && available)
                    }
                }
            }
        }

        SectionTitle("Referensi Katalog Perangkat", "${detection.catalogMatches.size} referensi")
        if (detection.catalogMatches.isEmpty()) {
            Text(
                if (queryText.isBlank()) "Katalog lokal berisi referensi persamaan LCD & baterai."
                else "Belum ada kecocokan tepat di katalog lokal. Verifikasi lewat pencarian online HTTPS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            detection.catalogMatches.forEach { match ->
                val entry = match.entry
                val matchTone = when (match.availability) {
                    StockAvailability.TERSEDIA -> PillTone.SUCCESS
                    StockAvailability.TIDAK_TERSEDIA -> PillTone.DANGER
                    StockAvailability.BELUM_TERDAFTAR -> PillTone.WARNING
                }
                StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            EyebrowText("${entry.brand} · ${entry.category}")
                            Text(entry.deviceName, style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(match.availability.label, matchTone)
                    }
                    Text("${entry.component} · ${match.totalQty} unit", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                    if (entry.batteryModel.isNotBlank()) StatusPill("Baterai: ${entry.batteryModel}", PillTone.INFO)
                    entry.models.forEach {
                        Text("• ${it.name} (${it.code})", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (entry.caution.isNotBlank()) Text(entry.caution, style = MaterialTheme.typography.bodySmall,
                        color = c.warning)
                }
            }
        }
    }
}
