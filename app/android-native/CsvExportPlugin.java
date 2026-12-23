package com.stoky.kyy;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Simpan CSV atau backup JSON melalui Android Storage Access Framework, tanpa izin storage luas. */
@CapacitorPlugin(name = "CsvExport")
public class CsvExportPlugin extends Plugin {
    @PluginMethod
    public void save(PluginCall call) {
        String mime = "application/json".equals(call.getString("mimeType")) ? "application/json" : "text/csv";
        String ext = "application/json".equals(mime) ? ".json" : ".csv";
        String filename = call.getString("filename", "stokhp" + ext);
        String content = call.getString("content");
        if (content == null) {
            call.reject("Konten file kosong.");
            return;
        }
        filename = sanitizeFilename(filename, ext);
        if (filename.isEmpty()) filename = "stokhp" + ext;

        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mime);
        intent.putExtra(Intent.EXTRA_TITLE, filename);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.putExtra("android.provider.extra.INITIAL_URI", Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
        }
        startActivityForResult(call, intent, "csvDocumentResult");
    }

    @ActivityCallback
    private void csvDocumentResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) {
            JSObject canceled = new JSObject();
            canceled.put("saved", false);
            call.resolve(canceled);
            return;
        }
        Uri uri = result.getData().getData();
        String content = call.getString("content", "");
        try (OutputStream out = getContext().getContentResolver().openOutputStream(uri, "w")) {
            if (out == null) throw new IllegalStateException("Lokasi file tidak dapat dibuka.");
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
            JSObject saved = new JSObject();
            saved.put("saved", true);
            saved.put("uri", uri.toString());
            call.resolve(saved);
        } catch (Exception e) {
            call.reject("Gagal menyimpan file: " + e.getMessage(), e);
        }
    }

    private String sanitizeFilename(String name, String ext) {
        if (name == null) return "";
        String safe = name.trim().replaceAll("[<>:\"/\\\\|?*\\p{Cntrl}]", "-");
        safe = safe.replaceAll("\\s+", "-").replaceAll("-+", "-").replaceAll("^[.]+|[. -]+$", "");
        if (safe.toLowerCase().endsWith(ext)) safe = safe.substring(0, safe.length() - ext.length());
        if (safe.length() > 96) safe = safe.substring(0, 96).replaceAll("[. -]+$", "");
        if (safe.matches("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])")) safe = "stok-" + safe;
        return safe.isEmpty() ? "" : safe + ext;
    }
}
