"""Kebijakan SKU (port dari sku-utils.js)."""
import re

_PREVIEW = re.compile(r"(?:OCR|AI|NOTA|FOTO|CSV)-[0-9]+", re.I)
_SERIES = re.compile(r"SKU-([0-9]+)", re.I)


def sku_key(v):
    return ("" if v is None else str(v)).strip().upper()


def is_preview_sku(v):
    return bool(_PREVIEW.fullmatch(str(v or "").strip()))


def sku_taken(skus, value):
    k = sku_key(value)
    return bool(k) and any(sku_key(s) == k for s in skus)


def next_sku(skus):
    used = {sku_key(s) for s in skus}
    matches = (_SERIES.fullmatch(str(s or "").strip()) for s in skus)
    cursor = max((int(m.group(1)) for m in matches if m), default=0)
    while True:
        cursor += 1
        candidate = f"SKU-{cursor:03d}"
        if candidate not in used:
            return candidate
