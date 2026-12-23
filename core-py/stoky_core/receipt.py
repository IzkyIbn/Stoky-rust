"""Port parser nota (06a) dan jalur AI (06b). Murni, tanpa I/O; paritas diuji terhadap kode JS asli."""
import math
import re
import unicodedata
from . import jsnum
from .config import rx, phone_brands_in, part_brands_in
from .category import detect_category

I = re.I
KEYWORDS = ("LCD|1CD|LC0|LCO|ICD|UCD|LED|LGD|BATERAI|BATRE|BATTERY|FLEX|FLEXIBLE|PAPAN|TOMBOL|KONEKTOR|KAMERA|SPEAKER|"
            "BUZZER|MIC|HOUSING|BACKDOOR|TUTUP|ANTENA|SENSOR|KACA|CASING|FRAME|SOKET|VIBRATOR|CHARGER|KABEL")
START = rx(r"^[^A-Za-z0-9]*(?:(\d{1,2})[^A-Za-z0-9]*)?(" + KEYWORDS + r")(?![A-Za-z])", I)
SKIP = rx(r"^[^A-Za-z0-9]*(tot\w*|subtotal|grand|jumlah|tunai|cash|kembali|diskon|ppn|pembayaran|terima kasih|daftar item|no\s+item|item\s|qty|harga)", I)
TERM = rx(r"\bBLACK(?:\s+BLACK)?(?:\s+UNIVERSAL)?\s+(?:ORI(?:\s+SUPER)?|OG\s+SUPER|MEETOO)(?:\s*/\s*\d+(?:\s*/\s*\d+)*)?", I)


def amount_of(s):
    d = re.sub(r"[^0-9]", "", str(s))
    return int(d) if d else 0


_PFX = rx(r"^(?:Rp|Ro|Fp|Re|Bp)(?=\d)", I)


def clean_tok(t):
    return _PFX.sub("", re.sub(r"^\W+|\W+\Z", "", str(t), flags=re.A))


_FIXAMT = rx(r"^(?:Rp|Ro|Fp|Re|Bp)?(\d{1,3})[.,](\d{2})[)\]}OoIl|]\Z")


def fix_amount_tok(t):
    m = _FIXAMT.match(str(t))
    return f"{m.group(1)}.{m.group(2)}0" if m else t


_AMT1, _AMT2 = rx(r"^\d{1,3}(?:[.,]\d{3})+\Z"), rx(r"^\d{6}\Z")


def is_amount_tok(t):
    c = clean_tok(t)
    if not (_AMT1.match(c) or _AMT2.match(c)):
        return False
    v = amount_of(c)
    return 1000 <= v <= 99999000 and v % 1000 == 0


_JUNK = rx(r"^(?:r[pbo0]|ro|fo|fp|ag|an|p|pi|pp|i|[!|=:;.]+)\Z", I)


def is_junk_tok(t):
    return bool(_JUNK.match(str(t)))


def normalize_quality(s):
    s = re.sub(r"\bMEET(?:CO|0O|O0|OC|C0)\b", "MEETOO", str(s), flags=I | re.A)
    return re.sub(r"\b(?:CRI|0RI|ORl)\s+SUPER\b", "ORI SUPER", s, flags=I | re.A)


_FIX = [
    (rx(r"\bSG\b"), "5G"), (rx(r"\bAG\b"), "4G"),
    (rx(r"\b([ACY])S(?=\d)"), r"\g<1>5"), (rx(r"\bAS(?=\s+20\d\d\b)"), "A5"),
    (rx(r"\b([AC])S[S5]\b"), r"\g<1>55"), (rx(r"\bAS(?=[IX]\b)"), "A5"),
    (rx(r"\b([A-Z]\d)O(?=/|\s|\Z)"), r"\g<1>0"), (rx(r"\bY[O0]D(?=\d)"), "Y0"), (rx(r"\bYO(?=\d)"), "Y0"),
]


def fix_model_tokens(s):
    s = str(s)
    for r, rep in _FIX:
        s = r.sub(rep, s)
    return s


