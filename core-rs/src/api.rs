//! Antarmuka JSON (string masuk -> string keluar). Dipakai oleh JNI (Kotlin), CLI, dan uji paritas.
//! Bentuk keluaran: {"ok": ...} atau {"err": "pesan"} (sama dengan berkas golden).
use crate::jsnum::JsTrim;
use crate::stock::{StockSettings, DEFAULT_SETTINGS};
use crate::{backup, catalog, category, csvutil, export, health, ocr, suggest, verify, import, receipt, sku, stock, tx};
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
    let typed = typed.js_trim();
    let keep_own = !typed.is_empty() && sku::key(typed) == sku::key(current);
    if !typed.is_empty() && !keep_own && sku::taken(&list, typed) {
        return err(&format!("SKU {typed} sudah dipakai barang lain. Nomor bebas: {}", sku::next(&list)));
    }
    if typed.is_empty() || sku::is_preview(typed) {
        return ok(&sku::next(&list));
    }
    ok(&typed)
}

/// options = {"low": n, "safe": n, "mode": "MERGE"|"OVERWRITE"|"SKIP", "idBase": n}
fn options(json_text: &str) -> (StockSettings, String, u64) {
    let o = parse(json_text);
    let n = |k: &str, d: i64| o.get(k).and_then(Value::as_i64).unwrap_or(d);
    (
        StockSettings { low: n("low", DEFAULT_SETTINGS.low), safe: n("safe", DEFAULT_SETTINGS.safe) },
        o.get("mode").and_then(Value::as_str).unwrap_or("MERGE").to_string(),
        o.get("idBase").and_then(Value::as_u64).unwrap_or(0),
    )
}

pub fn import_csv(text: &str, opts: &str) -> String {
    match import::parse_csv(text, options(opts).0) {
        Ok(rows) => ok(&rows),
        Err(e) => err(&e),
    }
}

pub fn merge_import(items: &str, rows: &str, opts: &str) -> String {
    let (settings, mode, id_base) = options(opts);
    match (serde_json::from_str::<Vec<Value>>(items), serde_json::from_str::<Vec<Value>>(rows)) {
        (Ok(i), Ok(r)) => ok(&import::merge(i, &r, &mode, settings, id_base)),
        _ => err("Data impor tidak valid."),
    }
}

fn list(json_array: &str) -> Vec<Value> {
    serde_json::from_str(json_array).unwrap_or_default()
}

/// options = {"query","category","brand","status","low","safe"}; keluaran: indeks barang yang lolos.
pub fn filter_items(items: &str, opts: &str) -> String {
    let o = parse(opts);
    let get = |k: &str, d: &'static str| o.get(k).and_then(Value::as_str).unwrap_or(d).to_string();
    let (query, category, brand, status) = (get("query", ""), get("category", "ALL"), get("brand", "ALL"), get("status", "ALL"));
    let f = catalog::Filter { query: &query, category: &category, brand: &brand, status: &status };
    ok(&catalog::filter(&list(items), &f, options(opts).0))
}

pub fn item_brands(items: &str) -> String {
    let all: Vec<Value> = list(items)
        .iter()
        .map(|it| json!({ "phone": catalog::brands(it, false), "part": catalog::brands(it, true) }))
        .collect();
    ok(&all)
}

pub fn brand_options(items: &str) -> String {
    ok(&catalog::brand_options(&list(items)))
}

pub fn dashboard(items: &str, opts: &str) -> String {
    ok(&catalog::dashboard(&list(items), options(opts).0))
}

pub fn health_summary(items: &str) -> String {
    ok(&health::summary(&list(items)))
}

/// action: "merge-all" | "merge:<kunci>" | "fix-sku" | "fix-duplicates" | "fill-sku"
pub fn health_fix(items: &str, action: &str) -> String {
    let rows = list(items);
    ok(&match action {
        "merge-all" => health::consolidate(&rows, None),
        "fix-sku" => health::repair_sequence(&rows),
        "fix-duplicates" => health::renumber(&rows, true),
        "fill-sku" => health::renumber(&rows, false),
        other => match other.strip_prefix("merge:") {
            Some(key) => health::consolidate(&rows, Some(key)),
            None => return err("Aksi tidak dikenal."),
        },
    })
}

pub fn clean_csv(items: &str, opts: &str) -> String {
    ok(&health::clean_csv(&list(items), options(opts).0))
}

fn outcome(r: Result<Value, String>) -> String {
    match r {
        Ok(v) => ok(&v),
        Err(e) => err(&e),
    }
}

