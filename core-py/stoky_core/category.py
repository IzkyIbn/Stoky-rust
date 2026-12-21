import re
from .config import CATS, rx

_OUTER = rx(r"tombol\s*luar|outer\s*button|external\s*button", re.I)
_BOARD = rx(r"papan\s*cas|papan\s*charger|\bpcb\b|charging\s*board|sub\s*board|konektor\s*cas|flex(ible)?\s*(papan\s*)?cas|cas\s*flex(ible)?", re.I)
_FLEX = rx(r"fleksibel|flexible|\bflex\b", re.I)
_LCD = rx(r"lcd|display|touchscreen|incell|oled", re.I)
_BAT = rx(r"baterai|battery|\bbat\b", re.I)
_ACC = rx(r"case|tempered|glass|charger|kabel|earphone|speaker|kamera|aksesoris", re.I)


def detect_category(raw_category, name):
    source = f"{raw_category or ''} {name or ''}".lower()
    nm = name or ""
    if _OUTER.search(nm):
        return "Tombol Luar"
    if _BOARD.search(source) and not _OUTER.search(source):
        return "Papan Cas"
    if _OUTER.search(source):
        return "Tombol Luar"
    if _FLEX.search(source):
        return "Fleksibel"
    if _LCD.search(source):
        return "LCD"
    if _BAT.search(source):
        return "Baterai"
    if _ACC.search(source):
        return "Aksesoris"
    normalized = str(raw_category or "").strip().lower()
    for c in CATS:
        if c.lower() == normalized:
            return c
    return "Lainnya"
