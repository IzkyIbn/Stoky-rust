use crate::jsnum::JsTrim;
use crate::config::{is, rx, CATS};
use fancy_regex::Regex;
use std::sync::LazyLock;

static OUTER: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)tombol\s*luar|outer\s*button|external\s*button"));
static BOARD: LazyLock<Regex> = LazyLock::new(|| {
    rx(r"(?i)papan\s*cas|papan\s*charger|\bpcb\b|charging\s*board|sub\s*board|konektor\s*cas|flex(ible)?\s*(papan\s*)?cas|cas\s*flex(ible)?")
});
static FLEX: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)fleksibel|flexible|\bflex\b"));
static LCD: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)lcd|display|touchscreen|incell|oled"));
static BAT: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)baterai|battery|\bbat\b"));
static ACC: LazyLock<Regex> = LazyLock::new(|| rx(r"(?i)case|tempered|glass|charger|kabel|earphone|speaker|kamera|aksesoris"));

pub fn detect_category(raw_category: Option<&str>, name: Option<&str>) -> String {
    let raw = raw_category.unwrap_or("");
    let nm = name.unwrap_or("");
    let source = format!("{} {}", raw, nm).to_lowercase();
    if is(&OUTER, nm) {
        return "Tombol Luar".into();
    }
    if is(&BOARD, &source) && !is(&OUTER, &source) {
        return "Papan Cas".into();
    }
    if is(&OUTER, &source) {
        return "Tombol Luar".into();
    }
    if is(&FLEX, &source) {
        return "Fleksibel".into();
    }
    if is(&LCD, &source) {
        return "LCD".into();
    }
    if is(&BAT, &source) {
        return "Baterai".into();
    }
    if is(&ACC, &source) {
        return "Aksesoris".into();
    }
    let normalized = raw.js_trim().to_lowercase();
    CATS.iter().find(|c| c.to_lowercase() == normalized).map(|c| c.to_string()).unwrap_or_else(|| "Lainnya".into())
}
