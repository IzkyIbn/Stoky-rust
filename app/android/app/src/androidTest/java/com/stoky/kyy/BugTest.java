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

    /** Isi berkas dari Rust harus sama dengan hasil JavaScript untuk semua pilihan ekspor. */
    @Test
    public void rustExportMatchesJs() throws Exception {
        start("void 0");
        js(STOCK + "; items.push({id:'b',sku:'SKU-002',name:'=Baterai; \"BN59\"',category:'Baterai',qty:0,buy_price:10.5,sell_price:7,notes:'a\\nb'}); renderAll()");
        assertEquals("true", js("!!(window.StokyRust && StokyRust.exportCsv && StokyRust.makeBackup)"));
        assertEquals("\"\"", js("(function(){ const beda=[]; for (const p of ['FULL','KASIR','REIMPORT']) for (const s of ['ALL','LOW_OUT']) for (const d of [';', ',']) {"
            + " $('expPreset').value=p; expScope=s; const e=getExportData();"
            + " const r=JSON.parse(StokyRust.exportCsv(JSON.stringify(s==='ALL'?items:items.filter(i=>statusOf(i)!=='OK')), JSON.stringify({scope:'ALL',preset:$('expPreset').value,store:storeName,delimiter:d,bom:true,low:stockSettings.low,safe:stockSettings.safe}))).ok;"
            + " const js='\\uFEFF'+serializeCsv([e.headers,...e.rows],d);"
            + " if (!r || r.csv!==js || buildCsvContent(d,true)!==js) beda.push(p+'/'+s+'/'+d); } return beda.join(); })()"));
        assertEquals("true", js("(function(){ const urut=v=>Array.isArray(v)?v.map(urut):v&&typeof v==='object'?Object.fromEntries(Object.keys(v).sort().map(k=>[k,urut(v[k])])):v;"
            + " const a=JSON.parse(buildBackupContent()), b=JSON.parse(JSON.stringify(buildBackupPayload(storeName,items,stockSettings,new Date(a.meta.exportedAt))));"
            + " return JSON.stringify(urut(a))===JSON.stringify(urut(b)); })()"));
        app.close();
    }

    /** Karakter rusak tidak terbaca Rust: berkas harus tetap lengkap lewat cadangan JavaScript. */
    @Test
    public void exportFallsBackForBrokenText() throws Exception {
        start("void 0");
        js(STOCK + "; items[0].name='LCD \\ud800'; $('expPreset').value='KASIR'; expScope='ALL'");
        assertEquals("true", js("buildCsvContent(';',false).includes('SKU-001')"));
        assertEquals("1", js("JSON.parse(buildBackupContent()).items.length"));
        app.close();
    }

    @Test
    public void b05CsvPriceWithDecimals() throws Exception {
        start("void 0");
        js("items=[]; renderAll(); const t=new DataTransfer(); t.items.add(new File(['Nama;Stok;Modal;Jual\\nLCD A;2;10.500,00;Rp 12.000,-\\n'],'a.csv',{type:'text/csv'})); $('csvInput').files=t.files; $('csvInput').dispatchEvent(new Event('change',{bubbles:true}))");
        waitFor("prevItems.length === 1", 15);
        assertEquals("\"10500,12000\"", js("[prevItems[0].buy_price, prevItems[0].sell_price].join()"));
        app.close();
    }

    @Test
    public void b06AmbiguousNameNotAdded() throws Exception {
        start("void 0");
        js(STOCK + "; items.push({id:'b',sku:'SKU-002',name:'LCD AB',category:'LCD',qty:2,buy_price:1,sell_price:2}); cart=[]; renderAll(); switchView('viewCart'); $('scanInput').value='lcd'; scanCart()");
        assertEquals("0", js("cart.length"));
        js("$('scanInput').value='lcd a'; scanCart()");
        assertEquals("\"a\"", js("cart.map(c => c.id).join()"));
        app.close();
    }

    @Test
    public void b07SaveFailureIsShown() throws Exception {
        start("void 0");
        js(STOCK + "; window.__asli = Storage.prototype.setItem; Storage.prototype.setItem = () => { throw new Error('penuh'); }; items[0].qty = 9; renderAll()");
        assertEquals("true", js("!!document.getElementById('saveWarning')"));
        shot("9-b07-gagal-simpan");
        js("Storage.prototype.setItem = window.__asli; renderAll()");
        assertEquals("false", js("!!document.getElementById('saveWarning')"));
        app.close();
    }

    private String read(String command) throws Exception {
        ParcelFileDescriptor p = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command);
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(p)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            for (int b = in.read(); b >= 0; b = in.read()) out.write(b);
            return out.toString("UTF-8");
        }
    }

    /** Menekan tombol Simpan pada pemilih berkas Android, lalu membaca berkas yang tertulis. */
    private String saveAndRead(String prefix) throws Exception {
        boolean clicked = false;
        for (int i = 0; i < 30 && !clicked; i++) {
            Thread.sleep(1000);
            android.view.accessibility.AccessibilityNodeInfo root = InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
            if (root == null || !String.valueOf(root.getPackageName()).contains("documentsui")) continue;
            for (android.view.accessibility.AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText("Save")) {
                if (n.isClickable() && "save".equalsIgnoreCase(String.valueOf(n.getText()))) clicked = n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            }
        }
        assertTrue("tombol Simpan tidak ditemukan", clicked);
        Thread.sleep(3000);
        for (String name : read("ls /sdcard/Download").split("\n")) {
            if (name.startsWith(prefix)) return read("cat /sdcard/Download/" + name.trim());
        }
        throw new AssertionError("Berkas tidak tertulis: " + prefix);
    }

    @Test
    public void saveButtonsWriteFiles() throws Exception {
        start("void 0");
        read("rm -f /sdcard/Download/backup-toko* /sdcard/Download/stok-toko*");
        js(STOCK + "; $('backupJsonBtn').click()");
        String backup = saveAndRead("backup-toko");
        assertTrue(backup, backup.contains("SKU-001"));
        Thread.sleep(2000);
        js("$('openExportBtn').click(); $('downloadCsvBtn').click()");
        String csv = saveAndRead("stok-toko");
        assertTrue(csv, csv.contains("SKU-001"));
        app.close();
    }

    @Test
    public void b08OverwriteKeepsMissingColumns() throws Exception {
        start("void 0");
        js(STOCK + "; items[0].brand=items[0].phone_brand='Oppo'; items[0].buy_price=100; items[0].sell_price=200; renderAll();"
            + " const t=new DataTransfer(); t.items.add(new File(['Nama,Stok,Merek HP\\nLCD A,7,Realme\\n'],'a.csv',{type:'text/csv'})); $('csvInput').files=t.files; $('csvInput').dispatchEvent(new Event('change',{bubbles:true}))");
        waitFor("prevItems.length === 1", 15);
        js("$('conflictMode').value='OVERWRITE'; $('commitImportBtn').click()");
        assertEquals("\"7,100,200,Realme,Realme,LCD\"", js("(i => [i.qty,i.buy_price,i.sell_price,i.brand,i.phone_brand,i.category].join())(items[0])"));
        app.close();
    }

    private static final String SORT = "window.__urut = v => Array.isArray(v) ? v.map(__urut) : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map(k => [k, __urut(v[k])])) : v;";

    private void pickCsv() throws Exception {
        js("prevItems=[]; const t=new DataTransfer(); t.items.add(new File(['\\uFEFFNama;Stok;Modal;Jual;Merek HP\\n\"LCD 😀; A57\";2;10.500,00;Rp 12.000,-;Oppo\\nBaterai BN59;x;;5;\\n'],'a.csv',{type:'text/csv'})); $('csvInput').files=t.files; $('csvInput').dispatchEvent(new Event('change',{bubbles:true}))");
        waitFor("prevItems.length === 2", 15);
    }

    @Test
    public void rustCsvImportMatchesJs() throws Exception {
        start("void 0");
        assertEquals("true", js("!!(StokyRust.importCsv && StokyRust.parseBackup)"));
        js(SORT);
        pickCsv();
        js("window.__rust = JSON.stringify(__urut(prevItems)); window.__asli = window.StokyRust; window.StokyRust = {}");
        assertEquals("true", js("!window.StokyRust.importCsv"));
        pickCsv();
        assertEquals(js("JSON.stringify(__urut(prevItems))"), js("window.__rust"));
        app.close();
    }

    @Test
    public void rustRestoreMatchesJsAndWorks() throws Exception {
        start("void 0");
        js(SORT + "window.__b = JSON.stringify({meta:{storeName:'Toko 😀',schema:3},stockSettings:{low:1,safe:4},items:[{id:'a',sku:'SKU-009',name:' LCD ',qty:'3.7',buy_price:-1},{id:'a',sku:'sku-009',name:'Baterai',min_qty:null,notes:5},{name:''},7]})");
        assertEquals("true", js("(function(){ const r=JSON.parse(StokyRust.parseBackup(__b,3,6)).ok, j=parseBackupText(__b,{low:3,safe:6});"
            + " const tanpaId=o=>(o.items=o.items.map((it,i)=>i===1?{...it,id:'?'}:it), JSON.stringify(__urut(o))); return tanpaId(r)===tanpaId(j); })()"));
        js("const t=new DataTransfer(); t.items.add(new File([__b],'b.json')); $('restoreJsonInput').files=t.files; $('restoreJsonInput').dispatchEvent(new Event('change',{bubbles:true}))");
        waitFor("$('confirmModal').classList.contains('open')", 15);
        js("$('cfOk').click()");
        assertEquals("\"2,Toko 😀,4\"", js("[items.length, storeName, stockSettings.safe].join()"));
        js("$('toast').textContent=''; const u=new DataTransfer(); u.items.add(new File(['{rusak'],'c.json')); $('restoreJsonInput').files=u.files; $('restoreJsonInput').dispatchEvent(new Event('change',{bubbles:true}))");
        waitFor("$('toast').textContent === 'File bukan JSON yang valid.'", 15);
        app.close();
    }

    @Test
    public void rustMergeImportMatchesJs() throws Exception {
        start("void 0");
        js(SORT + "window.__run = mode => { items=[{id:'a',sku:'SKU-001',name:'LCD A',category:'LCD',brand:'Oppo',qty:2,min_qty:1,safe_qty:3,buy_price:5,sell_price:9},{id:'b',sku:'SKU-007',name:'Dobel',qty:1},{id:'c',sku:'SKU-008',name:'dobel',qty:1}];"
            + " prevItems=[{name:'LCD A',category:'Lainnya',qty:3,sell_price:10},{name:'Nama Nota',stock_match_id:'c',qty:4,category:'LCD'},{name:'Dobel',qty:1},{sku:'SKU-001',name:'Baru',category:'Baterai',qty:'2',buy_price:7}];"
            + " $('conflictMode').value=mode; $('commitImportBtn').onclick(); return JSON.stringify(__urut(items.map(i => /^\\d+$/.test(i.id) ? {...i,id:'baru'} : i))) + $('toast').textContent; };");
        assertEquals("true", js("!!StokyRust.mergeImport"));
        js("window.__rust = ['MERGE','OVERWRITE','SKIP'].map(__run).join('#'); window.__asli = StokyRust; window.StokyRust = {}");
        assertEquals("true", js("!window.StokyRust.mergeImport"));
        assertEquals(js("['MERGE','OVERWRITE','SKIP'].map(__run).join('#')"), js("window.__rust"));
        app.close();
    }

    @Test
    public void rustReceiptMatchesJs() throws Exception {
        start("void 0");
        js(SORT + "window.__n = ['NOTA\\n1 LCD+TS OPPO A57 BLACK MEETOO 1 Rp 108.000 Rp 108.000\\n2 LCD+TS VIVO Y02 BLACK MEETOO 2 Rp 105.000 Rp 210.000\\nTOTAL Rp 318.000',"
            + " '===== FOTO 1\\nBATERAI BN59 1 75.000 75.000\\n===== FOTO 2\\nBATERAI BN59 1 75.000 75.000\\nTOTAL 150.000', 'tidak ada barang']");
        assertEquals("true", js("!!StokyRust.analyzeReceipt"));
        assertEquals("\"\"", js("__n.map((t, i) => { const k=getKnownReceiptNames(); const r=JSON.parse(StokyRust.analyzeReceipt(t, JSON.stringify(k))).ok, j=JSON.parse(JSON.stringify(analyzeReceiptText(t, k))); return JSON.stringify(__urut(r)) === JSON.stringify(__urut(j)) ? '' : i; }).join('')"));
        app.close();
    }

    @Test
    public void rustAiReceiptMatchesJs() throws Exception {
        start("void 0");
        js("window.__p = [{printedTotal:0,printedQty:0,items:[{name:'LCD+TS Samsung A15 MEETOO',qty:2,buy_price:50000,line_total:100000}]},"
            + "{printedTotal:150000,printedQty:3,items:[{name:'LCD+TS Samsung A15 MEETOO',qty:2,buy_price:50000,line_total:100000},{name:'Baterai Oppo A3S',qty:1,buy_price:50000,line_total:50000}]}];"
            + " window.__pick = r => JSON.stringify([r.summary, r.droppedRows, r.items.map(i => [i.sku,i.name,i.qty,i.buy_price,i.line_total,i.verified])])");
        assertEquals("true", js("!!(window.StokyRust && StokyRust.analyzeAi)"));
        assertEquals("true", js("__pick(JSON.parse(StokyRust.analyzeAi(JSON.stringify(__p), '[]')).ok) === __pick(analyzeAiPhotos(__p, []))"));
        app.close();
    }

    @Test
    public void rustSuggestionsMatchJs() throws Exception {
        start("void 0");
        js(SORT + "window.__run = () => { items=[{id:'a',sku:'SKU-001',name:'LCD Samsung A15',category:'LCD',qty:0,min_qty:2},{id:'b',sku:'SKU-002',name:'Baterai Samsung A16',category:'Baterai',qty:9}];"
            + " suggestionRender(); return ['LCD','Battery','Other'].map(n => $('suggestionCards'+n).innerHTML).join('#'); };");
        assertEquals("true", js("!!StokyRust.suggestions && !!StokyRust.restockEntry"));
        assertEquals("true", js("!!suggestionRankNative()"));
        assertEquals("true", js("(function(){ const d='2026-01-02T03:04:05.000Z'; return SUGGESTION_ITEMS.every(i => JSON.stringify(__urut(JSON.parse(StokyRust.restockEntry(JSON.stringify(i), d)).ok)) === JSON.stringify(__urut(JSON.parse(JSON.stringify(suggestionRestockEntry(i, new Date(d))))))); })()"));
        js("window.__rust = __run(); window.__asli = StokyRust; window.StokyRust = {}");
        assertEquals("true", js("__run() === __rust"));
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
        try {
            waitFor("!$('runAiBtn').disabled", 180);
        } catch (AssertionError belumSelesai) {
            // Layanan luar lambat: status terakhir tetap dicatat di hasil-ai.txt.
        }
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
