# Capacitor discovers plugin methods/metadata using runtime annotations.
# Keep native plugins and annotated callbacks while R8 shrinks/obfuscates other native code.
-keep @com.getcapacitor.annotation.CapacitorPlugin class * { *; }
-keepclassmembers class * {
    @com.getcapacitor.PluginMethod <methods>;
    @com.getcapacitor.annotation.ActivityCallback <methods>;
    @com.getcapacitor.annotation.PermissionCallback <methods>;
}

# Retain annotation metadata consumed by Capacitor at runtime.
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault
