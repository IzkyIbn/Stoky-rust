import json, os, re, sys, unittest
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from stoky_worker import core
from stoky_worker.core import handle

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "parity")
G = json.load(open(os.path.join(ROOT, "golden-worker.json"), encoding="utf-8"))
FX = lambda n: open(os.path.join(ROOT, "fixtures", n), encoding="utf-8").read()
IMG = "data:image/jpeg;base64,AAAA"
KEY = {"GEMINI_API_KEY": "k-test", "RETRY_DELAY_MS": 0}
MODELS = {"models": [{"name": f"models/{n}", "supportedGenerationMethods": m} for n, m in [
    ("gemini-embedding-001", ["embedContent"]), ("gemini-nano-banana-3", ["generateContent"]), ("gemini-4-hydrogen", ["generateContent"]),
    ("gemini-3.5-flash-lite", ["generateContent"]), ("gemini-3.9-flash-preview", ["generateContent"]), ("gemini-3.8-flash", ["generateContent"])]]}
GEN = re.compile(r"/models/([^:/?]+):generateContent")
gem = lambda text, **x: {"candidates": [{"content": {"parts": [{"text": text}]}, "finishReason": "STOP", **x}]}


def mock(handler):
    calls = []
    def fetch(url, method, headers, body, timeout):
        if "/models?" in url:
            calls.append({"list": True, "hdr": headers, "url": url})
            return 200, json.dumps(MODELS)
        m = GEN.search(url); b = json.loads(body)
        calls.append({"model": m.group(1), "body": b, "hdr": headers, "url": url})
        st, obj = handler(m.group(1), b, len([c for c in calls if "model" in c]))
        return st, json.dumps(obj)
    return fetch, calls


def post(env, fetch, **b):
    return handle("POST", {}, json.dumps({"imageData": [IMG], **b}).encode(), env, fetch, sleep=lambda s: None)


