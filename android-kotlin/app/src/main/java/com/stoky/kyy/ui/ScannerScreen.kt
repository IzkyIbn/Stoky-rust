package com.stoky.kyy.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.stoky.kyy.StokViewModel
import com.stoky.kyy.data.ReceiptParser
import com.stoky.kyy.data.OnlineReceiptClient
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await

private data class ReviewLine(val id: String = UUID.randomUUID().toString(), val name: String = "",
    val product: String = "", val qty: String = "", val price: String = "", val rememberAlias: Boolean = false,
    val warning: String = "", val printedSubtotal: Long? = null)

@Composable
fun ScannerScreen(vm: StokViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val scope = rememberCoroutineScope()
    val controller = remember(context) { LifecycleCameraController(context) }
    var camera by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<File?>(null) }
    var text by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var invoice by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("0") }
    var tax by remember { mutableStateOf("0") }
    var shipping by remember { mutableStateOf("0") }
    var fees by remember { mutableStateOf("0") }
    var printedTotal by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf<List<ReviewLine>>(emptyList()) }
    var confirm by remember { mutableStateOf(false) }
    var onlineConsent by remember { mutableStateOf(false) }
    var onlineWarnings by remember { mutableStateOf<List<String>>(emptyList()) }
    fun recognize(file: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth.toLong() * bounds.outHeight > 16_000_000L) {
            file.delete(); vm.notify("Gambar tidak valid atau melebihi 16 megapiksel."); return
        }
        image?.delete(); image = file; onlineWarnings = emptyList(); camera = false; processing = true
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            recognizer.process(InputImage.fromFilePath(context, android.net.Uri.fromFile(file)))
                .addOnSuccessListener { result -> text = listOf(text, result.text).filter { it.isNotBlank() }.joinToString("\n"); lines = emptyList() }
                .addOnFailureListener { vm.notify("OCR gagal. Isi teks secara manual.") }
                .addOnCompleteListener { processing = false; recognizer.close() }
        } catch (e: Exception) {
            processing = false; recognizer.close(); vm.notify("Gambar gagal dibaca.")
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val file = File.createTempFile("nota-", ".img", context.cacheDir)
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
                recognize(file)
            } catch (e: Exception) { file.delete(); vm.notify(e.message ?: "Gambar gagal dibaca.") }
        }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            processing = true
            val file = File.createTempFile("nota-pdf-", ".pdf", context.cacheDir)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val extracted = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(65536); var size = 0
                            while (true) {
                                val n = input.read(buffer); if (n < 0) break
                                size += n; require(size <= 20 * 1024 * 1024) { "PDF maksimal 20 MB." }
                                output.write(buffer, 0, n)
                            }
                        }
                    } ?: error("PDF tidak dapat dibaca.")
                    val pages = mutableListOf<String>()
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            require(renderer.pageCount in 1..10) { "PDF maksimal 10 halaman." }
                            for (i in 0 until renderer.pageCount) {
                                renderer.openPage(i).use { page ->
                                    val scale = 1600f / maxOf(page.width, page.height)
                                    val bitmap = Bitmap.createBitmap(maxOf(1, (page.width * scale).toInt()),
                                        maxOf(1, (page.height * scale).toInt()), Bitmap.Config.ARGB_8888)
                                    try {
                                        bitmap.eraseColor(android.graphics.Color.WHITE)
                                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        pages.add(recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text)
                                    } finally { bitmap.recycle() }
                                }
                            }
                        }
                    }
                    pages.joinToString("\n")
                }
                text = listOf(text, extracted).filter { it.isNotBlank() }.joinToString("\n"); lines = emptyList()
            } catch (e: Exception) { vm.notify(e.message ?: "PDF gagal dipindai.") }
            finally { processing = false; recognizer.close(); file.delete() }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) camera = true else vm.notify("Izin kamera diperlukan. Galeri tetap dapat digunakan.")
    }
    DisposableEffect(camera, owner) {
        if (camera) controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    DisposableEffect(Unit) { onDispose { image?.delete() } }
    val products = vm.data.items.filter { it.active }
    val options = products.map { it.id to "${it.sku} · ${it.name}" }
    fun update(id: String, change: (ReviewLine) -> ReviewLine) {
        lines = lines.map { if (it.id == id) change(it) else it }
    }
    if (onlineConsent) AlertDialog(onDismissRequest = { onlineConsent = false },
        title = { Text("Kirim foto ke layanan AI?") },
        text = { Text("Foto terakhir dikirim melalui Cloudflare ke Google Gemini atau Workers AI untuk dibaca. Firebase membuat sesi anonim. Foto dapat memuat data pribadi. Hasil akan mengganti baris draf dan tetap perlu diperiksa.") },
        confirmButton = { TextButton({
            onlineConsent = false
            val file = image
            if (file != null) scope.launch {
                processing = true
                try {
                    val result = OnlineReceiptClient.read(file)
                    lines = result.lines.map { row -> ReviewLine(name = row.name, qty = row.qty.toString(),
                        price = row.unitPrice.toString(), printedSubtotal = row.subtotal, warning = "Periksa hasil AI") }
                    printedTotal = result.printedTotal?.toString().orEmpty()
                    onlineWarnings = result.warnings
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { vm.notify("AI daring gagal. Periksa koneksi dan konfigurasi layanan. OCR lokal tetap tersedia.") }
                finally { processing = false }
            }
        }) { Text("Setujui dan kirim") } },
        dismissButton = { TextButton({ onlineConsent = false }) { Text("Batal") } })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            EyebrowText("SMART INVOICE SCANNER")
            Text("Pindai Nota", style = MaterialTheme.typography.headlineSmall)
            Text("OCR lokal berjalan di perangkat (ML Kit). AI daring hanya dikirim setelah persetujuan.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StokyCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientPillButton("Kamera", {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                        camera = true else permission.launch(Manifest.permission.CAMERA)
                }, Modifier.weight(1f), enabled = !processing)
                SoftPillButton("Galeri", { gallery.launch(arrayOf("image/jpeg", "image/png")) }, Modifier.weight(1f), enabled = !processing)
                SoftPillButton("PDF", { pdf.launch(arrayOf("application/pdf")) }, Modifier.weight(1f), enabled = !processing)
            }
        }
        if (camera) {
            AndroidView(factory = { ctx -> PreviewView(ctx).also { it.controller = controller } },
                modifier = Modifier.fillMaxWidth().height(260.dp))
            Button({
                val file = File.createTempFile("kamera-", ".jpg", context.cacheDir)
                processing = true
                controller.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(result: ImageCapture.OutputFileResults) { processing = false; recognize(file) }
                        override fun onError(exception: ImageCaptureException) {
                            file.delete(); processing = false; vm.notify("Kamera gagal mengambil gambar.")
                        }
                    })
            }, enabled = !processing) { Text("Ambil foto") }
            TextButton({ camera = false }) { Text("Tutup kamera") }
        }
        image?.let { file ->
            val bitmap = remember(file) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, opts)
                opts.inSampleSize = 1
                while (opts.outWidth / opts.inSampleSize > 800 || opts.outHeight / opts.inSampleSize > 800) opts.inSampleSize *= 2
                opts.inJustDecodeBounds = false
                BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
            }
            bitmap?.let { Image(it, "Pratinjau nota", Modifier.fillMaxWidth().height(160.dp)) }
        }
        if (image != null) {
            val cloudOcrEnabled by vm.cloudOcrFallback.collectAsStateWithLifecycle()
            if (cloudOcrEnabled && text.isNotBlank() && lines.isEmpty()) {
                StatusPill("Hasil lokal belum terbaca — coba AI daring dengan persetujuan", PillTone.WARNING)
            }
            OutlinedButton({ onlineConsent = true }, enabled = !processing) { Text("Baca foto terakhir dengan AI daring") }
        }
        onlineWarnings.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (processing) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Teks nota, dapat diedit") }, minLines = 4)
        Pick("supplier", supplier, vm.data.suppliers.filter { it.active }.map { it.id to it.name }) { supplier = it }
        val duplicateInvoice = supplier.isNotBlank() && invoice.isNotBlank() &&
            vm.data.purchases.any { it.supplierId == supplier && it.invoice.equals(invoice.trim(), true) }
        Entry("Nomor invoice", invoice) { invoice = it }
        if (duplicateInvoice) {
            Text("Peringatan: Nomor invoice ini sudah pernah diterima untuk supplier yang dipilih.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Entry("Tanggal invoice YYYY-MM-DD (opsional)", date) { date = it }
        Entry("Diskon", discount) { discount = it }
        Entry("Pajak", tax) { tax = it }
        Entry("Ongkir", shipping) { shipping = it }
        Entry("Biaya tambahan", fees) { fees = it }
        Entry("Total tercetak (opsional)", printedTotal) { printedTotal = it }
        OutlinedButton({
            val header = ReceiptParser.extractHeader(text)
            if (invoice.isBlank() && header.invoice.isNotBlank()) invoice = header.invoice
            if (date.isBlank() && header.date.isNotBlank()) date = header.date
            if (printedTotal.isBlank() && header.printedTotal != null) printedTotal = header.printedTotal.toString()
            lines = ReceiptParser.parse(text).map { draft ->
                ReviewLine(name = draft.name, qty = draft.qty?.toString().orEmpty(), price = draft.unitPrice?.toString().orEmpty(),
                    warning = draft.warning, printedSubtotal = draft.printedSubtotal)
            }
        }, enabled = text.isNotBlank()) { Text("Buat baris untuk ditinjau") }
        val computedTotal = runCatching {
            val sub = lines.fold(0L) { sum, l ->
                val q = l.qty.toLongOrNull() ?: 0L
                val p = l.price.toLongOrNull() ?: 0L
                Math.addExact(sum, Math.multiplyExact(q, p))
            }
            val disc = discount.toLongOrNull() ?: 0L
            val t = tax.toLongOrNull() ?: 0L
            val ship = shipping.toLongOrNull() ?: 0L
            val fee = fees.toLongOrNull() ?: 0L
            Math.addExact(Math.addExact(sub - disc, t), Math.addExact(ship, fee))
        }.getOrNull()
        if (lines.isNotEmpty() && computedTotal != null) {
            val printed = printedTotal.toLongOrNull()
            val mismatch = printed != null && printed != computedTotal
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Perbandingan total", style = MaterialTheme.typography.titleSmall)
                    Text("Total hitung: ${rp(computedTotal)}", style = MaterialTheme.typography.bodyMedium)
                    if (printed != null) {
                        Text("Total nota: ${rp(printed)}", style = MaterialTheme.typography.bodyMedium)
                        if (mismatch) Text("Selisih: ${rp(computedTotal - printed)} — periksa kembali item & biaya!",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        else Text("Cocok dengan total tercetak.", color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        lines.forEach { line ->
            key(line.id) {
                val matches = remember(line.name, supplier, products, vm.data.aliases) {
                    ReceiptParser.matches(line.name, supplier, products, vm.data.aliases)
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Entry("Nama pada nota", line.name) { v -> update(line.id) { it.copy(name = v) } }
                        Entry("Jumlah", line.qty) { v -> update(line.id) { it.copy(qty = v) } }
                        Entry("Harga satuan", line.price) { v -> update(line.id) { it.copy(price = v) } }
                        if (line.warning.isNotBlank()) Text(line.warning, style = MaterialTheme.typography.bodySmall)
                        val calculated = runCatching { Math.multiplyExact(line.qty.toLong(), line.price.toLong()) }.getOrNull()
                        if (line.printedSubtotal != null && calculated != line.printedSubtotal)
                            Text("Subtotal berbeda dari nota.", color = MaterialTheme.colorScheme.error)
                        if (matches.isNotEmpty()) Text("Kandidat: " + matches.take(3).joinToString(" · ") {
                            "${it.item.name} (${it.score}/100)"
                        }, style = MaterialTheme.typography.bodySmall)
                        Pick("barang", line.product, matches.map { it.item.id to it.item.name } +
                            options.filter { option -> matches.none { it.item.id == option.first } }) { v -> update(line.id) { it.copy(product = v) } }
                        Row {
                            Checkbox(line.rememberAlias, { v -> update(line.id) { it.copy(rememberAlias = v) } })
                            Text("Ingat nama supplier ini", Modifier.padding(top = 12.dp))
                        }
                        TextButton({ lines = lines.filterNot { it.id == line.id } }) { Text("Hapus baris") }
                    }
                }
            }
        }
        TextButton({ lines = lines + ReviewLine() }) { Text("Tambah baris manual") }
        Button({
            val valid = supplier.isNotBlank() && invoice.isNotBlank() && lines.isNotEmpty() &&
                lines.all { it.product.isNotBlank() && (it.qty.toLongOrNull() ?: 0) > 0 && (it.price.toLongOrNull() ?: -1) >= 0 } &&
                lines.map { it.product }.distinct().size == lines.size &&
                listOf(discount, tax, shipping, fees).all { (it.toLongOrNull() ?: -1) >= 0 } &&
                (printedTotal.isBlank() || (printedTotal.toLongOrNull() ?: -1) >= 0)
            if (valid) {
                val total = runCatching {
                    val subtotal = lines.fold(0L) { sum, l -> Math.addExact(sum, Math.multiplyExact(l.qty.toLong(), l.price.toLong())) }
                    require(discount.toLong() <= subtotal)
                    listOf(tax, shipping, fees).fold(subtotal - discount.toLong()) { sum, v -> Math.addExact(sum, v.toLong()) }
                }.getOrNull()
                if (total == null) vm.notify("Biaya atau jumlah tidak valid.")
                else if (printedTotal.isNotBlank() && printedTotal.toLong() != total)
                    vm.notify("Total berbeda dari nota. Periksa kembali sebelum menerima.")
                else confirm = true
            } else vm.notify("Lengkapi supplier, invoice dan baris unik yang valid.")
        }, enabled = !processing) { Text("Tinjau penerimaan") }
        TextButton(close) { Text("Kembali") }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Terima pembelian?") },
        text = { Text("Stok akan bertambah sesuai ${lines.size} baris yang dipilih.") },
        confirmButton = { TextButton({
            val amounts = lines.associate { it.product to (it.qty.toLong() to it.price.toLong()) }
            val aliases = lines.filter { it.rememberAlias && it.name.isNotBlank() }.associate { it.name to it.product }
            vm.purchase(supplier, invoice, amounts, "", discount.toLong(), tax.toLong(), shipping.toLong(), fees.toLong(), aliases, date = date)
            confirm = false
        }) { Text("Terima") } }, dismissButton = { TextButton({ confirm = false }) { Text("Batal") } })
}
