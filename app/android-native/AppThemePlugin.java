package com.stoky.kyy;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "AppTheme")
public class AppThemePlugin extends Plugin {
    @PluginMethod
    public void setTheme(PluginCall call) {
        Boolean dark = call.getBoolean("dark");
        if (dark == null) {
            call.reject("Parameter dark harus berupa boolean.");
            return;
        }
        Activity activity = getActivity();
        activity.runOnUiThread(() -> {
            applySystemBars(activity, dark);
            JSObject result = new JSObject();
            result.put("dark", dark);
            call.resolve(result);
        });
    }

    static void applySystemBars(Activity activity, boolean dark) {
        if (activity == null || activity.isFinishing()) return;
        Window window = activity.getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.parseColor(dark ? "#08111e" : "#f2f6fb"));
        window.setNavigationBarColor(Color.parseColor(dark ? "#08111e" : "#ffffff"));
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        int lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) lightBars |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility(dark ? (flags & ~lightBars) : (flags | lightBars));
    }
}
