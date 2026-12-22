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
