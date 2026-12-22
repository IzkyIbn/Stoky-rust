//! Transaksi, riwayat, dan pembacaan data lama (port dari handler 02-core, 04-cart, 05-export-settings, 09-init).
use crate::jsnum::JsTrim;
use crate::category::detect_category;
use crate::jsnum::{is_integer, js_str, json_num, number};
use crate::stock::StockSettings;
use crate::sku;
use serde_json::{json, Value};

const LOG_MAX: usize = 120;

fn s(v: &Value, key: &str) -> String {
    v.get(key).map(js_str).unwrap_or_default()
}

/// Number(v[key]); kunci yang tidak ada = NaN.
fn raw(v: &Value, key: &str) -> f64 {
    v.get(key).map(number).unwrap_or(f64::NAN)
}

/// Number(v[key]) || 0
fn n(v: &Value, key: &str) -> f64 {
    let x = raw(v, key);
    if x.is_finite() { x } else { 0.0 }
}

fn position(items: &[Value], id: &str) -> Option<usize> {
    items.iter().position(|i| i.get("id").and_then(Value::as_str) == Some(id))
}

fn entry(text: String, kind: &str) -> Value {
    json!({ "text": text, "kind": kind })
}

/// `form` berisi nilai kolom apa adanya (teks). `new_id` dipakai bila `form.id` kosong.
pub fn save_item(mut items: Vec<Value>, form: &Value, new_id: &str) -> Result<Value, String> {
    let id = s(form, "id");
    let (low, safe) = (number(&json!(s(form, "min_qty"))), number(&json!(s(form, "safe_qty"))));
    if !is_integer(low) || low < 0.0 || !is_integer(safe) || safe <= low {
        return Err("Batas aman harus bilangan bulat dan lebih tinggi dari batas menipis.".into());
    }
    if s(form, "name").js_trim().is_empty() {
        return Err("Nama barang tidak boleh kosong.".into());
    }
    let existing = if id.is_empty() { None } else { position(&items, &id) };
    let others: Vec<String> = items.iter().filter(|i| i.get("id").and_then(Value::as_str) != Some(&id)).map(|i| s(i, "sku")).collect();
    let typed = s(form, "sku").js_trim().to_string();
    let current = existing.map(|i| s(&items[i], "sku").js_trim().to_string()).unwrap_or_default();
    let keep_own = !id.is_empty() && !typed.is_empty() && sku::key(&typed) == sku::key(&current);
    if !typed.is_empty() && !keep_own && sku::taken(&others, &typed) {
        return Err(format!("SKU {typed} sudah dipakai barang lain. Nomor bebas berikutnya: {}", sku::next(&others)));
    }
    let code = if typed.is_empty() || sku::is_preview(&typed) { sku::next(&others) } else { typed };
    let text = |k: &str| s(form, k).js_trim().to_string();
    let amount = |k: &str| {
        let value = number(&json!(s(form, k)));
        // Math.max(0, NaN) tetap NaN; JSON.stringify kemudian menghasilkan null.
        json_num(if value.is_nan() { value } else { value.max(0.0) })
    };
    let record = json!({
        "id": if id.is_empty() { new_id.to_string() } else { id.clone() },
        "sku": code, "name": text("name"), "category": s(form, "category"), "phone_brand": text("phone_brand"),
        "part_brand": text("part_brand"), "brand": text("phone_brand"), "qty": amount("qty"), "min_qty": json_num(low),
        "safe_qty": json_num(safe), "buy_price": amount("buy_price"), "sell_price": amount("sell_price"), "notes": text("notes"),
    });
    let log = if id.is_empty() {
        items.insert(0, record.clone());
        entry(format!("Tambah {}", text("name")), "RESTOCK")
    } else {
        if let Some(i) = existing {
            items[i] = record.clone();
        }
        entry(format!("Edit {}", text("name")), "EDIT")
    };
    Ok(json!({ "items": items, "item": record, "log": log }))
}

/// Tombol +/- di tabel stok. Stok 0 tidak bisa dikurangi.
pub fn adjust(mut items: Vec<Value>, id: &str, increase: bool) -> Value {
    let mut log = Value::Null;
    if let Some(i) = position(&items, id) {
        let qty = n(&items[i], "qty");
        if increase || qty > 0.0 {
            items[i]["qty"] = json_num(if increase { qty + 1.0 } else { qty - 1.0 });
            let name = s(&items[i], "name");
            log = if increase { entry(format!("+1 {name}"), "RESTOCK") } else { entry(format!("-1 {name}"), "SALE") };
        }
    }
    json!({ "items": items, "log": log })
}

pub fn delete_item(mut items: Vec<Value>, mut cart: Vec<Value>, id: &str) -> Value {
    let mut log = Value::Null;
    if let Some(i) = position(&items, id) {
        log = entry(format!("Hapus {}", s(&items[i], "name")), "EDIT");
        items.remove(i);
        cart.retain(|c| c.get("id").and_then(Value::as_str) != Some(id));
    }
    json!({ "items": items, "cart": cart, "log": log })
}

/// op: "add" | "inc" | "dec" | "remove"
pub fn cart_op(items: &[Value], mut cart: Vec<Value>, id: &str, op: &str) -> Vec<Value> {
    let at = position(&cart, id);
    match (op, at) {
        ("add", Some(i)) if position(items, id).is_some() => cart[i]["qty"] = json_num(n(&cart[i], "qty") + 1.0),
        ("inc", Some(i)) => cart[i]["qty"] = json_num(n(&cart[i], "qty") + 1.0),
        ("add", None) if position(items, id).is_some() => cart.push(json!({ "id": id, "qty": 1 })),
        ("dec", Some(i)) => {
            let qty = n(&cart[i], "qty") - 1.0;
            cart[i]["qty"] = json_num(qty);
            if qty <= 0.0 {
                cart.remove(i);
            }
        }
        ("remove", Some(i)) => {
            cart.remove(i);
        }
        _ => {}
    }
    cart
}