_ORI_NOISE = rx(r"\b(ORI|OG)(?:\s+(?:[:;!|,=.]+|[A-Za-z]{1,2}\d{0,3}\.?|\d{1,3}\.))+\s+SUPER\b", I)
_LCDTS = rx(r"^(?:LCD|1CD|LC0|LCO|ICD|UCD|LED|LGD)[^A-Za-z]*[T7]S\b", I)
_EDGE = rx(r"^[\s|,:;.\-=]+|[\s|,:;.\-=]+\Z")


def clean_receipt_name(raw):
    name = re.sub(r"\s+", " ", str(raw), flags=re.A)
    tm = TERM.search(name)
    name = _ORI_NOISE.sub(lambda m: m.group(1) + " SUPER", name)
    name = rx(r"\s+[:;!|,=]+(?=\s|\Z)").sub(" ", name)
    name = rx(r"\s\d{1,3}\.(?=\s|\Z)").sub(" ", name)
    tm2 = TERM.search(name) or tm
    if tm2:
        name = name[: tm2.start() + len(tm2.group(0))]
    name = _LCDTS.sub("LCD+TS", name)
    name = _EDGE.sub("", name).strip()
    return re.sub(r"\s+", " ", fix_model_tokens(normalize_quality(name)), flags=re.A)


_QUAL = rx(r"MEETOO|ORI\s+SUPER|OG\s+SUPER|ORI\s+120\s*%", I)


def split_receipt_name(name):
    s = str(name or "")
    m = re.search(r"\bBLACK\b", s, flags=I | re.A)
    head = s[: m.start()].strip() if m else s.strip()
    tail = s[m.start():] if m else ""
    q = _QUAL.search(tail)
    qual = re.sub(r"\s+", " ", q.group(0).upper(), flags=re.A) if q else ""
    return {"head": head, "tail": tail, "qual": qual, "codes": re.findall(r"/(\d{4,6})", tail)}


def _bigrams(s):
    t = re.sub(r"[^A-Z0-9/]+", "", str(s).upper())
    m = {}
    for i in range(len(t) - 1):
        g = t[i:i + 2]
        m[g] = m.get(g, 0) + 1
    return m


def dice_sim(a, b):
    A, B = _bigrams(a), _bigrams(b)
    na, nb = sum(A.values()), sum(B.values())
    inter = sum(min(v, B[g]) for g, v in A.items() if g in B)
    return (2 * inter) / (na + nb) if na + nb else 0


def stock_name_key(name):
    s = unicodedata.normalize("NFKD", str(name) if name else "")
    s = re.sub("[\u0300-\u036f]", "", s).upper().strip()
    s = rx(r"\bLCD\s*\+?\s*TS\b").sub("LCDTS", s)
    s = rx(r"\b([A-Z]{1,3})[\s-]+([A-Z0-9]*\d[A-Z0-9]*)\b").sub(r"\g<1>\g<2>", s)
    return re.sub(r"\s+", " ", re.sub(r"[^A-Z0-9]+", " ", s)).strip()


def stock_entries(known):
    out = []
    for index, e in enumerate(known if isinstance(known, list) else []):
        if isinstance(e, str):
            ent = {"name": e, "id": None, "sku": ""}
        else:
            e = e if isinstance(e, dict) else {}
            ent = {"name": str(e.get("name") or ""), "id": e.get("id") if e.get("id") is not None else None,
                   "sku": str(e.get("sku") or ""), "index": index}
        if ent["name"]:
            out.append(ent)
    return out


