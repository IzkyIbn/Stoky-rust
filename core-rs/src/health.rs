//! Kesehatan Data (port dari sku-utils.js dan aksi 12-smart-stock.js): SKU kembar/kosong, baris kembar, perbaikan.
use crate::jsnum::JsTrim;
use crate::jsnum::{js_round, js_str, json_num, number};
use crate::stock::{threshold_low, threshold_safe, StockSettings};
use crate::{catalog, csvutil, sku};
use serde_json::{json, Value};
use std::cmp::Ordering;

/// String(item[key] ?? "")
fn s(item: &Value, key: &str) -> String {
    item.get(key).map(js_str).unwrap_or_default()
}

/// Number(item[key]) || 0
fn n(item: &Value, key: &str) -> f64 {
    let v = item.get(key).map(number).unwrap_or(0.0);
    if v.is_finite() { v } else { 0.0 }
}

/// Mendekati localeCompare: tanda baca, lalu angka, lalu huruf tanpa membedakan besar-kecil.
fn collate(a: &str, b: &str) -> Ordering {
    let rank = |c: char| {
        let class = if c.is_alphabetic() { 2 } else if c.is_numeric() { 1 } else { 0 };
        (class, c.to_lowercase().next().unwrap_or(c))
    };
    a.chars().map(rank).cmp(b.chars().map(rank)).then_with(|| b.cmp(a))
}

/// Angka di ujung kode; kode tanpa angka diurutkan paling belakang.
fn number_of(item: &Value) -> u64 {
    let v = s(item, "sku");
    let t = v.js_trim();
    let head = t.trim_end_matches(|c: char| c.is_ascii_digit());
    t[head.len()..].parse().unwrap_or(u64::MAX)
}

fn max_series(items: &[Value]) -> u64 {
    items
        .iter()
        .filter_map(|i| {
            let k = sku::key(&s(i, "sku"));
            let d = k.strip_prefix("SKU-")?;
            (!d.is_empty() && d.bytes().all(|b| b.is_ascii_digit())).then(|| d.parse::<u64>().ok()).flatten()
        })
        .max()
        .unwrap_or(0)
}

fn merge_text(v: &str) -> String {
    let lower = v.to_lowercase();
    lower.split(|c: char| !(c.is_ascii_lowercase() || c.is_ascii_digit())).filter(|p| !p.is_empty()).collect::<Vec<_>>().join(" ")
}

fn phone(item: &Value) -> String {
    Some(s(item, "phone_brand")).filter(|v| !v.is_empty()).unwrap_or_else(|| s(item, "brand"))
}

fn words(v: &str) -> Vec<String> {
    v.split([';', ',', '/', '|']).map(merge_text).filter(|w| !w.is_empty()).collect()
}

fn words_conflict(a: &[String], b: &[String]) -> bool {
    !a.is_empty() && !b.is_empty() && !a.iter().any(|x| b.iter().any(|y| x.contains(y.as_str()) || y.contains(x.as_str())))
}

fn rows_conflict(a: &Value, b: &Value) -> bool {
    words_conflict(&words(&phone(a)), &words(&phone(b))) || words_conflict(&words(&s(a, "part_brand")), &words(&s(b, "part_brand")))
}

/// Kelompokkan indeks menurut kunci, urutan kemunculan pertama dipertahankan.
fn group_by(items: &[Value], key: impl Fn(&Value) -> String) -> Vec<(String, Vec<usize>)> {
    let mut out: Vec<(String, Vec<usize>)> = Vec::new();
    let mut at = std::collections::HashMap::new();
    for (i, item) in items.iter().enumerate() {
        let k = key(item);
        if k.is_empty() {
            continue;
        }
        let pos = *at.entry(k.clone()).or_insert_with(|| {
            out.push((k, Vec::new()));
            out.len() - 1
        });
        out[pos].1.push(i);
    }
    out
}

/// Kelompok baris barang yang sama (nama + kategori, merek tidak bertentangan), terbanyak dulu.
fn merge_groups(items: &[Value]) -> Vec<(String, Vec<usize>)> {
    let mut groups = group_by(items, |i| {
        let name = merge_text(&s(i, "name"));
        if name.is_empty() { name } else { format!("{name}|{}", merge_text(&s(i, "category"))) }
    });
    groups.retain(|(_, rows)| {
        rows.len() > 1 && !rows.iter().enumerate().any(|(a, &i)| rows[a + 1..].iter().any(|&j| rows_conflict(&items[i], &items[j])))
    });
    groups.sort_by(|a, b| b.1.len().cmp(&a.1.len()).then_with(|| collate(&s(&items[a.1[0]], "name"), &s(&items[b.1[0]], "name"))));
    groups
}