/// Kotak pindai kasir: SKU persis dulu (kembar tidak ditebak), lalu potongan nama.
pub fn scan(items: &[Value], typed: &str) -> Value {
    let typed = typed.js_trim();
    if typed.is_empty() {
        return json!({});
    }
    let exact: Vec<&Value> = items.iter().filter(|i| sku::key(&s(i, "sku")) == sku::key(typed)).collect();
    if exact.len() > 1 {
        return json!({ "ambiguous": exact.len() });
    }
    let needle = typed.to_lowercase();
    let mut hits = exact;
    if hits.is_empty() {
        hits = items.iter().filter(|i| s(i, "name").to_lowercase() == needle).collect();
    }
    if hits.is_empty() {
        hits = items.iter().filter(|i| s(i, "name").to_lowercase().contains(&needle)).collect();
    }
    if hits.len() > 1 {
        return json!({ "ambiguous": hits.len() });
    }
    match hits.first() {
        Some(item) => json!({ "id": item["id"] }),
        None => json!({ "notFound": true }),
    }
}

/// mode "OUT" mengurangi (tidak pernah negatif), selain itu menambah.
pub fn checkout(mut items: Vec<Value>, cart: &[Value], mode: &str, note: &str) -> Value {
    let out = mode == "OUT";
    let mut pcs = 0.0;
    for line in cart {
        let Some(i) = line.get("id").and_then(Value::as_str).and_then(|id| position(&items, id)) else { continue };
        let (qty, take) = (n(&items[i], "qty"), n(line, "qty"));
        items[i]["qty"] = json_num(if out { (qty - take).max(0.0) } else { qty + take });
        pcs += take;
    }
    let note = note.js_trim();
    let suffix = if note.is_empty() { String::new() } else { format!(" ({note})") };
    let text = format!("{} {} pcs{suffix}", if out { "Jual" } else { "Restock" }, js_str(&json_num(pcs)));
    json!({ "items": items, "cart": [], "log": entry(text, if out { "SALE" } else { "RESTOCK" }) })
}

/// `ts` diberikan oleh platform (format tanggal lokal).
pub fn add_log(mut logs: Vec<Value>, ts: &str, text: &str, kind: &str) -> Vec<Value> {
    let dot = match kind {
        "RESTOCK" | "IMPORT" | "BACKUP" => "ok",
        "SALE" => "warn",
        _ => "info",
    };
    logs.insert(0, json!({ "ts": ts, "text": text, "kind": kind, "dot": dot }));
    logs.truncate(LOG_MAX);
    logs
}

pub fn filter_logs(logs: &[Value], kind: &str, query: &str) -> Vec<Value> {
    let q = query.js_trim().to_lowercase();
    logs.iter()
        .filter(|l| kind == "ALL" || s(l, "kind") == kind)
        .filter(|l| q.is_empty() || s(l, "text").to_lowercase().contains(&q) || s(l, "ts").to_lowercase().contains(&q))
        .cloned()
        .collect()
}

/// Migrasi data tersimpan. Data rusak menghasilkan galat (aplikasi lama menimpanya dengan data contoh).
pub fn load_items(raw_items: &str, raw_settings: &str) -> Result<Value, String> {
    const BROKEN: &str = "Data tersimpan rusak.";
    let mut items = match serde_json::from_str::<Value>(raw_items) {
        Ok(Value::Array(a)) => a,
        _ => return Err(BROKEN.into()),
    };
    let saved: Value = serde_json::from_str(raw_settings).unwrap_or(Value::Null);
    let int = |k: &str| saved.get(k).filter(|v| v.is_number()).map(number).filter(|x| is_integer(*x));
    let settings = match (int("low"), int("safe")) {
        (Some(low), Some(safe)) if low >= 0.0 && safe > low => StockSettings { low: low as i64, safe: safe as i64 },
        _ => crate::stock::DEFAULT_SETTINGS,
    };
    // Baris rusak disaring seperti di aplikasi; `rescue` = pemanggil WAJIB menyalin data mentah dulu.
    let total = items.len();
    items.retain(Value::is_object);
    let rescue = items.len() != total;
    let mut changed = false;
    for item in &mut items {
        let min = raw(item, "min_qty");
        if !is_integer(min) || min < 0.0 {
            item["min_qty"] = json!(settings.low);
            changed = true;
        }
        let (min, safe) = (raw(item, "min_qty"), raw(item, "safe_qty"));
        if !is_integer(safe) || safe <= min {
            item["safe_qty"] = json_num((settings.safe as f64).max(min + 1.0));
            changed = true;
        }
        if s(item, "brand").js_trim().eq_ignore_ascii_case("universal") {
            item["brand"] = json!("");
        }
        if s(item, "category").to_lowercase() == "lainnya" {
            let found = detect_category(Some(""), Some(&s(item, "name")));
            if found != "Lainnya" {
                item["category"] = json!(found);
                changed = true;
            }
        }
        for (key, count) in [("qty", true), ("buy_price", false), ("sell_price", false)] {
            let value = n(item, key);
            let clean = if count { value.floor() } else { value }.max(0.0);
            if !item.get(key).map_or(false, |v| v.is_number() && number(v) == clean) {
                item[key] = json_num(clean);
                changed = true;
            }
        }
    }
    Ok(json!({ "items": items, "settings": { "low": settings.low, "safe": settings.safe }, "changed": changed, "rescue": rescue }))
}