def snap_receipt_name(name, known):
    entries = stock_entries(known)
    key = stock_name_key(name)
    exact = [e for e in entries if stock_name_key(e["name"]) == key]
    if len(exact) == 1:
        return {"status": "matched", **exact[0], "exact": True, "sim": 1}
    if len(exact) > 1:
        return {"status": "ambiguous", "candidates": exact, "exact": True}
    cur = split_receipt_name(name)
    if not cur["head"] or not cur["qual"]:
        return None
    cands = []
    for e in entries:
        kn = split_receipt_name(e["name"])
        if not kn["head"] or kn["qual"] != cur["qual"]:
            continue
        if cur["codes"] and kn["codes"] and not any(c in kn["codes"] for c in cur["codes"]):
            continue
        sim = dice_sim(cur["head"], kn["head"])
        hit = any(c in kn["codes"] for c in cur["codes"])
        if sim >= 0.92 or (hit and sim >= 0.7):
            cands.append({**e, "sim": sim})
    cands.sort(key=lambda c: -c["sim"])
    if not cands:
        return None
    close = [c for c in cands if cands[0]["sim"] - c["sim"] < 0.06]
    if len(close) > 1:
        return {"status": "ambiguous", "candidates": close, "exact": False}
    return {"status": "matched", **cands[0], "exact": False}


def align_to_stock(lst, known):
    out = []
    for item in (lst if isinstance(lst, list) else []):
        it = dict(item)
        prior = it.get("stock_match_flag")
        base = [f for f in str(it.get("flag") or "").split("; ") if f and f != prior]
        for k in ("stock_match_id", "stock_match_name", "stock_match_candidates", "stock_match_ambiguous", "stock_match_flag"):
            it.pop(k, None)
        match = snap_receipt_name(it.get("name"), known)
        if not match:
            it["flag"] = "; ".join(base)
        elif match["status"] == "matched":
            if match.get("id") is not None:
                it["stock_match_id"] = match["id"]
            it["stock_match_name"] = match["name"]
            if match["name"] != it.get("name"):
                it["ocr_name"] = it.get("ocr_name") or it.get("name")
                it["name"] = match["name"]
                it["stock_match_flag"] = "nama disesuaikan dengan stok yang sudah ada"
                base.append(it["stock_match_flag"])
            it["flag"] = "; ".join(base)
        else:
            it["stock_match_ambiguous"] = True
            it["stock_match_candidates"] = match["candidates"]
            it["stock_match_flag"] = "nama mirip beberapa barang di Stok; pilih barang yang benar"
            base.append(it["stock_match_flag"])
            it["flag"] = "; ".join(base)
        out.append(it)
    return out


def line_total_of(it):
    lt = jsnum.number(it.get("line_total"))
    if jsnum.is_finite(lt) and lt > 0:
        return lt
    q = jsnum.number(it.get("qty")) or 1
    return q * (jsnum.number(it.get("buy_price")) or 0)


