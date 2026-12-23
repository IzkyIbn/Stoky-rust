//! Kebijakan SKU (port dari sku-utils.js): satu deret nomor yang selalu lanjut, tanpa SKU kembar.
use crate::jsnum::JsTrim;
use std::collections::HashSet;

pub fn key(v: &str) -> String {
    v.js_trim().to_uppercase()
}

fn digits_after<'a>(v: &'a str, prefix: &str) -> Option<&'a str> {
    let rest = key(v);
    let rest = rest.strip_prefix(prefix)?;
    if rest.is_empty() || !rest.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let t = v.js_trim();
    Some(&t[t.len() - rest.len()..])
}

/// Nomor dari kode seri "SKU-n"; 0 untuk kode lain.
fn series_number(v: &str) -> u64 {
    digits_after(v, "SKU-").and_then(|d| d.parse::<u64>().ok()).unwrap_or(0).min(1_000_000_000_000)
}

/// Kode sementara dari pratinjau OCR/AI/CSV.
pub fn is_preview(v: &str) -> bool {
    ["OCR-", "AI-", "NOTA-", "FOTO-", "CSV-"].iter().any(|p| digits_after(v, p).is_some())
}

pub fn taken(skus: &[String], value: &str) -> bool {
    let k = key(value);
    !k.is_empty() && skus.iter().any(|s| key(s) == k)
}

pub fn next(skus: &[String]) -> String {
    let used: HashSet<String> = skus.iter().map(|s| key(s)).collect();
    let mut cursor = skus.iter().map(|s| series_number(s)).max().unwrap_or(0);
    loop {
        cursor += 1;
        let candidate = format!("SKU-{:03}", cursor);
        if !used.contains(&candidate) {
            return candidate;
        }
    }
}
