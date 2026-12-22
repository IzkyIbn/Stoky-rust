//! Verifikasi merek dan tipe HP pada hasil baca nota: port dari 06d-model-verify.js.
use crate::jsnum::JsTrim;
use crate::config::{is, rx};
use crate::receipt::split_receipt_name;
use fancy_regex::Regex;
use serde_json::{json, Value};
use std::sync::LazyLock;

const BRANDS: [&str; 25] = ["OPPO", "VIVO", "REALME", "XIAOMI", "REDMI", "POCO", "SAMSUNG", "SAM", "INFINIX", "TECNO", "ITEL", "HUAWEI", "HONOR", "NOKIA",
    "ASUS", "LENOVO", "MOTOROLA", "SONY", "PHILIPS", "ZTE", "IPHONE", "APPLE", "MEIZU", "ONEPLUS", "GOOGLE"];
const SERIES: [&str; 34] = ["HOT", "SMART", "NOTE", "SPARK", "POVA", "CAMON", "NARZO", "PRO", "PLUS", "MAX", "LITE", "ULTRA", "NEO", "AIR", "MUSIC", "NUBIA",
    "ZERO", "PHANTOM", "POP", "VISION", "FLEX", "UNIV", "UNIVERSAL", "RENO", "FIND", "BLADE", "GALAXY", "MOTO", "EDGE", "PLAY", "POWER", "ITEM", "BLACK", "SUPER"];
const SERIES_MORE: [&str; 2] = ["MEETOO", "ORI"];
const MAX_TEXT: usize = 40;

static PREFIX: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)^(?:LCD\s*\+?\s*TS|LCD|BATERAI|BATRE|BATTERY|FLEX(?:IBLE)?(?:\s+(?:VOL|ON/OFF|OFF|ON|POWER|TOMBOL))*|PAPAN\s+CAS|KONEKTOR(?:\s+CAS)?|TOMBOL(?:\s+LUAR)?|KAMERA|SPEAKER|BUZZER)\b\s*"));
static TAIL: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)\s+(?:BLACK\s+)*(?:UNIVERSAL\s+)?(?:ORI\s+SUPER|OG\s+SUPER|MEETOO|ORI\s+120\s*%.*|BLACK)\s*$"));
static BATTERY: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)^(?:BLP|BT|BN|BM|BP|HB|EB|BL|BLT|BLS)[-\s]?\d"));
static SUPPLIER: LazyLock<Regex> = LazyLock::new(|| rx(r"^\s*\d{3,6}\s*$"));
static TOKENS: LazyLock<Regex> = LazyLock::new(|| rx(r"^(\S+)(\s+)(\S[\s\S]*)$"));
static UNIV: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)^(UNIV(?:ERSAL)?)(\s+)(\S[\s\S]*)$"));
static VARIANT: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)\b(?:PRO|PLUS|MAX|LITE|ULTRA|NEO|AIR)\b"));
static TYPO_SHAPE: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)^[A-Z01Il]{4,10}$"));

fn brand_words() -> impl Iterator<Item = &'static str> {
    BRANDS.into_iter().chain(["PIXEL"])
}

fn is_series(w: &str) -> bool {
    SERIES.contains(&w) || SERIES_MORE.contains(&w)
}

fn units16(s: &str) -> usize {
    s.encode_utf16().count()
}

fn has_digit(s: &str) -> bool {
    s.chars().any(|c| c.is_ascii_digit())
}

pub fn edit_distance(a: &str, b: &str) -> usize {
    let (a, b): (Vec<char>, Vec<char>) = (a.chars().collect(), b.chars().collect());
    let mut prev: Vec<usize> = (0..=b.len()).collect();
    for (i, x) in a.iter().enumerate() {
        let mut cur = vec![i + 1];
        for (j, y) in b.iter().enumerate() {
            cur.push((prev[j + 1] + 1).min(cur[j] + 1).min(prev[j] + usize::from(x != y)));
        }
        prev = cur;
    }
    prev[b.len()]
}

/// (merek baku, apakah hasil pembetulan salah eja)
fn brand_word(word: &str, next: &str) -> Option<(&'static str, bool)> {
    let w: String = word.to_uppercase().chars().filter(|c| c.is_ascii_uppercase() || c.is_ascii_digit()).collect();
    if w.is_empty() {
        return None;
    }
    if let Some(b) = brand_words().find(|b| *b == w) {
        return Some((b, false));
    }
    let next_is_model = has_digit(next) || is_series(&next.to_uppercase());
    if !is(&TYPO_SHAPE, word) || !next_is_model || is_series(&w) {
        return None;
    }
    let norm = w.replace('0', "O").replace('1', "I");
    let hits: Vec<_> = brand_words().filter(|b| b.len() >= 4 && b.len() == norm.len() && edit_distance(&norm, b) <= 1).collect();
    (hits.len() == 1).then(|| (hits[0], true))
}