/// request = {"action": "...", ...}; satu pintu untuk semua transaksi agar jembatan JNI tetap kecil.
pub fn transact(request: &str) -> String {
    let r = parse(request);
    let text = |k: &str| r.get(k).and_then(Value::as_str).unwrap_or("");
    let rows = |k: &str| r.get(k).and_then(Value::as_array).cloned().unwrap_or_default();
    match text("action") {
        "save" => outcome(tx::save_item(rows("items"), &r["form"], text("newId"))),
        "inc" => ok(&tx::adjust(rows("items"), text("id"), true)),
        "dec" => ok(&tx::adjust(rows("items"), text("id"), false)),
        "delete" => ok(&tx::delete_item(rows("items"), rows("cart"), text("id"))),
        "cart" => ok(&tx::cart_op(&rows("items"), rows("cart"), text("id"), text("op"))),
        "scan" => ok(&tx::scan(&rows("items"), text("typed"))),
        "checkout" => ok(&tx::checkout(rows("items"), &rows("cart"), text("mode"), text("note"))),
        "log" => ok(&tx::add_log(rows("logs"), text("ts"), text("text"), text("kind"))),
        "health" => health_fix(&Value::Array(rows("items")).to_string(), text("kind")),
        "health-summary" => health_summary(&Value::Array(rows("items")).to_string()),
        "merge-rows" => ok(&health::merge_rows(&rows("items").iter().collect::<Vec<_>>())),
        "clean-csv" => clean_csv(&Value::Array(rows("items")).to_string(), request),
        "filter" => filter_items(&Value::Array(rows("items")).to_string(), request),
        "brand-options" => brand_options(&Value::Array(rows("items")).to_string()),
        "dashboard" => dashboard(&Value::Array(rows("items")).to_string(), request),
        "ocr-brands" => fix_ocr_brands(text("name")),
        "verify-units" => verify_units(&Value::Array(rows("names")).to_string(), r.get("max").and_then(Value::as_u64).unwrap_or(0) as usize),
        "verify-apply" => apply_verdicts(&Value::Array(rows("items")).to_string(), &r["verdicts"].to_string()),
        "filter-logs" => ok(&tx::filter_logs(&rows("logs"), text("kind"), text("query"))),
        "load" => outcome(tx::load_items(text("items"), text("settings"))),
        _ => err("Aksi tidak dikenal."),
    }
}

/// options = {"scope","preset","delimiter","bom","store","low","safe","query","category","brand","status"}
pub fn export_csv(items: &str, opts: &str) -> String {
    let o = parse(opts);
    let get = |k: &str, d: &'static str| o.get(k).and_then(Value::as_str).unwrap_or(d).to_string();
    let (scope, preset, store) = (get("scope", "ALL"), get("preset", "FULL"), get("store", ""));
    let (query, category, brand, status) = (get("query", ""), get("category", "ALL"), get("brand", "ALL"), get("status", "ALL"));
    let filter = catalog::Filter { query: &query, category: &category, brand: &brand, status: &status };
    let (header, rows) = export::table(&list(items), &scope, &preset, &store, &filter, options(opts).0);
    let bom = o.get("bom").and_then(Value::as_bool).unwrap_or(true);
    ok(&json!({
        "headers": header.clone(), "rows": rows.clone(), "filename": export::csv_filename(&store, &scope),
        "csv": export::csv(header, rows, &get("delimiter", ";"), bom),
    }))
}

/// options = {"store","low","safe","date","now"}
pub fn make_backup(items: &str, opts: &str) -> String {
    let o = parse(opts);
    let get = |k: &str| o.get(k).and_then(Value::as_str).unwrap_or("");
    let rows = list(items);
    if rows.is_empty() {
        return err("Belum ada barang untuk dibackup");
    }
    let payload = export::backup_payload(get("store"), &rows, options(opts).0, get("now"));
    ok(&json!({
        "filename": export::backup_filename(get("store"), get("date")),
        "content": serde_json::to_string_pretty(&payload).unwrap_or_default(),
    }))
}

pub fn export_logs(logs: &str) -> String {
    ok(&export::log_csv(&list(logs)))
}

pub fn lines_to_text(lines: &str) -> String {
    ok(&ocr::lines_to_text(&list(lines)))
}

pub fn fix_ocr_brands(name: &str) -> String {
    let (name, fixes) = verify::fix_ocr_brands(name);
    ok(&json!({ "name": name, "fixes": fixes }))
}

pub fn verify_units(names: &str, max: usize) -> String {
    ok(&verify::build_units(&strings(names), max))
}

pub fn apply_verdicts(items: &str, verdicts: &str) -> String {
    ok(&verify::apply_verdicts(&list(items), &parse(verdicts)))
}

pub fn suggestions(candidates: &str, sources: &str, stock_json: &str, low: i64) -> String {
    let low = if low < 0 { DEFAULT_SETTINGS.low } else { low };
    ok(&suggest::rank(&list(candidates), &parse(sources), &list(stock_json), low as f64))
}

pub fn restock_entry(candidate: &str, now: &str) -> String {
    ok(&suggest::restock_entry(&parse(candidate), now))
}
