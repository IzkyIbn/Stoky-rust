//! Uji paritas: keluaran Rust harus identik dengan kode JavaScript asli (parity/golden.json).
use serde_json::{json, Value};
use std::fs;
use std::path::PathBuf;
use stoky_core::{api, enhance, receipt, verify};

fn root() -> PathBuf {
    // STOKY_PARITY dipakai saat tes dijalankan di Android, tempat folder proyek tidak ada.
    std::env::var_os("STOKY_PARITY").map(PathBuf::from).unwrap_or_else(|| PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("..").join("parity"))
}

fn golden() -> Value {
    serde_json::from_str(&fs::read_to_string(root().join("golden.json")).expect("golden.json")).expect("json golden")
}

fn fixture(name: &str) -> String {
    fs::read_to_string(root().join("fixtures").join(name)).expect("fixture")
}

fn eq(a: &Value, b: &Value, path: &str) {
    match (a, b) {
        (Value::Number(x), Value::Number(y)) => {
            let (x, y) = (x.as_f64().unwrap(), y.as_f64().unwrap());
            assert!((x - y).abs() <= 1e-9 * x.abs().max(y.abs()).max(1.0), "{path}: {x} != {y}");
        }
        (Value::Object(x), Value::Object(y)) => {
            let mut kx: Vec<_> = x.keys().collect();
            let mut ky: Vec<_> = y.keys().collect();
            kx.sort();
            ky.sort();
            assert_eq!(kx, ky, "{path}: kunci berbeda");
            for k in x.keys() {
                eq(&x[k], &y[k], &format!("{path}.{k}"));
            }
        }
        (Value::Array(x), Value::Array(y)) => {
            assert_eq!(x.len(), y.len(), "{path}: panjang berbeda");
            for (i, (p, q)) in x.iter().zip(y).enumerate() {
                eq(p, q, &format!("{path}[{i}]"));
            }
        }
        _ => assert_eq!(a, b, "{path}"),
    }
}

fn run(s: &str) -> Value {
    serde_json::from_str(s).expect("keluaran api harus JSON")
}

fn expected(c: &Value) -> Value {
    if c.get("ok").is_some() { json!({ "ok": c["ok"] }) } else { json!({ "err": c["err"] }) }
}

#[test]
fn csv_parse_detect_serialize_filename_template() {
    let g = golden();
    for c in g["csv_parse"].as_array().unwrap() {
        let got = run(&api::parse_csv_rows(c["text"].as_str().unwrap(), c["delim"].as_str().unwrap()));
        eq(&got, &expected(c), &format!("csv_parse {}", c["text"]));
    }
    for c in g["csv_detect"].as_array().unwrap() {
        assert_eq!(api::detect_csv_delimiter(c["text"].as_str().unwrap()), c["ok"].as_str().unwrap(), "{}", c["text"]);
    }
    for c in g["csv_filename"].as_array().unwrap() {
        let name = c["name"].as_str().unwrap_or("");
        assert_eq!(api::sanitize_csv_filename(name), c["ok"].as_str().unwrap(), "{}", c["name"]);
    }
    assert_eq!(api::csv_template(), g["csv_template"].as_str().unwrap());
}

#[test]
fn csv_serialize() {
    let g = golden();
    for c in g["csv_serialize"].as_array().unwrap() {
        let rows: Vec<Vec<String>> = c["rows"].as_array().unwrap().iter()
            .map(|r| r.as_array().unwrap().iter().map(|v| v.as_str().unwrap_or("").to_string()).collect()).collect();
        assert_eq!(stoky_core::csvutil::serialize_csv(&rows, c["delim"].as_str().unwrap()), c["ok"].as_str().unwrap());
    }
}

#[test]
fn category_status() {
    let g = golden();
    for c in g["category"].as_array().unwrap() {
        assert_eq!(api::detect_category(c["cat"].as_str().unwrap_or(""), c["name"].as_str().unwrap_or("")), c["ok"].as_str().unwrap(), "{c}");
    }
    for c in g["status"].as_array().unwrap() {
        assert_eq!(api::status_of(&c["item"].to_string(), 3, 6), c["ok"].as_str().unwrap(), "{c}");
    }
}

