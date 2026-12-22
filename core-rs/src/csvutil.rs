use crate::jsnum::JsTrim;
use crate::config::{is, rx};
use fancy_regex::Regex;
use std::sync::LazyLock;

pub fn parse_csv_rows(text: &str, delimiter: char) -> Result<Vec<Vec<String>>, String> {
    let src: Vec<char> = text.strip_prefix('\u{feff}').unwrap_or(text).chars().collect();
    let mut rows: Vec<Vec<String>> = Vec::new();
    let mut row: Vec<String> = Vec::new();
    let mut value = String::new();
    let mut quoted = false;
    let mut i = 0;
    let n = src.len();
    while i < n {
        let ch = src[i];
        if quoted {
            if ch == '"' && i + 1 < n && src[i + 1] == '"' {
                value.push('"');
                i += 1;
            } else if ch == '"' {
                quoted = false;
            } else {
                value.push(ch);
            }
            i += 1;
            continue;
        }
        if ch == '"' && value.js_trim().is_empty() {
            value.clear();
            quoted = true;
            i += 1;
            continue;
        }
        if ch == delimiter {
            row.push(value.js_trim().to_string());
            value.clear();
            i += 1;
            continue;
        }
        if ch == '\n' || ch == '\r' {
            row.push(value.js_trim().to_string());
            value.clear();
            if row.iter().any(|c| !c.js_trim().is_empty()) {
                rows.push(std::mem::take(&mut row));
            } else {
                row.clear();
            }
            if ch == '\r' && i + 1 < n && src[i + 1] == '\n' {
                i += 1;
            }
            i += 1;
            continue;
        }
        value.push(ch);
        i += 1;
    }
    if quoted {
        return Err("CSV tidak valid: tanda kutip belum ditutup.".to_string());
    }
    row.push(value.js_trim().to_string());
    if row.iter().any(|c| !c.js_trim().is_empty()) {
        rows.push(row);
    }
    Ok(rows)
}

pub fn detect_csv_delimiter(text: &str) -> char {
    let mut best = ',';
    let mut best_cols = 0usize;
    for d in [',', ';', '\t'] {
        if let Ok(rows) = parse_csv_rows(text, d) {
            let cols = rows.first().map(|r| r.len()).unwrap_or(0);
            if cols > best_cols {
                best = d;
                best_cols = cols;
            }
        }
    }
    best
}

pub fn serialize_csv(rows: &[Vec<String>], delimiter: &str) -> String {
    rows.iter()
        .map(|row| row.iter().map(|v| format!("\"{}\"", v.replace('"', "\"\""))).collect::<Vec<_>>().join(delimiter))
        .collect::<Vec<_>>()
        .join("\r\n")
}

static CSV_EXT: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)\.csv$"));
static BAD: LazyLock<Regex> = LazyLock::new(|| rx(r#"[<>:"/\\|?*\x00-\x1F\x7F]"#));
static WS: LazyLock<Regex> = LazyLock::new(|| rx(r"\s+"));
static DASHES: LazyLock<Regex> = LazyLock::new(|| rx(r"-+"));
static EDGE: LazyLock<Regex> = LazyLock::new(|| rx(r"^\.+|[. -]+$"));
static TAIL: LazyLock<Regex> = LazyLock::new(|| rx(r"[. -]+$"));
static RESERVED: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)^(?:con|prn|aux|nul|com[1-9]|lpt[1-9])$"));

pub fn sanitize_csv_filename(name: Option<&str>) -> String {
    let base = name.unwrap_or("").js_trim().to_string();
    let base = CSV_EXT.replace(&base, "").to_string();
    let base = BAD.replace_all(&base, "-").to_string();
    let base = WS.replace_all(&base, "-").to_string();
    let base = DASHES.replace_all(&base, "-").to_string();
    let base = EDGE.replace_all(&base, "").to_string();
    let base: String = base.chars().take(96).collect();
    let mut base = TAIL.replace_all(&base, "").to_string();
    if base.is_empty() {
        return String::new();
    }
    if is(&RESERVED, &base) {
        base = format!("stok-{}", base);
    }
    format!("{}.csv", base)
}

pub fn build_stock_csv_template() -> String {
    let header: Vec<String> = ["SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Stok", "Menipis ≤", "Aman ≥", "Modal", "Jual"]
        .iter().map(|s| s.to_string()).collect();
    let blank = vec![String::new(); 10];
    format!("{}\r\n", serialize_csv(&[header, blank], ","))
}
