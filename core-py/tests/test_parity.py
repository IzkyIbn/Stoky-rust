"""Uji paritas: hasil port Python harus identik dengan kode JavaScript asli (parity/golden.json)."""
import json, math, os, unittest
from stoky_core import *
from stoky_core import jsnum
from stoky_core.sku import next_sku, sku_taken, is_preview_sku
from stoky_core.receipt import dice_sim, stock_name_key, clean_ai_name, snap_receipt_name

G = json.load(open(os.path.join(os.path.dirname(__file__), "..", "..", "parity", "golden.json"), encoding="utf-8"))


def eq(a, b, path="$"):
    if isinstance(a, bool) or isinstance(b, bool):
        assert a is b or a == b, f"{path}: {a!r} != {b!r}"
    elif isinstance(a, (int, float)) and isinstance(b, (int, float)):
        assert math.isclose(a, b, rel_tol=1e-9, abs_tol=1e-9), f"{path}: {a!r} != {b!r}"
    elif isinstance(a, dict) and isinstance(b, dict):
        assert set(a) == set(b), f"{path}: kunci beda {sorted(set(a) ^ set(b))}"
        for k in a:
            eq(a[k], b[k], f"{path}.{k}")
    elif isinstance(a, list) and isinstance(b, list):
        assert len(a) == len(b), f"{path}: panjang {len(a)} != {len(b)}"
        for i, (x, y) in enumerate(zip(a, b)):
            eq(x, y, f"{path}[{i}]")
    else:
        assert a == b, f"{path}: {a!r} != {b!r}"


class Parity(unittest.TestCase):
    def test_csv_parse(self):
        for c in G["csv_parse"]:
            try:
                got = {"ok": parse_csv_rows(c["text"], c["delim"])}
            except CsvError as e:
                got = {"err": str(e)}
            eq(got, {k: c[k] for k in ("ok", "err") if k in c}, repr(c["text"]))

    def test_csv_misc(self):
        for c in G["csv_detect"]:
            self.assertEqual(detect_csv_delimiter(c["text"]), c["ok"], c["text"])
        for c in G["csv_serialize"]:
            self.assertEqual(serialize_csv(c["rows"], c["delim"]), c["ok"])
        for c in G["csv_filename"]:
            self.assertEqual(sanitize_csv_filename(c["name"]), c["ok"], repr(c["name"]))
        self.assertEqual(build_stock_csv_template(), G["csv_template"])

    def test_category_status_rp(self):
        for c in G["category"]:
            self.assertEqual(detect_category(c["cat"], c["name"]), c["ok"], str(c))
        for c in G["status"]:
            self.assertEqual(status_of(c["item"]), c["ok"], str(c))
        for c in G["rp"]:
            self.assertEqual(rp(c["n"]), c["ok"])

    def test_backup(self):
        for c in G["backup"]:
            try:
                got = {"ok": parse_backup_text(c["text"], {"low": 3, "safe": 6})}
                for it in got["ok"]["items"]:
                    if it["id"] not in ("1", "2", "3", "4", "5", "9", "a", "z", "q"):
                        it["id"] = "<generated>"
            except BackupError as e:
                got = {"err": str(e)}
            eq(got, {k: c[k] for k in ("ok", "err") if k in c}, c["text"][:40])
        for c in G["backup_slug"]:
            self.assertEqual(backup_slug(c["s"]), c["ok"])

    def test_helpers(self):
        for c in G["dice"]:
            self.assertAlmostEqual(dice_sim(c["a"], c["b"]), c["ok"], places=12)
        for c in G["name_key"]:
            self.assertEqual(stock_name_key(c["n"]), c["ok"])
        for c in G["ai_clean"]:
            self.assertEqual(clean_ai_name(c["n"]), c["ok"], repr(c["n"]))

    def test_sku(self):
        for c in G["sku_next"]:
            self.assertEqual(next_sku(c["skus"]), c["ok"], str(c))
        for c in G["sku_taken"]:
            self.assertEqual(sku_taken(c["skus"], c["value"]), c["ok"], str(c))
        for c in G["sku_preview"]:
            self.assertEqual(is_preview_sku(c["value"]), c["ok"], str(c))

    def test_receipt_overlap(self):
        for i, c in enumerate(G["receipt_overlap"]):
            eq(analyze_receipt_text(c["text"], []), c["ok"], f"tumpuk{i}")

    def test_receipt_ai_overlap(self):
        for i, c in enumerate(G["receipt_ai_overlap"]):
            eq(analyze_ai_photos(c["photos"], []), c["ok"], f"overlap{i}")

    def test_receipt_ocr(self):
        base = os.path.join(os.path.dirname(__file__), "..", "..", "parity", "fixtures")
        for c in G["receipt_ocr"]:
            known = G["known"] if c["known"] == "known" else []
            got = analyze_receipt_text(open(os.path.join(base, c["fixture"]), encoding="utf-8").read(), known)
            eq(got, c["ok"], c["fixture"] + ":" + c["known"])

    def test_receipt_score(self):
        base = os.path.join(os.path.dirname(__file__), "..", "..", "parity", "fixtures")
        for c in G["receipt_score"]:
            got = score_ocr_candidate(open(os.path.join(base, c["fixture"]), encoding="utf-8").read(), [], 70)
            got.pop("text")
            eq(got, c["ok"], c["fixture"])

    def test_receipt_ai(self):
        for c in G["receipt_ai"]:
            known = G["known"] if c["known"] == "known" else []
            eq(analyze_ai_photos(c["photos"], known), c["ok"], c["fixture"] + ":" + c["known"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
