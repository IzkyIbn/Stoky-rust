package com.stoky.kyy;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Membuka UI asli di perangkat, memastikan inti Rust dipakai, lalu memotret tiap tab. */
@RunWith(AndroidJUnit4.class)
public class ScreenTest {
    private String js(ActivityScenario<MainActivity> app, String code) throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final String[] out = new String[1];
        app.onActivity(a -> a.getBridge().getWebView().evaluateJavascript(code, v -> { out[0] = v; done.countDown(); }));
        done.await(10, TimeUnit.SECONDS);
        return out[0];
    }

    @Test
    public void rustHealthFixesMatchJs() throws Exception {
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(8000);
            String code = "(function(){"
                + "var d=[{id:'a',name:'LCD A',category:'LCD',sku:'SKU-005',qty:2,buy_price:100,min_qty:1,safe_qty:3},"
                + "{id:'b',name:'lcd a',category:'LCD',sku:'SKU-005',qty:4,buy_price:200,min_qty:2,safe_qty:4},"
                + "{id:'c',name:'Case',category:'Lainnya',sku:'',qty:1}];"
                + "function canon(v){if(Array.isArray(v))return v.map(canon);if(v&&typeof v==='object'){var o={};Object.keys(v).sort().forEach(function(k){o[k]=canon(v[k]);});return o;}return v;}"
                + "function all(){return JSON.stringify(canon([consolidateStockRows(d),repairSkuSequence(d),repairDuplicateSkus(d)]));}"
                + "var answered=['merge-all','fix-sku','fix-duplicates'].every(function(k){return !!JSON.parse(window.StokyRust.transact(JSON.stringify({action:'health',kind:k,items:d}))).ok;});"
                + "var native_=all();var keep=window.StokyRust;window.StokyRust=null;var plain=all();window.StokyRust=keep;"
                + "return answered && native_===plain;})()";
            assertEquals("true", js(app, code));
        }
    }

    @Test
    public void rustRemainingModulesMatchJs() throws Exception {
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(8000);
            String code = "(function(){"
                + "var d=[{id:'a',name:'LCD Oppo A57',category:'LCD',sku:'SKU-005',brand:'Oppo',qty:2,buy_price:100,sell_price:300,min_qty:1,safe_qty:3},"
                + "{id:'b',name:'lcd oppo a57',category:'LCD',sku:'SKU-005',brand:'Oppo',qty:0,buy_price:200,sell_price:300,min_qty:2,safe_qty:4},"
                + "{id:'c',name:'Baterai Vivo Y17',category:'Baterai',sku:'',brand:'',qty:9,buy_price:50,sell_price:90,min_qty:1,safe_qty:3}];"
                + "function canon(v){if(Array.isArray(v))return v.map(canon);if(v&&typeof v==='object'){var o={};Object.keys(v).sort().forEach(function(k){o[k]=canon(v[k]);});return o;}return v;}"
                + "var saved=items;items=d;"
                + "function filter(q,c,b,s){$('qInput').value=q;$('fCat').value=c;$('fBrand').value=b;$('fStatus').value=s;return getFiltered().map(function(x){return x.id;});}"
                + "var cases={health:function(){return skuHealthSummary(d);},merge:function(){return mergeStockRows(d.slice(0,2));},csv:function(){return buildCleanStockCsv(d);},"
                + "filter:function(){return [filter('oppo','ALL','ALL','ALL'),filter('','LCD','Oppo','CRITICAL'),filter('y17','ALL','ALL','OK')];},brands:function(){return brandOptions();},"
                + "dash:function(){renderAnalytics();return [$('smartRestockPcs').textContent,$('smartRestockCost').textContent,$('lowList').innerHTML,$('smartNarrative').textContent];},"
                + "ocr:function(){return fixOcrBrands('LCD 0PPO A57 / V1V0 Y17');},units:function(){return buildVerifyUnits(['LCD OPPO A57/VIVO Y17'],10).list;},"
                + "verdict:function(){return applyModelVerdicts([{name:'LCD OPPQ A57/VIVO Y17',flag:''}],{'A57':{verdict:'ok'},'Y17':{verdict:'no',fix:'Y71'}});}};"
                + "var real=window.StokyRust,calls=0,bad=[];"
                + "Object.keys(cases).forEach(function(k){"
                + "window.StokyRust={transact:function(r){var out=real.transact(r);if(JSON.parse(out).ok)calls++;return out;}};var before=calls;var a=JSON.stringify(canon(cases[k]()));"
                + "if(calls===before)bad.push(k+':rust tidak dipakai');window.StokyRust=null;var b=JSON.stringify(canon(cases[k]()));if(a!==b)bad.push(k+':beda');});"
                + "window.StokyRust=real;items=saved;renderAll();return bad.join(',')||'ok';})()";
            assertEquals("\"ok\"", js(app, code));
        }
    }

    @Test
    public void originalUiUsesRustAndLooksRight() throws Exception {
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(8000);
            assertEquals("\"object\"", js(app, "typeof window.StokyRust"));
            assertEquals("\"SKU-005\"", js(app, "nextSkuFrom(['SKU-004'])"));
            String dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
            String[] views = {"viewDashboard", "viewSearch", "viewStock", "viewCart", "viewSettings"};
            for (int i = 0; i < views.length; i++) {
                js(app, "document.querySelector('.m-tab[data-view=" + views[i] + "]').click()");
                Thread.sleep(1500);
                if (dir == null) continue;
                Bitmap shot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
                try (FileOutputStream f = new FileOutputStream(new File(dir, (i + 1) + "-" + views[i] + ".png"))) {
                    shot.compress(Bitmap.CompressFormat.PNG, 100, f);
                }
            }
            // Jual lewat tombol asli. Rust mengembalikan kunci terurut abjad, bukti jalur Rust yang dipakai.
            assertEquals("\"0|id,name,qty|Jual 1 pcs\"", js(app, "items=[{qty:1,name:'Uji',id:'t'}];cart=[{id:'t',qty:1}];cartMode='OUT';"
                + "document.getElementById('checkoutBtn').onclick();items[0].qty+'|'+Object.keys(items[0]).join()+'|'+logs[0].text"));
            // Simpan lalu hapus lewat form dan tombol asli.
            assertEquals("\"brand,buy_price,category,id,min_qty,name,notes,part_brand,phone_brand,qty,safe_qty,sell_price,sku|SKU-001|Tambah Baru\"",
                js(app, "items=[];logs=[];document.getElementById('openAddBtn').click();document.getElementById('cName').value=' Baru ';"
                    + "document.getElementById('crudForm').requestSubmit();Object.keys(items[0]).join()+'|'+items[0].sku+'|'+logs[0].text"));
            assertEquals("\"0|0|Hapus Baru\"", js(app, "cart=[{id:items[0].id,qty:1}];renderAll();"
                + "document.querySelector('#tbody button[data-act=del]').click();document.getElementById('cfOk').click();"
                + "items.length+'|'+cart.length+'|'+logs[0].text"));
            js(app, "localStorage.clear()");
        }
    }
}
