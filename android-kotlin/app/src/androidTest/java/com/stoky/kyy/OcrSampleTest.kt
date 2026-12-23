package com.stoky.kyy

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sampel sintetis dari tes Capacitor lama. Tidak mewakili akurasi nota lapangan. */
class OcrSampleTest {
    @Test fun readsBundledSamples() = runBlocking<Unit> {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val results = (1..3).map { page ->
                val bitmap = assets.open("nota-$page.png").use { BitmapFactory.decodeStream(it) }
                    ?: error("Gambar sampel tidak valid")
                val start = SystemClock.elapsedRealtime()
                try {
                    val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text
                    Log.i("StokyOcrBenchmark", "page=$page ms=${SystemClock.elapsedRealtime() - start} chars=${text.length}")
                    assertTrue("OCR kosong pada halaman $page", text.isNotBlank())
                    text
                } finally { bitmap.recycle() }
            }
            val totalFound = Regex("""2[.,\s]?198[.,\s]?000""").containsMatchIn(results.joinToString("\n"))
            Log.i("StokyOcrBenchmark", "printedTotal2198000Found=$totalFound")
        } finally { recognizer.close() }
    }
}
