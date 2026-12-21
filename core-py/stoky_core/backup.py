import json
import re
import time
from . import jsnum
from .jsnum import NAN

BACKUP_SCHEMA = 2
BACKUP_MAX_BYTES = 20 * 1024 * 1024


class BackupError(ValueError):
    pass


def backup_slug(s):
    out = re.sub(r"[^a-z0-9]+", "-", ("" if not s else str(s)).lower())
    out = re.sub(r"^-|-\Z", "", out)
    return out or "toko"


def valid_stock_settings(s):
    return (isinstance(s, dict) and _is_int(s.get("low")) and s["low"] >= 0
            and _is_int(s.get("safe")) and s["safe"] > s["low"])


def _is_int(v):
    return isinstance(v, (int, float)) and not isinstance(v, bool) and jsnum.is_integer(v)


def _text(v, mx):
    if isinstance(v, bool) or not isinstance(v, (str, int, float)):
        return ""
    return jsnum.js_str(v).strip()[:mx]


def _num(v):
    n = jsnum.number(v)
    return n if jsnum.is_finite(n) else 0


def _field_number(raw, key):
    return jsnum.number(raw[key]) if key in raw else NAN


def _base36(n):
    chars = "0123456789abcdefghijklmnopqrstuvwxyz"
    s = ""
    while n:
        n, r = divmod(n, 36)
        s = chars[r] + s
    return s or "0"


def _sku_seq(v):
    m = re.search(r"([0-9]+)\s*\Z", ("" if v is None else jsnum.js_str(v)).strip())
    return int(m.group(1)) if m else 0


def normalize_item(raw, defaults, used, state):
    if not isinstance(raw, dict):
        return None
    name = _text(raw.get("name"), 200)
    if not name:
        return None
    iid = _text(raw.get("id"), 60)
    if not iid or iid in used:
        n = len(used) + 1
        while True:
            iid = f"r{_base36(int(time.time() * 1000))}{n}"
            n += 1
            if iid not in used:
                break
    used.add(iid)
    mn, sf = _field_number(raw, "min_qty"), _field_number(raw, "safe_qty")
    min_qty = int(mn) if _is_int(mn) and mn >= 0 else defaults["low"]
    safe_qty = int(sf) if _is_int(sf) and sf > min_qty else max(defaults["safe"], min_qty + 1)
    brand = _text(raw.get("brand"), 60)
    sku = _text(raw.get("sku"), 60)
    if not sku or sku.upper() in state["used"]:
        while True:
            state["cursor"] += 1
            sku = f"SKU-{state['cursor']:03d}"
            if sku.upper() not in state["used"]:
                break
    state["used"].add(sku.upper())
    state["cursor"] = max(state["cursor"], _sku_seq(sku))
    return {
        "id": iid, "sku": sku, "name": name,
        "category": _text(raw.get("category"), 40) or "Lainnya",
        "phone_brand": _text(raw.get("phone_brand"), 60) or brand, "part_brand": _text(raw.get("part_brand"), 60), "brand": brand,
        "qty": int(max(0, __import__("math").floor(_num(raw.get("qty"))))), "min_qty": min_qty, "safe_qty": safe_qty,
        "buy_price": max(0, _num(raw.get("buy_price"))), "sell_price": max(0, _num(raw.get("sell_price"))),
        "notes": _text(raw.get("notes"), 1000),
    }


def parse_backup_text(text, defaults):
    s = "" if text is None else str(text)
    if s.startswith("\ufeff"):
        s = s[1:]
    try:
        data = json.loads(s)
    except ValueError:
        raise BackupError("File bukan JSON yang valid.")
    lst = data if isinstance(data, list) else (data.get("items") if isinstance(data, dict) else None)
    if not isinstance(lst, list):
        raise BackupError("Format backup tidak dikenali: daftar barang tidak ditemukan.")
    used, items = set(), []
    state = {"cursor": max((_sku_seq(r.get("sku")) for r in lst if isinstance(r, dict)), default=0), "used": set()}
    for r in lst:
        it = normalize_item(r, defaults, used, state)
        if it:
            items.append(it)
    if not items:
        raise BackupError("Tidak ada barang yang valid di file backup." if lst else "File backup tidak berisi barang.")
    meta = data["meta"] if isinstance(data, dict) and isinstance(data.get("meta"), dict) else {}
    settings = ({"low": data["stockSettings"]["low"], "safe": data["stockSettings"]["safe"]}
                if isinstance(data, dict) and valid_stock_settings(data.get("stockSettings")) else None)
    sch = jsnum.number(meta["schema"]) if "schema" in meta else NAN
    return {"items": items, "skipped": len(lst) - len(items), "storeName": _text(meta.get("storeName"), 80),
            "stockSettings": settings, "newerSchema": bool(jsnum.is_finite(sch) and sch > BACKUP_SCHEMA)}
