#!/usr/bin/env python3
"""Stoky tools (Python): validasi backup/CSV dan analisis teks nota dari baris perintah.
Memakai paket stoky_core (port terverifikasi dari kode JS asli).

  python tools/stoky_tools.py backup  backup-toko.json
  python tools/stoky_tools.py csv     stok.csv
  python tools/stoky_tools.py receipt nota-ocr.txt [--known stok.json]
"""
import argparse, json, os, sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "core-py"))
from stoky_core import (BackupError, CsvError, analyze_receipt_text, detect_csv_delimiter, parse_backup_text,  # noqa: E402
                        parse_csv_rows, status_of)


def read(path):
    with open(path, encoding="utf-8-sig") as f:
        return f.read()


def cmd_backup(a):
    try:
        r = parse_backup_text(read(a.file), {"low": 3, "safe": 6})
    except BackupError as e:
        print(f"GAGAL: {e}")
        return 1
    st = {}
    for it in r["items"]:
        s = status_of(it, r["stockSettings"] or {"low": 3, "safe": 6})
        st[s] = st.get(s, 0) + 1
    print(f"OK: {len(r['items'])} barang, {r['skipped']} dilewati, toko='{r['storeName']}', status={st}")
    if r["newerSchema"]:
        print("PERINGATAN: backup dari versi aplikasi yang lebih baru.")
    return 0


def cmd_csv(a):
    text = read(a.file)
    try:
        d = detect_csv_delimiter(text)
        rows = parse_csv_rows(text, d)
    except CsvError as e:
        print(f"GAGAL: {e}")
        return 1
    print(f"OK: pemisah={d!r}, {len(rows)} baris, {len(rows[0]) if rows else 0} kolom")
    return 0


def cmd_receipt(a):
    known = json.load(open(a.known, encoding="utf-8")) if a.known else []
    r = analyze_receipt_text(read(a.file), known)
    print(r["summary"])
    for i, it in enumerate(r["items"], 1):
        print(f"{i:>2}. {it['qty']}x Rp{it['buy_price']:,} {it['name'][:70]}" + (f"  [{it['flag']}]" if it["flag"] else ""))
    return 0


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    for name, fn in (("backup", cmd_backup), ("csv", cmd_csv), ("receipt", cmd_receipt)):
        s = sub.add_parser(name)
        s.add_argument("file")
        if name == "receipt":
            s.add_argument("--known")
        s.set_defaults(fn=fn)
    a = p.parse_args(argv)
    return a.fn(a)


if __name__ == "__main__":
    sys.exit(main())