struct Unit {
    k: usize,
    prefix: String,
    text: String,
    suffix: String,
    brand_token: String,
    brand_fixed: bool,
    skip: bool,
}

struct Scan {
    parts: Vec<String>,
    units: Vec<Unit>,
    brands: Vec<&'static str>,
}

fn scan(name: &str) -> Scan {
    let parts: Vec<String> = name.split('/').map(String::from).collect();
    let (mut units, mut brands) = (Vec::new(), Vec::new());
    for (k, raw) in parts.iter().enumerate() {
        if is(&SUPPLIER, raw) {
            continue;
        }
        let mut rest = raw.trim_start();
        let mut prefix = raw[..raw.len() - rest.len()].to_string();
        let mut suffix = String::new();
        let (mut brand_token, mut brand_fixed) = (String::new(), false);
        if k == 0 {
            for _ in 0..3 {
                let Ok(Some(m)) = PREFIX.find(rest) else { break };
                if m.as_str().is_empty() {
                    break;
                }
                prefix.push_str(m.as_str());
                rest = &rest[m.end()..];
            }
        }
        if let Ok(Some(t)) = TAIL.find(rest) {
            suffix = format!("{}{suffix}", &rest[t.start()..]);
            rest = &rest[..t.start()];
        }
        let trimmed = rest.trim_end();
        suffix = format!("{}{suffix}", &rest[trimmed.len()..]);
        rest = trimmed;
        if let Ok(Some(c)) = TOKENS.captures(rest) {
            let group = |i| c.get(i).map_or("", |m| m.as_str());
            let third = group(3);
            if let Some((word, fixed)) = brand_word(group(1), third.split_whitespace().next().unwrap_or("")) {
                brand_token = group(1).to_string();
                brand_fixed = fixed;
                if !brands.contains(&word) {
                    brands.push(word);
                }
                prefix.push_str(group(1));
                prefix.push_str(group(2));
                rest = third;
            }
            if let Ok(Some(u)) = UNIV.captures(rest) {
                let g = |i| u.get(i).map_or("", |m| m.as_str());
                prefix.push_str(g(1));
                prefix.push_str(g(2));
                rest = g(3);
            }
        }
        let text = rest.js_trim();
        let model_like = has_digit(text) || (text.chars().any(char::is_whitespace) && is(&VARIANT, text));
        let only_digits = !text.is_empty() && text.chars().all(|c| c.is_ascii_digit());
        let skip = text.is_empty() || units16(text) > MAX_TEXT || !model_like || matches!(text, "4G" | "5G" | "4g" | "5g") || only_digits || is(&BATTERY, text);
        if format!("{prefix}{rest}{suffix}") != *raw {
            continue;
        }
        units.push(Unit { k, prefix, text: rest.to_string(), suffix, brand_token, brand_fixed, skip });
    }
    Scan { parts, units, brands }
}

/// Mengembalikan (nama, [{from,to}]).
pub fn fix_brand_typos(name: &str) -> (String, Vec<Value>) {
    let mut s = scan(name);
    let mut fixes = Vec::new();
    for u in s.units.iter().filter(|u| u.brand_fixed && !u.brand_token.is_empty()) {
        let next = u.text.split_whitespace().next().unwrap_or("");
        let Some((word, true)) = brand_word(&u.brand_token, next) else { continue };
        let casing = if u.brand_token == u.brand_token.to_uppercase() { word.to_string() } else { format!("{}{}", &word[..1], word[1..].to_lowercase()) };
        s.parts[u.k] = s.parts[u.k].replacen(&u.brand_token, &casing, 1);
        fixes.push(json!({ "from": u.brand_token, "to": casing }));
    }
    (s.parts.join("/"), fixes)
}

fn unit_key(text: &str) -> String {
    text.to_uppercase().split_whitespace().collect::<Vec<_>>().join(" ")
}

fn brand_label(w: &str) -> String {
    match w {
        "SAM" | "SAMSUNG" => "Samsung".into(),
        "REDMI" => "Xiaomi Redmi".into(),
        "POCO" => "Xiaomi Poco".into(),
        "XIAOMI" => "Xiaomi".into(),
        "IPHONE" | "APPLE" => "Apple iPhone".into(),
        "GOOGLE" => "Google".into(),
        "PIXEL" => "Google Pixel".into(),
        "ONEPLUS" => "OnePlus".into(),
        _ => format!("{}{}", &w[..1], w[1..].to_lowercase()),
    }
}