def parse_receipt_block(lines, idx):
    toks = [fix_amount_tok(t) for t in " ".join(lines).split(" ") if t]
    drop, amt_idx = set(), []
    for i, t in enumerate(toks):
        if is_amount_tok(t):
            amt_idx.append(i)
            drop.add(i)
    vals = [amount_of(clean_tok(toks[i])) for i in amt_idx]
    qty, explicit_x = 0, False
    i = 0
    while i < len(toks) and not qty:
        x = rx(r"^[xX×](\d{1,2})\Z").match(toks[i])
        if x:
            qty, explicit_x = int(x.group(1)), True
            drop.add(i)
        elif toks[i] == "xt":
            qty, explicit_x = 1, True
            drop.add(i)
        elif rx(r"^[xX×]\Z").match(toks[i]) and rx(r"^\d{1,2}\Z").match(toks[i + 1] if i + 1 < len(toks) else ""):
            qty, explicit_x = int(toks[i + 1]), True
            drop.update((i, i + 1))
        i += 1
    if not qty and amt_idx:
        j = amt_idx[0] - 1
        while j >= max(0, amt_idx[0] - 3):
            if rx(r"^\d{1,2}\Z").match(toks[j]):
                qty = int(toks[j])
                drop.add(j)
                break
            if not is_junk_tok(toks[j]):
                break
            j -= 1
    unit = line_total = 0
    verified, mode = False, "single"
    if len(vals) >= 2:
        a, b = vals[0], vals[-1]
        mode, line_total = "table", b
        if a and b % a == 0 and b / a <= 99:
            unit, qty, verified = a, b // a, True
        else:
            qty = qty or 1
            unit = b // qty if b % qty == 0 else b
    elif len(vals) == 1:
        if explicit_x:
            mode, line_total = "line", vals[0]
            qty = qty or 1
            unit = jsnum.js_round(vals[0] / qty) if qty > 1 else vals[0]
            verified = qty == 1 or vals[0] % qty == 0
        else:
            qty = qty or 1
            unit = vals[0]
            line_total = unit * qty
    qty = max(1, qty or 1)
    for i in amt_idx:
        for k in range(i - 3, i + 3):
            if 0 <= k < len(toks) and k != i and is_junk_tok(toks[k]) and k not in drop:
                drop.add(k)
    for i, t in enumerate(toks):
        if rx(r"^(?:Rp|Ro|Fp|Re|Bp)\Z", I).match(t):
            drop.add(i)
    name = clean_receipt_name(" ".join(t for i, t in enumerate(toks) if i not in drop))
    brand = " / ".join(phone_brands_in(name))
    sp = split_receipt_name(name)
    return {"sku": f"OCR-{idx + 1:03d}", "name": name, "category": detect_category("", name), "brand": brand,
            "phone_brand": brand, "part_brand": " / ".join(part_brands_in(name)), "qty": qty, "buy_price": unit,
            "sell_price": 0, "verified": verified, "mode": mode, "line_total": line_total or unit * qty,
            "amounts": vals, "codes": sp["codes"], "flag": ""}


_CONT = rx(r"^[^A-Za-z0-9]*\d{1,2}\s+(?!Rp|R[op0]\b)(?=\S)")


def detect_receipt_items(raw):
    rows = [re.sub(r"\s+", " ", re.sub(r"/(?=\d{1,3}\.\d{3}(?:\s|$))", "/ ", x.replace("|", " "), flags=re.A), flags=re.A).strip() for x in re.split(r"\r?\n", str(raw or ""))]
    rows = [x for x in rows if x]
    blocks, cur = [], None
    for line in rows:
        if line.startswith("====="):
            if cur:
                blocks.append(cur)
            cur = None
            continue
        if SKIP.match(line):
            continue
        m = START.match(line)
        if m:
            if cur:
                blocks.append(cur)
            cur = [line[len(m.group(0)) - len(m.group(2)):]]
        elif cur is not None:
            cur.append(_CONT.sub("", line, count=1))
    if cur:
        blocks.append(cur)
    items = [parse_receipt_block(b, i) for i, b in enumerate(blocks)]
    return [it for it in items if len(it["name"]) > 3]


def printed_totals(text):
    return [v for v in (amount_of(m.group(1)) for m in
            rx(r"^\W*Tot\w*\s*:?\s*Rp\s*([\d.,]+)", re.I | re.M).finditer(str(text or ""))) if v]


def printed_qtys(text):
    return [int(m.group(1)) for m in rx(r"Total\s*Kuantitas\s*:\s*(\d+)", I).finditer(str(text or ""))]


def sum_lines(lst):
    return sum(line_total_of(i) for i in lst)


def reconcile(lst, printed_total):
    notes, out = [], lst
    if not printed_total or not lst or sum_lines(lst) == printed_total:
        return {"items": out, "notes": notes}
    if any(i["mode"] == "line" and i["qty"] > 1 for i in lst):
        alt = [({**i, "buy_price": i["amounts"][0], "line_total": i["amounts"][0] * i["qty"]}
                if i["mode"] == "line" and i["qty"] > 1 else i) for i in lst]
        if sum_lines(alt) == printed_total:
            notes.append("harga baris x>1 dibaca sebagai harga satuan")
            return {"items": alt, "notes": notes}
    diff = printed_total - sum_lines(lst)
    fixes = []
    for idx, it in enumerate(lst):
        if it["verified"] or len(it["amounts"]) < 2:
            continue
        for a in it["amounts"]:
            if a != it["line_total"] and a * it["qty"] - it["line_total"] == diff:
                fixes.append((idx, a))
    if len(fixes) == 1:
        idx, a = fixes[0]
        out = [({**it, "buy_price": a, "line_total": a * it["qty"], "flag": "harga dikoreksi agar cocok dengan Total nota"}
                if i == idx else it) for i, it in enumerate(lst)]
        notes.append(f"baris {idx + 1} dikoreksi dari Total nota")
    return {"items": out, "notes": notes}