fn candidate(items: &[Value], key: &str, rows: &[usize]) -> Value {
    let list: Vec<&Value> = rows.iter().map(|&i| &items[i]).collect();
    let mut brands: Vec<String> = Vec::new();
    for b in list.iter().map(|i| phone(i).js_trim().to_string()).filter(|b| !b.is_empty()) {
        if !brands.contains(&b) {
            brands.push(b);
        }
    }
    json!({
        "key": key, "name": s(list[0], "name"), "category": s(list[0], "category"), "brands": brands, "rows": list,
        "count": list.len(), "skus": list.iter().map(|i| s(i, "sku")).filter(|v| !v.is_empty()).collect::<Vec<_>>(),
        "qty": json_num(list.iter().map(|i| n(i, "qty").max(0.0)).sum()),
        "modals": list.iter().map(|i| json_num(n(i, "buy_price").max(0.0))).collect::<Vec<_>>(),
    })
}

/// Stok dijumlahkan, harga rata-rata berbobot stok, ambang paling konservatif, SKU terkecil dipertahankan.
pub fn merge_rows(rows: &[&Value]) -> Value {
    let Some(base) = rows.iter().min_by_key(|r| number_of(r)) else { return Value::Null };
    let weighted = |field: &str| -> f64 {
        let stocked: Vec<_> = rows.iter().filter(|r| n(r, "qty") > 0.0 && n(r, field) > 0.0).collect();
        let total: f64 = stocked.iter().map(|r| n(r, "qty")).sum();
        if total > 0.0 {
            return js_round(stocked.iter().map(|r| n(r, field) * n(r, "qty")).sum::<f64>() / total) as f64;
        }
        let values: Vec<f64> = rows.iter().map(|r| n(r, field)).filter(|v| *v > 0.0).collect();
        if values.is_empty() { 0.0 } else { js_round(values.iter().sum::<f64>() / values.len() as f64) as f64 }
    };
    let min = rows.iter().map(|r| n(r, "min_qty")).fold(0.0, f64::max);
    let safe = rows.iter().map(|r| n(r, "safe_qty")).fold(0.0, f64::max).max(min + 1.0);
    let trimmed = |key: &str| -> Vec<String> { rows.iter().map(|r| s(r, key).js_trim().to_string()).filter(|v| !v.is_empty()).collect() };
    let mut notes: Vec<String> = Vec::new();
    for note in trimmed("notes") {
        if !notes.contains(&note) {
            notes.push(note);
        }
    }
    let notes = if notes.is_empty() { s(base, "notes") } else { notes.join(" · ") };
    let brand = rows.iter().map(|r| phone(r).js_trim().to_string()).find(|v| !v.is_empty()).unwrap_or_default();
    let part = trimmed("part_brand").into_iter().next().unwrap_or_default();
    let mut out = (**base).clone();
    out["qty"] = json_num(rows.iter().map(|r| n(r, "qty").max(0.0)).sum());
    out["min_qty"] = json_num(min);
    out["safe_qty"] = json_num(safe);
    out["buy_price"] = json_num(weighted("buy_price"));
    out["sell_price"] = json_num(weighted("sell_price"));
    out["brand"] = json!(brand);
    out["phone_brand"] = json!(brand);
    out["part_brand"] = json!(part);
    out["notes"] = json!(notes);
    out["merged_from"] = json!(trimmed("sku").join(" + "));
    out
}

/// `only` = kunci satu kelompok; None = gabungkan semua.
pub fn consolidate(items: &[Value], only: Option<&str>) -> Value {
    let mut groups = merge_groups(items);
    groups.retain(|(k, _)| only.map_or(true, |o| o == k));
    let mut role: Vec<Option<(usize, usize)>> = vec![None; items.len()];
    for (g, (_, rows)) in groups.iter().enumerate() {
        for (pos, &i) in rows.iter().enumerate() {
            role[i] = Some((g, pos));
        }
    }
    let (mut out, mut merged, mut removed) = (Vec::new(), Vec::new(), Vec::new());
    for (i, item) in items.iter().enumerate() {
        match role[i] {
            None => out.push(item.clone()),
            Some((g, 0)) => {
                let rows: Vec<&Value> = groups[g].1.iter().map(|&j| &items[j]).collect();
                let combined = merge_rows(&rows);
                let mut entry = json!({ "rows": rows.len(), "skus": rows.iter().map(|r| s(r, "sku")).filter(|v| !v.is_empty()).collect::<Vec<_>>() });
                for key in ["name", "category", "sku", "qty", "buy_price"] {
                    if let Some(v) = combined.get(key) {
                        entry[key] = v.clone();
                    }
                }
                merged.push(entry);
                out.push(combined);
            }
            Some(_) => {
                if let Some(id) = item.get("id").filter(|v| !v.is_null()) {
                    removed.push(id.clone());
                }
            }
        }
    }
    json!({ "items": out, "merged": merged, "removedIds": removed })
}

