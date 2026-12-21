"""Pembantu semantik angka/string JavaScript agar port Python berperilaku sama dengan kode asli."""
import math
import re

NAN = float("nan")
_NUM = re.compile(r"^[+-]?(?:[0-9]+\.?[0-9]*|\.[0-9]+)(?:[eE][+-]?[0-9]+)?\Z")


def number(v):
    """Setara Number(v) di JS untuk tipe JSON (None->0, str, bool, int/float)."""
    if v is None:
        return 0
    if isinstance(v, bool):
        return 1 if v else 0
    if isinstance(v, (int, float)):
        return v
    if isinstance(v, str):
        s = v.strip()
        if s == "":
            return 0
        return float(s) if _NUM.match(s) else NAN
    return NAN


def is_finite(n):
    return not (isinstance(n, float) and (math.isnan(n) or math.isinf(n)))


def is_integer(n):
    return is_finite(n) and float(n) == math.floor(n)


def to_int_if_whole(n):
    return int(n) if is_finite(n) and float(n) == math.floor(n) else n


def js_round(x):
    """Math.round: setengah dibulatkan ke atas."""
    return int(math.floor(x + 0.5))


def js_str(v):
    """String(v) untuk string/angka JSON; selain itu ''."""
    if isinstance(v, bool) or v is None:
        return ""
    if isinstance(v, float):
        return str(int(v)) if is_integer(v) else repr(v)
    return str(v) if isinstance(v, (int, str)) else ""


def rp(n):
    n = number(n)
    n = 0 if (not is_finite(n) or n == 0) else n
    n = int(n) if float(n) == math.floor(n) else n
    return "Rp " + f"{n:,}".replace(",", ".")