fn mask(v: &mut Value) {
    if let Some(items) = v.get_mut("items").and_then(|x| x.as_array_mut()) {
        for it in items {
            let id = it["id"].as_str().unwrap_or("").to_string();
            let known = ["1", "2", "3", "4", "5", "9", "a", "z", "q", "<generated>"];
            if !known.contains(&id.as_str()) || id == "<generated>" {
                it["id"] = json!("<generated>");
            }
        }
    }
}

#[test]
fn backup_parse() {
    let g = golden();
    for c in g["backup"].as_array().unwrap() {
        let mut got = run(&api::parse_backup(c["text"].as_str().unwrap(), 3, 6));
        let mut want = expected(c);
        if let Some(o) = got.get_mut("ok") { mask(o); }
        if let Some(o) = want.get_mut("ok") { mask(o); }
        eq(&got, &want, &format!("backup {}", &c["text"].as_str().unwrap()[..c["text"].as_str().unwrap().len().min(30)]));
    }
}

#[test]
fn helpers() {
    let g = golden();
    for c in g["dice"].as_array().unwrap() {
        let got = receipt::dice_sim(c["a"].as_str().unwrap(), c["b"].as_str().unwrap());
        assert!((got - c["ok"].as_f64().unwrap()).abs() < 1e-12, "{c}");
    }
    for c in g["name_key"].as_array().unwrap() {
        assert_eq!(receipt::stock_name_key(c["n"].as_str().unwrap()), c["ok"].as_str().unwrap(), "{c}");
    }
    for c in g["ai_clean"].as_array().unwrap() {
        assert_eq!(receipt::clean_ai_name(c["n"].as_str()), c["ok"].as_str().unwrap(), "{c}");
    }
    for c in g["rp"].as_array().unwrap() {
        let n = c["n"].as_f64().or_else(|| c["n"].as_str().and_then(|s| s.parse().ok())).unwrap();
        assert_eq!(stoky_core::jsnum::rp(n), c["ok"].as_str().unwrap());
    }
}

#[test]
fn receipt_ocr_matches_js() {
    let g = golden();
    for c in g["receipt_ocr"].as_array().unwrap() {
        let known = if c["known"] == "known" { g["known"].to_string() } else { "[]".to_string() };
        let got = run(&api::analyze_receipt(&fixture(c["fixture"].as_str().unwrap()), &known));
        eq(&got, &expected(c), &format!("ocr {} {}", c["fixture"], c["known"]));
    }
}

#[test]
fn receipt_score_matches_js() {
    let g = golden();
    for c in g["receipt_score"].as_array().unwrap() {
        let mut got = run(&api::score_candidate(&fixture(c["fixture"].as_str().unwrap()), "[]", 70.0));
        got["ok"].as_object_mut().unwrap().remove("text");
        eq(&got, &expected(c), &format!("score {}", c["fixture"]));
    }
}

#[test]
fn receipt_ai_matches_js() {
    let g = golden();
    for c in g["receipt_ai"].as_array().unwrap() {
        let known = if c["known"] == "known" { g["known"].to_string() } else { "[]".to_string() };
        let got = run(&api::analyze_ai(&c["photos"].to_string(), &known));
        eq(&got, &expected(c), &format!("ai {} {}", c["fixture"], c["known"]));
    }
}

#[test]
fn receipt_ai_overlap_matches_js() {
    let g = golden();
    for (i, c) in g["receipt_ai_overlap"].as_array().unwrap().iter().enumerate() {
        let got = run(&api::analyze_ai(&c["photos"].to_string(), "[]"));
        eq(&got, &expected(c), &format!("overlap {i}"));
    }
}

#[test]
fn sku_matches_js() {
    let g = golden();
    let list = |c: &Value| -> Vec<String> { serde_json::from_value(c["skus"].clone()).unwrap() };
    for c in g["sku_next"].as_array().unwrap() {
        assert_eq!(stoky_core::sku::next(&list(c)), c["ok"].as_str().unwrap(), "{c}");
    }
    for c in g["sku_taken"].as_array().unwrap() {
        assert_eq!(stoky_core::sku::taken(&list(c), c["value"].as_str().unwrap()), c["ok"].as_bool().unwrap(), "{c}");
    }
    for c in g["sku_preview"].as_array().unwrap() {
        assert_eq!(stoky_core::sku::is_preview(c["value"].as_str().unwrap()), c["ok"].as_bool().unwrap(), "{c}");
    }
}