/// Tipe unik yang perlu diperiksa: [{n, brands, text, key}].
pub fn build_units(names: &[String], max: usize) -> Vec<Value> {
    let cap = if max == 0 { 300 } else { max };
    let mut list: Vec<(String, String, Vec<String>)> = Vec::new();
    for name in names {
        let s = scan(name);
        for u in s.units.iter().filter(|u| !u.skip) {
            let key = unit_key(&u.text);
            let at = match list.iter().position(|e| e.0 == key) {
                Some(i) => i,
                None if list.len() >= cap => continue,
                None => {
                    list.push((key, u.text.js_trim().to_string(), Vec::new()));
                    list.len() - 1
                }
            };
            for label in s.brands.iter().map(|b| brand_label(b)) {
                if !list[at].2.contains(&label) {
                    list[at].2.push(label);
                }
            }
        }
    }
    list.into_iter().enumerate().map(|(i, (key, text, brands))| json!({ "n": i + 1, "brands": brands.join(", "), "text": text, "key": key })).collect()
}

/// Usulan AI dipakai otomatis hanya bila berbeda tepat satu karakter (spasi diabaikan).
pub fn acceptable_fix(orig: &str, fix: &str) -> String {
    let mut f = fix.split_whitespace().collect::<Vec<_>>().join(" ");
    if f.is_empty() || f == "-" {
        return String::new();
    }
    if let Some((first, rest)) = f.split_once(' ') {
        if brand_words().any(|b| b == first.to_uppercase()) {
            f = rest.js_trim().to_string();
        }
    }
    if !has_digit(&f) || units16(&f) > MAX_TEXT {
        return String::new();
    }
    if orig == orig.to_uppercase() {
        f = f.to_uppercase();
    }
    let squash = |s: &str| s.to_uppercase().split_whitespace().collect::<String>();
    let (a, b) = (squash(orig), squash(&f));
    if a != b && edit_distance(&a, &b) <= 1 { f } else { String::new() }
}

fn arrows(list: &[Value]) -> String {
    list.iter().map(|f| format!("{}→{}", f["from"].as_str().unwrap_or(""), f["to"].as_str().unwrap_or(""))).collect::<Vec<_>>().join(", ")
}

/// `verdicts`: { kunci: { "verdict": "ok"|"no"|"unsure", "fix": "..." } }. Mengembalikan {items, stats}.
pub fn apply_verdicts(items: &[Value], verdicts: &Value) -> Value {
    let (mut checked, mut ok, mut fixed, mut unknown, mut unsure, mut no_answer, mut brand_fixed) = (0, 0, 0, 0, 0, 0, 0);
    let out: Vec<Value> = items
        .iter()
        .map(|it| {
            let original = it["name"].as_str().unwrap_or("");
            let (renamed, typos) = fix_brand_typos(original);
            let mut s = scan(&renamed);
            let (mut n_checked, mut n_ok, mut n_unsure) = (0, 0, 0);
            let (mut n_fixed, mut n_unknown): (Vec<Value>, Vec<Value>) = (Vec::new(), Vec::new());
            brand_fixed += typos.len();
            for u in s.units.iter().filter(|u| !u.skip) {
                let Some(v) = verdicts.get(unit_key(&u.text)).filter(|v| v.is_object()) else {
                    no_answer += 1;
                    continue;
                };
                n_checked += 1;
                checked += 1;
                let proposal = v["fix"].as_str().unwrap_or("");
                match v["verdict"].as_str() {
                    Some("ok") => {
                        n_ok += 1;
                        ok += 1;
                    }
                    Some("no") => {
                        let fix = acceptable_fix(&u.text, proposal);
                        if fix.is_empty() {
                            n_unknown.push(json!({ "text": u.text, "fix": if proposal == "-" { "" } else { proposal } }));
                            unknown += 1;
                        } else {
                            s.parts[u.k] = format!("{}{fix}{}", u.prefix, u.suffix);
                            n_fixed.push(json!({ "from": u.text, "to": fix }));
                            fixed += 1;
                        }
                    }
                    _ => {
                        n_unsure += 1;
                        unsure += 1;
                    }
                }
            }
            let name = s.parts.join("/");
            let mut flags: Vec<String> = it["flag"].as_str().filter(|f| !f.is_empty()).map(String::from).into_iter().collect();
            if !typos.is_empty() {
                flags.push(format!("merek dibetulkan: {}", arrows(&typos)));
            }
            if !n_fixed.is_empty() {
                let more = if n_fixed.len() > 4 { "…" } else { "" };
                flags.push(format!("tipe dikoreksi AI setelah dicek: {}{more}", arrows(&n_fixed[..n_fixed.len().min(4)])));
            }
            if !n_unknown.is_empty() {
                let shown: Vec<String> = n_unknown.iter().take(4).map(|x| {
                    let (t, f) = (x["text"].as_str().unwrap_or(""), x["fix"].as_str().unwrap_or(""));
                    if f.is_empty() { t.to_string() } else { format!("{t} (mungkin {f})") }
                }).collect();
                let more = if n_unknown.len() > 4 { format!(" +{} lagi", n_unknown.len() - 4) } else { String::new() };
                flags.push(format!("tipe HP tidak ditemukan: {}{more}; cek dengan foto", shown.join(", ")));
            }
            let mut next = it.clone();
            if let Some(o) = next.as_object_mut() {
                if name != original {
                    o.insert("codes".into(), json!(split_receipt_name(&name).codes));
                }
                o.insert("name".into(), json!(name));
                o.insert("model_check".into(), json!({ "checked": n_checked, "ok": n_ok, "fixed": n_fixed, "unknown": n_unknown, "unsure": n_unsure, "brandFixed": typos }));
                o.insert("flag".into(), json!(flags.join("; ")));
            }
            next
        })
        .collect();
    json!({ "items": out, "stats": { "checked": checked, "ok": ok, "fixed": fixed, "unknown": unknown, "unsure": unsure, "noAnswer": no_answer, "brandFixed": brand_fixed } })
}

