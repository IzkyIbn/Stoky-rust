use crate::jsnum::JsTrim;
use crate::config::rx;
use crate::jsnum::{field_number, is_integer, js_str, json_num, number};
use crate::stock::StockSettings;
use fancy_regex::Regex;
use serde_json::{json, Map, Value};
use std::collections::HashSet;
use std::sync::LazyLock;

pub const BACKUP_SCHEMA: f64 = 2.0;

static NON_SLUG: LazyLock<Regex> = LazyLock::new(|| rx(r"[^a-z0-9]+"));
static DASH_EDGE: LazyLock<Regex> = LazyLock::new(|| rx(r"^-|-$"));

pub fn backup_slug(s: Option<&str>) -> String {
    let lower = s.unwrap_or("").to_lowercase();
    let a = NON_SLUG.replace_all(&lower, "-").to_string();
    let b = DASH_EDGE.replace_all(&a, "").to_string();
    if b.is_empty() { "toko".to_string() } else { b }
}

fn is_int_value(v: Option<&Value>) -> Option<f64> {
    match v {
        Some(Value::Number(n)) => n.as_f64().filter(|f| is_integer(*f)),
        _ => None,
    }
}

pub fn valid_stock_settings(v: Option<&Value>) -> Option<StockSettings> {
    let obj = v?.as_object()?;
    let low = is_int_value(obj.get("low"))?;
    let safe = is_int_value(obj.get("safe"))?;
    if low >= 0.0 && safe > low {
        Some(StockSettings { low: low as i64, safe: safe as i64 })
    } else {
        None
    }
}

fn text(v: Option<&Value>, max: usize) -> String {
    match v {
        Some(x @ Value::String(_)) | Some(x @ Value::Number(_)) => js_str(x).js_trim().chars().take(max).collect(),
        _ => String::new(),
    }
}

fn num(v: Option<&Value>) -> f64 {
    let n = v.map(number).unwrap_or(f64::NAN);
    if n.is_finite() { n } else { 0.0 }
}

fn base36(mut n: u128) -> String {
    let chars: Vec<char> = "0123456789abcdefghijklmnopqrstuvwxyz".chars().collect();
    if n == 0 {
        return "0".into();
    }
    let mut out = Vec::new();
    while n > 0 {
        out.push(chars[(n % 36) as usize]);
        n /= 36;
    }
    out.iter().rev().collect()
}

fn sku_seq(v: Option<&Value>) -> u64 {
    let s = match v {
        Some(x @ Value::String(_)) | Some(x @ Value::Number(_)) => js_str(x),
        _ => return 0,
    };
    let t = s.js_trim();
    let head = t.trim_end_matches(|c: char| c.is_ascii_digit());
    // Dibatasi agar angka raksasa tidak meluap saat ditambah satu.
    t[head.len()..].parse::<u64>().unwrap_or(0).min(1_000_000_000_000)
}

struct SkuState {
    cursor: u64,
    used: HashSet<String>,
}

fn normalize_item(raw: &Value, defaults: StockSettings, used: &mut HashSet<String>, state: &mut SkuState) -> Option<Value> {
    let obj = raw.as_object()?;
    let name = text(obj.get("name"), 200);
    if name.is_empty() {
        return None;
    }
    let mut id = text(obj.get("id"), 60);
    if id.is_empty() || used.contains(&id) {
        let ms = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis()).unwrap_or(0);
        let mut n = used.len() + 1;
        loop {
            id = format!("r{}{}", base36(ms), n);
            n += 1;
            if !used.contains(&id) {
                break;
            }
        }
    }
    used.insert(id.clone());
    let mn = field_number(obj, "min_qty");
    let sf = field_number(obj, "safe_qty");
    let min_qty: i64 = if is_integer(mn) && mn >= 0.0 { mn as i64 } else { defaults.low };
    let safe_qty: i64 = if is_integer(sf) && sf > min_qty as f64 { sf as i64 } else { defaults.safe.max(min_qty + 1) };
    let brand = text(obj.get("brand"), 60);
    let mut sku = text(obj.get("sku"), 60);
    if sku.is_empty() || state.used.contains(&sku.to_uppercase()) {
        loop {
            state.cursor += 1;
            sku = format!("SKU-{:03}", state.cursor);
            if !state.used.contains(&sku) {
                break;
            }
        }
    }
    state.used.insert(sku.to_uppercase());
    state.cursor = state.cursor.max(sku_seq(Some(&json!(sku))));
    let category = {
        let c = text(obj.get("category"), 40);
        if c.is_empty() { "Lainnya".to_string() } else { c }
    };
    let phone_brand = {
        let p = text(obj.get("phone_brand"), 60);
        if p.is_empty() { brand.clone() } else { p }
    };
    let mut m = Map::new();
    m.insert("id".into(), json!(id));
    m.insert("sku".into(), json!(sku));
    m.insert("name".into(), json!(name));
    m.insert("category".into(), json!(category));
    m.insert("phone_brand".into(), json!(phone_brand));
    m.insert("part_brand".into(), json!(text(obj.get("part_brand"), 60)));
    m.insert("brand".into(), json!(brand));
    m.insert("qty".into(), json_num(num(obj.get("qty")).floor().max(0.0)));
    m.insert("min_qty".into(), json!(min_qty));
    m.insert("safe_qty".into(), json!(safe_qty));
    m.insert("buy_price".into(), json_num(num(obj.get("buy_price")).max(0.0)));
    m.insert("sell_price".into(), json_num(num(obj.get("sell_price")).max(0.0)));
    m.insert("notes".into(), json!(text(obj.get("notes"), 1000)));
    Some(Value::Object(m))
}

/// Mengembalikan {items, skipped, storeName, stockSettings, newerSchema} atau pesan error berbahasa Indonesia.
pub fn parse_backup_text(text_in: &str, defaults: StockSettings) -> Result<Value, String> {
    let s = text_in.strip_prefix('\u{feff}').unwrap_or(text_in);
    let data: Value = serde_json::from_str(s).map_err(|_| "File bukan JSON yang valid.".to_string())?;
    let list: Option<&Vec<Value>> = match &data {
        Value::Array(a) => Some(a),
        Value::Object(o) => o.get("items").and_then(|v| v.as_array()),
        _ => None,
    };
    let list = list.ok_or_else(|| "Format backup tidak dikenali: daftar barang tidak ditemukan.".to_string())?;
    let mut used = HashSet::new();
    let mut items = Vec::new();
    let cursor = list.iter().map(|r| sku_seq(r.get("sku"))).max().unwrap_or(0);
    let mut state = SkuState { cursor, used: HashSet::new() };
    for r in list {
        if let Some(it) = normalize_item(r, defaults, &mut used, &mut state) {
            items.push(it);
        }
    }
    if items.is_empty() {
        return Err(if list.is_empty() { "File backup tidak berisi barang." } else { "Tidak ada barang yang valid di file backup." }.to_string());
    }
    let obj = data.as_object();
    let meta = obj.and_then(|o| o.get("meta")).and_then(|m| m.as_object());
    let store_name = meta.map(|m| text(m.get("storeName"), 80)).unwrap_or_default();
    let settings = obj.and_then(|o| valid_stock_settings(o.get("stockSettings")));
    let schema = meta.map(|m| field_number(m, "schema")).unwrap_or(f64::NAN);
    Ok(json!({
        "items": items,
        "skipped": list.len() - items.len(),
        "storeName": store_name,
        "stockSettings": settings.map(|s| json!({"low": s.low, "safe": s.safe})).unwrap_or(Value::Null),
        "newerSchema": schema.is_finite() && schema > BACKUP_SCHEMA,
    }))
}