def finalize_groups(groups, known):
    summary, all_items = [], []
    multi = len([g for g in groups if g["items"]]) > 1
    for gi, g in enumerate(groups):
        rec = reconcile(g["items"], g["total"])
        g["items"] = rec["items"]
        label = f"Nota {gi + 1}: " if multi else ""
        s = sum_lines(g["items"])
        q = sum(i["qty"] for i in g["items"])
        if g["total"]:
            summary.append(label + (f"total cocok {jsnum.rp(g['total'])} ✓" if s == g["total"] else
                f"PERIKSA: total nota {jsnum.rp(g['total'])}, hasil baca {jsnum.rp(s)}, selisih {jsnum.rp(abs(g['total'] - s))}"))
        if g["qtyPrinted"]:
            summary.append(label + ("total kuantitas sesuai; periksa tiap baris" if q == g["qtyPrinted"] else
                f"PERIKSA: nota mencantumkan {g['qtyPrinted']} item, terbaca {q}"))
        summary.extend(label + n for n in rec["notes"])
        all_items = all_items + g["items"]
    all_items = align_to_stock(all_items, known)
    amb = len([i for i in all_items if i.get("stock_match_ambiguous")])
    if amb:
        summary.append(f"{amb} nama mirip beberapa barang di Stok; pilih pasangan yang benar di pratinjau")
    seen = {}
    for i, it in enumerate(all_items):
        sp = split_receipt_name(it["name"])
        for j, o in seen.items():
            if (o["qual"] == sp["qual"] and dice_sim(o["head"], sp["head"]) >= 0.9 and
                    (not o["codes"] or not sp["codes"] or any(c in sp["codes"] for c in o["codes"]))):
                it["flag"] = it.get("flag") or f"sama dengan baris {j + 1}: mungkin ganda"
                break
        seen[i] = sp
    dups = len([i for i in all_items if "mungkin ganda" in (i.get("flag") or "")])
    doubt = len([i for i in all_items if not i["verified"] and i["mode"] != "line"])
    if dups:
        summary.append(f"PERIKSA: {dups} baris sama dengan baris lain (nota yang sama terpilih dua kali? Jika ya, hapus salah satunya agar stok tidak dobel)")
    if doubt:
        summary.append(f"{doubt} baris harganya belum terbukti (satuan × qty ≠ subtotal), cek manual")
    no_price = len([i for i in all_items if not i["buy_price"]])
    if no_price:
        summary.append(f"{no_price} baris tanpa harga")
    total_qty = sum(i["qty"] for i in all_items)
    head = [f"{len(all_items)} baris barang", f"kuantitas {total_qty}", f"jumlah harga {jsnum.rp(sum_lines(all_items))}"]
    return {"items": all_items, "groups": groups, "summary": " · ".join(head + summary)}


def _same_overlap_row(a, b):
    return dice_sim(stock_name_key(a["name"]), stock_name_key(b["name"])) >= 0.95 and (
        a["buy_price"] == b["buy_price"] or not a["buy_price"] or not b["buy_price"])


def _overlap_len(prev, found):
    for k in range(min(len(prev), len(found), 5), 0, -1):
        if all(_same_overlap_row(a, b) for a, b in zip(prev[-k:], found)):
            return k
    return 0


