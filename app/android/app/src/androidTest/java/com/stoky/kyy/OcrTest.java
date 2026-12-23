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
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Menjalankan tombol OCR asli atas nota tiruan dan memastikan proses/hasilnya dapat diaudit. */
@RunWith(AndroidJUnit4.class)
public class OcrTest {
    private String js(ActivityScenario<MainActivity> app, String code) throws Exception {
        return js(app, code, 20);
    }

    private String js(ActivityScenario<MainActivity> app, String code, long timeoutSeconds) throws Exception {
        FutureTask<String> task = new FutureTask<>(() -> {
            final CountDownLatch done = new CountDownLatch(1);
            final String[] out = new String[1];
            app.onActivity(a -> a.getBridge().getWebView().evaluateJavascript(code, v -> {
                out[0] = v;
                done.countDown();
            }));
            if (!done.await(timeoutSeconds, TimeUnit.SECONDS)) {
                throw new AssertionError("Evaluasi JavaScript timeout: " + code);
            }
            if (out[0] == null) throw new AssertionError("Evaluasi JavaScript tidak mengembalikan hasil");
            return out[0];
        });
        new Thread(task, "ocr-webview-js").start();
        try {
            return task.get(timeoutSeconds + 2, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            task.cancel(true);
            throw new AssertionError("Pemanggilan WebView tidak kembali dalam batas waktu: " + code, e);
        }
    }

    @Test
    public void readsReceiptPhotos() throws Exception {
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(8000);
            js(app, "window.__nota = []");
            for (int n = 1; n <= 3; n++) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext()
                        .getAssets().open("nota-" + n + ".png")) {
                    byte[] buf = new byte[8192];
                    for (int r; (r = in.read(buf)) > 0; ) bytes.write(buf, 0, r);
                }
                String data = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
                js(app, "__nota.push(new File([Uint8Array.from(atob('" + data
                        + "'), c => c.charCodeAt(0))], 'nota-" + n + ".png', {type:'image/png'}))");
            }
            js(app, "selectedReceiptFiles = __nota; document.getElementById('runOcrBtn').click()");

            boolean finished = false;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180);
            while (System.nanoTime() < deadline) {
                if ("false".equals(js(app, "receiptJobBusy", 5))) {
                    finished = true;
                    break;
                }
                Thread.sleep(2000);
            }
            if (!finished) throw new AssertionError("OCR tidak selesai dalam 180 detik");

            String result = js(app,
                    "({status: document.getElementById('ocrStatus').textContent,"
                    + "text: document.getElementById('photoText').value, items: prevItems})");
            JSONObject snapshot = new JSONObject(result);
            String status = snapshot.optString("status");
            String text = snapshot.optString("text");
            JSONArray items = snapshot.optJSONArray("items");

            if (!status.contains("3/3 foto")) {
                throw new AssertionError("Tidak semua foto diproses: " + status);
            }
            if (text.trim().isEmpty() || !text.contains("Total: Rp 2.198.000")) {
                throw new AssertionError("Teks/total nota contoh tidak terbaca: " + status);
            }
            if (items == null || items.length() == 0) {
                throw new AssertionError("OCR tidak menghasilkan baris barang: " + status);
            }

            long parsedTotal = 0;
            int parsedQty = 0;
            boolean duplicateFlag = false;
            boolean duplicateName = false;
            Set<String> names = new HashSet<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                parsedTotal += item.optLong("line_total");
                parsedQty += item.optInt("qty");
                String name = item.optString("name");
                if (!name.isEmpty() && !names.add(name)) duplicateName = true;
                String flag = item.optString("flag").toLowerCase();
                if (flag.contains("ganda") || flag.contains("sama dengan baris")) duplicateFlag = true;
            }

            Matcher printedQtyMatch = Pattern.compile("Total Kuantitas:\\s*(\\d+)\\s*item",
                    Pattern.CASE_INSENSITIVE).matcher(text);
            Matcher printedTotalMatch = Pattern.compile("Total:\\s*Rp\\s*([0-9.]+)",
                    Pattern.CASE_INSENSITIVE).matcher(text);
            if (!printedQtyMatch.find()) {
                throw new AssertionError("Kuantitas total pada nota tidak terbaca: " + status);
            }
            if (!printedTotalMatch.find()) {
                throw new AssertionError("Total harga pada nota tidak terbaca: " + status);
            }
            int printedQty = Integer.parseInt(printedQtyMatch.group(1));
            long printedTotal = Long.parseLong(printedTotalMatch.group(1).replace(".", ""));
            boolean mismatch = parsedQty != printedQty || parsedTotal != printedTotal;
            if ((mismatch || duplicateName || duplicateFlag) && !status.contains("PERIKSA")) {
                throw new AssertionError("Selisih/duplikasi tidak ditandai pada status OCR: " + status);
            }

            String dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
            if (dir != null) {
                try (FileOutputStream f = new FileOutputStream(new File(dir, "9-ocr.json"))) {
                    f.write(result.getBytes(StandardCharsets.UTF_8));
                }
            }
        }
    }
}
