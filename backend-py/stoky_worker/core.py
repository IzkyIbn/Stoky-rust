"""Worker AI Stoky (port dari worker.js v10, Cloudflare) ke Python murni (hanya pustaka standar).
Pembaca nota: Google Gemini lewat API resmi. Selalu membalas JSON valid, termasuk saat error.
Cadangan Workers AI (Llama) tidak dibawa: itu fitur khusus Cloudflare. Gunakan model Gemini berikutnya sebagai cadangan.
"""
import json
import re
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from email.utils import parsedate_to_datetime

from . import keys as K

VERSION = "10-py"
CORS = {"Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers": "Content-Type, X-App-Token"}
GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta"
GEMINI_LAST_RESORT = ["gemini-3.8-flash", "gemini-3.5-flash-lite"]
MAX_IMAGES, MAX_NAME, MAX_MODELS_TRIED, GEMINI_TIMEOUT_S = 10, 1000, 4, 70
VERIFY_MAX_UNITS, VERIFY_MAX_TEXT, VERIFY_MAX_BRANDS = 80, 40, 60
A = re.A


def num(v):
    s = ("" if v is None else str(v)).strip()
    s = re.sub(r"^[^0-9]+", "", s, flags=A)
    if re.match(r"^\d{1,3}(?:\.\d{3})*,\d{1,2}\Z", s, A):
        s = re.sub(r",\d{1,2}\Z", "", s, flags=A)
    d = re.sub(r"[^0-9]", "", s)
    return int(d) if d else 0


def clip(s, n):
    return ("" if not s else str(s))[:n]


def sane_qty(q):
    return 1 <= q <= 99


READ_PROMPT = """Kamu membaca FOTO/SCREENSHOT nota pembelian sparepart HP. Salin setiap baris barang PERSIS seperti tercetak di gambar, huruf demi huruf.

ATURAN:
- Nama barang sangat panjang (daftar tipe HP dipisah "/"). Salin LENGKAP dari awal sampai akhir, termasuk mutu (BLACK MEETOO / BLACK ORI SUPER / BLACK OG SUPER / BLACK UNIVERSAL ...) dan kode pemasok di belakangnya (contoh /42949 atau /28953/42767) bila ada.
- Nama sering tampil di beberapa baris visual: gabungkan menjadi SATU baris dengan spasi.
- Salin dari GAMBAR, bukan dari ingatan: jangan meringkas, menambah, merapikan, atau mengganti tipe HP. Jika sebuah karakter tidak jelas, tulis yang paling mirip dengan yang terlihat.
- Jangan masukkan nomor urut, qty, atau harga ke dalam nama.
- qty = jumlah unit (kolom Qty, atau tulisan x1 / x3), bilangan bulat kecil, BUKAN nomor urut.
- harga_satuan = angka di kolom "Harga Satuan" bila ada kolom itu; jika tidak ada kolom itu, tulis 0.
- subtotal = angka total untuk baris itu (kolom "Subtotal", atau satu-satunya harga di baris format daftar "... x3 Rp 12.000").
- Semua angka rupiah ditulis bulat tanpa titik, koma, atau "Rp" (120.000 menjadi 120000). Jangan menghitung sendiri.
- Jangan membuat baris untuk header, nomor halaman, atau baris Total.

FORMAT BALASAN (hanya baris, tanpa JSON, tanpa markdown, tanpa penjelasan), satu baris per barang:
ROW|nomor|qty|harga_satuan|subtotal|nama lengkap barang
Setelah semua baris barang, jika tercetak di foto:
TOTAL|angka pada baris "Total" nota
QTY|angka pada "Total Kuantitas"
Jika foto tidak memuat baris barang sama sekali, balas satu kata: NONE"""

