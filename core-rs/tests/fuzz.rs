//! Membandingkan Rust dengan hasil JavaScript dari parity/fuzz.js. Dilewati bila STOKY_FUZZ kosong.
use serde_json::{json, Value};
use std::collections::BTreeMap;
use stoky_core::{api, sku};

fn diff(a: &Value, b: &Value, path: &str) -> Option<String> {
    match (a, b) {
        (Value::Number(x), Value::Number(y)) if x.as_f64() == y.as_f64() => None,
        (Value::Array(x), Value::Array(y)) if x.len() == y.len() => x.iter().zip(y).enumerate().find_map(|(i, (p, q))| diff(p, q, &format!("{path}[{i}]"))),
        (Value::Object(x), Value::Object(y)) => x.keys().chain(y.keys()).find_map(|k| match (x.get(k), y.get(k)) {
            (Some(p), Some(q)) => diff(p, q, &format!("{path}.{k}")),
            (p, q) => Some(format!("{path}.{k}: rust={p:?} js={q:?}")),
        }),
        _ if a == b => None,
        _ => Some(format!("{path}: rust={a} js={b}")),
    }
}

#[test]
fn fuzz_matches_js() {
    let Ok(file) = std::env::var("STOKY_FUZZ") else { return };
    let mut total = 0;
    let mut bad: BTreeMap<String, (usize, String)> = BTreeMap::new();
    for line in std::fs::read_to_string(file).unwrap().lines() {
        let c: Value = serde_json::from_str(line).unwrap();
        let (kind, req, want) = (c["kind"].as_str().unwrap(), &c["req"], &c["expect"]);
        total += 1;
        let got: Value = std::panic::catch_unwind(|| match kind {
            "sku" => {
                let list: Vec<String> = serde_json::from_value(req["skus"].clone()).unwrap();
                let v = req["value"].as_str().unwrap();
                json!({ "next": sku::next(&list), "taken": sku::taken(&list, v), "preview": sku::is_preview(v) })
            }
            "ai" => serde_json::from_str(&api::analyze_ai(&req["photos"].to_string(), &req["known"].to_string())).unwrap(),
            _ => serde_json::from_str(&api::transact(&req.to_string())).unwrap(),
        })
        .unwrap_or_else(|_| json!("PANIC"));
        let problem = if want["err"] == json!(true) {
            (!got["err"].is_string()).then(|| format!("JS menolak, Rust: {got}"))
        } else if kind == "save" {
            ["items", "log"].iter().find_map(|k| diff(&got["ok"][k], &want["ok"][k], k)).map(|d| if got["err"].is_string() { format!("Rust menolak: {}", got["err"]) } else { d })
        } else if ["row", "checkout"].contains(&kind) {
            want["ok"].as_object().unwrap().iter().find_map(|(k, v)| diff(&got["ok"][k], v, k))
        } else {
            diff(&got, want, "")
        };
        if let Some(p) = problem {
            let e = bad.entry(kind.to_string()).or_insert((0, format!("{p}\n   input: {}", req.to_string().chars().take(500).collect::<String>())));
            e.0 += 1;
        }
    }
    for (k, (n, first)) in &bad {
        println!("BEDA {k}: {n} kasus, contoh {first}");
    }
    println!("total {total} kasus");
    assert!(bad.is_empty());
}
