"""Worker AI Stoky (port dari worker.js v8, Cloudflare) ke Python murni (hanya pustaka standar).
Pembaca nota: Google Gemini lewat API resmi. Selalu membalas JSON valid, termasuk saat error.
Cadangan Workers AI (Llama) tidak dibawa: itu fitur khusus Cloudflare. Gunakan model Gemini berikutnya sebagai cadangan.
"""
import json
import re
import threading
import time

VERSION = "9-py"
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


def gemini_fetch(env, fetch, path, method="GET", body=None):
    headers = {"x-goog-api-key": env.get("GEMINI_API_KEY", "")}
    if body is not None:
        headers["Content-Type"] = "application/json"
    try:
        status, text = fetch(GEMINI_BASE + path, method, headers, body, GEMINI_TIMEOUT_S)
    except TimeoutError:
        raise GeminiError("Gemini terlalu lama membalas.", "net")
    except Exception as e:  # noqa: BLE001 - jaringan apa pun -> pesan jelas
        raise GeminiError(f"Tidak dapat menghubungi Gemini: {clip(str(e), 120)}", "net")
    if not 200 <= status < 300:
        raise GeminiError(f"Gemini HTTP {status}: {api_message(text)}", classify(status, text), status)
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


def list_gemini_models(env, fetch):
    allm, token = [], ""
    for _ in range(6):
        from urllib.parse import quote
        j = gemini_fetch(env, fetch, "/models?pageSize=200" + (f"&pageToken={quote(token, safe='')}" if token else ""))
        allm.extend(j.get("models") if isinstance(j.get("models"), list) else [])
        token = j.get("nextPageToken") or ""
        if not token:
            break
    return allm


_cache = {"at": 0.0, "key": "", "names": []}
_lock = threading.Lock()


def forced_models(env):
    return [s for s in (re.sub(r"^models/", "", x.strip()) for x in str(env.get("GEMINI_MODEL") or "").split(",")) if s]


def pick_models(env, fetch):
    forced = forced_models(env)
    if forced:
        return forced
    with _lock:
        if _cache["names"] and _cache["key"] == env.get("GEMINI_API_KEY") and time.time() - _cache["at"] < 3600:
            return list(_cache["names"])
    try:
        names = rank_models(list_gemini_models(env, fetch))
        if names:
            with _lock:
                _cache.update(at=time.time(), key=env.get("GEMINI_API_KEY"), names=names)
            return names
    except GeminiError as e:
        if e.kind in ("key", "quota"):
            raise
    return list(GEMINI_LAST_RESORT)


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


def _run_with_retry(env, fetch, model, body_fn, flag, sleep):
    attempt = 0
    while True:
        try:
            return gemini_fetch(env, fetch, f"/models/{model}:generateContent", "POST", body_fn(flag))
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


def gemini_generate(env, fetch, model, image_data, prompt, sleep=time.sleep):
    mime, data = data_url_parts(image_data)

    def body(with_res):
        cfg = {"temperature": 0, "maxOutputTokens": 8192}
        if with_res:
            cfg["mediaResolution"] = "MEDIA_RESOLUTION_HIGH"
        return json.dumps({"contents": [{"role": "user", "parts": [{"inline_data": {"mime_type": mime, "data": data}}, {"text": prompt}]}],
                           "generationConfig": cfg})

    try:
        j = _run_with_retry(env, fetch, model, body, True, sleep)
    except GeminiError as e:
        if e.kind != "bad":
            raise
        j = _run_with_retry(env, fetch, model, body, False, sleep)
    cand, text = _extract_text(j)
    if not text:
        raise _no_text(j, cand)
    return text, cand.get("finishReason") or ""


def read_photo_with_gemini(env, fetch, image_data, label, warnings, sleep=time.sleep):
    models = pick_models(env, fetch)[:MAX_MODELS_TRIED]
    last = None
    for model in models:
        try:
            text, finish = gemini_generate(env, fetch, model, image_data, READ_PROMPT, sleep)
            p = parse_read(text)
            if not p["rows"] and not re.match(r"^\s*NONE\s*\Z", text, re.I):
                last = GeminiError(f"{model} membalas dengan format yang tidak dikenali.", "other")
                continue
            if p["dropped"]:
                warnings.append(f"{label}: {p['dropped']} baris balasan AI rusak dan dibuang.")
            if re.search(r"MAX_TOKENS", finish, re.I):
                warnings.append(f"{label}: balasan AI terpotong; baris terakhir mungkin hilang.")
            return {"source": "gemini", "model": model, "printedTotal": p["total"], "printedQty": p["qty"],
                    "items": [finalize_row(r) for r in p["rows"]]}
        except GeminiError as e:
            last = e
            if e.kind == "key":
                raise
    raise last or GeminiError("Tidak ada model Gemini yang bisa dipakai.", "missing")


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