_TOTAL = re.compile(r"^TOTAL\s*\|\s*([0-9.,\sRp]+)\Z", re.I | A)
_QTY = re.compile(r"^QTY\s*\|\s*([0-9]{1,4})\s*\Z", re.I | A)
_ROW = re.compile(r"^ROW\s*\|\s*([0-9]{0,3})\s*\|\s*([0-9]{1,3})\s*\|\s*([0-9.,Rp\s]*)\|\s*([0-9.,Rp\s]*)\|\s*(.+)\Z", re.I | A)


def parse_read(text):
    rows, total, qty, dropped = [], 0, 0, 0
    for raw in re.split(r"\r?\n", re.sub(r"```[a-z]*", "", str(text or ""), flags=re.I)):
        line = re.sub(r"^[-*•]\s+", "", raw.strip())
        if not line or re.match(r"^NONE\Z", line, re.I):
            continue
        m = _TOTAL.match(line)
        if m:
            total = num(m.group(1)) or total
            continue
        m = _QTY.match(line)
        if m:
            qty = int(m.group(1)) or qty
            continue
        m = _ROW.match(line)
        if m:
            name = clip(re.sub(r"\s+", " ", m.group(5), flags=A).strip(), MAX_NAME)
            if len(name) < 6:
                dropped += 1
                continue
            rows.append({"no": int(m.group(1) or 0), "qty": int(m.group(2)), "unit": num(m.group(3)), "total": num(m.group(4)), "name": name})
            continue
        if re.match(r"^ROW\b", line, re.I | A):
            dropped += 1
    return {"rows": rows, "total": total, "qty": qty, "dropped": dropped}


def finalize_row(r):
    qty = r["qty"] if sane_qty(r["qty"]) else 1
    unit, total = r["unit"], r["total"]
    if unit and total:
        kind, verified = "table", unit * qty == total
    elif total:
        kind, verified = "line", total % qty == 0
        unit = total // qty if verified else total
    elif unit:
        kind, verified, total = "unit", False, unit * qty
    else:
        kind, verified = "unit", False
    return {"no": r["no"], "name": r["name"], "category": "", "phone_brand": "", "part_brand": "", "qty": qty,
            "buy_price": unit, "sell_price": 0, "line_total": total, "verified": verified, "price_kind": kind, "name_unsure": False}


class GeminiError(Exception):
    def __init__(self, message, kind, status=0):
        super().__init__(message)
        self.message, self.kind, self.status = message, kind, status
        self.retry_after = 0.0       # detik; 0 = Google tidak menyebut


def classify(status, body):
    t = str(body or "")
    if status == 400 and re.search(r"API[_ ]KEY[_ ]INVALID|API key not valid|key expired", t, re.I):
        return "key"
    if status in (401, 403):
        return "other" if re.search(r"not (?:available|supported)|location|region", t, re.I) else "key"
    if status == 404:
        return "missing"
    if status == 429:
        return "quota"
    if status in (500, 502, 503, 504):
        return "overload"
    if status == 400:
        return "bad"
    return "other"


def api_message(body):
    try:
        j = json.loads(body)
        return clip((j.get("error") or {}).get("message") or body, 220) if isinstance(j, dict) else clip(body, 220)
    except ValueError:
        return clip(body, 220)


def retry_after_s(value):
    raw = str(value or "").strip()
    if not raw:
        return 0.0
    try:
        secs = float(raw)
    except ValueError:
        try:
            secs = parsedate_to_datetime(raw).timestamp() - time.time()
        except (TypeError, ValueError):
            return 0.0
    return min(secs, K.COOLDOWN_MAX_S) if secs > 0 else 0.0


