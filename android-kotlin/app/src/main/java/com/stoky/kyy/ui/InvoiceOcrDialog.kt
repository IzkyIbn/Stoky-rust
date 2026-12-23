package com.stoky.kyy.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CameraX captures an invoice image; bundled on-device ML Kit OCR extracts text.
 * The user can correct the result before accepting the first non-empty line as invoice number.
 */
@Composable
fun InvoiceOcrDialog(
    onDismiss: () -> Unit,
    onUseInvoiceNumber: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var busy by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf(false) }
    var recognizedText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val cameraActive = remember { AtomicBoolean(true) }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (!granted) error = "Izin kamera diperlukan untuk memindai faktur."
    }

    val latestCameraProvider = rememberUpdatedState(cameraProvider)
    DisposableEffect(lifecycleOwner) {
        onDispose {
            cameraActive.set(false)
            latestCameraProvider.value?.unbindAll()
            imageCapture = null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pindai faktur pemasok") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Ambil foto faktur. Teks dibaca di perangkat; periksa dan koreksi nomor faktur sebelum digunakan.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!hasPermission) {
                    Text("STOKY memerlukan izin kamera untuk mengambil foto faktur.")
                    Button(onClick = { requestPermission.launch(Manifest.permission.CAMERA) }) {
                        Text("Izinkan kamera")
                    }
                } else if (captured) {
                    OutlinedTextField(
                        value = recognizedText,
                        onValueChange = { recognizedText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 340.dp),
                        label = { Text("Hasil OCR — koreksi menjadi nomor faktur") },
                        minLines = 5,
                    )
                    OutlinedButton(
                        onClick = {
                            recognizedText = ""
                            captured = false
                            error = ""
                        },
                        enabled = !busy,
                    ) { Text("Ambil ulang foto") }
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().height(280.dp),
                        factory = { viewContext ->
                            PreviewView(viewContext).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                val future = ProcessCameraProvider.getInstance(viewContext)
                                future.addListener({
                                    try {
                                        val provider = future.get()
                                        if (!cameraActive.get()) {
                                            provider.unbindAll()
                                            return@addListener
                                        }
                                        val preview = Preview.Builder().build().also {
                                            it.setSurfaceProvider(surfaceProvider)
                                        }
                                        val capture = ImageCapture.Builder()
                                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                            .build()
                                        provider.unbindAll()
                                        provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            capture,
                                        )
                                        cameraProvider = provider
                                        imageCapture = capture
                                    } catch (e: Exception) {
                                        error = "Kamera tidak dapat dibuka: ${e.message}"
                                    }
                                }, ContextCompat.getMainExecutor(viewContext))
                            }
                        },
                    )
                    Button(
                        onClick = {
                            val capture = imageCapture
                            if (capture == null || busy) {
                                error = "Kamera masih disiapkan. Coba lagi sebentar."
                            } else {
                                busy = true
                                error = ""
                                val photo = File(
                                    context.cacheDir,
                                    "stoky-invoice-${System.currentTimeMillis()}.jpg",
                                )
                                val options = ImageCapture.OutputFileOptions.Builder(photo).build()
                                capture.takePicture(
                                    options,
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                            cameraProvider?.unbindAll()
                                            cameraProvider = null
                                            imageCapture = null
                                            try {
                                                val image = InputImage.fromFilePath(context, Uri.fromFile(photo))
                                                val recognizer = TextRecognition.getClient(
                                                    TextRecognizerOptions.DEFAULT_OPTIONS,
                                                )
                                                recognizer.process(image)
                                                    .addOnSuccessListener { result ->
                                                        recognizedText = result.text
                                                        captured = true
                                                        if (result.text.isBlank()) {
                                                            error = "Teks tidak terbaca. Atur fokus/cahaya lalu ambil ulang."
                                                        }
                                                    }
                                                    .addOnFailureListener { exception ->
                                                        error = "OCR gagal: ${exception.message}"
                                                    }
                                                    .addOnCompleteListener {
                                                        recognizer.close()
                                                        photo.delete()
                                                        busy = false
                                                    }
                                            } catch (e: Exception) {
                                                photo.delete()
                                                busy = false
                                                error = "Foto faktur tidak dapat diproses: ${e.message}"
                                            }
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            cameraProvider?.unbindAll()
                                            cameraProvider = null
                                            imageCapture = null
                                            photo.delete()
                                            busy = false
                                            error = "Gagal mengambil foto: ${exception.message}"
                                        }
                                    },
                                )
                            }
                        },
                        enabled = !busy && imageCapture != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (busy) "Membaca faktur…" else "Ambil foto & baca teks")
                    }
                }
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (captured) {
                TextButton(
                    onClick = {
                        val invoice = recognizedText.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                        if (invoice.isBlank()) error = "Nomor faktur belum diisi."
                        else onUseInvoiceNumber(invoice)
                    },
                    enabled = recognizedText.isNotBlank(),
                ) { Text("Gunakan nomor faktur") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Tutup") } },
    )
}
