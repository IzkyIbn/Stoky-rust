package com.stoky.kyy;

import android.util.Base64;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Menjalankan tombol "Baca Nota (OCR)" asli atas nota tiruan (harga karangan) dan menyimpan hasilnya. */
@RunWith(AndroidJUnit4.class)
public class OcrTest {
    private String js(ActivityScenario<MainActivity> app, String code) throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final String[] out = new String[1];
        app.onActivity(a -> a.getBridge().getWebView().evaluateJavascript(code, v -> { out[0] = v; done.countDown(); }));
        done.await(20, TimeUnit.SECONDS);
        return out[0];
    }

    @Test
    public void readsReceiptPhotos() throws Exception {
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(8000);
            js(app, "window.__nota = []");
            for (int n = 1; n <= 3; n++) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("nota-" + n + ".png")) {
                    byte[] buf = new byte[8192];
                    for (int r; (r = in.read(buf)) > 0; ) bytes.write(buf, 0, r);
                }
                String data = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
                js(app, "__nota.push(new File([Uint8Array.from(atob('" + data + "'), c => c.charCodeAt(0))], 'nota-" + n + ".png', {type:'image/png'}))");
            }
            js(app, "selectedReceiptFiles = __nota; document.getElementById('runOcrBtn').click()");
            for (int i = 0; i < 90; i++) {
                Thread.sleep(2000);
                if ("false".equals(js(app, "receiptJobBusy"))) break;
            }
            String result = js(app, "({status: document.getElementById('ocrStatus').textContent, text: document.getElementById('photoText').value, items: prevItems})");
            String dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
            if (dir == null) return;
            try (FileOutputStream f = new FileOutputStream(new File(dir, "9-ocr.json"))) {
                f.write(result.getBytes(StandardCharsets.UTF_8));
            }
        }
    }
}