def gemini_fetch(env, fetch, key, path, method="GET", body=None, tally=None):
    if tally and not tally.take():
        raise GeminiError(f"Batas {tally.max} panggilan AI per permintaan tercapai.", "budget")
    headers = {"x-goog-api-key": key["value"]}
    if body is not None:
        headers["Content-Type"] = "application/json"
    try:
        status, text, *extra = fetch(GEMINI_BASE + path, method, headers, body, GEMINI_TIMEOUT_S)
    except TimeoutError:
        raise GeminiError("Gemini terlalu lama membalas.", "net")
    except Exception as e:  # noqa: BLE001 - jaringan apa pun -> pesan jelas
        raise GeminiError(f"Tidak dapat menghubungi Gemini: {clip(str(e), 120)}", "net")
    if not 200 <= status < 300:
        err = GeminiError(f"Gemini HTTP {status}: {api_message(text)}", classify(status, text), status)
        heads = {k.lower(): v for k, v in (extra[0] if extra else {}).items()}
        err.retry_after = retry_after_s(heads.get("retry-after"))
        raise err
    try:
        return json.loads(text)
    except ValueError:
        raise GeminiError("Balasan Gemini bukan JSON.", "other", status)


EXCLUDED_MODEL = re.compile(r"(image|tts|audio|live|embed|transcribe|nano|banana|robotics|computer|research|veo|imagen|aqa|learnlm|gemma)", re.I)


def rank_models(models):
    def rank(n):
        return 2 if re.search(r"flash[-_]?lite", n, re.I) else 3 if re.search(r"flash", n, re.I) else 1

    def ver(n):
        m = re.match(r"^gemini-(\d+(?:\.\d+)?)", n)
        return float(m.group(1)) if m else 0

    def preview(n):
        return 1 if re.search(r"preview|exp|latest", n, re.I) else 0

    names = []
    for m in models or []:
        methods = m.get("supportedGenerationMethods")
        if isinstance(methods, list) and "generateContent" in methods:
            n = re.sub(r"^models/", "", str(m.get("name") or ""))
            if re.match(r"^gemini-", n, re.I) and not EXCLUDED_MODEL.search(n):
                names.append(n)
    # urutan JS: rank desc, preview asc, ver desc, nama (localeCompare) asc
    return sorted(names, key=lambda n: (-rank(n), preview(n), -ver(n), n.lower(), n))


def list_gemini_models(env, fetch, key, tally=None):
    allm, token = [], ""
    for _ in range(6):
        from urllib.parse import quote
        j = gemini_fetch(env, fetch, key, "/models?pageSize=200" + (f"&pageToken={quote(token, safe='')}" if token else ""), tally=tally)
        allm.extend(j.get("models") if isinstance(j.get("models"), list) else [])
        token = j.get("nextPageToken") or ""
        if not token:
            break
    return allm


_cache = {"at": 0.0, "key": "", "names": []}
_lock = threading.Lock()


def forced_models(env):
    return [s for s in (re.sub(r"^models/", "", x.strip()) for x in str(env.get("GEMINI_MODEL") or "").split(",")) if s]


def pick_models(env, fetch, key, tally=None):
    forced = forced_models(env)
    if forced:
        return forced
    with _lock:
        if _cache["names"] and _cache["key"] == key["value"] and time.time() - _cache["at"] < 3600:
            return list(_cache["names"])
    try:
        names = rank_models(list_gemini_models(env, fetch, key, tally))
        if names:
            with _lock:
                _cache.update(at=time.time(), key=key["value"], names=names)
            return names
    except GeminiError as e:
        if e.kind in ("key", "quota"):
            raise
    return list(GEMINI_LAST_RESORT)


def resolve_models(env, fetch, keys, warnings, tally):
    if forced_models(env):
        return forced_models(env)
    last = None
    for key in K.candidates(keys, 0)[1][:K.MAX_KEY_ROTATIONS]:
        try:
            return pick_models(env, fetch, key, tally)
        except GeminiError as e:
            last = e
            secs = K.cool(key, e, env)
            if secs > 0 and len(keys) > 1:
                why = "kuota habis" if e.kind == "quota" else "ditolak Google"
                warnings.append(f"{key['label']} tidak bisa memakai Gemini ({why}); cooldown {max(1, round(secs))} detik.")
    raise last or GeminiError("Tidak ada kunci Gemini yang bisa dipakai.", "key")


