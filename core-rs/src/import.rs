//! Impor CSV (port dari 08-csv-import.js) dan penggabungannya ke stok (tombol commit di 06-receipt-ocr.js).
use crate::jsnum::JsTrim;
use crate::config::{part_brands_in, phone_brands_in, CATS};
use crate::jsnum::{js_str, field_number, json_num, number};
use crate::stock::StockSettings;
use crate::{category, csvutil, receipt, sku};
use serde_json::{json, Value};

const HEADERS: &str = "nosku kodesku kodeproduk sku kode kodebarang nama name namabarang kategori category merekhp brandhp merekpart brandpart merek brand merk stok stock qty jumlah modal hargabeli buyprice jual hargajual sellprice menipis batasmenipis ambangmenipis aman batasaman ambangaman minqty safeqty";

const EXTRA_HEADERS: &str = "jenis namaproduk model namalcd merekponsel brandponsel merekitem branditem minstock safestock";

/// Sel angka: semua selain digit dan minus dibuang ("Rp 1.000" -> 1000).
fn number_cell(v: Option<&String>) -> f64 {
    let v = v.map(|s| {
        let t = s.js_trim();
        match t.rfind(['.', ',']) {
            Some(i) => {
                let tail = &t[i + 1..];
                if tail == "-" || ((1..=2).contains(&tail.len()) && tail.bytes().all(|b| b.is_ascii_digit())) { &t[..i] } else { t }
            }
            None => t,
        }
    });
    let s: String = v.map(|s| s.chars().filter(|c| c.is_ascii_digit() || *c == '-').collect()).unwrap_or_default();
    s.parse::<f64>().ok().filter(|f| f.is_finite()).unwrap_or(0.0)
}

fn brands(raw: &str, detected: Vec<String>) -> String {
    let mut out: Vec<String> = Vec::new();
    let manual = raw.split([';', ',', '/', '|']).map(|s| s.js_trim().to_string()).filter(|s| !s.is_empty());
    for b in manual.chain(detected) {
        if !out.contains(&b) {
            out.push(b);
        }
    }
    out.join(" / ")
}

pub fn parse_csv(text: &str, settings: StockSettings) -> Result<Vec<Value>, String> {
    let raw = text.strip_prefix('\u{feff}').unwrap_or(text);
    let records = csvutil::parse_csv_rows(raw, csvutil::detect_csv_delimiter(raw))?;
    if records.is_empty() {
        return Err("CSV kosong.".into());
    }
    let first: Vec<String> = records[0]
        .iter()
        .map(|x| x.to_lowercase().chars().filter(|c| c.is_ascii_lowercase() || c.is_ascii_digit()).collect())
        .collect();
    let has_header = first.iter().any(|x| HEADERS.split(' ').any(|h| h == x));
    // Kolom yang judulnya sudah dikenali tidak boleh dipakai ulang sebagai tebakan posisi.
    let claimed = |i: usize| {
        first.get(i).map_or(false, |x| HEADERS.split(' ').chain(EXTRA_HEADERS.split(' ')).any(|h| h == x))
    };
    let find = |aliases: &str, fallback: Option<usize>| {
        if !has_header {
            return fallback;
        }
        first.iter().position(|x| aliases.split(' ').any(|a| a == x)).or(fallback.filter(|i| !claimed(*i)))
    };
    let i_sku = find("sku kode kodebarang nosku kodesku kodeproduk", if has_header { None } else { Some(0) });
    let i_name = find("nama name namabarang namaproduk model namalcd", Some(if has_header && claimed(1) { 0 } else { 1 }));
    let i_cat = find("kategori category jenis", Some(2));
    let i_brand = find("merekhp brandhp merekponsel brandponsel merek brand merk", Some(3));
    let i_part = find("merekpart brandpart merekitem branditem", None);
    let i_qty = find("stok stock qty jumlah", Some(4));
    let i_low = find("menipis batasmenipis ambangmenipis minqty minstock", None);
    let i_safe = find("aman batasaman ambangaman safeqty safestock", None);
    let i_buy = find("modal hargabeli buyprice", Some(5));
    let i_sell = find("jual hargajual sellprice", Some(6));

    let mut out = Vec::new();
    for c in records.iter().skip(usize::from(has_header)) {
        let get = |i: Option<usize>| i.and_then(|i| c.get(i));
        let text_of = |i: Option<usize>| get(i).cloned().unwrap_or_default();
        let mut name = text_of(i_name);
        if name.is_empty() {
            name = text_of(i_sku);
        }
        if name.js_trim().is_empty() {
            continue;
        }
        let raw_brand = text_of(i_brand);
        let brand = brands(&raw_brand, phone_brands_in(&format!("{raw_brand} {name}")));
        let raw_part = text_of(i_part);
        let part_brand = brands(&raw_part, part_brands_in(&format!("{raw_part} {name}")));
        let category = category::detect_category(Some(&text_of(i_cat)), Some(&name));
        // Kolom ada tetapi baris pendek dihitung 0 (sama dengan JavaScript); sel kosong memakai default.
        let present = |i: Option<usize>| i.is_some() && get(i).map_or(true, |v| !v.is_empty());
        let low = if present(i_low) { number_cell(get(i_low)).max(0.0) } else { settings.low as f64 };
        let safe = if present(i_safe) {
            number_cell(get(i_safe)).max(low + 1.0)
        } else {
            (settings.safe as f64).max(low + 1.0)
        };
        out.push(json!({
            "sku": text_of(i_sku), "name": name.js_trim(), "category": category, "brand": brand, "phone_brand": brand,
            "part_brand": part_brand, "qty": json_num(number_cell(get(i_qty)).max(0.0)), "min_qty": json_num(low),
            "safe_qty": json_num(safe), "buy_price": json_num(number_cell(get(i_buy)).max(0.0)),
            "sell_price": json_num(number_cell(get(i_sell)).max(0.0)),
        }));
    }
    Ok(out)
}

