//! Port parser nota (06a) dan jalur AI (06b). Murni, tanpa I/O; paritas diuji terhadap kode JS asli.
use crate::jsnum::JsTrim;
use crate::category::detect_category;
use crate::config::{is, part_brands_in, phone_brands_in, rx};
use crate::jsnum::{js_round, number, rp, truthy};
use fancy_regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::HashMap;
use std::sync::LazyLock;
use unicode_normalization::UnicodeNormalization;

const KEYWORDS: &str = "LCD|1CD|LC0|LCO|ICD|UCD|LED|LGD|BATERAI|BATRE|BATTERY|FLEX|FLEXIBLE|FLEXI|PAPAN|TOMBOL|KONEKTOR|KAMERA|SPEAKER|BUZZER|MIC|HOUSING|BACKDOOR|TUTUP|ANTENA|SENSOR|KACA|CASING|FRAME|SOKET|VIBRATOR|CHARGER|KABEL";

static START: LazyLock<Regex> = LazyLock::new(|| rx(&format!(r"(?i)^[^A-Za-z0-9]*(?:(\d{{1,2}})[^A-Za-z0-9]*)?({})(?![A-Za-z])", KEYWORDS)));
static SKIP: LazyLock<Regex> = LazyLock::new(|| {
    rx(r"(?i)^[^A-Za-z0-9]*(tot\w*|subtotal|grand|jumlah|tunai|cash|kembali|diskon|ppn|pembayaran|terima kasih|daftar item|no\s+item|item\s|qty|harga)")
});
static TERM: LazyLock<Regex> = LazyLock::new(|| {
    rx(r"(?i)\bBLACK(?:\s+BLACK)?(?:\s+UNIVERSAL)?\s+(?:ORI(?:\s+SUPER)?|OG\s+SUPER|MEETOO)(?:\s*/\s*\d+(?:\s*/\s*\d+)*)?")
});

macro_rules! re {
    ($name:ident, $pat:expr) => {
        static $name: LazyLock<Regex> = LazyLock::new(|| rx($pat));
    };
}

re!(NON_DIGIT, r"[^0-9]+");
re!(TOK_EDGE, r"^\W+|\W+$");
re!(TOK_PFX, r"(?i)^(?:Rp|Ro|Fp|Re|Bp)(?=\d)");
re!(FIX_AMT, r"^(?:Rp|Ro|Fp|Re|Bp)?(\d{1,3})[.,](\d{2})[)\]}OoIl|]$");
re!(AMT1, r"^\d{1,3}(?:[.,]\d{3})+$");
re!(AMT2, r"^\d{6}$");
re!(JUNK, r"(?i)^(?:r[pbo0]|ro|fo|fp|ag|an|p|pi|pp|i|[!|=:;.]+)$");
re!(Q_MEETOO, r"(?i)\bMEET(?:CO|0O|O0|OC|C0)\b");
re!(Q_ORI, r"(?i)\b(?:CRI|0RI|ORl)\s+SUPER\b");
re!(WS, r"\s+");
re!(ORI_NOISE, r"(?i)\b(ORI|OG)(?:\s+(?:[:;!|,=.]+|[A-Za-z]{1,2}\d{0,3}\.?|\d{1,3}\.))+\s+SUPER\b");
re!(NOISE1, r"\s+[:;!|,=]+(?=\s|$)");
re!(NOISE2, r"\s\d{1,3}\.(?=\s|$)");
re!(LCDTS, r"(?i)^(?:LCD|1CD|LC0|LCO|ICD|UCD|LED|LGD)[^A-Za-z]*[T7]S\b");
re!(EDGE, r"^[\t\n\x0B\f\r \x{00A0}\x{1680}\x{2000}-\x{200A}\x{2028}\x{2029}\x{202F}\x{205F}\x{3000}\x{FEFF}|,:;.\-=]+|[\t\n\x0B\f\r \x{00A0}\x{1680}\x{2000}-\x{200A}\x{2028}\x{2029}\x{202F}\x{205F}\x{3000}\x{FEFF}|,:;.\-=]+$");
re!(BLACK, r"(?i)\bBLACK\b");
re!(QUAL, r"(?i)MEETOO|ORI\s+SUPER|OG\s+SUPER|ORI\s+120\s*%");
re!(CODES, r"/(\d{4,6})");
re!(KEY_LCDTS, r"\bLCD\s*\+?\s*TS\b");
re!(KEY_SPLIT, r"\b([A-Z]{1,3})[\t\n\x0B\f\r \x{00A0}\x{1680}\x{2000}-\x{200A}\x{2028}\x{2029}\x{202F}\x{205F}\x{3000}\x{FEFF}-]+([A-Z0-9]*\d[A-Z0-9]*)\b");
re!(KEY_NON, r"[^A-Z0-9]+");
re!(X_ONE, r"^[xX×](\d{1,2})$");
re!(X_ALONE, r"^[xX×]$");
re!(X_MISREAD, r"^x[t]$");
re!(GLUED_AMOUNT, r"/(?=\d{1,3}\.\d{3}(?:\s|$))");
re!(NUM12, r"^\d{1,2}$");
re!(RP_ONLY, r"(?i)^(?:Rp|Ro|Fp|Re|Bp)$");
re!(CONT, r"^[^A-Za-z0-9]*\d{1,2}\s+(?!Rp|R[op0]\b)(?=\S)");
re!(P_TOTAL, r"(?im)^\W*Tot\w*\s*:?\s*Rp\s*([\d.,]+)");
re!(P_QTY, r"(?i)Total\s*Kuantitas\s*:\s*(\d+)");
re!(DOUBT_FLAG, r"mungkin ganda|disesuaikan");
re!(AI_ODD, r"[\x{00A0}\x{2000}-\x{200B}\x{FEFF}]");
re!(AI_NUM, r"^\d{1,3}\s*[.)]\s+(?=\S)");
re!(AI_X, r"(?i)\s+x\s?\d{1,2}$");
re!(AI_RP, r"(?i)\s+Rp\.?\s*[\d.,]+$");
re!(AI_LCDTS, r"(?i)^LCD\s*\+?\s*TS\b");
re!(AI_TAIL, r"[\t\n\x0B\f\r \x{00A0}\x{1680}\x{2000}-\x{200A}\x{2028}\x{2029}\x{202F}\x{205F}\x{3000}\x{FEFF}|,:;.\-=]+$");
re!(AI_HEAD, r"^[\t\n\x0B\f\r \x{00A0}\x{1680}\x{2000}-\x{200A}\x{2028}\x{2029}\x{202F}\x{205F}\x{3000}\x{FEFF}|,:;.\-=]+");
re!(AI_QEND, r"(?i)(?:MEETOO|ORI\s+SUPER|OG\s+SUPER|ORI\s+120\s*%[^/]*)(?:\s*/\s*\d+)*\s*$");
re!(AI_LCDTS_START, r"(?i)^LCD\+TS\b");

