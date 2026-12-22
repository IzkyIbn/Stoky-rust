package com.stoky.kyy;

import android.webkit.JavascriptInterface;
import com.getcapacitor.Plugin;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.stoky.kyy.core.StokyCore;

/** Memasang window.StokyRust (sinkron) sebelum halaman dimuat. */
@CapacitorPlugin(name = "StokyRustCore")
public class RustPlugin extends Plugin {
    @Override
    public void load() {
        getBridge().getWebView().addJavascriptInterface(new Object() {
            @JavascriptInterface
            public String version() { return StokyCore.nativeVersion(""); }

            @JavascriptInterface
            public String resolveSku(String others, String typed, String current) {
                return StokyCore.nativeResolveSku(others, typed, current);
            }

            @JavascriptInterface
            public String transact(String request) { return StokyCore.nativeTransact(request); }

            @JavascriptInterface
            public String mergeImport(String items, String rows, String opts) { return StokyCore.nativeMergeImport(items, rows, opts); }

            @JavascriptInterface
            public String analyzeReceipt(String raw, String known) { return StokyCore.nativeAnalyzeReceipt(raw, known); }

            @JavascriptInterface
            public String analyzeAi(String photos, String known) { return StokyCore.nativeAnalyzeAi(photos, known); }

            @JavascriptInterface
            public String suggestions(String candidates, String sources, String stock, int low) { return StokyCore.nativeSuggestions(candidates, sources, stock, low); }

            @JavascriptInterface
            public String restockEntry(String candidate, String now) { return StokyCore.nativeRestockEntry(candidate, now); }

            @JavascriptInterface
            public String importCsv(String text, String opts) { return StokyCore.nativeImportCsv(text, opts); }

            @JavascriptInterface
            public String parseBackup(String text, int low, int safe) { return StokyCore.nativeParseBackup(text, low, safe); }

            @JavascriptInterface
            public String exportCsv(String items, String opts) { return StokyCore.nativeExportCsv(items, opts); }

            @JavascriptInterface
            public String makeBackup(String items, String opts) { return StokyCore.nativeMakeBackup(items, opts); }
        }, "StokyRust");
    }
}
