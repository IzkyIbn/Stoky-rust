import re
from .config import rx


class CsvError(ValueError):
    pass


def parse_csv_rows(text, delimiter):
    src = ("" if text is None else str(text))
    if src.startswith("\ufeff"):
        src = src[1:]
    rows, row, value, quoted = [], [], "", False
    i, n = 0, len(src)
    while i < n:
        ch = src[i]
        if quoted:
            if ch == '"' and i + 1 < n and src[i + 1] == '"':
                value += '"'
                i += 1
            elif ch == '"':
                quoted = False
            else:
                value += ch
            i += 1
            continue
        if ch == '"' and value.strip() == "":
            value = ""
            quoted = True
            i += 1
            continue
        if ch == delimiter:
            row.append(value.strip())
            value = ""
            i += 1
            continue
        if ch == "\n" or ch == "\r":
            row.append(value.strip())
            value = ""
            if any(c.strip() != "" for c in row):
                rows.append(row)
            row = []
            if ch == "\r" and i + 1 < n and src[i + 1] == "\n":
                i += 1
            i += 1
            continue
        value += ch
        i += 1
    if quoted:
        raise CsvError("CSV tidak valid: tanda kutip belum ditutup.")
    row.append(value.strip())
    if any(c.strip() != "" for c in row):
        rows.append(row)
    return rows


def detect_csv_delimiter(text):
    best, best_cols = ",", 0
    for d in (",", ";", "\t"):
        try:
            rows = parse_csv_rows(text, d)
            cols = len(rows[0]) if rows else 0
            if cols > best_cols:
                best, best_cols = d, cols
        except CsvError:
            pass
    return best


def serialize_csv(rows, delimiter=";"):
    def cell(v):
        s = "" if v is None else str(v)
        return '"' + s.replace('"', '""') + '"'
    return "\r\n".join(delimiter.join(cell(v) for v in row) for row in rows)


_BAD = rx(r'[<>:"/\\|?*\u0000-\u001F\u007F]')
_RESERVED = rx(r"^(?:con|prn|aux|nul|com[1-9]|lpt[1-9])\Z", re.I)


def sanitize_csv_filename(name):
    base = ("" if name is None else str(name)).strip()
    base = re.sub(r"\.csv\Z", "", base, flags=re.I)
    base = _BAD.sub("-", base)
    base = re.sub(r"\s+", "-", base)
    base = re.sub(r"-+", "-", base)
    base = re.sub(r"^\.+|[. -]+\Z", "", base)
    base = base[:96]
    base = re.sub(r"[. -]+\Z", "", base)
    if not base:
        return ""
    if _RESERVED.match(base):
        base = "stok-" + base
    return base + ".csv"


def build_stock_csv_template():
    return serialize_csv([
        ["SKU", "Nama", "Kategori", "Merek HP", "Merek Part", "Stok", "Menipis ≤", "Aman ≥", "Modal", "Jual"],
        [""] * 10,
    ], ",") + "\r\n"
