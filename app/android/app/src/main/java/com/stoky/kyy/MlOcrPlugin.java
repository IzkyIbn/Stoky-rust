package com.stoky.kyy;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.util.Base64;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

/** OCR di perangkat dengan Google ML Kit (model ikut terpasang di APK, tanpa internet). */
@CapacitorPlugin(name = "MlOcr")
public class MlOcrPlugin extends Plugin {

    @PluginMethod
    public void recognize(final PluginCall call) {
        String data = call.getString("image");
        if (data == null || data.isEmpty()) {
            call.reject("Gambar kosong");
            return;
        }
        final Bitmap bmp;
        try {
            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
            bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            call.reject("Gambar tidak dapat dibaca: " + e.getMessage());
            return;
        }
        if (bmp == null) {
            call.reject("Gambar tidak valid");
            return;
        }
        final TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener(result -> {
                JSArray lines = new JSArray();
                for (Text.TextBlock block : result.getTextBlocks()) {
                    for (Text.Line line : block.getLines()) {
                        Rect r = line.getBoundingBox();
                        if (r == null) continue;
                        JSObject o = new JSObject();
                        o.put("text", line.getText());
                        o.put("left", r.left);
                        o.put("top", r.top);
                        o.put("right", r.right);
                        o.put("bottom", r.bottom);
                        lines.put(o);
                    }
                }
                JSObject res = new JSObject();
                res.put("lines", lines);
                res.put("width", bmp.getWidth());
                res.put("height", bmp.getHeight());
                recognizer.close();
                call.resolve(res);
            })
            .addOnFailureListener(e -> {
                recognizer.close();
                call.reject("OCR gagal: " + e.getMessage());
            });
    }
}
