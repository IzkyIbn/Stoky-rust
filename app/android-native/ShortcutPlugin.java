package com.stoky.kyy;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Requests an Android launcher-pinned shortcut from the installed APK. */
@CapacitorPlugin(name = "HomeShortcut")
public class ShortcutPlugin extends Plugin {
    private static final String SHORTCUT_ID = "stoky-home-shortcut";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @PluginMethod
    public void requestPinShortcut(PluginCall call) {
        final Activity activity = getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            call.reject("Stoky harus terbuka di depan untuk meminta pintasan layar utama.");
            return;
        }

        executor.execute(() -> {
            try {
                if (!ShortcutManagerCompat.isRequestPinShortcutSupported(activity)) {
                    resolve(call, false, false, false);
                    return;
                }

                List<ShortcutInfoCompat> pinned = ShortcutManagerCompat.getShortcuts(
                    activity, ShortcutManagerCompat.FLAG_MATCH_PINNED);
                for (ShortcutInfoCompat item : pinned) {
                    if (SHORTCUT_ID.equals(item.getId())) {
                        resolve(call, true, false, true);
                        return;
                    }
                }

                Intent launch = new Intent(activity, MainActivity.class);
                launch.setAction(Intent.ACTION_MAIN);
                launch.addCategory(Intent.CATEGORY_LAUNCHER);
                ShortcutInfoCompat shortcut = new ShortcutInfoCompat.Builder(activity, SHORTCUT_ID)
                    .setShortLabel("Stoky")
                    .setLongLabel("Buka Stoky")
                    .setIcon(IconCompat.createWithResource(activity, R.mipmap.ic_launcher))
                    .setIntent(launch)
                    .build();

                // Android delegates this request to the default launcher, which asks the user.
                // A true return means the launcher accepts pin requests, not that it is pinned.
                boolean requested = ShortcutManagerCompat.requestPinShortcut(activity, shortcut, null);
                resolve(call, true, requested, false);
            } catch (Exception e) {
                new Handler(Looper.getMainLooper()).post(() -> call.reject(
                    "Tidak dapat meminta pintasan dari launcher Android.", e));
            }
        });
    }

    private void resolve(PluginCall call, boolean supported, boolean requested, boolean alreadyPinned) {
        new Handler(Looper.getMainLooper()).post(() -> {
            JSObject result = new JSObject();
            result.put("supported", supported);
            result.put("requested", requested);
            result.put("alreadyPinned", alreadyPinned);
            call.resolve(result);
        });
    }

    @Override
    protected void handleOnDestroy() {
        executor.shutdownNow();
        super.handleOnDestroy();
    }
}
