//! Merek, pencarian/filter, pilihan merek, dan hitungan dasbor (port dari 01-config.js dan 03-inventory.js).
use crate::jsnum::JsTrim;
use crate::config::{part_brands_in, phone_brands_in, CATS, PART_BRANDS, PHONE_BRANDS};
use crate::jsnum::{js_str, json_num, number};
use crate::stock::{status_of, threshold_safe, StockSettings};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::sync::{LazyLock, Mutex};

const CACHE_MAX: usize = 40_000;
static CACHE: LazyLock<Mutex<HashMap<String, Vec<String>>>> = LazyLock::new(Default::default);

/// Sama dengan `it[key] || ''` di JavaScript.
fn text(item: &Value, key: &str) -> String {
    match item.get(key) {
        Some(Value::String(s)) => s.clone(),
        Some(v @ Value::Number(_)) if number(v) != 0.0 => js_str(v),
        _ => String::new(),
    }
}

fn brand_key(v: &str) -> String {
    v.js_trim().to_lowercase()
}

pub fn canonical_brand(value: &str, part: bool) -> String {
    let raw = value.js_trim();
    if raw.is_empty() {
        return String::new();
    }
    let key = brand_key(raw);
    let list = if part { &*PART_BRANDS } else { &*PHONE_BRANDS };
    list.iter().find(|(b, _)| brand_key(b) == key).map_or_else(|| raw.to_string(), |(b, _)| b.to_string())
}

fn push_unique(out: &mut Vec<String>, value: String) {
    if !value.is_empty() && !out.iter().any(|v| v.to_lowercase() == value.to_lowercase()) {
        out.push(value);
    }
}

/// Merek dari kolom manual ditambah yang terdeteksi pada nama dan catatan.
pub fn brands(item: &Value, part: bool) -> Vec<String> {
    let source = format!("{} {}", text(item, "name"), text(item, "notes"));
    let manual = if part {
        text(item, "part_brand")
    } else {
        Some(text(item, "phone_brand")).filter(|s| !s.is_empty()).unwrap_or_else(|| text(item, "brand"))
    };
    // Pencocokan regex mahal; hasilnya disimpan per isi teks, seperti brandCache di aplikasi asli.
    let signature = format!("{}\u{0}{manual}\u{0}{source}", u8::from(part));
    if let Some(hit) = CACHE.lock().unwrap_or_else(|e| e.into_inner()).get(&signature) {
        return hit.clone();
    }
    let mut out = Vec::new();
    for v in manual.split([';', ',', '/', '|']) {
        push_unique(&mut out, canonical_brand(v, part));
    }
    for v in if part { part_brands_in(&source) } else { phone_brands_in(&source) } {
        push_unique(&mut out, v);
    }
    let mut cache = CACHE.lock().unwrap_or_else(|e| e.into_inner());
    if cache.len() >= CACHE_MAX {
        cache.clear();
    }
    cache.insert(signature, out.clone());
    out
}

pub struct Filter<'a> {
    pub query: &'a str,
    pub category: &'a str,
    pub brand: &'a str,
    pub status: &'a str,
}

/// Indeks barang yang lolos filter. "ALL" berarti tidak disaring; status "CRITICAL" = semua selain Aman.
pub fn filter(items: &[Value], f: &Filter, s: StockSettings) -> Vec<usize> {
    let q = f.query.js_trim().to_lowercase();
    let wanted = brand_key(f.brand);
    let has = |v: &str| v.to_lowercase().contains(&q);
    items
        .iter()
        .enumerate()
        .filter(|(_, it)| f.category == "ALL" || it.get("category").and_then(Value::as_str) == Some(f.category))
        .filter(|(_, it)| f.brand == "ALL" || brands(it, false).iter().any(|b| brand_key(b) == wanted))
        .filter(|(_, it)| match f.status {
            "ALL" => true,
            "CRITICAL" => status_of(it, s) != "OK",
            st => status_of(it, s) == st,
        })
        .filter(|(_, it)| {
            q.is_empty()
                || ["name", "sku", "brand", "part_brand", "notes"].iter().any(|k| has(&text(it, k)))
                || brands(it, false).iter().chain(brands(it, true).iter()).any(|b| has(b))
        })
        .map(|(i, _)| i)
        .collect()
}

/// Daftar resmi ditambah merek lain yang benar-benar ada di data.
pub fn brand_options(items: &[Value]) -> Vec<String> {
    let mut out: Vec<String> = PHONE_BRANDS.iter().map(|(b, _)| b.to_string()).collect();
    for item in items {
        for b in brands(item, false) {
            push_unique(&mut out, b);
        }
    }
    out
}

pub fn dashboard(items: &[Value], s: StockSettings) -> Value {
    let num = |it: &Value, k: &str| {
        let n = it.get(k).map(number).unwrap_or(0.0);
        if n.is_finite() { n } else { 0.0 }
    };
    // (qty, modal, margin) per kategori; kategori di luar daftar tetap ikut menentukan batang terpanjang.
    let mut map: Vec<(String, [f64; 3])> = Vec::new();
    for it in items {
        let name = text(it, "category");
        let pos = map.iter().position(|(c, _)| *c == name).unwrap_or_else(|| {
            map.push((name.clone(), [0.0; 3]));
            map.len() - 1
        });
        let (qty, buy, sell) = (num(it, "qty"), num(it, "buy_price"), num(it, "sell_price"));
        let total = &mut map[pos].1;
        total[0] += qty;
        total[1] += qty * buy;
        total[2] += qty * (sell - buy);
    }
    let max_asset = map.iter().map(|(_, v)| v[1]).fold(1.0, f64::max);
    let categories: Vec<Value> = CATS
        .iter()
        .map(|c| {
            let v = map.iter().find(|(n, _)| n == c).map_or([0.0; 3], |(_, v)| *v);
            json!({ "category": c, "qty": json_num(v[0]), "asset": json_num(v[1]), "margin": json_num(v[2]) })
        })
        .collect();

    let mut critical = 0;
    let mut out_count = 0;
    let mut plan: Vec<(usize, f64, f64, f64, bool)> = Vec::new();
    for (i, it) in items.iter().enumerate() {
        let status = status_of(it, s);
        if status == "OK" {
            continue;
        }
        critical += 1;
        out_count += usize::from(status == "OUT");
        let target = threshold_safe(it, s) as f64;
        let need = (target - num(it, "qty")).max(0.0);
        if need > 0.0 {
            plan.push((i, target, need, need * num(it, "buy_price"), num(it, "qty") <= 0.0));
        }
    }
    plan.sort_by(|a, b| b.4.cmp(&a.4).then(b.2.total_cmp(&a.2)).then(b.3.total_cmp(&a.3)));
    json!({
        "categories": categories,
        "maxAsset": json_num(max_asset),
        "critical": critical,
        "out": out_count,
        "totalUnits": json_num(plan.iter().map(|p| p.2).sum()),
        "totalSpend": json_num(plan.iter().map(|p| p.3).sum()),
        "plan": plan.iter().map(|p| json!({ "index": p.0, "target": json_num(p.1), "need": json_num(p.2), "spend": json_num(p.3), "out": p.4 })).collect::<Vec<_>>(),
    })
}
