//! Susun baris ML Kit (dengan kotak posisi) menjadi teks per baris visual; port dari linesToText (06-receipt-ocr.js).
use crate::jsnum::JsTrim;
use serde_json::Value;

struct Line {
    text: String,
    left: f64,
    cy: f64,
    h: f64,
}

pub fn lines_to_text(lines: &[Value]) -> String {
    let mut list: Vec<Line> = lines
        .iter()
        .filter_map(|l| {
            let text = l["text"].as_str()?.js_trim().to_string();
            let n = |k: &str| l[k].as_f64().unwrap_or(0.0);
            (!text.is_empty()).then(|| Line { text, left: n("left"), cy: (n("top") + n("bottom")) / 2.0, h: (n("bottom") - n("top")).max(1.0) })
        })
        .collect();
    list.sort_by(|a, b| a.cy.total_cmp(&b.cy));
    let mut rows: Vec<(f64, f64, Vec<Line>)> = Vec::new();
    for l in list {
        match rows.iter_mut().find(|r| (r.0 - l.cy).abs() < r.1.min(l.h) * 0.55) {
            Some(r) => {
                r.0 = (r.0 * r.2.len() as f64 + l.cy) / (r.2.len() + 1) as f64;
                r.1 = r.1.max(l.h);
                r.2.push(l);
            }
            None => rows.push((l.cy, l.h, vec![l])),
        }
    }
    rows.sort_by(|a, b| a.0.total_cmp(&b.0));
    rows.into_iter()
        .map(|(_, _, mut items)| {
            items.sort_by(|a, b| a.left.total_cmp(&b.left));
            items.into_iter().map(|i| i.text).collect::<Vec<_>>().join(" ")
        })
        .collect::<Vec<_>>()
        .join("\n")
}