def with_key_rotation(ctx, env, label, warnings, attempt):
    """attempt(key, model) -> hasil. Gagal semua: melempar GeminiError terakhir."""
    order, cands = K.candidates(ctx["keys"], ctx["lease"])
    ctx["lease"] += 1
    if not order and cands and len(ctx["keys"]) > 1:
        warnings.append(f"{label}: semua kunci ({len(ctx['keys'])}) sedang cooldown; {cands[0]['label']} tetap dicoba (bebas ~{int(K.cooling_left(cands[0])) + 1} detik lagi).")
    multi, last = len(order) > 1, None
    for key in cands[:K.MAX_KEY_ROTATIONS]:
        if order and K.is_cooling(key):
            continue                 # baru kena cooldown dari foto lain
        for model in ctx["models"]:
            if ctx["tally"].n >= ctx["tally"].max:
                warnings.append(f"{label}: batas {ctx['tally'].max} panggilan AI per permintaan tercapai.")
                raise last or GeminiError("Batas panggilan AI tercapai.", "budget")
            try:
                return attempt(key, model)
            except GeminiError as e:
                last = e
                if e.kind == "budget":
                    raise
                if e.kind == "key" or (e.kind == "quota" and multi):
                    secs = K.cool(key, e, env)
                    if secs > 0:
                        why = "kena batas kuota" if e.kind == "quota" else "ditolak Google"
                        warnings.append(f"{label}: {key['label']} {why}; cooldown {max(1, round(secs))} detik.")
                    break
    raise last or GeminiError("Tidak ada model Gemini yang bisa dipakai.", "missing")


def reset_cache():
    with _lock:
        _cache.update(at=0.0, key="", names=[])


def data_url_parts(url):
    m = re.match(r"^data:image/(png|jpeg|jpg|webp);base64,([A-Za-z0-9+/=\s]+)\Z", str(url or ""), re.I | A)
    if not m:
        raise GeminiError("Data foto tidak valid.", "bad")
    kind = m.group(1).lower()
    return "image/" + ("jpeg" if kind == "jpg" else kind), re.sub(r"\s+", "", m.group(2), flags=A)


def _retry_delay(env):
    try:
        return float(env.get("RETRY_DELAY_MS", 1500)) / 1000.0
    except (TypeError, ValueError):
        return 1.5


def _run_with_retry(env, fetch, key, model, body_fn, flag, sleep, tally):
    attempt = 0
    while True:
        try:
            return gemini_fetch(env, fetch, key, f"/models/{model}:generateContent", "POST", body_fn(flag), tally)
        except GeminiError as e:
            if e.kind == "overload" and attempt == 0:
                attempt += 1
                sleep(_retry_delay(env))
                continue
            raise


def _extract_text(j):
    cand = ((j or {}).get("candidates") or [None])[0] or {}
    parts = (cand.get("content") or {}).get("parts") or []
    text = "\n".join(p["text"] for p in parts if isinstance(p.get("text"), str) and not p.get("thought")).strip()
    return cand, text


def _no_text(j, cand):
    fb = (j or {}).get("promptFeedback") or {}
    why = (f"diblokir ({fb['blockReason']})" if fb.get("blockReason") else
           f"berhenti: {cand['finishReason']}" if cand.get("finishReason") else "balasan kosong")
    return GeminiError(f"Gemini tidak memberi teks ({why}).", "other")


def gemini_generate(env, fetch, key, model, image_data, prompt, sleep=time.sleep, tally=None):
    mime, data = data_url_parts(image_data)

    def body(with_res):
        cfg = {"temperature": 0, "maxOutputTokens": 8192}
        if with_res:
            cfg["mediaResolution"] = "MEDIA_RESOLUTION_HIGH"
        return json.dumps({"contents": [{"role": "user", "parts": [{"inline_data": {"mime_type": mime, "data": data}}, {"text": prompt}]}],
                           "generationConfig": cfg})

    try:
        j = _run_with_retry(env, fetch, key, model, body, True, sleep, tally)
    except GeminiError as e:
        if e.kind != "bad":
            raise
        j = _run_with_retry(env, fetch, key, model, body, False, sleep, tally)
    cand, text = _extract_text(j)
    if not text:
        raise _no_text(j, cand)
    return text, cand.get("finishReason") or ""