def gemini_ask(env, fetch, model, prompt, search, sleep=time.sleep):
    def body(with_search):
        d = {"contents": [{"role": "user", "parts": [{"text": prompt}]}],
             "generationConfig": {"temperature": 1 if with_search else 0, "maxOutputTokens": 4096}}
        if with_search:
            d["tools"] = [{"googleSearch": {}}]
        return json.dumps(d)

    used = False
    if search:
        try:
            j = _run_with_retry(env, fetch, model, body, True, sleep)
            used = True
        except GeminiError as e:
            if e.kind in ("bad", "quota"):
                j = _run_with_retry(env, fetch, model, body, False, sleep)
            else:
                raise
    else:
        j = _run_with_retry(env, fetch, model, body, False, sleep)
    cand, text = _extract_text(j)
    if not text:
        raise _no_text(j, cand)
    gm = cand.get("groundingMetadata")
    grounded = bool(used and gm and (len(gm.get("webSearchQueries") or []) > 0 or len(gm.get("groundingChunks") or []) > 0))
    return text, grounded, cand.get("finishReason") or ""


def gemmsg(e):
    if isinstance(e, GeminiError):
        pre = ("Kunci Gemini (GEMINI_API_KEY) ditolak Google. Buat kunci baru di aistudio.google.com lalu simpan sebagai variabel lingkungan GEMINI_API_KEY. " if e.kind == "key" else
               "Kuota gratis Gemini sedang habis (per menit atau per hari). Tunggu beberapa menit atau coba lagi besok. " if e.kind == "quota" else "")
        return pre + e.message
    return str(e)


def _squash(v, n):
    return clip(re.sub(r"\s+", " ", re.sub(r"[\r\n|]+", " ", str(v or ""), flags=A), flags=A).strip(), n)


def handle_verify(body, env, fetch, sleep=time.sleep):
    if not env.get("GEMINI_API_KEY"):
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
    models, last = pick_models(env, fetch)[:MAX_MODELS_TRIED], None
    for model in models:
        try:
            text, grounded, finish = gemini_ask(env, fetch, model, verify_prompt(units), True, sleep)
            p = parse_verify(text, valid)
            if not p["results"]:
                last = GeminiError(f"{model} membalas dengan format yang tidak dikenali.", "other")
                continue
            warnings = ["Balasan AI terpotong; sebagian tipe belum terperiksa."] if re.search(r"MAX_TOKENS", finish, re.I) else []
            return 200, {"ok": True, "version": VERSION, "model": model, "grounded": grounded, "requested": len(units),
                         "results": p["results"], "dropped": p["dropped"], "warnings": warnings}
        except GeminiError as e:
            last = e
            if e.kind == "key":
                break
    return 502, {"ok": False, "error": clip(gemmsg(last), 300) or "Verifikasi tipe HP gagal."}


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
    if method == "GET":
        out = {"ok": True, "worker": "StokHP", "version": VERSION, "aiBinding": False, "features": ["read", "verify"],
               "gemini": {"configured": bool(env.get("GEMINI_API_KEY"))}}
        if env.get("GEMINI_API_KEY"):
            try:
                allm = list_gemini_models(env, fetch)
                ranked, forced = rank_models(allm), forced_models(env)
                out["gemini"]["models"] = (forced if forced else ranked)[:MAX_MODELS_TRIED]
                if not forced and ranked:
                    with _lock:
                        _cache.update(at=time.time(), key=env.get("GEMINI_API_KEY"), names=ranked)
                known = {re.sub(r"^models/", "", str(m.get("name") or "")) for m in allm}
                missing = [m for m in forced if m not in known]
                if missing:
                    out["gemini"]["warning"] = f"Model ini tidak ada di daftar kunci Anda: {', '.join(missing)}. Kosongkan GEMINI_MODEL agar dipilih otomatis."
                if not out["gemini"]["models"]:
                    out["gemini"]["error"] = "Tidak ada model Gemini yang mendukung pembacaan gambar untuk kunci ini."
            except GeminiError as e:
                out["gemini"]["error"] = clip(gemmsg(e), 300)
        out["ready"] = bool(out["gemini"]["configured"] and not out["gemini"].get("error"))
        return 200, out
    if method != "POST":
        return 405, {"ok": False, "error": "Gunakan POST dari aplikasi StokHP (atau GET untuk tes)."}
    if not env.get("GEMINI_API_KEY"):
        return 500, {"ok": False, "error": "Belum ada pembaca AI. Set GEMINI_API_KEY (kunci gratis dari aistudio.google.com) sebagai variabel lingkungan server."}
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
    warnings, photos = [], []
    for i, im in enumerate(images):                  # berurutan: menjaga batas permintaan per menit paket gratis
        label = f"Foto {i + 1}"
        try:
            photo = read_photo_with_gemini(env, fetch, im, label, warnings, sleep)
        except GeminiError as e:
            warnings.append(f"{label}: {gemmsg(e)}")
            photo = {"source": "none", "model": "", "printedTotal": 0, "printedQty": 0, "items": []}
        photos.append({"index": i, **photo})
    if all(p["source"] == "none" for p in photos):
        return 502, {"ok": False, "error": clip(" ".join(warnings), 400) or "Semua foto gagal dibaca.", "warnings": warnings}
    items = [{**it, "sku": f"AI-{n + 1:03d}"} for n, it in enumerate(it for p in photos for it in p["items"])]
    return 200, {"ok": True, "totalImages": len(images), "totalItems": len(items), "items": items, "photos": photos, "warnings": warnings}
