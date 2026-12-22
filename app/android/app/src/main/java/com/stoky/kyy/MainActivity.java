package com.stoky.kyy;

import android.content.res.Configuration;
import android.media.MediaScannerConnection;
import android.os.Bundle;
import android.os.Environment;
import com.getcapacitor.BridgeActivity;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RustPlugin.class);
        registerPlugin(MlOcrPlugin.class);
        registerPlugin(CsvExportPlugin.class);
        registerPlugin(AppThemePlugin.class);
        registerPlugin(ShortcutPlugin.class);
        super.onCreate(savedInstanceState);
        AppThemePlugin.applySystemBars(this, isSystemDark());
        hideAppFilesFromGallery();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        AppThemePlugin.applySystemBars(this, isSystemDark());
    }

    private boolean isSystemDark() {
        int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightMode == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * Foto nota dari kamera (input capture) dan berkas sementara disimpan di folder khusus aplikasi
     * (Android/data/com.stoky.kyy/files/..). Berkas ".nomedia" membuat Galeri/MediaStore mengabaikan folder
     * itu beserta seluruh isinya. Hanya folder milik aplikasi yang ditandai; folder Pictures publik TIDAK disentuh
     * agar foto pribadi pengguna tetap tampil. Entri lama yang sudah terlanjur terindeks dipindai ulang agar hilang.
     */
    private void hideAppFilesFromGallery() {
        new Thread(() -> {
            try {
                List<File> dirs = new ArrayList<>();
                dirs.add(getExternalFilesDir(null));
                dirs.add(getExternalFilesDir(Environment.DIRECTORY_PICTURES));
                dirs.add(getExternalCacheDir());
                List<String> created = new ArrayList<>();
                for (File dir : dirs) {
                    if (dir == null || (!dir.exists() && !dir.mkdirs())) continue;
                    File mark = new File(dir, ".nomedia");
                    if (!mark.exists() && mark.createNewFile()) created.add(dir.getAbsolutePath());
                }
                if (!created.isEmpty()) {
                    MediaScannerConnection.scanFile(getApplicationContext(), created.toArray(new String[0]), null, null);
                }
            } catch (Exception ignored) {
                // Menyembunyikan dari galeri hanyalah kenyamanan; kegagalan tidak boleh mengganggu aplikasi.
            }
        }, "stoky-nomedia").start();
    }
}
