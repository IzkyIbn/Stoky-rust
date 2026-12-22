//! Jembatan JNI untuk Kotlin: com.stoky.kyy.core.StokyCore (aktif dengan fitur `android`).
use crate::api;
use jni::objects::{JClass, JString};
use jni::sys::{jdouble, jint, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

fn read(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}

fn reply(env: &mut JNIEnv, out: Result<String, ()>) -> jstring {
    let text = out.unwrap_or_else(|_| "{\"err\":\"kesalahan internal inti Rust\"}".to_string());
    match env.new_string(text) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

macro_rules! bridge {
    ($jname:ident, |$env:ident, $($a:ident),*| $body:expr) => {
        #[no_mangle]
        pub extern "system" fn $jname<'l>(mut $env: JNIEnv<'l>, _c: JClass<'l>, $($a: JString<'l>),*) -> jstring {
            $(let $a = read(&mut $env, &$a);)*
            let out = catch_unwind(AssertUnwindSafe(|| $body)).map_err(|_| ());
            reply(&mut $env, out)
        }
    };
}

bridge!(Java_com_stoky_kyy_core_StokyCore_nativeAnalyzeReceipt, |env, raw, known| api::analyze_receipt(&raw, &known));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeAnalyzeAi, |env, photos, known| api::analyze_ai(&photos, &known));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeParseCsv, |env, text, delim| api::parse_csv_rows(&text, &delim));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeDetectDelimiter, |env, text| api::detect_csv_delimiter(&text));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeSanitizeFilename, |env, name| api::sanitize_csv_filename(&name));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeCsvTemplate, |env, _unused| api::csv_template());
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeDetectCategory, |env, raw, name| api::detect_category(&raw, &name));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeVersion, |env, _unused| api::version());

bridge!(Java_com_stoky_kyy_core_StokyCore_nativeResolveSku, |env, others, typed, current| api::resolve_sku(&others, &typed, &current));

bridge!(Java_com_stoky_kyy_core_StokyCore_nativeExportCsv, |env, items, opts| api::export_csv(&items, &opts));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeMakeBackup, |env, items, opts| api::make_backup(&items, &opts));

bridge!(Java_com_stoky_kyy_core_StokyCore_nativeTransact, |env, request| api::transact(&request));

bridge!(Java_com_stoky_kyy_core_StokyCore_nativeRestockEntry, |env, candidate, now| api::restock_entry(&candidate, &now));

#[no_mangle]
pub extern "system" fn Java_com_stoky_kyy_core_StokyCore_nativeSuggestions<'l>(
    mut env: JNIEnv<'l>, _c: JClass<'l>, candidates: JString<'l>, sources: JString<'l>, stock: JString<'l>, low: jint,
) -> jstring {
    let (candidates, sources, stock) = (read(&mut env, &candidates), read(&mut env, &sources), read(&mut env, &stock));
    let out = catch_unwind(AssertUnwindSafe(|| api::suggestions(&candidates, &sources, &stock, low as i64))).map_err(|_| ());
    reply(&mut env, out)
}
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeAnalyzeAi, |env, photos, known| api::analyze_ai(&photos, &known));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeImportCsv, |env, text, opts| api::import_csv(&text, &opts));
bridge!(Java_com_stoky_kyy_core_StokyCore_nativeMergeImport, |env, items, rows, opts| api::merge_import(&items, &rows, &opts));

#[no_mangle]
pub extern "system" fn Java_com_stoky_kyy_core_StokyCore_nativeParseBackup<'l>(
    mut env: JNIEnv<'l>, _c: JClass<'l>, text: JString<'l>, low: jint, safe: jint,
) -> jstring {
    let text = read(&mut env, &text);
    let out = catch_unwind(AssertUnwindSafe(|| api::parse_backup(&text, low as i64, safe as i64))).map_err(|_| ());
    reply(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_com_stoky_kyy_core_StokyCore_nativeStatusOf<'l>(
    mut env: JNIEnv<'l>, _c: JClass<'l>, item: JString<'l>, low: jint, safe: jint,
) -> jstring {
    let item = read(&mut env, &item);
    let out = catch_unwind(AssertUnwindSafe(|| api::status_of(&item, low as i64, safe as i64))).map_err(|_| ());
    reply(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_com_stoky_kyy_core_StokyCore_nativeScoreCandidate<'l>(
    mut env: JNIEnv<'l>, _c: JClass<'l>, text: JString<'l>, known: JString<'l>, confidence: jdouble,
) -> jstring {
    let (text, known) = (read(&mut env, &text), read(&mut env, &known));
    let out = catch_unwind(AssertUnwindSafe(|| api::score_candidate(&text, &known, confidence))).map_err(|_| ());
    reply(&mut env, out)
}
