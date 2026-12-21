use crate::jsnum::number;
use serde_json::Value;

#[derive(Clone, Copy, Debug)]
pub struct StockSettings {
    pub low: i64,
    pub safe: i64,
}

pub const DEFAULT_SETTINGS: StockSettings = StockSettings { low: 3, safe: 6 };

fn clean(n: f64) -> f64 {
    if n.is_finite() { n } else { 0.0 }
}

fn field<'a>(item: &'a Value, key: &str) -> Option<&'a Value> {
    item.get(key).filter(|v| !v.is_null())
}

pub fn threshold_low(item: &Value, s: StockSettings) -> i64 {
    let n = field(item, "min_qty").map(number).unwrap_or(s.low as f64);
    (clean(n).floor() as i64).max(0)
}

pub fn threshold_safe(item: &Value, s: StockSettings) -> i64 {
    let n = field(item, "safe_qty").map(number).unwrap_or(s.safe as f64);
    (clean(n).floor() as i64).max(threshold_low(item, s) + 1)
}

pub fn status_of(item: &Value, s: StockSettings) -> &'static str {
    let qty = clean(item.get("qty").map(number).unwrap_or(0.0)).max(0.0);
    if qty <= 0.0 {
        "OUT"
    } else if qty <= threshold_low(item, s) as f64 {
        "LOW"
    } else if qty < threshold_safe(item, s) as f64 {
        "WATCH"
    } else {
        "OK"
    }
}