def read_photo_with_gemini(ctx, env, fetch, image_data, label, warnings, sleep=time.sleep):
    def attempt(key, model):
        text, finish = gemini_generate(env, fetch, key, model, image_data, READ_PROMPT, sleep, ctx["tally"])
        p = parse_read(text)
        if not p["rows"] and not re.match(r"^\s*NONE\s*\Z", text, re.I):
            raise GeminiError(f"{model} membalas dengan format yang tidak dikenali.", "other")
        if p["dropped"]:
            warnings.append(f"{label}: {p['dropped']} baris balasan AI rusak dan dibuang.")
        if re.search(r"MAX_TOKENS", finish, re.I):
            warnings.append(f"{label}: balasan AI terpotong; baris terakhir mungkin hilang.")
        return {"source": "gemini", "model": model, "key": key["label"], "printedTotal": p["total"], "printedQty": p["qty"],
                "items": [finalize_row(r) for r in p["rows"]]}

    return with_key_rotation(ctx, env, label, warnings, attempt)


# ------------------------------------------------------------------ verifikasi tipe HP (v8)
def verify_prompt(units):
    lst = "\n".join(f"{u['n']}|{u['brands']}|{u['text']}" for u in units)
    return ('Kamu memeriksa daftar tipe HP yang dibaca dari nota sparepart. Teks hasil baca bisa salah huruf atau angka (contoh salah baca: "AS1" seharusnya "A51", "Y2O" seharusnya "Y20", "SG" seharusnya "5G").\n'
            'Setiap baris berformat: nomor|merek yang tampil pada nama di nota|tipe. Satu nama di nota memuat beberapa merek dan tidak setiap tipe diberi penanda mereknya, jadi tipe boleh milik salah satu merek itu atau merek HP/tablet lain. Kode model pabrik yang resmi (mis. Infinix X6525, Tecno KL8H) juga dianggap ada.\n'
            'Gunakan pencarian Google bila perlu untuk memastikan tipe itu benar-benar pernah dirilis.\n\n'
            'Jawab satu baris per nomor, tanpa penjelasan, tanpa markdown:\n'
            'nomor|YA              (tipe itu benar-benar ada)\n'
            'nomor|TIDAK|usulan    (tipe itu tidak ada; usulan = tulisan yang benar bila kamu yakin, jika tidak yakin tulis -)\n'
            'nomor|RAGU            (tidak bisa memastikan; pakai ini untuk kode pabrik atau tipe langka yang tidak bisa kamu pastikan, JANGAN menjawab TIDAK untuk itu)\n\n'
            f'DAFTAR:\n{lst}')


_VERIFY = re.compile(r"^([0-9]{1,3})\s*\|\s*(YA|TIDAK|RAGU)\b\s*(?:\|\s*(.*))?\Z", re.I | A)


def parse_verify(text, valid):
    out, dropped = {}, 0
    for raw in re.split(r"\r?\n", re.sub(r"```[a-z]*", "", str(text or ""), flags=re.I)):
        line = re.sub(r"^[-*•]\s+", "", raw.strip())
        if not line:
            continue
        m = _VERIFY.match(line)
        if not m:
            dropped += 1
            continue
        n = int(m.group(1))
        if n not in valid:
            dropped += 1
            continue
        v = m.group(2).upper()
        fix = clip(re.sub(r"\s+", " ", m.group(3) or "", flags=A).strip(), VERIFY_MAX_TEXT)
        verdict = "ok" if v == "YA" else "no" if v == "TIDAK" else "unsure"
        prev = out.get(n)
        if prev and prev["verdict"] != verdict:
            out[n] = {"n": n, "verdict": "unsure", "fix": ""}
            dropped += 1
            continue
        out[n] = {"n": n, "verdict": verdict, "fix": fix if v == "TIDAK" and fix != "-" else ""}
    return {"results": list(out.values()), "dropped": dropped}