def analyze_receipt_text(raw, known):
    raw = str(raw or "")
    parts = [p for p in (s.strip() for s in re.split(r"^=====.*$", raw, flags=re.M)) if p]
    photos = parts or [raw]
    groups, cur, doubled, last_len, dropped = [], [], set(), 0, 0

    def flush(total, qty_printed):
        nonlocal cur, doubled, last_len, dropped
        # Baris dobel hanya dibuang bila angka tercetak di nota membuktikannya.
        if doubled:
            kept = [r for i, r in enumerate(cur) if i not in doubled]
            qty = lambda rows: sum(r["qty"] for r in rows)
            if qty_printed:
                proven = qty(cur) != qty_printed and qty(kept) == qty_printed
            else:
                proven = total > 0 and sum_lines(cur) != total and sum_lines(kept) == total
            if proven:
                dropped += len(cur) - len(kept)
                cur = kept
        groups.append({"items": cur, "total": total, "qtyPrinted": qty_printed})
        cur, doubled, last_len = [], set(), 0

    for p in photos:
        found = detect_receipt_items(p)
        k = _overlap_len(cur[len(cur) - last_len:], found)
        doubled.update(range(len(cur) - k, len(cur)))
        last_len = len(found)
        cur.extend(found)
        totals = printed_totals(p)
        if totals:
            flush(sum(totals), sum(printed_qtys(p)))
    if cur:
        flush(0, 0)
    result = finalize_groups(groups, known)
    if dropped:
        result["summary"] += f" · {dropped} baris dobel dari foto yang bertumpuk dibuang (cocok dengan nota)"
    return result


def score_ocr_candidate(text, known, engine_confidence=0):
    source = str(text or "").strip()
    a = analyze_receipt_text(source, known or [])
    score = min(len(source), 1200) * 0.015
    for it in a["items"]:
        score += 18
        if it["name"] and len(it["name"]) >= 8:
            score += 3
        if it["buy_price"] > 0:
            score += 6
        if it["verified"]:
            score += 10
        elif it["mode"] == "line":
            score += 4
        if it["qty"] > 1:
            score += 2
        if it["flag"]:
            score -= 2 if re.search(r"mungkin ganda|disesuaikan", it["flag"]) else 7
    score += a["summary"].count("total cocok") * 30 - a["summary"].count("PERIKSA:") * 24
    conf = jsnum.number(engine_confidence)
    conf = max(0, min(100, conf if jsnum.is_finite(conf) else 0))
    score += conf * 0.08
    if not a["items"]:
        score -= 30
    return {"text": source, "score": score, "analysis": a, "confidence": conf}


# ------------------------------------------------------------------ jalur AI (06b)
AI_NAME_MAX = 1000
_AI_QEND = rx(r"(?:MEETOO|ORI\s+SUPER|OG\s+SUPER|ORI\s+120\s*%[^/]*)(?:\s*/\s*\d+)*\s*\Z", I)


def clean_ai_name(raw):
    s = "" if raw is None else str(raw)
    s = re.sub("[\u00A0\u2000-\u200B\uFEFF]", " ", s)
    s = re.sub(r"\s+", " ", s, flags=re.A).strip()
    s = rx(r"^\d{1,3}\s*[.)]\s+(?=\S)").sub("", s)
    for _ in range(3):
        s = rx(r"\s+x\s?\d{1,2}\Z", I).sub("", s)
        s = rx(r"\s+Rp\.?\s*[\d.,]+\Z", I).sub("", s).strip()
    s = rx(r"^LCD\s*\+?\s*TS\b", I).sub("LCD+TS", s)
    s = rx(r"[\s|,:;.\-=]+\Z").sub("", s)
    s = rx(r"^[\s|,:;.\-=]+").sub("", s)
    return s[:AI_NAME_MAX]


def to_int(v):
    n = jsnum.number(v)
    if not jsnum.is_finite(n):
        return 0
    r = jsnum.js_round(n)
    return r if r > 0 else 0