pub fn describe_stats(s: &Value, grounded: Option<bool>) -> String {
    let n = |k: &str| s[k].as_u64().unwrap_or(0);
    if !s.is_object() {
        return String::new();
    }
    let web = if grounded == Some(false) { " (tanpa pencarian web)" } else { "" };
    let mut parts = vec![format!("{} tipe HP diperiksa{web}", n("checked")), format!("{} terkonfirmasi ada", n("ok"))];
    for (key, text) in [("fixed", "dikoreksi otomatis"), ("brandFixed", "merek dibetulkan"), ("unknown", "tidak ditemukan (baris kuning)"), ("unsure", "belum pasti")] {
        if n(key) > 0 {
            parts.push(format!("{} {text}", n(key)));
        }
    }
    parts.join(", ")
}

const OCR_BRANDS: [&str; 16] = ["OPPO", "VIVO", "REALME", "XIAOMI", "REDMI", "POCO", "SAMSUNG", "INFINIX", "TECNO", "ITEL", "HUAWEI", "HONOR", "NOKIA", "ASUS", "LENOVO", "IPHONE"];

/// Samakan huruf yang sering tertukar oleh OCR (0/Q=O, 1/L/|=I, 5=S, 6=G, 8=B, RN=M).
fn ocr_skeleton(w: &str) -> String {
    w.to_uppercase()
        .replace("RN", "M")
        .chars()
        .map(|c| match c {
            '0' | 'Q' => 'O',
            '1' | 'L' | '|' | '!' => 'I',
            '5' => 'S',
            '6' => 'G',
            '8' => 'B',
            c => c,
        })
        .collect()
}

/// Koreksi merek untuk OCR lokal; port dari fixOcrBrands (06d-model-verify.js).
pub fn fix_ocr_brands(name: &str) -> (String, Vec<Value>) {
    let mut fixes = Vec::new();
    let mut out = String::new();
    let separator = |c: char| c.is_whitespace() || "/+()".contains(c);
    let mut rest = name;
    while let Some(first) = rest.chars().next() {
        if separator(first) {
            out.push(first);
            rest = &rest[first.len_utf8()..];
            continue;
        }
        let end = rest.find(separator).unwrap_or(rest.len());
        let (word, tail) = rest.split_at(end);
        rest = tail;
        let len = units16(word);
        if !(4..=8).contains(&len) || OCR_BRANDS.contains(&word.to_uppercase().as_str()) {
            out.push_str(word);
            continue;
        }
        let skeleton = ocr_skeleton(word);
        let mut hits: Vec<&str> = OCR_BRANDS.iter().copied().filter(|b| ocr_skeleton(b) == skeleton).collect();
        if hits.is_empty() && len >= 6 && word.chars().all(|c| c.is_ascii_alphabetic() || matches!(c, '0' | '1' | '|')) {
            hits = OCR_BRANDS.iter().copied().filter(|b| b.len() >= 6 && b.len() == len && edit_distance(&skeleton, &ocr_skeleton(b)) <= 1).collect();
        }
        if hits.len() == 1 {
            fixes.push(json!({ "from": word, "to": hits[0] }));
            out.push_str(hits[0]);
        } else {
            out.push_str(word);
        }
    }
    (out, fixes)
}