def gemini_ask(env, fetch, key, model, prompt, search, sleep=time.sleep, tally=None):
    def body(with_search):
        d = {"contents": [{"role": "user", "parts": [{"text": prompt}]}],
             "generationConfig": {"temperature": 1 if with_search else 0, "maxOutputTokens": 4096}}
        if with_search:
            d["tools"] = [{"googleSearch": {}}]
        return json.dumps(d)

    used = False
    if search:
        try:
            j = _run_with_retry(env, fetch, key, model, body, True, sleep, tally)
            used = True
        except GeminiError as e:
            if e.kind in ("bad", "quota"):
                j = _run_with_retry(env, fetch, key, model, body, False, sleep, tally)
            else:
                raise
    else:
        j = _run_with_retry(env, fetch, key, model, body, False, sleep, tally)
    cand, text = _extract_text(j)
    if not text:
        raise _no_text(j, cand)
    gm = cand.get("groundingMetadata")
    grounded = bool(used and gm and (len(gm.get("webSearchQueries") or []) > 0 or len(gm.get("groundingChunks") or []) > 0))
    return text, grounded, cand.get("finishReason") or ""


def gemmsg(e):
    if isinstance(e, GeminiError):
        pre = ("Kunci Gemini ditolak Google. Periksa GEMINI_API_KEY1, GEMINI_API_KEY2, ... (kunci baru bisa dibuat di aistudio.google.com). " if e.kind == "key" else
               "Kuota gratis Gemini sedang habis (per menit atau per hari). Tunggu beberapa menit atau coba lagi besok. " if e.kind == "quota" else "")
        return pre + e.message
    return str(e)


def _squash(v, n):
    return clip(re.sub(r"\s+", " ", re.sub(r"[\r\n|]+", " ", str(v or ""), flags=A), flags=A).strip(), n)


def handle_verify(body, env, fetch, sleep=time.sleep):
    keys = K.collect(env)
    if not keys:
        return 503, {"ok": False, "error": "Verifikasi tipe HP butuh Gemini: set GEMINI_API_KEY di server."}
    raw = body.get("units") if isinstance(body.get("units"), list) else []
    if not raw or len(raw) > VERIFY_MAX_UNITS:
        return 400, {"ok": False, "error": f"Jumlah tipe untuk diperiksa harus 1 sampai {VERIFY_MAX_UNITS}."}
    units, valid = [], set()
    for u in raw:
        u = u if isinstance(u, dict) else {}
        try:
            n = int(u.get("n")) if float(u.get("n")) == int(u.get("n")) else 0
        except (TypeError, ValueError):
            n = 0
        text = _squash(u.get("text"), VERIFY_MAX_TEXT)
        if n < 1 or n > 999 or not text or n in valid:
            continue
        valid.add(n)
        units.append({"n": n, "brands": _squash(u.get("brands"), VERIFY_MAX_BRANDS) or "-", "text": text})
    if not units:
        return 400, {"ok": False, "error": "Tidak ada tipe yang valid untuk diperiksa."}
    warnings, tally = [], K.Tally()
    try:
        ctx = {"keys": keys, "models": resolve_models(env, fetch, keys, warnings, tally)[:MAX_MODELS_TRIED], "tally": tally, "lease": K.lease(keys)}

        def attempt(key, model):
            text, grounded, finish = gemini_ask(env, fetch, key, model, verify_prompt(units), True, sleep, tally)
            p = parse_verify(text, valid)
            if not p["results"]:
                raise GeminiError(f"{model} membalas dengan format yang tidak dikenali.", "other")
            if re.search(r"MAX_TOKENS", finish, re.I):
                warnings.append("Balasan AI terpotong; sebagian tipe belum terperiksa.")
            return {"version": VERSION, "model": model, "grounded": grounded, "requested": len(units), "results": p["results"], "dropped": p["dropped"]}

        result = with_key_rotation(ctx, env, "Verifikasi tipe HP", warnings, attempt)
    except GeminiError as e:
        return 502, {"ok": False, "error": clip(gemmsg(e), 300) or "Verifikasi tipe HP gagal.", "warnings": warnings}
    return 200, {"ok": True, **result, "warnings": warnings, "keys": K.summary(keys)}


