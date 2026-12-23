package com.stoky.kyy

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive

/** WebView sementara untuk membaca origin Capacitor lama. Tidak menjalankan UI lama atau jaringan. */
@SuppressLint("SetJavaScriptEnabled")
class LegacyStorageReader(context: Context) {
    private val web = WebView(context.applicationContext)
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var finished = false
    private val timeout = Runnable { if (!finished) finishWith(null) }
    private var callback: ((String?) -> Unit)? = null

    private fun finishWith(value: String?) {
        if (finished) return
        finished = true
        handler.removeCallbacks(timeout)
        val done = callback
        callback = null
        done?.invoke(value)
        handler.post {
            web.stopLoading()
            web.clearCache(false)
            web.destroy()
        }
    }

    fun read(done: (String?) -> Unit) {
        callback = done
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.blockNetworkLoads = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onPageFinished(view: WebView, url: String?) {
                if (finished) return
                val script = """(function() {
                    try {
                        var keys = ['stok_hp_v4_items','stok_hp_v4_logs','stok_hp_v4_store',
                          'stok_hp_v4_stock_settings','stok_hp_v4_theme_mode','stok_hp_v4_store_logo',
                          'stok_hp_v4_recent_q','stok_hp_v4_suggestion_restock_list'];
                        var out = {}; keys.forEach(function(k) { out[k] = localStorage.getItem(k); });
                        return JSON.stringify(out);
                    } catch (e) { return null; }
                })()"""
                view.evaluateJavascript(script) { result ->
                    val decoded = runCatching { Json.parseToJsonElement(result).jsonPrimitive.content }.getOrNull()
                    finishWith(decoded?.takeIf { it.length <= 20 * 1024 * 1024 && it != "null" })
                }
            }
        }
        web.loadDataWithBaseURL("https://localhost/", "<!doctype html><html><body></body></html>", "text/html", "UTF-8", null)
        handler.postDelayed(timeout, 15000)
    }
}