fn str_of<'a>(v: &'a Value, key: &str) -> &'a str {
    v.get(key).and_then(Value::as_str).unwrap_or("")
}

fn amount(v: &Value, key: &str) -> f64 {
    let n = v.get(key).map(number).unwrap_or(0.0);
    if n.is_finite() { n.max(0.0) } else { 0.0 }
}

fn threshold(v: &Value, key: &str, default: i64) -> f64 {
    let n = if v.get(key).map_or(true, Value::is_null) { default as f64 } else { field_number(v.as_object().unwrap(), key) };
    if n.is_finite() { n } else { 0.0 }
}

/// mode: "MERGE" (tambah stok), "OVERWRITE" (timpa), "SKIP" (lewati barang yang sudah ada).
pub fn merge(mut items: Vec<Value>, rows: &[Value], mode: &str, settings: StockSettings, id_base: u64) -> Value {
    let mut skus: Vec<String> = items.iter().map(|i| str_of(i, "sku").to_string()).collect();
    let (mut added, mut merged, mut skipped, mut renumbered) = (0, 0, 0, 0);
    for (idx, p) in rows.iter().enumerate() {
        let name = str_of(p, "name");
        if name.is_empty() {
            continue;
        }
        let wanted = receipt::stock_name_key(name);
        // Barang yang dipilih pengguna (atau dicocokkan dari nota) didahulukan di atas kecocokan nama.
        let by_id = p.get("stock_match_id").filter(|v| !v.is_null()).map(js_str).and_then(|id| {
            items.iter().position(|x| x.get("id").map(js_str).unwrap_or_default() == id)
        });
        let mut same: Vec<usize> = items
            .iter()
            .enumerate()
            .filter(|(_, x)| receipt::stock_name_key(str_of(x, "name")) == wanted)
            .map(|(i, _)| i)
            .collect();
        if let Some(i) = by_id {
            same = vec![i];
        }
        if same.len() > 1 {
            skipped += 1;
            continue;
        }
        if let Some(&i) = same.first() {
            if mode == "SKIP" {
                skipped += 1;
                continue;
            }
            let ex = &mut items[i];
            if mode == "OVERWRITE" {
                let min = threshold(p, "min_qty", settings.low);
                // B-08/B-09: kolom kosong tidak menghapus data lama.
                let category = str_of(p, "category");
                if !category.is_empty() && category != "Lainnya" {
                    ex["category"] = p["category"].clone();
                }
                let phone = Some(str_of(p, "phone_brand")).filter(|v| !v.is_empty()).unwrap_or_else(|| str_of(p, "brand"));
                if !phone.is_empty() {
                    ex["brand"] = Value::from(phone);
                    ex["phone_brand"] = Value::from(phone);
                }
                if !str_of(p, "part_brand").is_empty() {
                    ex["part_brand"] = p["part_brand"].clone();
                }
                ex["qty"] = json_num(amount(p, "qty"));
                ex["min_qty"] = json_num(min);
                ex["safe_qty"] = json_num(threshold(p, "safe_qty", settings.safe).max(min + 1.0));
                for key in ["buy_price", "sell_price"] {
                    if amount(p, key) > 0.0 {
                        ex[key] = json_num(amount(p, key));
                    }
                }
            } else {
                ex["qty"] = json_num(amount(ex, "qty") + amount(p, "qty"));
                for key in ["buy_price", "sell_price"] {
                    if amount(p, key) > 0.0 {
                        ex[key] = json_num(amount(p, key));
                    }
                }
            }
            merged += 1;
        } else {
            let provided = str_of(p, "sku").js_trim().to_string();
            let code = if provided.is_empty() || sku::is_preview(&provided) || sku::taken(&skus, &provided) {
                sku::next(&skus)
            } else {
                provided.clone()
            };
            if sku::key(&code) != sku::key(&provided) {
                renumbered += 1;
            }
            skus.push(code.clone());
            let category = str_of(p, "category");
            let min = threshold(p, "min_qty", settings.low).max(0.0);
            let brand = match str_of(p, "phone_brand") {
                "" => str_of(p, "brand"),
                b => b,
            };
            items.insert(0, json!({
                "id": (id_base + idx as u64).to_string(), "sku": code, "name": name,
                "category": if CATS.contains(&category) { category } else { "Lainnya" },
                "min_qty": json_num(min), "safe_qty": json_num(threshold(p, "safe_qty", settings.safe).max(min + 1.0)),
                "brand": brand, "phone_brand": brand, "part_brand": str_of(p, "part_brand"),
                "qty": json_num(amount(p, "qty")), "buy_price": json_num(amount(p, "buy_price")),
                "sell_price": json_num(amount(p, "sell_price")), "notes": "Impor",
            }));
            added += 1;
        }
    }
    json!({ "items": items, "added": added, "merged": merged, "skipped": skipped, "renumbered": renumbered })
}
