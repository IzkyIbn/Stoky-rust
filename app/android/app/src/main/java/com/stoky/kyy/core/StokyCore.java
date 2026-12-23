package com.stoky.kyy.core;

/** Jembatan JNI ke inti Rust (libstoky_core.so). Nama method mengikuti core-rs/src/jni_bridge.rs. */
public final class StokyCore {
    static { System.loadLibrary("stoky_core"); }
    public static native String nativeVersion(String unused);
    public static native String nativeResolveSku(String others, String typed, String current);
    public static native String nativeTransact(String request);
    public static native String nativeMergeImport(String items, String rows, String opts);
    public static native String nativeAnalyzeReceipt(String raw, String known);
    public static native String nativeAnalyzeAi(String photos, String known);
    public static native String nativeSuggestions(String candidates, String sources, String stock, int low);
    public static native String nativeRestockEntry(String candidate, String now);
    public static native String nativeImportCsv(String text, String opts);
    public static native String nativeParseBackup(String text, int low, int safe);
    public static native String nativeExportCsv(String items, String opts);
    public static native String nativeMakeBackup(String items, String opts);
}