class T(unittest.TestCase):
    def setUp(self):
        core.reset_cache()

    def test_parity_with_original_worker(self):
        for c in G["read"]:
            fetch, _ = mock(lambda m, b, n, t=c["text"]: (200, gem(t)))
            st, body = post(KEY, fetch)
            self.assertEqual(st, c["status"], c["name"])
            self.assertEqual(body, c["body"], c["name"])

    def test_parity_verify(self):
        c = G["verify"][0]
        fetch, _ = mock(lambda m, b, n: (200, gem(c["text"])))
        units = [{"n": 1, "text": "A15", "brands": "Oppo"}, {"n": 2, "text": "AS1"}, {"n": 3, "text": "X6525"}, {"n": 4, "text": "Zz"}]
        st, body = handle("POST", {}, json.dumps({"action": "verify", "units": units}).encode(), KEY, fetch, sleep=lambda s: None)
        body["version"] = c["body"]["version"]
        self.assertEqual((st, body), (c["status"], c["body"]))

    def test_get_ranks_models(self):
        fetch, calls = mock(lambda *a: (200, {}))
        st, j = handle("GET", {}, b"", KEY, fetch)
        self.assertTrue(j["ready"])
        self.assertEqual(j["gemini"]["models"], ["gemini-3.8-flash", "gemini-3.9-flash-preview", "gemini-3.5-flash-lite", "gemini-4-hydrogen"])
        self.assertEqual(calls[0]["hdr"]["x-goog-api-key"], "k-test")

    def test_request_shape(self):
        fetch, calls = mock(lambda *a: (200, gem(FX("ai-C.txt"))))
        st, j = post(KEY, fetch)
        g = next(c for c in calls if "model" in c)
        p = g["body"]["contents"][0]["parts"]
        self.assertEqual((g["model"], p[0]["inline_data"]["data"], g["body"]["generationConfig"]["temperature"]), ("gemini-3.8-flash", "AAAA", 0))
        self.assertEqual(g["body"]["generationConfig"]["mediaResolution"], "MEDIA_RESOLUTION_HIGH")
        ph = j["photos"][0]
        self.assertEqual((len(ph["items"]), ph["printedTotal"], ph["printedQty"]), (15, 1404000, 19))
        self.assertEqual((ph["items"][13]["qty"], ph["items"][13]["buy_price"], ph["items"][13]["price_kind"]), (3, 4000, "line"))

    def test_missing_model_falls_through(self):
        fetch, calls = mock(lambda m, b, n: (404, {"error": {"message": "nf"}}) if m == "gemini-3.8-flash" else (200, gem(FX("ai-C.txt"))))
        st, j = post(KEY, fetch)
        self.assertEqual((j["photos"][0]["model"], len([c for c in calls if "model" in c])), ("gemini-3.9-flash-preview", 2))

    def test_bad_key_stops(self):
        fetch, calls = mock(lambda *a: (400, {"error": {"message": "API key not valid. Please pass a valid API key."}}))
        st, j = post(KEY, fetch)
        self.assertEqual(st, 502); self.assertIn("Kunci Gemini", j["error"]); self.assertEqual(len([c for c in calls if "model" in c]), 1)

    def test_quota_all_models(self):
        fetch, calls = mock(lambda *a: (429, {"error": {"message": "quota"}}))
        st, j = post(KEY, fetch)
        self.assertEqual(st, 502); self.assertIn("Kuota gratis", j["error"]); self.assertEqual(len([c for c in calls if "model" in c]), 4)

    def test_media_resolution_rejected_retries_without(self):
        fetch, calls = mock(lambda m, b, n: (400, {"error": {"message": "Unknown name mediaResolution"}}) if "mediaResolution" in b["generationConfig"] else (200, gem(FX("ai-C.txt"))))
        st, j = post(KEY, fetch)
        g = [c for c in calls if "model" in c]
        self.assertTrue(j["ok"]); self.assertEqual(len(g), 2); self.assertNotIn("mediaResolution", g[1]["body"]["generationConfig"])

    def test_overload_retries_once(self):
        fetch, calls = mock(lambda m, b, n: (503, {"error": {"message": "o"}}) if n == 1 else (200, gem(FX("ai-C.txt"))))
        st, j = post(KEY, fetch)
        g = [c for c in calls if "model" in c]
        self.assertTrue(j["ok"]); self.assertEqual(g[0]["model"], g[1]["model"])

    def test_thought_parts_and_fences_ignored(self):
        body = {"candidates": [{"content": {"parts": [{"text": "pikir", "thought": True}, {"text": "```\nROW|1|1||5000|LCD+TS A15 BLACK MEETOO\nROW|2\n```"}]}, "finishReason": "MAX_TOKENS"}]}
        fetch, _ = mock(lambda *a: (200, body))
        st, j = post(KEY, fetch)
        self.assertEqual(len(j["items"]), 1); self.assertTrue(any("dibuang" in w for w in j["warnings"])); self.assertTrue(any("terpotong" in w for w in j["warnings"]))

    def test_guards(self):
        fetch, _ = mock(lambda *a: (200, gem("x")))
        self.assertEqual(handle("POST", {}, b"{}", {}, fetch)[0], 500)
        self.assertEqual(handle("POST", {}, b"bukan json", KEY, fetch)[0], 400)
        self.assertEqual(handle("GET", {}, b"", {**KEY, "APP_TOKEN": "t"}, fetch)[0], 401)
        self.assertEqual(handle("GET", {"x-app-token": "t"}, b"", {**KEY, "APP_TOKEN": "t"}, fetch)[0], 200)
        self.assertEqual(handle("PUT", {}, b"", KEY, fetch)[0], 405)
        self.assertEqual(post(KEY, fetch, imageData=["bukan-data-url"])[0], 400)
        boom = lambda *a: (_ for _ in ()).throw(RuntimeError("meledak"))
        st, j = handle("POST", {}, json.dumps({"imageData": [IMG]}).encode(), {"GEMINI_API_KEY": "k", "GEMINI_MODEL": "m"}, boom)
        self.assertEqual(st, 502)


if __name__ == "__main__":
    unittest.main(verbosity=2)
