//! Ekspor CSV (stok dan log) serta pembuatan backup JSON.
//! Port dari getExportData (05-export-settings.js) dan buildBackupPayload (backup-utils.js).
use crate::backup::{backup_slug, BACKUP_SCHEMA};
use crate::catalog::{self, Filter};
use crate::csvutil::serialize_csv;
use crate::jsnum::{js_str, json_num, number};
use crate::stock::{status_of, threshold_low, threshold_safe, StockSettings};
use serde_json::{json, Value};

fn text(v: &Value, key: &str) -> String {
    v.get(key).map(js_str).unwrap_or_default()
}

fn label(status: &str) -> &'static str {
    match status {
        "OUT" => "Habis",
        "LOW" => "Menipis",
        "WATCH" => "Belum aman",
        "OK" => "Aman",
        _ => "—",
    }
}

/// `scope`: ALL | FILTERED | LOW_OUT; `preset`: KASIR | REIMPORT | lainnya (lengkap).
/// Mengembalikan (judul kolom, baris).
pub fn table(items: &[Value], scope: &str, preset: &str, store: &str, filter: &Filter, s: StockSettings) -> (Vec<String>, Vec<Vec<String>>) {
    let picked: Vec<&Value> = match scope {
        "FILTERED" => catalog::filter(items, filter, s).into_iter().map(|i| &items[i]).collect(),
        "LOW_OUT" => items.iter().filter(|it| status_of(it, s) != "OK").collect(),
        _ => items.iter().collect(),
    };
    let header: &[&str] = match preset {
        "KASIR" => &["SKU", "Nama", "Stok", "Jual"],
        "REIMPORT" => &["SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Stok", "Menipis ≤", "Aman ≥", "Modal", "Jual"],
        _ => &["Toko", "SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Stok", "Menipis ≤", "Aman ≥", "Modal", "Jual", "Margin", "Status"],
    };
    let rows = picked
        .into_iter()
        .map(|it| {
            if preset == "KASIR" {
                return ["sku", "name", "qty", "sell_price"].iter().map(|k| text(it, k)).collect();
            }
            let mut row = vec![
                text(it, "sku"),
                text(it, "name"),
                text(it, "category"),
                catalog::brands(it, false).join(" / "),
                catalog::brands(it, true).join(" / "),
                text(it, "qty"),
                threshold_low(it, s).to_string(),
                threshold_safe(it, s).to_string(),
                text(it, "buy_price"),
                text(it, "sell_price"),
            ];
            if preset != "REIMPORT" {
                let price = |k: &str| it.get(k).map(number).unwrap_or(f64::NAN);
                let margin = price("sell_price") - price("buy_price");
                row.insert(0, store.to_string());
                row.push(if margin.is_nan() { "NaN".into() } else { js_str(&json_num(margin)) });
                row.push(label(status_of(it, s)).into());
            }
            row
        })
        .collect();
    (header.iter().map(|h| h.to_string()).collect(), rows)
}

pub fn csv(header: Vec<String>, mut rows: Vec<Vec<String>>, delimiter: &str, bom: bool) -> String {
    rows.insert(0, header);
    format!("{}{}", if bom { "\u{feff}" } else { "" }, serialize_csv(&rows, delimiter))
}

pub fn csv_filename(store: &str, scope: &str) -> String {
    format!("stok-{}-{}.csv", backup_slug(Some(store)), scope.to_lowercase())
}

/// `date` = tanggal lokal "YYYY-MM-DD" dari pemanggil (inti tidak tahu zona waktu HP).
pub fn backup_filename(store: &str, date: &str) -> String {
    format!("backup-{}-{}.json", backup_slug(Some(store)), date)
}

/// `now` = waktu ISO 8601 UTC dari pemanggil.
pub fn backup_payload(store: &str, items: &[Value], s: StockSettings, now: &str) -> Value {
    let mut payload = json!({
        "meta": { "app": "Stoky", "format": "stoky-backup", "schema": BACKUP_SCHEMA as u64, "version": "4.0",
                  "storeName": store, "exportedAt": now, "itemCount": items.len() },
        "items": items,
    });
    if s.low >= 0 && s.safe > s.low {
        payload["stockSettings"] = json!({ "low": s.low, "safe": s.safe });
    }
    payload
}

pub fn log_csv(logs: &[Value]) -> String {
    let rows = logs.iter().map(|l| ["ts", "kind", "text"].iter().map(|k| text(l, k)).collect()).collect();
    csv(["Waktu", "Jenis", "Pesan"].map(String::from).to_vec(), rows, ";", true)
}