/// Urutkan ulang semua nomor menjadi SKU-001.. tanpa kembar.
pub fn repair_sequence(items: &[Value]) -> Value {
    let mut order: Vec<usize> = (0..items.len()).collect();
    order.sort_by_key(|&i| number_of(&items[i]));
    let mut out = items.to_vec();
    for (position, &i) in order.iter().enumerate() {
        out[i]["sku"] = json!(format!("SKU-{:03}", position + 1));
    }
    let changed = out.iter().zip(items).filter(|(a, b)| sku::key(&s(a, "sku")) != sku::key(&s(b, "sku"))).count();
    json!({ "items": out, "changed": changed })
}

/// Beri nomor lanjutan pada baris tanpa SKU; `duplicates` juga memindahkan SKU kembar.
pub fn renumber(items: &[Value], duplicates: bool) -> Value {
    // Nomor terakhir dihitung sekali saja agar ribuan baris tetap cepat.
    let mut used: std::collections::HashSet<String> = items.iter().map(|i| sku::key(&s(i, "sku"))).collect();
    let mut cursor = max_series(items);
    let mut seen = std::collections::HashSet::new();
    let mut changed = 0;
    let out: Vec<Value> = items
        .iter()
        .map(|item| {
            let key = sku::key(&s(item, "sku"));
            let fix = if duplicates { key.is_empty() || !seen.insert(key) } else { s(item, "sku").js_trim().is_empty() };
            let mut next = item.clone();
            if fix {
                let code = loop {
                    cursor += 1;
                    let code = format!("SKU-{cursor:03}");
                    if used.insert(code.clone()) {
                        break code;
                    }
                };
                next["sku"] = json!(code);
                changed += 1;
            }
            next
        })
        .collect();
    json!({ "items": out, "changed": changed })
}

pub fn summary(items: &[Value]) -> Value {
    let mut duplicates = group_by(items, |i| sku::key(&s(i, "sku")));
    duplicates.retain(|(_, rows)| rows.len() > 1);
    duplicates.sort_by(|a, b| b.1.len().cmp(&a.1.len()).then_with(|| collate(&a.0, &b.0)));
    let groups = merge_groups(items);
    let missing = items.iter().filter(|i| s(i, "sku").js_trim().is_empty()).count();
    let mut numbers: Vec<u64> = items.iter().map(number_of).filter(|v| *v != u64::MAX && *v > 0).collect();
    numbers.sort_unstable();
    let sequential = !numbers.is_empty() && numbers.len() == items.len() && numbers.iter().enumerate().all(|(i, v)| *v == i as u64 + 1);
    let last = max_series(items);
    json!({
        "total": items.len(), "missing": missing,
        "duplicates": duplicates.iter().map(|(k, rows)| json!({
            "sku": k, "count": rows.len(),
            "ids": rows.iter().map(|&i| s(&items[i], "id")).collect::<Vec<_>>(),
            "names": rows.iter().map(|&i| s(&items[i], "name")).collect::<Vec<_>>(),
        })).collect::<Vec<_>>(),
        "duplicateRows": duplicates.iter().map(|(_, r)| r.len()).sum::<usize>(),
        "mergeCandidates": groups.iter().map(|(k, rows)| candidate(items, k, rows)).collect::<Vec<_>>(),
        "mergeRows": groups.iter().map(|(_, r)| r.len()).sum::<usize>(),
        "lastSku": last, "nextSku": last + 1, "sequential": sequential,
        "problems": duplicates.len() + groups.len() + missing,
    })
}

/// CSV "stok bersih": gabung, urut SKU, tanpa mengubah data di perangkat.
pub fn clean_csv(items: &[Value], settings: StockSettings) -> Value {
    let merged = consolidate(items, None)["items"].as_array().cloned().unwrap_or_default();
    let mut cleaned = repair_sequence(&merged)["items"].as_array().cloned().unwrap_or_default();
    cleaned.sort_by_key(number_of);
    let header = ["SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Stok", "Menipis ≤", "Aman ≥", "Modal", "Jual"];
    let mut rows = vec![header.map(String::from).to_vec()];
    for it in &cleaned {
        let mut brands = catalog::brands(it, false);
        let own = s(it, "brand");
        if !own.is_empty() && !brands.contains(&own) {
            brands.push(own);
        }
        rows.push(vec![
            s(it, "sku"), s(it, "name"), s(it, "category"), brands.join(" / "), catalog::brands(it, true).join(" / "), s(it, "qty"),
            threshold_low(it, settings).to_string(), threshold_safe(it, settings).to_string(), s(it, "buy_price"), s(it, "sell_price"),
        ]);
    }
    json!({ "csv": csvutil::serialize_csv(&rows, ","), "rows": cleaned.len(), "items": cleaned })
}
