package com.stoky.kyy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.os.ParcelFileDescriptor;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Menguji perbaikan B-01..B-04, OCR, baca nota AI, dan geser tab di WebView perangkat. */
@RunWith(AndroidJUnit4.class)
public class BugTest {
    private ActivityScenario<MainActivity> app;

    private String js(String code) throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final String[] out = new String[1];
        app.onActivity(a -> a.getBridge().getWebView().evaluateJavascript(code, v -> { out[0] = v; done.countDown(); }));
        done.await(20, TimeUnit.SECONDS);
        return out[0];
    }

    private void waitFor(String condition, int seconds) throws Exception {
        for (int i = 0; i < seconds * 2; i++) {
            if ("true".equals(js("!!(" + condition + ")"))) return;
            Thread.sleep(500);
        }
        throw new AssertionError("Tidak tercapai: " + condition);
    }

    private void start(String setup) throws Exception {
        app = ActivityScenario.launch(MainActivity.class);
        Thread.sleep(6000);
        js("localStorage.clear(); " + setup + "; window.__lama = 1; location.reload()");
        Thread.sleep(1500);
        waitFor("!window.__lama && document.readyState === 'complete' && typeof renderAll === 'function'", 30);
        Thread.sleep(1500);
    }

    private static final String STOCK = "items=[{id:'a',sku:'SKU-001',name:'LCD A',category:'LCD',qty:2,min_qty:1,safe_qty:3,buy_price:1,sell_price:2}]; renderAll()";

    private String dir() {
        return InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
    }

    private void shot(String name) throws Exception {
        if (dir() == null) return;
        Thread.sleep(800);
        Bitmap b = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try (FileOutputStream f = new FileOutputStream(new File(dir(), name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    private void report(String name, String text) throws Exception {
        if (dir() == null) return;
        try (FileWriter f = new FileWriter(new File(dir(), "hasil-" + name + ".txt"))) { f.write(text); }
    }

    private void shell(String command) throws Exception {
        ParcelFileDescriptor p = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command);
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(p)) { while (in.read() >= 0) { } }
    }

    @Test
    public void b01CorruptDataIsKept() throws Exception {
        start("localStorage.setItem(K_ITEMS, '{rusak')");
        assertEquals("0", js("items.length"));
        assertEquals("\"{rusak\"", js("localStorage.getItem(K_ITEMS + '_rusak')"));
        assertEquals("true", js("!!document.getElementById('rescueBanner')"));
        shot("6-b01-peringatan");
        js("document.querySelector('#rescueBanner button').click()");
        Thread.sleep(4000);
        String front = String.valueOf(InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow().getPackageName());
        shot("7-b01-simpan");
        report("b01", "jendela setelah 'Simpan salinan': " + front);
        shell("input keyevent 4");
        Thread.sleep(2000);
        assertTrue(front, front.contains("documentsui"));
        app.close();
    }

    @Test
    public void b02CsvWithoutSkuColumn() throws Exception {
        start("void 0");
        js("items=[]; renderAll(); const t=new DataTransfer(); t.items.add(new File(['Nama,Stok\\nLCD Oppo A57,3\\nBaterai BN59,2\\n'],'a.csv',{type:'text/csv'})); $('csvInput').files=t.files; $('csvInput').dispatchEvent(new Event('change',{bubbles:true}))");
        waitFor("prevItems.length === 2", 15);
        js("$('commitImportBtn').click()");
        assertEquals("\"SKU-001,SKU-002\"", js("items.map(i => i.sku).sort().join()"));
        app.close();
    }

    @Test
    public void b03BlankNameRejected() throws Exception {
        start("void 0");
        js(STOCK + "; $('openAddBtn').click(); $('cName').value='   '; $('crudForm').requestSubmit()");
        assertEquals("1", js("items.length"));
        assertEquals("\"Nama barang tidak boleh kosong.\"", js("$('toast').textContent"));
        app.close();
    }

    @Test
    public void b04OversellAsksFirst() throws Exception {
        start("void 0");
        js(STOCK + "; cart=[{id:'a',qty:5}]; cartMode='OUT'; renderCart(); switchView('viewCart'); $('checkoutBtn').click()");
        assertEquals("2", js("items[0].qty"));
        assertEquals("true", js("$('confirmModal').classList.contains('open')"));
        shot("8-b04-konfirmasi");
        js("$('cfOk').click()");
        assertEquals("0", js("items[0].qty"));
        app.close();
    }

    /** Nota buatan (bukan foto asli) digambar di canvas, lalu dibaca seperti foto pilihan pengguna. */
    private void pickReceipt() throws Exception {
        js("window.__siap=0; const c=document.createElement('canvas'); c.width=1400; c.height=520; const x=c.getContext('2d'); x.fillStyle='#fff'; x.fillRect(0,0,1400,520); x.fillStyle='#000'; x.font='34px sans-serif';"
            + "['NOTA PENJUALAN','1 LCD+TS OPPO A57 BLACK MEETOO   1   Rp 108.000   Rp 108.000','2 LCD+TS VIVO Y02 BLACK MEETOO   2   Rp 105.000   Rp 210.000','3 BATERAI BN59 REDMI NOTE 10   1   Rp 75.000   Rp 75.000','TOTAL   Rp 393.000'].forEach((s,i)=>x.fillText(s,40,70+i*90));"
            + "c.toBlob(b=>{ const t=new DataTransfer(); t.items.add(new File([b],'nota.png',{type:'image/png'})); $('photoFileInput').files=t.files; $('photoFileInput').dispatchEvent(new Event('change',{bubbles:true})); window.__siap=1; },'image/png')");
        waitFor("window.__siap === 1 && selectedReceiptFiles.length === 1", 15);
    }

    private static final String PREVIEW = "$('ocrStatus').textContent + ' || ' + prevItems.map(i => i.qty + 'x ' + i.name + ' @' + i.buy_price).join(' | ')";

    @Test
    public void ocrReadsReceipt() throws Exception {
        start("void 0");
        pickReceipt();
        js("$('runOcrBtn').click()");
        waitFor("!$('runOcrBtn').disabled", 120);
        report("ocr", js(PREVIEW));
        js("openModal('importModal')");
        shot("9-ocr");
        assertTrue(js("String(prevItems.length)"), !"\"0\"".equals(js("String(prevItems.length)")));
        app.close();
    }

    /** Layanan luar: hasilnya hanya dicatat, tidak menggagalkan build. */
    @Test
    public void aiReadsReceipt() throws Exception {
        start("void 0");
        pickReceipt();
        js("$('runAiBtn').click()");
        Thread.sleep(2000);
        waitFor("!$('runAiBtn').disabled", 180);
        report("ai", js(PREVIEW));
        app.close();
    }

    @Test
    public void swipeChangesTab() throws Exception {
        start("void 0");
        js("switchView('viewDashboard')");
        String before = js("document.querySelector('.view.active').id");
        android.util.DisplayMetrics m = InstrumentationRegistry.getInstrumentation().getTargetContext().getResources().getDisplayMetrics();
        int y = m.heightPixels / 2;
        shell("input swipe " + (m.widthPixels * 9 / 10) + " " + y + " " + (m.widthPixels / 10) + " " + y + " 250");
        Thread.sleep(2000);
        String after = js("document.querySelector('.view.active').id");
        report("geser", before + " -> " + after);
        assertTrue(before + " -> " + after, !before.equals(after));
        app.close();
    }
}