const AI_NAME_MAX: usize = 1000;

fn rep(r: &Regex, s: &str, with: &str) -> String {
    r.replace_all(s, with).to_string()
}

fn first<'a>(r: &Regex, s: &'a str) -> Option<fancy_regex::Match<'a>> {
    r.find(s).ok().flatten()
}

// ------------------------------------------------------------------ tipe
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct Entry {
    pub name: String,
    pub id: Value,
    pub sku: String,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub index: Option<usize>,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub sim: Option<f64>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct Line {
    pub sku: String,
    pub name: String,
    pub category: String,
    pub brand: String,
    pub phone_brand: String,
    pub part_brand: String,
    pub qty: i64,
    pub buy_price: i64,
    pub sell_price: i64,
    pub verified: bool,
    pub mode: String,
    pub line_total: i64,
    pub amounts: Vec<i64>,
    pub codes: Vec<String>,
    pub flag: String,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub ocr_name: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub stock_match_id: Option<Value>,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub stock_match_name: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub stock_match_candidates: Option<Vec<Entry>>,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub stock_match_ambiguous: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none", default)]
    pub stock_match_flag: Option<String>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Group {
    pub items: Vec<Line>,
    pub total: i64,
    pub qty_printed: i64,
    #[serde(rename = "duplicateKept", default, skip_serializing_if = "Option::is_none")]
    pub duplicate_kept: Option<bool>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct Analysis {
    pub items: Vec<Line>,
    #[serde(rename = "droppedRows", default, skip_serializing_if = "Option::is_none")]
    pub dropped_rows: Option<usize>,
    pub groups: Vec<Group>,
    pub summary: String,
}

// ------------------------------------------------------------------ token & nama
pub fn amount_of(s: &str) -> i64 {
    let d = NON_DIGIT.replace_all(s, "").to_string();
    d.parse::<i64>().unwrap_or(0)
}

fn clean_tok(t: &str) -> String {
    rep(&TOK_PFX, &rep(&TOK_EDGE, t, ""), "")
}

fn fix_amount_tok(t: &str) -> String {
    if let Ok(Some(c)) = FIX_AMT.captures(t) {
        let a = c.get(1).map(|m| m.as_str()).unwrap_or("");
        let b = c.get(2).map(|m| m.as_str()).unwrap_or("");
        return format!("{}.{}0", a, b);
    }
    t.to_string()
}

fn is_amount_tok(t: &str) -> bool {
    let c = clean_tok(t);
    if !(is(&AMT1, &c) || is(&AMT2, &c)) {
        return false;
    }
    let v = amount_of(&c);
    (1000..=99_999_000).contains(&v) && v % 1000 == 0
}

fn is_junk_tok(t: &str) -> bool {
    is(&JUNK, t)
}

fn normalize_quality(s: &str) -> String {
    rep(&Q_ORI, &rep(&Q_MEETOO, s, "MEETOO"), "ORI SUPER")
}

static FIXES: LazyLock<Vec<(Regex, &'static str)>> = LazyLock::new(|| {
    vec![
        (rx(r"\bSG\b"), "5G"),
        (rx(r"\bAG\b"), "4G"),
        (rx(r"\b([ACY])S(?=\d)"), "${1}5"),
        (rx(r"\bAS(?=\s+20\d\d\b)"), "A5"),
        (rx(r"\b([AC])S[S5]\b"), "${1}55"),
        (rx(r"\bAS(?=[IX]\b)"), "A5"),
        (rx(r"\b([A-Z]\d)O(?=/|\s|$)"), "${1}0"),
        (rx(r"\bY[O0]D(?=\d)"), "Y0"),
        (rx(r"\bYO(?=\d)"), "Y0"),
    ]
});

fn fix_model_tokens(s: &str) -> String {
    let mut out = s.to_string();
    for (r, w) in FIXES.iter() {
        out = rep(r, &out, w);
    }
    out
}

pub fn clean_receipt_name(raw: &str) -> String {
    let mut name = rep(&WS, raw, " ");
    let tm = first(&TERM, &name).map(|m| (m.start(), m.end()));
    name = ORI_NOISE.replace_all(&name, "${1} SUPER").to_string();
    name = rep(&NOISE1, &name, " ");
    name = rep(&NOISE2, &name, " ");
    let tm2 = first(&TERM, &name).map(|m| (m.start(), m.end())).or(tm);
    if let Some((_, end)) = tm2 {
        // JS memotong di tm2.index + panjang; indeks dipakai apa adanya (aman bila di dalam batas string)
        if end <= name.len() && name.is_char_boundary(end) {
            name.truncate(end);
        }
    }
    name = rep(&LCDTS, &name, "LCD+TS");
    name = rep(&EDGE, &name, "").js_trim().to_string();
    rep(&WS, &fix_model_tokens(&normalize_quality(&name)), " ")
}

#[derive(Clone, Debug, Default)]
pub struct Split {
    pub head: String,
    pub tail: String,
    pub qual: String,
    pub codes: Vec<String>,
}

pub fn split_receipt_name(name: &str) -> Split {
    let (head, tail) = match first(&BLACK, name) {
        Some(m) => (name[..m.start()].js_trim().to_string(), name[m.start()..].to_string()),
        None => (name.js_trim().to_string(), String::new()),
    };
    let qual = first(&QUAL, &tail).map(|m| rep(&WS, &m.as_str().to_uppercase(), " ")).unwrap_or_default();
    let codes = CODES
        .captures_iter(&tail)
        .flatten()
        .filter_map(|c| c.get(1).map(|m| m.as_str().to_string()))
        .collect();
    Split { head, tail, qual, codes }
}

fn bigrams(s: &str) -> HashMap<(char, char), i64> {
    let t: Vec<char> = s.to_uppercase().chars().filter(|c| c.is_ascii_uppercase() || c.is_ascii_digit() || *c == '/').collect();
    let mut m = HashMap::new();
    for w in t.windows(2) {
        *m.entry((w[0], w[1])).or_insert(0) += 1;
    }
    m
}

pub fn dice_sim(a: &str, b: &str) -> f64 {
    let (x, y) = (bigrams(a), bigrams(b));
    let na: i64 = x.values().sum();
    let nb: i64 = y.values().sum();
    let inter: i64 = x.iter().filter_map(|(g, v)| y.get(g).map(|w| (*v).min(*w))).sum();
    if na + nb > 0 { (2 * inter) as f64 / (na + nb) as f64 } else { 0.0 }
}

pub fn stock_name_key(name: &str) -> String {
    let nfkd: String = name.nfkd().filter(|c| !('\u{0300}'..='\u{036f}').contains(c)).collect();
    let s = nfkd.to_uppercase().js_trim().to_string();
    let s = rep(&KEY_LCDTS, &s, "LCDTS");
    let s = rep(&KEY_SPLIT, &s, "${1}${2}");
    rep(&WS, &rep(&KEY_NON, &s, " "), " ").js_trim().to_string()
}

// ------------------------------------------------------------------ pencocokan stok
pub fn stock_entries(known: &Value) -> Vec<Entry> {
    let mut out = Vec::new();
    if let Some(arr) = known.as_array() {
        for (index, e) in arr.iter().enumerate() {
            let ent = match e {
                Value::String(s) => Entry { name: s.clone(), id: Value::Null, sku: String::new(), index: None, sim: None },
                Value::Object(o) => {
                    let s = |k: &str| match o.get(k) {
                        Some(v) if truthy(Some(v)) => crate::jsnum::js_str(v),
                        _ => String::new(),
                    };
                    let id = match o.get("id") {
                        Some(v) if !v.is_null() => v.clone(),
                        _ => Value::Null,
                    };
                    Entry { name: s("name"), id, sku: s("sku"), index: Some(index), sim: None }
                }
                _ => Entry { name: String::new(), id: Value::Null, sku: String::new(), index: Some(index), sim: None },
            };
            if !ent.name.is_empty() {
                out.push(ent);
            }
        }
    }
    out
}

pub enum Snap {
    Matched(Entry),
    Ambiguous(Vec<Entry>),
}

pub fn snap_receipt_name(name: &str, known: &Value) -> Option<Snap> {
    let entries = stock_entries(known);
    let key = stock_name_key(name);
    let exact: Vec<Entry> = entries.iter().filter(|e| stock_name_key(&e.name) == key).cloned().collect();
    if exact.len() == 1 {
        let mut e = exact[0].clone();
        e.sim = Some(1.0);
        return Some(Snap::Matched(e));
    }
    if exact.len() > 1 {
        return Some(Snap::Ambiguous(exact));
    }
    let cur = split_receipt_name(name);
    if cur.head.is_empty() || cur.qual.is_empty() {
        return None;
    }
    let mut cands: Vec<Entry> = Vec::new();
    for e in &entries {
        let kn = split_receipt_name(&e.name);
        if kn.head.is_empty() || kn.qual != cur.qual {
            continue;
        }
        if !cur.codes.is_empty() && !kn.codes.is_empty() && !cur.codes.iter().any(|c| kn.codes.contains(c)) {
            continue;
        }
        let sim = dice_sim(&cur.head, &kn.head);
        let hit = cur.codes.iter().any(|c| kn.codes.contains(c));
        if sim >= 0.92 || (hit && sim >= 0.7) {
            let mut c = e.clone();
            c.sim = Some(sim);
            cands.push(c);
        }
    }
    cands.sort_by(|a, b| b.sim.partial_cmp(&a.sim).unwrap_or(std::cmp::Ordering::Equal));
    if cands.is_empty() {
        return None;
    }
    let top = cands[0].sim.unwrap_or(0.0);
    let close: Vec<Entry> = cands.iter().filter(|c| top - c.sim.unwrap_or(0.0) < 0.06).cloned().collect();
    if close.len() > 1 {
        return Some(Snap::Ambiguous(close));
    }
    Some(Snap::Matched(cands[0].clone()))
}

pub fn align_to_stock(list: &[Line], known: &Value) -> Vec<Line> {
    list.iter()
        .map(|item| {
            let mut it = item.clone();
            let prior = it.stock_match_flag.clone();
            let mut base: Vec<String> = it
                .flag
                .split("; ")
                .filter(|f| !f.is_empty() && Some(f.to_string()) != prior)
                .map(|f| f.to_string())
                .collect();
            it.stock_match_id = None;
            it.stock_match_name = None;
            it.stock_match_candidates = None;
            it.stock_match_ambiguous = None;
            it.stock_match_flag = None;
            match snap_receipt_name(&it.name, known) {
                None => {
                    it.flag = base.join("; ");
                }
                Some(Snap::Matched(m)) => {
                    if !m.id.is_null() {
                        it.stock_match_id = Some(m.id.clone());
                    }
                    it.stock_match_name = Some(m.name.clone());
                    if m.name != it.name {
                        if it.ocr_name.as_deref().unwrap_or("").is_empty() {
                            it.ocr_name = Some(it.name.clone());
                        }
                        it.name = m.name.clone();
                        let f = "nama disesuaikan dengan stok yang sudah ada".to_string();
                        it.stock_match_flag = Some(f.clone());
                        base.push(f);
                    }
                    it.flag = base.join("; ");
                }
                Some(Snap::Ambiguous(c)) => {
                    it.stock_match_ambiguous = Some(true);
                    it.stock_match_candidates = Some(c);
                    let f = "nama mirip beberapa barang di Stok; pilih barang yang benar".to_string();
                    it.stock_match_flag = Some(f.clone());
                    base.push(f);
                    it.flag = base.join("; ");
                }
            }
            it
        })
        .collect()
}

// ------------------------------------------------------------------ parsing blok
pub fn line_total_of(it: &Line) -> i64 {
    if it.line_total > 0 { it.line_total } else { (if it.qty != 0 { it.qty } else { 1 }) * it.buy_price }
}

pub fn parse_receipt_block(lines: &[String], idx: usize) -> Line {
    let joined = lines.join(" ");
    let toks: Vec<String> = joined.split(' ').filter(|t| !t.is_empty()).map(fix_amount_tok).collect();
    let mut drop: std::collections::HashSet<usize> = std::collections::HashSet::new();
    let mut amt_idx: Vec<usize> = Vec::new();
    for (i, t) in toks.iter().enumerate() {
        if is_amount_tok(t) {
            amt_idx.push(i);
            drop.insert(i);
        }
    }
    let vals: Vec<i64> = amt_idx.iter().map(|&i| amount_of(&clean_tok(&toks[i]))).collect();
    let mut qty: i64 = 0;
    let mut explicit_x = false;
    let mut i = 0usize;
    while i < toks.len() && qty == 0 {
        if let Ok(Some(c)) = X_ONE.captures(&toks[i]) {
            qty = c.get(1).and_then(|m| m.as_str().parse::<i64>().ok()).unwrap_or(0);
            explicit_x = true;
            drop.insert(i);
        } else if is(&X_MISREAD, &toks[i]) {
            qty = 1;
            explicit_x = true;
            drop.insert(i);
        } else if is(&X_ALONE, &toks[i]) && toks.get(i + 1).map(|n| is(&NUM12, n)).unwrap_or(false) {
            qty = toks[i + 1].parse::<i64>().unwrap_or(0);
            explicit_x = true;
            drop.insert(i);
            drop.insert(i + 1);
        }
        i += 1;
    }
    if qty == 0 && !amt_idx.is_empty() {
        let lo = amt_idx[0].saturating_sub(3);
        let mut j = amt_idx[0] as i64 - 1;
        while j >= lo as i64 {
            let ju = j as usize;
            if is(&NUM12, &toks[ju]) {
                qty = toks[ju].parse::<i64>().unwrap_or(0);
                drop.insert(ju);
                break;
            }
            if !is_junk_tok(&toks[ju]) {
                break;
            }
            j -= 1;
        }
    }
    let (mut unit, mut line_total, mut verified, mut mode) = (0i64, 0i64, false, "single".to_string());
    if vals.len() >= 2 {
        let (a, b) = (vals[0], vals[vals.len() - 1]);
        mode = "table".into();
        line_total = b;
        if a != 0 && b % a == 0 && b / a <= 99 {
            unit = a;
            qty = b / a;
            verified = true;
        } else {
            if qty == 0 {
                qty = 1;
            }
            unit = if b % qty == 0 { b / qty } else { b };
        }
    } else if vals.len() == 1 {
        if explicit_x {
            mode = "line".into();
            line_total = vals[0];
            if qty == 0 {
                qty = 1;
            }
            unit = if qty > 1 { js_round(vals[0] as f64 / qty as f64) } else { vals[0] };
            verified = qty == 1 || vals[0] % qty == 0;
        } else {
            if qty == 0 {
                qty = 1;
            }
            unit = vals[0];
            line_total = unit * qty;
        }
    }
    qty = qty.max(1);
    for &ai in &amt_idx {
        let from = ai as i64 - 3;
        for k in from..=(ai as i64 + 2) {
            if k >= 0 && (k as usize) < toks.len() && k as usize != ai {
                let ku = k as usize;
                if is_junk_tok(&toks[ku]) && !drop.contains(&ku) {
                    drop.insert(ku);
                }
            }
        }
    }
    for (i, t) in toks.iter().enumerate() {
        if is(&RP_ONLY, t) {
            drop.insert(i);
        }
    }
    let kept: Vec<&str> = toks.iter().enumerate().filter(|(i, _)| !drop.contains(i)).map(|(_, t)| t.as_str()).collect();
    let name = clean_receipt_name(&kept.join(" "));
    let brand = phone_brands_in(&name).join(" / ");
    let sp = split_receipt_name(&name);
    Line {
        sku: format!("OCR-{:03}", idx + 1),
        category: detect_category(Some(""), Some(&name)),
        part_brand: part_brands_in(&name).join(" / "),
        phone_brand: brand.clone(),
        brand,
        name,
        qty,
        buy_price: unit,
        sell_price: 0,
        verified,
        mode,
        line_total: if line_total != 0 { line_total } else { unit * qty },
        amounts: vals,
        codes: sp.codes,
        flag: String::new(),
        ..Default::default()
    }
}

pub fn detect_receipt_items(raw: &str) -> Vec<Line> {
    let rows: Vec<String> = raw
        .split('\n')
        .map(|x| rep(&WS, &rep(&GLUED_AMOUNT, &x.replace('|', " "), "/ "), " ").js_trim().to_string())
        .filter(|x| !x.is_empty())
        .collect();
    let mut blocks: Vec<Vec<String>> = Vec::new();
    let mut cur: Option<Vec<String>> = None;
    for line in rows {
        if line.starts_with("=====") {
            if let Some(c) = cur.take() {
                blocks.push(c);
            }
            continue;
        }
        if is(&SKIP, &line) {
            continue;
        }
        if let Ok(Some(c)) = START.captures(&line) {
            let m0_end = c.get(0).map(|m| m.end()).unwrap_or(0);
            let g2 = c.get(2).map(|m| m.as_str().len()).unwrap_or(0);
            if let Some(prev) = cur.take() {
                blocks.push(prev);
            }
            cur = Some(vec![line[m0_end - g2..].to_string()]);
        } else if let Some(c) = cur.as_mut() {
            let cleaned = CONT.replace(&line, "").to_string();
            c.push(cleaned);
        }
    }
    if let Some(c) = cur {
        blocks.push(c);
    }
    blocks.iter().enumerate().map(|(i, b)| parse_receipt_block(b, i)).filter(|it| it.name.chars().count() > 3).collect()
}

// ------------------------------------------------------------------ pemeriksaan per nota
pub fn printed_totals(text: &str) -> Vec<i64> {
    P_TOTAL.captures_iter(text).flatten().filter_map(|c| c.get(1).map(|m| amount_of(m.as_str()))).filter(|v| *v != 0).collect()
}

pub fn printed_qtys(text: &str) -> Vec<i64> {
    P_QTY.captures_iter(text).flatten().filter_map(|c| c.get(1).and_then(|m| m.as_str().parse::<i64>().ok())).collect()
}

pub fn sum_lines(list: &[Line]) -> i64 {
    list.iter().map(line_total_of).sum()
}

pub fn reconcile(list: Vec<Line>, printed_total: i64) -> (Vec<Line>, Vec<String>) {
    let mut notes: Vec<String> = Vec::new();
    if printed_total == 0 || list.is_empty() || sum_lines(&list) == printed_total {
        return (list, notes);
    }
    if list.iter().any(|i| i.mode == "line" && i.qty > 1) {
        let alt: Vec<Line> = list
            .iter()
            .map(|i| {
                if i.mode == "line" && i.qty > 1 {
                    let a0 = i.amounts.first().copied().unwrap_or(0);
                    let mut c = i.clone();
                    c.buy_price = a0;
                    c.line_total = a0 * i.qty;
                    c
                } else {
                    i.clone()
                }
            })
            .collect();
        if sum_lines(&alt) == printed_total {
            notes.push("harga baris x>1 dibaca sebagai harga satuan".into());
            return (alt, notes);
        }
    }
    let diff = printed_total - sum_lines(&list);
    let mut fixes: Vec<(usize, i64)> = Vec::new();
    for (idx, it) in list.iter().enumerate() {
        if it.verified || it.amounts.len() < 2 {
            continue;
        }
        for &a in &it.amounts {
            if a != it.line_total && a * it.qty - it.line_total == diff {
                fixes.push((idx, a));
            }
        }
    }
    if fixes.len() == 1 {
        let (idx, a) = fixes[0];
        let out: Vec<Line> = list
            .iter()
            .enumerate()
            .map(|(i, it)| {
                if i == idx {
                    let mut c = it.clone();
                    c.buy_price = a;
                    c.line_total = a * it.qty;
                    c.flag = "harga dikoreksi agar cocok dengan Total nota".into();
                    c
                } else {
                    it.clone()
                }
            })
            .collect();
        notes.push(format!("baris {} dikoreksi dari Total nota", idx + 1));
        return (out, notes);
    }
    (list, notes)
}

pub fn finalize_groups(mut groups: Vec<Group>, known: &Value) -> Analysis {
    let mut summary: Vec<String> = Vec::new();
    let mut all: Vec<Line> = Vec::new();
    let multi = groups.iter().filter(|g| !g.items.is_empty()).count() > 1;
    for (gi, g) in groups.iter_mut().enumerate() {
        let (items, notes) = reconcile(std::mem::take(&mut g.items), g.total);
        g.items = items;
        let label = if multi { format!("Nota {}: ", gi + 1) } else { String::new() };
        let sum = sum_lines(&g.items);
        let q: i64 = g.items.iter().map(|i| i.qty).sum();
        if g.total != 0 {
            summary.push(if sum == g.total {
                format!("{}total cocok {} ✓", label, rp(g.total as f64))
            } else {
                format!(
                    "{}PERIKSA: total nota {}, hasil baca {}, selisih {}",
                    label,
                    rp(g.total as f64),
                    rp(sum as f64),
                    rp((g.total - sum).abs() as f64)
                )
            });
        }
        if g.qty_printed != 0 {
            summary.push(if q == g.qty_printed {
                format!("{}total kuantitas sesuai; periksa tiap baris", label)
            } else {
                format!("{}PERIKSA: nota mencantumkan {} item, terbaca {}", label, g.qty_printed, q)
            });
        }
        for n in notes {
            summary.push(format!("{}{}", label, n));
        }
        all.extend(g.items.iter().cloned());
    }
    let mut all = align_to_stock(&all, known);
    let amb = all.iter().filter(|i| i.stock_match_ambiguous == Some(true)).count();
    if amb > 0 {
        summary.push(format!("{} nama mirip beberapa barang di Stok; pilih pasangan yang benar di pratinjau", amb));
    }
    let mut seen: Vec<(usize, Split)> = Vec::new();
    for i in 0..all.len() {
        let sp = split_receipt_name(&all[i].name);
        for (j, o) in &seen {
            if o.qual == sp.qual
                && dice_sim(&o.head, &sp.head) >= 0.9
                && (o.codes.is_empty() || sp.codes.is_empty() || o.codes.iter().any(|c| sp.codes.contains(c)))
            {
                if all[i].flag.is_empty() {
                    all[i].flag = format!("sama dengan baris {}: mungkin ganda", j + 1);
                }
                break;
            }
        }
        seen.push((i, sp));
    }
    let dups = all.iter().filter(|i| i.flag.contains("mungkin ganda")).count();
    let doubt = all.iter().filter(|i| !i.verified && i.mode != "line").count();
    if dups > 0 {
        summary.push(format!("PERIKSA: {} baris sama dengan baris lain (nota yang sama terpilih dua kali? Jika ya, hapus salah satunya agar stok tidak dobel)", dups));
    }
    if doubt > 0 {
        summary.push(format!("{} baris harganya belum terbukti (satuan × qty ≠ subtotal), cek manual", doubt));
    }
    let no_price = all.iter().filter(|i| i.buy_price == 0).count();
    if no_price > 0 {
        summary.push(format!("{} baris tanpa harga", no_price));
    }
    let total_qty: i64 = all.iter().map(|i| i.qty).sum();
    let mut parts = vec![
        format!("{} baris barang", all.len()),
        format!("kuantitas {}", total_qty),
        format!("jumlah harga {}", rp(sum_lines(&all) as f64)),
    ];
    parts.extend(summary);
    Analysis { items: all, dropped_rows: None, groups, summary: parts.join(" · ") }
}

fn same_overlap_row(a: &Line, b: &Line) -> bool {
    dice_sim(&stock_name_key(&a.name), &stock_name_key(&b.name)) >= 0.95 && (a.buy_price == b.buy_price || a.buy_price == 0 || b.buy_price == 0)
}

/// Jumlah baris di akhir `prev` yang sama dengan awal `next` (foto bertumpuk).
fn overlap_len(prev: &[Line], next: &[Line]) -> usize {
    (1..=prev.len().min(next.len()).min(5))
        .rev()
        .find(|&k| prev[prev.len() - k..].iter().zip(next).all(|(a, b)| same_overlap_row(a, b)))
        .unwrap_or(0)
}

/// Baris dobel hanya dibuang bila angka tercetak di nota membuktikannya.
fn drop_doubled(cur: Vec<Line>, doubled: &[usize], total: i64, qty_printed: i64, dropped: &mut usize) -> Vec<Line> {
    if doubled.is_empty() {
        return cur;
    }
    let kept: Vec<Line> = cur.iter().enumerate().filter(|(i, _)| !doubled.contains(i)).map(|(_, l)| l.clone()).collect();
    let qty = |list: &[Line]| list.iter().map(|i| i.qty).sum::<i64>();
    let proven = if qty_printed != 0 {
        qty(&cur) != qty_printed && qty(&kept) == qty_printed
    } else {
        total > 0 && sum_lines(&cur) != total && sum_lines(&kept) == total
    };
    if proven {
        *dropped += cur.len() - kept.len();
        kept
    } else {
        cur
    }
}

pub fn analyze_receipt_text(raw: &str, known: &Value) -> Analysis {
    // pisahkan per foto pada baris "=====..."
    let mut parts: Vec<String> = Vec::new();
    let mut buf: Vec<&str> = Vec::new();
    for line in raw.split('\n') {
        if line.starts_with("=====") {
            parts.push(buf.join("\n"));
            buf.clear();
        } else {
            buf.push(line);
        }
    }
    parts.push(buf.join("\n"));
    let mut photos: Vec<String> = parts.iter().map(|s| s.js_trim().to_string()).filter(|s| !s.is_empty()).collect();
    if photos.is_empty() {
        photos.push(raw.to_string());
    }
    let mut groups: Vec<Group> = Vec::new();
    let mut cur: Vec<Line> = Vec::new();
    let mut doubled: Vec<usize> = Vec::new();
    let mut last_len = 0usize;
    let mut dropped = 0usize;
    for p in &photos {
        let found = detect_receipt_items(p);
        let k = overlap_len(&cur[cur.len() - last_len..], &found);
        doubled.extend(cur.len() - k..cur.len());
        last_len = found.len();
        cur.extend(found);
        let totals = printed_totals(p);
        if !totals.is_empty() {
            let (total, qty_printed) = (totals.iter().sum(), printed_qtys(p).iter().sum());
            let items = drop_doubled(std::mem::take(&mut cur), &doubled, total, qty_printed, &mut dropped);
            groups.push(Group { items, total, qty_printed, duplicate_kept: None });
            doubled.clear();
            last_len = 0;
        }
    }
    if !cur.is_empty() {
        let items = drop_doubled(cur, &doubled, 0, 0, &mut dropped);
        groups.push(Group { items, total: 0, qty_printed: 0, duplicate_kept: None });
    }
    let mut res = finalize_groups(groups, known);
    if dropped > 0 {
        res.summary = format!("{} · {dropped} baris dobel dari foto yang bertumpuk dibuang (cocok dengan nota)", res.summary);
    }
    res
}

#[derive(Serialize)]
pub struct Candidate {
    pub text: String,
    pub score: f64,
    pub analysis: Analysis,
    pub confidence: f64,
}

pub fn score_ocr_candidate(text: &str, known: &Value, engine_confidence: f64) -> Candidate {
    let source = text.js_trim().to_string();
    let a = analyze_receipt_text(&source, known);
    let mut score = (source.chars().count().min(1200) as f64) * 0.015;
    for it in &a.items {
        score += 18.0;
        if it.name.chars().count() >= 8 {
            score += 3.0;
        }
        if it.buy_price > 0 {
            score += 6.0;
        }
        if it.verified {
            score += 10.0;
        } else if it.mode == "line" {
            score += 4.0;
        }
        if it.qty > 1 {
            score += 2.0;
        }
        if !it.flag.is_empty() {
            score -= if is(&DOUBT_FLAG, &it.flag) { 2.0 } else { 7.0 };
        }
    }
    let total_matches = a.summary.matches("total cocok").count() as f64;
    let checks = a.summary.matches("PERIKSA:").count() as f64;
    score += total_matches * 30.0 - checks * 24.0;
    let conf = if engine_confidence.is_finite() { engine_confidence.clamp(0.0, 100.0) } else { 0.0 };
    score += conf * 0.08;
    if a.items.is_empty() {
        score -= 30.0;
    }
    Candidate { text: source, score, analysis: a, confidence: conf }
}

// ------------------------------------------------------------------ jalur AI (06b)
pub fn clean_ai_name(raw: Option<&str>) -> String {
    let mut s = raw.unwrap_or("").to_string();
    s = rep(&AI_ODD, &s, " ");
    s = rep(&WS, &s, " ").js_trim().to_string();
    s = rep(&AI_NUM, &s, "");
    for _ in 0..3 {
        s = rep(&AI_X, &s, "");
        s = rep(&AI_RP, &s, "").js_trim().to_string();
    }
    s = rep(&AI_LCDTS, &s, "LCD+TS");
    s = rep(&AI_TAIL, &s, "");
    s = rep(&AI_HEAD, &s, "");
    s.chars().take(AI_NAME_MAX).collect()
}

pub fn to_int(v: Option<&Value>) -> i64 {
    let n = v.map(number).unwrap_or(f64::NAN);
    if !n.is_finite() {
        return 0;
    }
    let r = js_round(n);
    if r > 0 { r } else { 0 }
}

pub fn ai_row_to_item(r: &Value, idx: usize) -> Option<Line> {
    let name = clean_ai_name(r.get("name").and_then(|v| v.as_str()));
    if name.chars().count() < 4 {
        return None;
    }
    let q = to_int(r.get("qty"));
    let qty = (if q != 0 { q } else { 1 }).clamp(1, 99);
    let mut unit = to_int(r.get("buy_price"));
    let mut total = to_int(r.get("line_total"));
    let inferred: &str = if unit != 0 && total != 0 {
        "table"
    } else if total != 0 {
        "line"
    } else {
        "unit"
    };
    let kind: String = match r.get("price_kind").and_then(|v| v.as_str()) {
        Some(k) if !k.is_empty() => k.to_string(),
        _ => inferred.to_string(),
    };
    let verified: bool;
    let mode: &str;
    let amounts: Vec<i64>;
    if kind == "line" && total != 0 {
        mode = "line";
        verified = total % qty == 0;
        unit = if verified { total / qty } else { total };
        amounts = vec![total];
    } else if unit != 0 && total != 0 {
        mode = "table";
        verified = unit * qty == total;
        amounts = vec![unit, total];
    } else {
        mode = "single";
        total = unit * qty;
        verified = r.get("verified") == Some(&Value::Bool(true));
        amounts = if unit != 0 { vec![unit] } else { vec![] };
    }
    let mut flags: Vec<String> = Vec::new();
    if is(&AI_LCDTS_START, &name) && !is(&AI_QEND, &name) {
        flags.push("nama mungkin terpotong: tidak diakhiri mutu (MEETOO / ORI SUPER)".into());
    }
    if truthy(r.get("name_unsure")) {
        flags.push("AI ragu pada tulisan nama, cek dengan foto".into());
    }
    if truthy(r.get("price_unsure")) {
        flags.push("harga belum pasti, cek dengan foto".into());
    }
    if unit == 0 && total == 0 {
        flags.push("harga belum terbaca (0), isi manual atau cek dengan foto".into());
    }
    let brand = phone_brands_in(&name).join(" / ");
    let sp = split_receipt_name(&name);
    Some(Line {
        sku: format!("AI-{:03}", idx + 1),
        category: detect_category(Some(""), Some(&name)),
        part_brand: part_brands_in(&name).join(" / "),
        phone_brand: brand.clone(),
        brand,
        name,
        qty,
        buy_price: unit,
        sell_price: 0,
        verified,
        mode: mode.to_string(),
        line_total: if total != 0 { total } else { unit * qty },
        amounts,
        codes: sp.codes,
        flag: flags.join("; "),
        ..Default::default()
    })
}

fn ai_row_key(it: &Line) -> (String, i64, i64, i64) {
    let mut name = String::new();
    for c in it.name.to_lowercase().chars() {
        if c.is_ascii_lowercase() || c.is_ascii_digit() {
            name.push(c);
        } else if !name.ends_with(' ') {
            name.push(' ');
        }
    }
    (name.js_trim().to_string(), it.qty.max(1), it.buy_price.max(0), it.line_total.max(0))
}

fn rows_qty(rows: &[Line]) -> i64 {
    rows.iter().map(|i| i.qty.max(1)).sum()
}

pub fn analyze_ai_photos(photos: &Value, known: &Value) -> Analysis {
    let mut groups: Vec<Group> = Vec::new();
    let mut cur: Vec<Line> = Vec::new();
    let mut raw: Vec<Line> = Vec::new();
    let mut kept_keys: Vec<(String, i64, i64, i64)> = Vec::new();
    let mut dropped = 0usize;
    let mut n = 0usize;
    if let Some(arr) = photos.as_array() {
        for p in arr {
            // Baris sama pada foto yang bertumpuk dibuang, hanya terhadap foto tepat sebelumnya.
            let mut budget = std::mem::take(&mut kept_keys);
            if let Some(rows) = p.get("items").and_then(|v| v.as_array()) {
                for r in rows {
                    let Some(it) = ai_row_to_item(r, n) else { continue };
                    n += 1;
                    raw.push(it.clone());
                    let key = ai_row_key(&it);
                    if let Some(pos) = budget.iter().position(|k| *k == key) {
                        budget.remove(pos);
                        continue;
                    }
                    kept_keys.push(key);
                    cur.push(it);
                }
            }
            let total = to_int(p.get("printedTotal"));
            if total != 0 {
                let qty_printed = to_int(p.get("printedQty"));
                let bare = raw.len() - cur.len();
                let undo = bare > 0 && qty_printed > 0 && rows_qty(&raw) == qty_printed && rows_qty(&cur) != qty_printed;
                let all = std::mem::take(&mut raw);
                let kept = std::mem::take(&mut cur);
                groups.push(Group { items: if undo { all } else { kept }, total, qty_printed, duplicate_kept: Some(undo) });
                if !undo {
                    dropped += bare;
                }
                kept_keys.clear();
            }
        }
    }
    if !cur.is_empty() {
        groups.push(Group { items: cur, total: 0, qty_printed: 0, duplicate_kept: None });
    }
    let kept_notice = groups.iter().any(|g| g.duplicate_kept == Some(true));
    let mut res = finalize_groups(groups, known);
    for (i, it) in res.items.iter_mut().enumerate() {
        it.sku = format!("AI-{:03}", i + 1);
    }
    res.dropped_rows = Some(dropped);
    if dropped > 0 {
        res.summary = format!("{} · {} baris dobel dari foto yang bertumpuk dibuang otomatis (total tidak dobel)", res.summary, dropped);
    }
    if kept_notice {
        res.summary = format!("{} · PERIKSA: baris kembar antar foto tidak dibuang karena jumlahnya sudah cocok dengan nota", res.summary);
    }
    res
}
