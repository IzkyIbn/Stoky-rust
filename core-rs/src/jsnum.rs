//! Semantik angka/string JavaScript yang dipakai kode asli.
use serde_json::{Number, Value};

/// String.prototype.trim: berbeda dari Rust pada U+FEFF (dipangkas JS) dan U+0085 (tidak dipangkas JS).
pub trait JsTrim {
    fn js_trim(&self) -> &str;
}

impl JsTrim for str {
    fn js_trim(&self) -> &str {
        self.trim_matches(|c: char| c == '\u{feff}' || (c.is_whitespace() && c != '\u{85}'))
    }
}

pub fn str_number(s: &str) -> f64 {
    let t = s.js_trim();
    if t.is_empty() {
        return 0.0;
    }
    match t {
        "Infinity" | "+Infinity" => return f64::INFINITY,
        "-Infinity" => return f64::NEG_INFINITY,
        _ => {}
    }
    // Number() juga menerima heksa/biner/oktal (tanpa tanda).
    for (prefix, radix) in [("0x", 16u32), ("0b", 2), ("0o", 8)] {
        if t.get(..2).is_some_and(|p| p.eq_ignore_ascii_case(prefix)) {
            let digits = &t[2..];
            if digits.is_empty() {
                return f64::NAN;
            }
            return digits.chars().try_fold(0.0, |acc, c| c.to_digit(radix).map(|d| acc * f64::from(radix) + f64::from(d))).unwrap_or(f64::NAN);
        }
    }
    let first = t.chars().next().unwrap_or(' ');
    if !(first.is_ascii_digit() || matches!(first, '.' | '+' | '-')) {
        return f64::NAN;
    }
    if !t.chars().all(|c| c.is_ascii_digit() || matches!(c, '.' | 'e' | 'E' | '+' | '-')) {
        return f64::NAN;
    }
    t.parse::<f64>().unwrap_or(f64::NAN)
}

/// Number(v): null->0, bool, number, string; selain itu NaN.
pub fn number(v: &Value) -> f64 {
    match v {
        Value::Null => 0.0,
        Value::Bool(b) => {
            if *b { 1.0 } else { 0.0 }
        }
        Value::Number(n) => n.as_f64().unwrap_or(f64::NAN),
        Value::String(s) => str_number(s),
        _ => f64::NAN,
    }
}

/// Number(obj[key]) di mana kunci yang tidak ada bernilai undefined -> NaN.
pub fn field_number(obj: &serde_json::Map<String, Value>, key: &str) -> f64 {
    match obj.get(key) {
        Some(v) => number(v),
        None => f64::NAN,
    }
}

pub fn is_integer(n: f64) -> bool {
    n.is_finite() && n.fract() == 0.0
}

pub fn js_round(x: f64) -> i64 {
    (x + 0.5).floor() as i64
}

pub fn json_num(f: f64) -> Value {
    // JSON.stringify serializes NaN and +/-Infinity as null.
    if !f.is_finite() {
        return Value::Null;
    }
    if f.fract() == 0.0 && f.abs() < 9.0e15 {
        Value::from(f as i64)
    } else {
        Number::from_f64(f).map(Value::Number).unwrap_or(Value::Null)
    }
}
/// String(v) untuk string/angka JSON; selain itu "".
pub fn js_str(v: &Value) -> String {
    match v {
        Value::String(s) => s.clone(),
        Value::Number(n) => {
            let f = n.as_f64().unwrap_or(0.0);
            if is_integer(f) { format!("{}", f as i64) } else { format!("{}", f) }
        }
        _ => String::new(),
    }
}

pub fn truthy(v: Option<&Value>) -> bool {
    match v {
        None | Some(Value::Null) => false,
        Some(Value::Bool(b)) => *b,
        Some(Value::Number(n)) => n.as_f64().map(|f| f != 0.0 && !f.is_nan()).unwrap_or(false),
        Some(Value::String(s)) => !s.is_empty(),
        Some(_) => true,
    }
}

fn group(v: i64) -> String {
    let digits: Vec<char> = v.abs().to_string().chars().collect();
    let mut out = String::new();
    for (i, c) in digits.iter().enumerate() {
        if i > 0 && (digits.len() - i) % 3 == 0 {
            out.push('.');
        }
        out.push(*c);
    }
    if v < 0 { format!("-{}", out) } else { out }
}

/// Format rupiah id-ID: "Rp 1.234.567".
pub fn rp(n: f64) -> String {
    let n = if n.is_finite() { n } else { 0.0 };
    if n.fract() == 0.0 {
        format!("Rp {}", group(n as i64))
    } else {
        format!("Rp {}", n)
    }
}