#[test]
fn csv_import_matches_js() {
    let g = golden();
    for c in g["csv_import"].as_array().unwrap() {
        let got = run(&api::import_csv(c["text"].as_str().unwrap(), r#"{"low":3,"safe":6}"#));
        eq(&got, &expected(c), &format!("impor {}", c["text"]));
    }
}

#[test]
fn merge_matches_js() {
    let g = golden();
    for c in g["merge"].as_array().unwrap() {
        let opts = json!({ "mode": c["mode"], "low": 3, "safe": 6, "idBase": 1000 }).to_string();
        let mut got = run(&api::merge_import(&c["items"].to_string(), &c["rows"].to_string(), &opts))["ok"]["items"].clone();
        for it in got.as_array_mut().unwrap() {
            if it["id"].as_str().unwrap().bytes().all(|b| b.is_ascii_digit()) {
                it["id"] = json!("<baru>");
            }
        }
        eq(&got, &c["ok"], &format!("gabung {}", c["mode"]));
    }
}

#[test]
fn catalog_matches_js() {
    let c = &golden()["catalog"];
    let items = c["items"].to_string();
    for (i, got) in run(&api::item_brands(&items))["ok"].as_array().unwrap().iter().enumerate() {
        assert_eq!(got, &c["brands"][i], "merek {}", c["items"][i]);
    }
    assert_eq!(run(&api::brand_options(&items))["ok"], c["options"]);
    for f in c["filters"].as_array().unwrap() {
        let mut opts = f.clone();
        opts.as_object_mut().unwrap().remove("ok");
        assert_eq!(run(&api::filter_items(&items, &opts.to_string()))["ok"], f["ok"], "filter {opts}");
    }
    eq(&run(&api::dashboard(&items, "{}"))["ok"], &c["dashboard"], "dasbor");
}

#[test]
fn health_matches_js() {
    for (n, c) in golden()["health"].as_array().unwrap().iter().enumerate() {
        let items = c["items"].to_string();
        let fix = |action: &str| run(&api::health_fix(&items, action))["ok"].clone();
        eq(&run(&api::health_summary(&items))["ok"], &c["summary"], &format!("{n} ringkasan"));
        eq(&fix("merge-all"), &c["mergeAll"], &format!("{n} gabung"));
        eq(&fix("fix-sku"), &c["fixSku"], &format!("{n} urut"));
        eq(&fix("fix-duplicates"), &c["fixDup"], &format!("{n} kembar"));
        eq(&fix("fill-sku"), &c["fill"], &format!("{n} isi"));
        if !c["one"].is_null() {
            let key = c["one"]["key"].as_str().unwrap();
            eq(&fix(&format!("merge:{key}"))["items"], &c["one"]["items"], &format!("{n} gabung satu"));
        }
        eq(&run(&api::clean_csv(&items, "{}"))["ok"], &c["csv"], &format!("{n} csv"));
    }
}

fn transact(request: Value) -> Value {
    run(&api::transact(&request.to_string()))
}

#[test]
fn transactions_match_js() {
    let g = golden();
    let list = |k: &str| g[k].as_array().unwrap().clone();
    for c in list("tx_save") {
        let got = transact(json!({ "action": "save", "items": c["items"], "form": c["form"], "newId": "1000" }));
        if c["err"] == json!(true) {
            assert!(got["err"].is_string(), "harus ditolak: {}", c["form"]);
            continue;
        }
        eq(&got["ok"]["items"], &c["ok"]["items"], &format!("simpan {}", c["form"]));
        eq(&got["ok"]["log"], &c["ok"]["log"], "log simpan");
    }
    for c in list("tx_row") {
        let action = if c["act"] == "del" { json!("delete") } else { c["act"].clone() };
        let got = transact(json!({ "action": action, "id": c["id"], "items": c["items"], "cart": c["cart"] }))["ok"].clone();
        eq(&got["items"], &c["ok"]["items"], &format!("baris {} {}", c["act"], c["id"]));
        eq(&got["log"], &c["ok"]["log"], "log baris");
        if c["act"] == "del" {
            eq(&got["cart"], &c["ok"]["cart"], "keranjang setelah hapus");
        }
    }
    for c in list("tx_cart") {
        let got = transact(json!({ "action": "cart", "op": c["op"], "id": c["id"], "items": c["items"], "cart": c["cart"] }));
        eq(&got["ok"], &c["ok"], &format!("kasir {} {}", c["op"], c["id"]));
    }
    for c in list("tx_scan") {
        let got = transact(json!({ "action": "scan", "typed": c["typed"], "items": c["items"] }));
        eq(&got["ok"], &c["ok"], &format!("pindai {}", c["typed"]));
    }
    for c in list("tx_checkout") {
        let got = transact(json!({ "action": "checkout", "mode": c["mode"], "note": c["note"], "items": c["items"], "cart": c["cart"] }))["ok"].clone();
        for k in ["items", "cart", "log"] {
            eq(&got[k], &c["ok"][k], &format!("checkout {k}"));
        }
    }
    let mut logs = json!([]);
    for i in 0..125 {
        let kind = ["SALE", "RESTOCK", "IMPORT", "BACKUP", "EDIT"][i % 5];
        logs = transact(json!({ "action": "log", "logs": logs, "ts": "T", "text": format!("Aksi {i}"), "kind": kind }))["ok"].clone();
    }
    eq(&logs, &g["tx_logs"]["all"], "riwayat");
    for c in g["tx_logs"]["filters"].as_array().unwrap() {
        let got = transact(json!({ "action": "filter-logs", "logs": logs, "kind": c["kind"], "query": c["query"] }));
        eq(&got["ok"], &c["ok"], "saring riwayat");
    }
    for c in list("tx_load") {
        let got = transact(json!({ "action": "load", "items": c["items"], "settings": c["settings"] }));
        if c["err"] == json!(true) {
            assert!(got["err"].is_string(), "harus galat: {}", c["items"]);
        } else {
            eq(&got["ok"], &c["ok"], &format!("muat {}", c["settings"]));
        }
    }
}

#[test]
fn export_and_backup_match_js() {
    let g = golden();
    let items = g["catalog"]["items"].to_string();
    for c in g["export_csv"].as_array().unwrap() {
        let opts = json!({ "scope": c["scope"], "preset": c["preset"], "store": c["store"], "query": c["query"], "status": c["status"], "low": 3, "safe": 6 });
        let got = run(&api::export_csv(&items, &opts.to_string()));
        let at = format!("export {} {}", c["scope"], c["preset"]);
        for key in ["headers", "csv", "filename"] {
            eq(&got["ok"][key], &c[key], &at);
        }
    }
    for c in g["backup_make"].as_array().unwrap() {
        let opts = json!({ "store": c["store"], "low": c["settings"]["low"], "safe": c["settings"]["safe"], "date": c["date"], "now": c["now"] });
        let got = run(&api::make_backup(&c["items"].to_string(), &opts.to_string()));
        eq(&got["ok"]["filename"], &c["filename"], "nama backup");
        eq(&run(got["ok"]["content"].as_str().unwrap()), &c["ok"], "isi backup");
    }
    eq(&run(&api::export_logs(&g["export_logs"]["logs"].to_string()))["ok"], &g["export_logs"]["ok"], "csv log");
}

fn unhex(v: &Value) -> Vec<u8> {
    let s = v.as_str().unwrap();
    (0..s.len()).step_by(2).map(|i| u8::from_str_radix(&s[i..i + 2], 16).unwrap()).collect()
}

#[test]
fn photo_processing_matches_js() {
    let g = golden();
    for (i, c) in g["enhance"].as_array().unwrap().iter().enumerate() {
        let n = |k: &str| c[k].as_f64().unwrap();
        let (w, h) = (n("w") as usize, n("h") as usize);
        let mut px = unhex(&c["input"]);
        let sharp = enhance::edge_sharpness(&px, w, h);
        assert!((sharp - n("sharpness")).abs() < 1e-12, "ketajaman {i}: {sharp}");
        assert_eq!(enhance::classify_blur(sharp), c["level"].as_str().unwrap(), "tingkat {i}");
        let (_, stretched, amount) = enhance::enhance_rgba(&mut px, w, h, c["level"].as_str().unwrap(), n("scale"));
        assert_eq!((stretched, amount), (c["stretched"].as_bool().unwrap(), n("amount")), "info {i}");
        assert!(px == unhex(&c["output"]), "piksel hasil {i} berbeda");
    }
    for c in g["enhance_scale"].as_array().unwrap() {
        assert!((enhance::enhance_scale(c["n"].as_f64().unwrap()) - c["ok"].as_f64().unwrap()).abs() < 1e-12);
    }
    for (i, c) in g["ocr_variants"].as_array().unwrap().iter().enumerate() {
        let (gray, binary) = enhance::ocr_variants(&unhex(&c["input"]));
        assert!(gray == unhex(&c["gray"]), "abu-abu {i}");
        assert!(binary == unhex(&c["binary"]), "hitam-putih {i}");
    }
    for c in g["ocr_lines"].as_array().unwrap() {
        eq(&run(&api::lines_to_text(&c["lines"].to_string()))["ok"], &c["ok"], "baris OCR");
    }
}

#[test]
fn model_verification_matches_js() {
    let g = golden();
    let v = &g["verify"];
    for c in v["ocr_brands"].as_array().unwrap() {
        eq(&run(&api::fix_ocr_brands(c["name"].as_str().unwrap_or("")))["ok"], &c["ok"], "merek OCR");
    }
    let names = v["names"].to_string();
    eq(&run(&api::verify_units(&names, 0))["ok"], &v["units"], "unit");
    eq(&run(&api::verify_units(&names, 3))["ok"], &v["capped"], "unit dibatasi");
    let got = run(&api::apply_verdicts(&v["items"].to_string(), &v["verdicts"].to_string()));
    eq(&got["ok"], &v["ok"], "penerapan");
    for (i, grounded) in [false, true].into_iter().enumerate() {
        assert_eq!(verify::describe_stats(&got["ok"]["stats"], Some(grounded)), v["text"][i].as_str().unwrap());
    }
    for c in v["fixes"].as_array().unwrap() {
        assert_eq!(verify::acceptable_fix(c["a"].as_str().unwrap(), c["b"].as_str().unwrap()), c["ok"].as_str().unwrap(), "{c}");
    }
}

#[test]
fn suggestions_match_js() {
    let g = golden();
    let s = &g["suggest"];
    let got = run(&api::suggestions(&s["candidates"].to_string(), &s["sources"].to_string(), &s["stock"].to_string(), 3));
    for category in ["lcd", "battery", "other"] {
        let pick = |v: &Value| Value::Array(v.as_array().unwrap().iter().filter(|x| x["category"] == category).cloned().collect());
        eq(&pick(&got["ok"]), &pick(&s["ok"]), category);
    }
    for (i, c) in s["candidates"].as_array().unwrap().iter().enumerate() {
        eq(&run(&api::restock_entry(&c.to_string(), s["now"].as_str().unwrap()))["ok"], &s["entries"][i], "entri restock");
    }
}


#[test]
fn js_whitespace_and_non_finite_numbers_match_json() {
    let receipt_odd_space = "ORI\u{0085}SUPER";
    assert_eq!(receipt::clean_receipt_name(receipt_odd_space), receipt_odd_space);
    let ai_odd_space = "LCD OPPO A15\u{0085}x2";
    assert_eq!(receipt::clean_ai_name(Some(ai_odd_space)), ai_odd_space);

    use stoky_core::jsnum::{json_num, str_number};
    assert_eq!(str_number("Infinity"), f64::INFINITY);
    assert_eq!(str_number("+Infinity"), f64::INFINITY);
    assert_eq!(str_number("-Infinity"), f64::NEG_INFINITY);
    assert_eq!(json_num(f64::INFINITY), Value::Null);
    assert_eq!(json_num(f64::NEG_INFINITY), Value::Null);
    assert_eq!(json_num(f64::NAN), Value::Null);

    let got = transact(json!({
        "action": "save",
        "items": [],
        "newId": "1000",
        "form": {
            "id": "", "sku": "", "name": "LCD OPPO A15", "category": "LCD",
            "phone_brand": "", "part_brand": "", "qty": "Infinity",
            "min_qty": "1", "safe_qty": "5", "buy_price": "NaN",
            "sell_price": "-Infinity", "notes": ""
        }
    }));
    assert_eq!(got["ok"]["items"][0]["qty"], Value::Null);
    assert_eq!(got["ok"]["items"][0]["buy_price"], json!(0));
    assert_eq!(got["ok"]["items"][0]["sell_price"], json!(0));
}

#[test]
fn receipt_overlap_matches_js() {
    let g = golden();
    for (i, c) in g["receipt_overlap"].as_array().unwrap().iter().enumerate() {
        let got = run(&api::analyze_receipt(c["text"].as_str().unwrap(), "[]"));
        eq(&got, &expected(c), &format!("tumpuk {i}"));
    }
}