def dedupe_overlapping_rows(photos):
    """Buang baris kembar dari foto bertumpuk (hanya dibanding foto tepat sebelumnya di nota yang sama)."""
    def row_key(it):
        return (re.sub(r"[^a-z0-9]+", " ", str(it.get("name") or "").lower()).strip(),
                max(1, it.get("qty") or 1), max(0, it.get("buy_price") or 0), max(0, it.get("line_total") or 0))

    dropped, items, prev = [], [], []
    for p in photos:
        budget, mine = {}, []
        for k in prev:
            budget[k] = budget.get(k, 0) + 1
        for it in p["items"]:
            k = row_key(it)
            if budget.get(k, 0) > 0:
                budget[k] -= 1
                dropped.append(it)
                continue
            mine.append(it)
        prev = [] if num(p.get("printedTotal")) > 0 else [row_key(it) for it in mine]
        items.extend(mine)
    return items, dropped


# ------------------------------------------------------------------ permintaan
def handle(method, headers, raw_body, env, fetch, sleep=time.sleep):
    """Mengembalikan (status, dict_json). headers: dict dengan kunci huruf kecil."""
    try:
        return _handle(method, headers, raw_body, env, fetch, sleep)
    except Exception as e:  # noqa: BLE001 - kontrak: selalu JSON
        return 500, {"ok": False, "error": clip(str(e) or "Gagal memproses nota.", 300)}


