use fancy_regex::Regex;
use std::sync::LazyLock;

pub const CATS: [&str; 7] = ["LCD", "Baterai", "Fleksibel", "Papan Cas", "Tombol Luar", "Aksesoris", "Lainnya"];

/// `\b` versi JavaScript: hanya huruf/angka ASCII dan garis bawah yang dianggap bagian kata.
const BOUNDARY: &str = "(?:(?<=[A-Za-z0-9_])(?![A-Za-z0-9_])|(?<![A-Za-z0-9_])(?=[A-Za-z0-9_]))";

// JavaScript RegExp \\s / \\S: Unicode WhiteSpace + LineTerminator, tanpa U+0085.
const JS_WS: &str = r"[\t\n\x0B\f\r \x{00A0}\x{1680}\x{2000}-\x{200A}\x{2028}\x{2029}\x{202F}\x{205F}\x{3000}\x{FEFF}]";
const JS_NOT_WS: &str = r"[^\t\n\x0B\f\r \x{00A0}\x{1680}\x{2000}-\x{200A}\x{2028}\x{2029}\x{202F}\x{205F}\x{3000}\x{FEFF}]";

/// Kompilasi regex dengan \d, \w, \W, \b versi ASCII (sama dengan JavaScript).
pub fn rx(p: &str) -> Regex {
    let q = p.replace("\\S", JS_NOT_WS).replace("\\s", JS_WS)
        .replace("\\b", BOUNDARY).replace("\\W", "[^A-Za-z0-9_]").replace("\\w", "[A-Za-z0-9_]").replace("\\d", "[0-9]");
    Regex::new(&q).unwrap_or_else(|e| panic!("regex tidak valid {p}: {e}"))
}

pub static PHONE_BRANDS: LazyLock<Vec<(&'static str, Regex)>> = LazyLock::new(|| {
    vec![
        ("Oppo", rx(r"(?i)\boppo\b")), ("Vivo", rx(r"(?i)\bvivo\b")), ("Realme", rx(r"(?i)real\s*me|relme|relmer")),
        ("Xiaomi", rx(r"(?i)xiaomi|redmi|\bpoco\b|pocophone")), ("Samsung", rx(r"(?i)samsung|galaxy")), ("Infinix", rx(r"(?i)infinix")),
        ("iPhone", rx(r"(?i)iphone|\bapple\b")), ("Tecno", rx(r"(?i)\btecno\b")), ("itel", rx(r"(?i)\bitel\b")),
        ("Huawei", rx(r"(?i)huawei|honor")), ("Asus", rx(r"(?i)\basus\b|zenfone|rog phone")), ("Lenovo", rx(r"(?i)lenovo|\blegion\b|legion duel")),
        ("Motorola", rx(r"(?i)motorola|\bmoto\b|moto\s*[gexz]\s*\d")), ("Nokia", rx(r"(?i)\bnokia\b")), ("Sony", rx(r"(?i)sony|xperia")),
        ("Google Pixel", rx(r"(?i)google pixel|pixel\s*[0-9]")),
    ]
});

pub static PART_BRANDS: LazyLock<Vec<(&'static str, Regex)>> = LazyLock::new(|| {
    vec![
        ("Black Meetoo", rx(r"(?i)black\s*meetoo|\bmeetoo\b")),
        ("ORI Super", rx(r"(?i)\bori\s*super\b")),
        ("ORI 120%", rx(r"(?i)\bori\s*120\s*%")),
    ]
});

fn matches(list: &[(&'static str, Regex)], text: &str) -> Vec<String> {
    list.iter().filter(|(_, r)| r.is_match(text).unwrap_or(false)).map(|(b, _)| b.to_string()).collect()
}

pub fn phone_brands_in(text: &str) -> Vec<String> {
    matches(&PHONE_BRANDS, text)
}

pub fn part_brands_in(text: &str) -> Vec<String> {
    matches(&PART_BRANDS, text)
}

pub fn is(re: &Regex, s: &str) -> bool {
    re.is_match(s).unwrap_or(false)
}
