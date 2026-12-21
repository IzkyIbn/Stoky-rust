//! Antarmuka JSON (string masuk -> string keluar). Dipakai oleh JNI (Kotlin), CLI, dan uji paritas.
//! Bentuk keluaran: {"ok": ...} atau {"err": "pesan"} (sama dengan berkas golden).
use crate::stock::{StockSettings, DEFAULT_SETTINGS};
use crate::{backup, category, csvutil, receipt, sku, stock};
use serde::Serialize;
use serde_json::{json, Value};

fn ok<T: Serialize>(v: &T) -> String {
    match serde_json::to_value(v) {
        Ok(val) => json!({ "ok": val }).to_string(),
        Err(e) => err(&e.to_string()),
    }
}

fn err(msg: &str) -> String {
    json!({ "err": msg }).to_string()
}

fn parse(s: &str) -> Value {
    serde_json::from_str(s).unwrap_or(Value::Null)
}

pub fn parse_csv_rows(text: &str, delimiter: &str) -> String {
    let d = delimiter.chars().next().unwrap_or(',');
    match csvutil::parse_csv_rows(text, d) {
        Ok(rows) => ok(&rows),
        Err(e) => err(&e),
    }
}

pub fn detect_csv_delimiter(text: &str) -> String {
    csvutil::detect_csv_delimiter(text).to_string()
}

pub fn sanitize_csv_filename(name: &str) -> String {
    csvutil::sanitize_csv_filename(Some(name))
}

pub fn csv_template() -> String {
    csvutil::build_stock_csv_template()
}

pub fn detect_category(raw_category: &str, name: &str) -> String {
    category::detect_category(Some(raw_category), Some(name))
}

pub fn status_of(item_json: &str, low: i64, safe: i64) -> String {
    let s = if low < 0 || safe <= low { DEFAULT_SETTINGS } else { StockSettings { low, safe } };
    stock::status_of(&parse(item_json), s).to_string()
}

pub fn parse_backup(text: &str, low: i64, safe: i64) -> String {
    match backup::parse_backup_text(text, StockSettings { low, safe }) {
        Ok(v) => json!({ "ok": v }).to_string(),
        Err(e) => err(&e),
    }
}

pub fn analyze_receipt(raw: &str, known_json: &str) -> String {
    ok(&receipt::analyze_receipt_text(raw, &parse(known_json)))
}

pub fn analyze_ai(photos_json: &str, known_json: &str) -> String {
    ok(&receipt::analyze_ai_photos(&parse(photos_json), &parse(known_json)))
}

pub fn score_candidate(text: &str, known_json: &str, confidence: f64) -> String {
    ok(&receipt::score_ocr_candidate(text, &parse(known_json), confidence))
}

pub fn version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

fn strings(json_array: &str) -> Vec<String> {
    serde_json::from_str(json_array).unwrap_or_default()
}

/// SKU final untuk form barang: kosong/kode pratinjau diberi nomor lanjutan, kembar ditolak.
/// `others` = SKU barang lain (JSON array), `current` = SKU lama barang yang sedang diedit.
pub fn resolve_sku(others: &str, typed: &str, current: &str) -> String {
    let list = strings(others);
    let typed = typed.trim();
    let keep_own = !typed.is_empty() && sku::key(typed) == sku::key(current);
    if !typed.is_empty() && !keep_own && sku::taken(&list, typed) {
        return err(&format!("SKU {typed} sudah dipakai barang lain. Nomor bebas: {}", sku::next(&list)));
    }
    if typed.is_empty() || sku::is_preview(typed) {
        return ok(&sku::next(&list));
    }
    ok(&typed)
}
