//! Saran sparepart dari data lokal: port dari 11-suggestions.js (tidak pernah mengubah stok).
//! Daftar kandidat dan sumbernya tetap data di aplikasi dan dikirim sebagai JSON.
use crate::config::{is, rx};
use crate::jsnum::{field_number, js_str, json_num, number, truthy};
use serde_json::{json, Value};

fn text(v: &Value, key: &str) -> String {
    v.get(key).map(js_str).unwrap_or_default()
}

fn strings<'a>(v: &'a Value, key: &str) -> impl Iterator<Item = &'a str> {
    v[key].as_array().into_iter().flatten().filter_map(Value::as_str)
}

fn category_match(stock: &Value, item: &Value) -> bool {
    let (category, name) = (text(stock, "category").to_lowercase(), text(stock, "name").to_lowercase());
    strings(item, "inventoryCategories").any(|w| category.contains(w) || name.contains(w))
}

fn signal(stock: &[Value], item: &Value, low_default: f64) -> Value {
    let terms: Vec<_> = strings(item, "inventoryTerms")
        .map(crate::jsnum::JsTrim::js_trim)
        .filter(|t| !t.is_empty())
        .map(|t| rx(&format!("(?i)(^|[^a-z0-9]){}(?=$|[^a-z0-9])", fancy_regex::escape(t))))
        .collect();
    let (mut rows, mut any_low, mut any_high) = (Vec::new(), false, false);
    for (index, s) in stock.iter().enumerate() {
        if !s.is_object() || !category_match(s, item) {
            continue;
        }
        let haystack = ["sku", "name", "category", "brand", "notes"].iter().filter(|k| truthy(s.get(**k))).map(|k| text(s, k)).collect::<Vec<_>>().join(" ");
        if !terms.iter().any(|t| is(t, &haystack)) {
            continue;
        }
        let qty = s.get("qty").map(number).filter(|n| n.is_finite());
        let raw = s.as_object().map(|o| field_number(o, "min_qty")).unwrap_or(f64::NAN);
        let threshold = if raw.is_finite() && raw >= 0.0 { raw } else { low_default };
        let low = qty.is_some_and(|q| q <= threshold);
        any_low |= low;
        any_high |= qty.is_some_and(|q| q > threshold);
        rows.push(json!({ "index": index, "qty": qty.map(json_num), "threshold": json_num(threshold), "low": low }));
    }
    let label = if rows.is_empty() {
        "Belum ada SKU kategori/model yang cocok terdeteksi di stok"
    } else if any_low {
        "Ada SKU cocok di bawah/tepat ambang stok"
    } else if any_high {
        "SKU cocok terdeteksi, stok di atas ambang"
    } else {
        "SKU cocok terdeteksi; jumlah belum terbaca"
    };
    json!({ "matches": rows, "rank": u8::from(any_low), "label": label })
}

/// Kandidat diurutkan dari prioritas tertinggi (urutan asal dipertahankan bila sama).
/// `sources` = objek SUGGESTION_SOURCES.
pub fn rank(candidates: &[Value], sources: &Value, stock: &[Value], low_default: f64) -> Vec<Value> {
    let mut out: Vec<(u64, Value)> = candidates
        .iter()
        .map(|item| {
            let sig = signal(stock, item, low_default);
            let evidence = strings(item, "partEvidenceSources").filter(|k| truthy(sources.get(*k))).count() as u64;
            let confidence = text(item, "confidence").to_lowercase();
            let level = if confidence.contains("rendah") { 0 } else if confidence.contains("tinggi") { 2 } else { 1 };
            let priority = sig["rank"].as_u64().unwrap_or(0) * 10_000 + evidence * 100 + level;
            (priority, json!({ "id": item["id"], "category": item["category"], "priority": priority, "evidence": evidence, "signal": sig }))
        })
        .collect();
    out.sort_by(|a, b| b.0.cmp(&a.0));
    out.into_iter().map(|(_, v)| v).collect()
}

/// Entri daftar pengingat restock; `now` = waktu ISO 8601 dari pemanggil.
pub fn restock_entry(item: &Value, now: &str) -> Value {
    let or_empty = |k: &str| if truthy(item.get(k)) { item[k].clone() } else { json!("") };
    let category = match item["category"].as_str() {
        Some("lcd") => "LCD / Display",
        Some("battery") => "Baterai",
        _ => "Sparepart lain",
    };
    let mut entry = json!({
        "id": item["id"], "category": category, "deviceName": or_empty("deviceName"), "seriesName": or_empty("seriesName"),
        "partModel": or_empty("partModel"), "batteryModel": or_empty("batteryModel"), "component": or_empty("component"), "addedAt": now,
    });
    // Seperti JSON.stringify: nilai yang tidak ada tidak ikut ditulis.
    let title = if truthy(item.get("deviceName")) {
        Some(json!(format!("{} · {}", text(item, "deviceName"), item.get("component").map(js_str).unwrap_or_else(|| "undefined".into()))))
    } else {
        item.get("title").cloned()
    };
    if let Some(t) = title {
        entry["title"] = t;
    }
    if let Some(m) = item.get("models") {
        entry["models"] = m.clone();
    }
    entry
}
