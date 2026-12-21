import math
from . import jsnum

DEFAULT_SETTINGS = {"low": 3, "safe": 6}


def _get(item, key):
    return item.get(key) if isinstance(item, dict) else None


def threshold_low(item, settings=DEFAULT_SETTINGS):
    v = _get(item, "min_qty")
    n = jsnum.number(settings["low"] if v is None else v)
    n = 0 if (not jsnum.is_finite(n) or n == 0) else n
    return max(0, int(math.floor(n)))


def threshold_safe(item, settings=DEFAULT_SETTINGS):
    v = _get(item, "safe_qty")
    n = jsnum.number(settings["safe"] if v is None else v)
    n = 0 if (not jsnum.is_finite(n) or n == 0) else n
    return max(threshold_low(item, settings) + 1, int(math.floor(n)))


def status_of(item, settings=DEFAULT_SETTINGS):
    q = jsnum.number(_get(item, "qty"))
    q = 0 if not jsnum.is_finite(q) else q
    qty = max(0, q)
    if qty <= 0:
        return "OUT"
    if qty <= threshold_low(item, settings):
        return "LOW"
    if qty < threshold_safe(item, settings):
        return "WATCH"
    return "OK"


STATUS_LABEL = {"OUT": "Habis", "LOW": "Menipis", "WATCH": "Belum aman", "OK": "Aman"}