def ai_row_to_item(r, idx):
    r = r if isinstance(r, dict) else {}
    name = clean_ai_name(r.get("name"))
    if len(name) < 4:
        return None
    qty = min(99, max(1, to_int(r.get("qty")) or 1))
    unit, total = to_int(r.get("buy_price")), to_int(r.get("line_total"))
    kind = r.get("price_kind") or ("table" if unit and total else "line" if total else "unit")
    verified, mode, amounts = False, "single", []
    if kind == "line" and total:
        mode, verified = "line", total % qty == 0
        unit = total // qty if verified else total
        amounts = [total]
    elif unit and total:
        mode, verified, amounts = "table", unit * qty == total, [unit, total]
    else:
        mode, total = "single", unit * qty
        verified, amounts = r.get("verified") is True, ([unit] if unit else [])
    flags = []
    if re.match(r"^LCD\+TS\b", name, re.I | re.A) and not _AI_QEND.search(name):
        flags.append("nama mungkin terpotong: tidak diakhiri mutu (MEETOO / ORI SUPER)")
    if r.get("name_unsure"):
        flags.append("AI ragu pada tulisan nama, cek dengan foto")
    if r.get("price_unsure"):
        flags.append("harga belum pasti, cek dengan foto")
    if not unit and not total:
        flags.append("harga belum terbaca (0), isi manual atau cek dengan foto")
    brand = " / ".join(phone_brands_in(name))
    sp = split_receipt_name(name)
    return {"sku": f"AI-{idx + 1:03d}", "name": name, "category": detect_category("", name), "brand": brand,
            "phone_brand": brand, "part_brand": " / ".join(part_brands_in(name)), "qty": qty, "buy_price": unit,
            "sell_price": 0, "verified": verified, "mode": mode, "line_total": total or unit * qty,
            "amounts": amounts, "codes": sp["codes"], "flag": "; ".join(flags)}


def _ai_row_key(it):
    name = re.sub(r"[^a-z0-9]+", " ", it["name"].lower()).strip()
    return (name, max(1, it["qty"]), max(0, it["buy_price"]), max(0, it["line_total"]))


def _rows_qty(rows):
    return sum(max(1, it["qty"]) for it in rows)


def analyze_ai_photos(photos, known):
    groups, cur, raw, n, dropped, kept_keys = [], [], [], 0, 0, []
    for p in (photos if isinstance(photos, list) else []):
        p = p if isinstance(p, dict) else {}
        # Baris sama pada foto yang bertumpuk dibuang, hanya terhadap foto tepat sebelumnya.
        budget = {}
        for k in kept_keys:
            budget[k] = budget.get(k, 0) + 1
        kept = []
        for r in (p.get("items") if isinstance(p.get("items"), list) else []):
            it = ai_row_to_item(r, n)
            if not it:
                continue
            n += 1
            raw.append(it)
            key = _ai_row_key(it)
            if budget.get(key, 0) > 0:
                budget[key] -= 1
                continue
            kept.append(it)
        cur.extend(kept)
        kept_keys = [_ai_row_key(it) for it in kept]
        total = to_int(p.get("printedTotal"))
        if total:
            qty_printed = to_int(p.get("printedQty"))
            bare = len(raw) - len(cur)
            undo = bare > 0 and qty_printed > 0 and _rows_qty(raw) == qty_printed and _rows_qty(cur) != qty_printed
            groups.append({"items": raw if undo else cur, "total": total, "qtyPrinted": qty_printed, "duplicateKept": undo})
            dropped += 0 if undo else bare
            cur, raw, kept_keys = [], [], []
    if cur:
        groups.append({"items": cur, "total": 0, "qtyPrinted": 0})
    kept_notice = any(g.get("duplicateKept") for g in groups)
    res = finalize_groups(groups, known)
    res["items"] = [{**it, "sku": f"AI-{i + 1:03d}"} for i, it in enumerate(res["items"])]
    res["droppedRows"] = dropped
    if dropped:
        res["summary"] += f" · {dropped} baris dobel dari foto yang bertumpuk dibuang otomatis (total tidak dobel)"
    if kept_notice:
        res["summary"] += " · PERIKSA: baris kembar antar foto tidak dibuang karena jumlahnya sudah cocok dengan nota"
    return res