def _handle(method, headers, raw_body, env, fetch, sleep):
    method = method.upper()
    if method == "OPTIONS":
        return 204, None
    if env.get("APP_TOKEN") and headers.get("x-app-token") != env.get("APP_TOKEN"):
        return 401, {"ok": False, "error": "Token akses server salah atau belum diisi."}
    keys = K.collect(env)
    if method == "GET":
        out = {"ok": True, "worker": "StokHP", "version": VERSION, "aiBinding": False, "features": ["read", "verify"],
               "gemini": {"configured": bool(keys)}}
        if keys:
            key = K.candidates(keys, 0)[1][0]
            try:
                allm = list_gemini_models(env, fetch, key)
                ranked, forced = rank_models(allm), forced_models(env)
                out["gemini"]["models"] = (forced if forced else ranked)[:MAX_MODELS_TRIED]
                if not forced and ranked:
                    with _lock:
                        _cache.update(at=time.time(), key=key["value"], names=ranked)
                known = {re.sub(r"^models/", "", str(m.get("name") or "")) for m in allm}
                missing = [m for m in forced if m not in known]
                if missing:
                    out["gemini"]["warning"] = f"Model ini tidak ada di daftar kunci Anda: {', '.join(missing)}. Kosongkan GEMINI_MODEL agar dipilih otomatis."
                if not out["gemini"]["models"]:
                    out["gemini"]["error"] = "Tidak ada model Gemini yang mendukung pembacaan gambar untuk kunci ini."
            except GeminiError as e:
                out["gemini"]["error"] = clip(gemmsg(e), 300)
                K.cool(key, e, env)
            out["gemini"]["keys"] = K.summary(keys)
        out["ready"] = bool(out["gemini"]["configured"] and not out["gemini"].get("error"))
        return 200, out
    if method != "POST":
        return 405, {"ok": False, "error": "Gunakan POST dari aplikasi StokHP (atau GET untuk tes)."}
    if not keys:
        return 500, {"ok": False, "error": "Belum ada pembaca AI. Set GEMINI_API_KEY (kunci gratis dari aistudio.google.com), atau GEMINI_API_KEY1, GEMINI_API_KEY2, ..., sebagai variabel lingkungan server."}
    try:
        body = json.loads(raw_body or b"")
    except ValueError:
        return 400, {"ok": False, "error": "Isi permintaan bukan JSON yang valid. Perbarui aplikasi StokHP ke versi terbaru."}
    body = body if isinstance(body, dict) else {}
    if body.get("action") == "verify":
        return handle_verify(body, env, fetch, sleep)
    images = body["imageData"] if isinstance(body.get("imageData"), list) else [body.get("imageData")]
    if not images or len(images) > MAX_IMAGES or not images[0]:
        return 400, {"ok": False, "error": f"Jumlah foto harus 1 sampai {MAX_IMAGES}."}
    for i, im in enumerate(images):
        if not isinstance(im, str) or not re.match(r"^data:image/(png|jpeg|jpg|webp);base64,", im, re.I):
            return 400, {"ok": False, "error": f"Data foto ke-{i + 1} tidak valid."}
    warnings, tally = [], K.Tally()
    ctx = {"keys": keys, "models": [], "tally": tally, "lease": K.lease(keys)}
    try:
        ctx["models"] = resolve_models(env, fetch, keys, warnings, tally)[:MAX_MODELS_TRIED]
    except GeminiError as e:
        warnings.append(gemmsg(e))

    def read_one(i):
        label, local = f"Foto {i + 1}", []
        photo = {"source": "none", "model": "", "printedTotal": 0, "printedQty": 0, "items": []}
        if ctx["models"]:
            try:
                photo = read_photo_with_gemini(ctx, env, fetch, images[i], label, local, sleep)
            except GeminiError as e:
                local.append(f"{label}: {gemmsg(e)}")
        return {"index": i, **photo}, local

    with ThreadPoolExecutor(max_workers=K.parallel_limit(env, keys, len(images))) as pool:
        results = list(pool.map(read_one, range(len(images))))
    photos = [photo for photo, _ in results]
    for _, local in results:
        warnings.extend(local)
    if all(p["source"] == "none" for p in photos):
        state = K.summary(keys)
        note = ""
        if len(keys) > 1:
            cooling = ", ".join(f"{c['label']} cooldown ~{c['retryInSec']} detik" for c in state["cooling"]) or "kunci lain sedang cooldown"
            note = f"Kunci Gemini: {state['ready']} dari {state['total']} siap; {cooling}. "
        return 502, {"ok": False, "error": clip(note + " ".join(warnings), 400) or "Semua foto gagal dibaca.", "warnings": warnings}
    rows = [it for p in photos for it in p["items"]]
    unique, dropped = dedupe_overlapping_rows(photos)
    if dropped:
        qty = lambda rs: sum(max(1, r.get("qty") or 1) for r in rs)
        printed = sum(max(0, num(p.get("printedQty"))) for p in photos)
        if printed > 0 and qty(rows) == printed and qty(unique) != printed:
            warnings.append(f"{len(dropped)} baris kembar antar foto TIDAK dibuang karena jumlahnya sudah cocok dengan jumlah item di nota; periksa foto.")
        else:
            rows = unique
            warnings.append(f"{len(dropped)} baris dobel dari foto yang bertumpuk dibuang otomatis (total tidak dobel).")
    items = [{**it, "sku": f"AI-{n + 1:03d}"} for n, it in enumerate(rows)]
    return 200, {"ok": True, "totalImages": len(images), "totalItems": len(items), "items": items, "photos": photos, "warnings": warnings, "keys": K.summary(keys)}
