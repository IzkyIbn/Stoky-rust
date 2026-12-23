// Worker StokHP v11 (Cloudflare Workers).
// Pembaca nota utama: Google Gemini (paket gratis Google AI Studio) lewat API resmi generativelanguage.googleapis.com.
// Cadangan: Workers AI (Llama 3.2 Vision) bila binding "AI" dipasang. Worker SELALU membalas JSON valid, termasuk saat error.
// Model tidak diminta membuat JSON: ia membalas baris sederhana "ROW|no|qty|harga_satuan|subtotal|nama"; Worker yang menyusun JSON.
// Baris terpotong atau rusak dibuang dan dilaporkan sebagai peringatan, tidak pernah ditebak.
// GET pada URL Worker = tes koneksi.
// v8: POST {action:"verify", units:[{n, brands, text}]} memeriksa apakah tiap tipe HP benar-benar ada (Gemini + Google Search; bila alat
// pencarian ditolak, memakai pengetahuan model saja dan melaporkan grounded:false). Dipanggil aplikasi setelah foto dibaca.
// v9: Worker mendukung BANYAK kunci Gemini sekaligus. Kunci dipakai bergiliran; kunci yang kuotanya habis atau ditolak Google diberi
// cooldown sementara lalu dilewati, dan permintaan otomatis pindah ke kunci berikutnya. Bila satu permintaan memuat beberapa foto,
// foto-foto itu dibagi ke beberapa kunci sekaligus (paralel) dengan batas jumlah yang wajar. Bila semua kunci habis, Worker membalas
// error yang menjelaskannya (kunci mana yang cooldown dan berapa lama).
// Perbaikan v9: seluruh bidang error (kind, status, retryAfterMs) ditulis di constructor dan saran Retry-After dibaca lewat
// satu fungsi berpengaman, jadi tidak ada lagi pembacaan bidang yang belum pernah diisi.
//
// Pengaturan di dashboard Worker (Settings > Variables and Secrets):
//   GEMINI_API_KEY   (Secret) satu kunci (cara lama); tetap didukung.
//   GEMINI_API_KEY1, GEMINI_API_KEY2, ... (Secret) banyak kunci, angka menempel tanpa garis bawah; dipakai berurutan 1, 2, 3, ...
//                    Bentuk lain yang juga dikenali: GEMINI_API_KEY_1, AI_API_KEY1, AI_API_KEY_1, serta daftar GEMINI_API_KEYS/AI_API_KEYS.
//   GEMINI_MODEL     (opsional) satu atau beberapa nama model dipisah koma; bila kosong, model dipilih otomatis dari
//                    daftar model yang tersedia untuk kunci Anda (nama model Google sering berganti).
//   AI_PARALLEL_KEYS (opsional) jumlah foto yang boleh diproses sekaligus pada kunci berbeda; "auto" (bawaan) = min(4, jumlah kunci sehat).
//   AI_KEY_COOLDOWN_MS / AI_KEY_INVALID_COOLDOWN_MS (opsional) lama cooldown kunci kena limit / ditolak Google (bawaan 60 detik / 10 menit);
//                    bila Google menyebut sendiri waktu tunggu yang lebih lama (header Retry-After), saran itu yang dipakai.
//   Firebase Auth    aplikasi mengirim ID token berumur pendek; Worker memvalidasinya ke Firebase Auth sebelum memakai kuota AI.
//   AI               (opsional) binding Workers AI untuk cadangan Llama; AI_MODEL (opsional) mengganti model Llama.
const VERSION = "11";
const CORS = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "GET, POST, OPTIONS", "Access-Control-Allow-Headers": "Content-Type, Authorization" };
const FIREBASE_AUTH_API_KEY = "AIzaSyBt_TYYKbqP5f1DuetGBOj30uUa5NpdNro";
const AUTH_TOKEN_CACHE_MS = 5 * 60 * 1000;
const authTokenCache = new Map();
const AUTH_REQUEST_WINDOW_MS = 60 * 60 * 1000, AUTH_REQUEST_LIMIT = 60;
const authRequestBuckets = new Map();
const GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta";
// Dipakai HANYA bila daftar model tidak bisa diambil (mis. jaringan putus). Nama dari dokumentasi Google (Des 2026).
const GEMINI_LAST_RESORT = ["gemini-3.8-flash", "gemini-3.5-flash-lite"];
const DEFAULT_LLAMA = "@cf/meta/llama-3.2-11b-vision-instruct";
const MAX_IMAGES = 10, MAX_NAME = 1000, MAX_MODELS_TRIED = 4, GEMINI_TIMEOUT_MS = 70000;
const MAX_REQUEST_BYTES = 20 * 1024 * 1024;

async function readBoundedJson(request) {
  const reader = request.body?.getReader();
  if (!reader) throw new Error("Body kosong");
  const chunks = []; let size = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > MAX_REQUEST_BYTES) {
        await reader.cancel();
        throw new RangeError("Permintaan terlalu besar");
      }
      chunks.push(value);
    }
  } finally { reader.releaseLock(); }
  const bytes = new Uint8Array(size); let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  return JSON.parse(new TextDecoder().decode(bytes));
}
// Banyak kunci: batas jumlah kunci yang dipindai, jumlah kunci yang dicoba per foto, batas panggilan AI per permintaan, dan
// batas jumlah foto yang diproses sekaligus. 40 panggilan sengaja dipilih agar tetap di bawah batas 50 panggilan-keluar
// paket gratis Cloudflare (setiap panggilan bisa mengulang sekali bila server Google sibuk).
const MAX_API_KEYS = 32, MAX_KEY_ROTATIONS = 3, MAX_GEMINI_CALLS = 40, MAX_PARALLEL_KEYS = 4;
const COOLDOWN_QUOTA_MS = 60000, COOLDOWN_INVALID_MS = 600000, COOLDOWN_MAX_MS = 900000;


const reply = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: { ...CORS, "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" } });
async function verifyFirebaseIdToken(request) {
  const match = /^Bearer\s+(.+)$/i.exec(request.headers.get("Authorization") || "");
  const token = match && match[1].trim();
  if (!token || token.length > 8192) return "";
  const now = Date.now();
  const cached = authTokenCache.get(token);
  if (cached && cached.expiresAt > now) return cached.uid;
  try {
    const response = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${FIREBASE_AUTH_API_KEY}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ idToken: token })
    });
    if (!response.ok) return "";
    const payload = await response.json();
    const uid = String(payload?.users?.[0]?.localId || "");
    if (!uid) return "";
    if (authTokenCache.size >= 256) authTokenCache.delete(authTokenCache.keys().next().value);
    authTokenCache.set(token, { uid, expiresAt: now + AUTH_TOKEN_CACHE_MS });
    return uid;
  } catch (_) {
    return "";
  }
}
function allowAuthenticatedRequest(uid, now = Date.now()) {
  const current = authRequestBuckets.get(uid);
  if (!current || now - current.startedAt >= AUTH_REQUEST_WINDOW_MS) {
    authRequestBuckets.set(uid, { startedAt: now, count: 1 });
    if (authRequestBuckets.size > 2000) {
      const oldest = authRequestBuckets.keys().next().value;
      if (oldest !== uid) authRequestBuckets.delete(oldest);
    }
    return true;
  }
  if (current.count >= AUTH_REQUEST_LIMIT) return false;
  current.count++;
  return true;
}
const num = v => { const s = String(v ?? "").trim().replace(/^\D+/, ""); return Number((/^\d{1,3}(?:\.\d{3})*,\d{1,2}$/.test(s) ? s.replace(/,\d{1,2}$/, "") : s).replace(/[^\d]/g, "")) || 0; };
const clip = (s, n) => String(s || "").slice(0, n);
const sleep = ms => new Promise(r => setTimeout(r, ms));
const saneQty = q => q >= 1 && q <= 99;

// ---------------------------------------------------------------- parsing balasan "ROW|..." (dipakai Gemini)
const READ_PROMPT = `Kamu membaca FOTO/SCREENSHOT nota pembelian sparepart HP. Salin setiap baris barang PERSIS seperti tercetak di gambar, huruf demi huruf.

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
Jika foto tidak memuat baris barang sama sekali, balas satu kata: NONE`;

function parseRead(text) {
  const rows = []; let total = 0, qty = 0, dropped = 0;
  for (const raw of String(text || "").replace(/```[a-z]*/gi, "").split(/\r?\n/)) {
    const line = raw.trim().replace(/^[-*•]\s+/, "");
    if (!line || /^NONE$/i.test(line)) continue;
    let m;
    if ((m = line.match(/^TOTAL\s*\|\s*([\d.,\sRp]+)$/i))) { total = num(m[1]) || total; continue; }
    if ((m = line.match(/^QTY\s*\|\s*(\d{1,4})\s*$/i))) { qty = Number(m[1]) || qty; continue; }
    if ((m = line.match(/^ROW\s*\|\s*(\d{0,3})\s*\|\s*(\d{1,3})\s*\|\s*([\d.,Rp\s]*)\|\s*([\d.,Rp\s]*)\|\s*(.+)$/i))) {
      const name = clip(m[5].replace(/\s+/g, " ").trim(), MAX_NAME);
      if (name.length < 6) { dropped++; continue; }
      rows.push({ no: Number(m[1]) || 0, qty: Number(m[2]), unit: num(m[3]), total: num(m[4]), name });
      continue;
    }
    if (/^ROW\b/i.test(line)) dropped++;
  }
  return { rows, total, qty, dropped };
}

// Baris mentah -> baris bersih. price_kind: "table" (satuan & subtotal tercetak), "line" (hanya subtotal), "unit" (hanya satuan).
function finalizeRow(r) {
  const qty = saneQty(r.qty) ? r.qty : 1;
  let unit = r.unit, total = r.total, kind, verified;
  if (unit && total) { kind = "table"; verified = unit * qty === total; }
  else if (total) { kind = "line"; verified = total % qty === 0; unit = verified ? total / qty : total; }
  else if (unit) { kind = "unit"; total = unit * qty; verified = false; }
  else { kind = "unit"; verified = false; }
  return { no: r.no, name: r.name, category: "", phone_brand: "", part_brand: "", qty, buy_price: unit, sell_price: 0, line_total: total, verified, price_kind: kind, name_unsure: false };
}

// ---------------------------------------------------------------- kunci Gemini: banyak kunci, giliran, cooldown
// Kunci hanya dibaca dari Secret/Variable Worker dan tidak pernah ditulis ke kode, balasan, atau log publik.
// Sidik jari pendek dipakai sebagai penanda internal di peta cooldown, bukan untuk menampilkan nilai kunci.
const keyFingerprint = value => { let h = 2166136261; for (let i = 0; i < value.length; i++) { h ^= value.charCodeAt(i); h = Math.imul(h, 16777619); } return (h >>> 0).toString(36); };
const cleanKeyValue = v => String(v ?? "").replace(/["'[\]{}]/g, "").replace(/\s+/g, "");
const usableKeyValue = v => v.length >= 4;   // nilai kosong atau terlalu pendek (placeholder) diabaikan

// Daftar kunci boleh ditulis "k1,k2", "k1\nk2", atau JSON (["k1","k2"] maupun {"1":"k1", ...}).
function splitKeyList(raw) {
  const text = String(raw ?? "").trim();
  if (!text) return [];
  let parsed;
  if (/^[[{]/.test(text)) { try { parsed = JSON.parse(text); } catch (_) { parsed = undefined; } }
  if (Array.isArray(parsed)) return parsed.map(cleanKeyValue);
  if (parsed && typeof parsed === "object") return Object.values(parsed).map(cleanKeyValue);
  if (typeof parsed === "string") return [cleanKeyValue(parsed)];
  return text.split(/[\s,;]+/).map(cleanKeyValue);
}

// Kunci yang dikenali, berurutan: GEMINI_API_KEY (kunci tunggal lama), lalu GEMINI_API_KEY1..n tanpa separator (pola yang
// dipakai di dashboard Cloudflare), lalu bentuk bergaris bawah dan AI_API_KEY, lalu daftar GEMINI_API_KEYS/AI_API_KEYS,
// dan terakhir nama lain yang berpola sama (jaring pengaman bila penomoran meloncat).
function collectApiKeys(env) {
  const keys = [], seen = new Set();
  const add = (value, name) => {
    const v = cleanKeyValue(value);
    if (!usableKeyValue(v)) return;
    const id = keyFingerprint(v);
    if (seen.has(id)) return;                              // kunci sama yang ditulis dua kali tetap dihitung satu
    seen.add(id);
    keys.push({ id, name, label: `kunci #${keys.length + 1}`, value: v });
  };
  add(env?.GEMINI_API_KEY, "GEMINI_API_KEY");
  add(env?.AI_API_KEY, "AI_API_KEY");
  for (let i = 1; i <= MAX_API_KEYS; i++) for (const name of [`GEMINI_API_KEY${i}`, `GEMINI_API_KEY_${i}`, `AI_API_KEY${i}`, `AI_API_KEY_${i}`]) add(env?.[name], name);
  for (const name of ["GEMINI_API_KEYS", "AI_API_KEYS", "GEMINI_KEYS"]) splitKeyList(env?.[name]).forEach(v => add(v, name));
  try {                                                    // jaring pengaman: nama berpola sama di luar rentang 1..MAX_API_KEYS
    Object.keys(env || {}).filter(n => /^(?:AI|GEMINI)_API_KEY(?:_?\d+)?$/.test(n)).sort((a, b) => a.localeCompare(b)).forEach(n => add(env[n], n));
  } catch (_) { }
  return keys;
}

const cooldowns = new Map();                               // id kunci -> { until, kind }; bertahan selama isolate Worker hidup
const coolingLeft = (key, now = Date.now()) => Math.max(0, ((cooldowns.get(key.id) || {}).until || 0) - now);
const isCooling = (key, now) => coolingLeft(key, now) > 0;
// Lama cooldown satu kunci: ambil yang paling lama antara saran Google (Retry-After, bila ada) dan nilai bawaan,
// jadi saran Google hanya bisa memperpanjang tunggu, tidak pernah mempersingkat di bawah nilai bawaan.
// Pembacaan nilai memakai pengaman: retryAfterMs selalu angka (0 berarti Google tidak menyebut), dan hasil akhirnya
// selalu angka supaya perhitungan waktu cooldown tidak pernah menerima NaN atau undefined.
function cooldownMsFor(kind, e, env) {
  const override = Number(kind === "key" ? env?.AI_KEY_INVALID_COOLDOWN_MS : env?.AI_KEY_COOLDOWN_MS);
  const base = Number.isFinite(override) && override >= 0 ? override : (kind === "key" ? COOLDOWN_INVALID_MS : kind === "quota" ? COOLDOWN_QUOTA_MS : 0);
  const retry = Number(e?.retryAfterMs);
  const wait = Number.isFinite(retry) && retry > 0 ? Math.max(retry, base) : base;
  return Math.max(0, Math.min(wait, COOLDOWN_MAX_MS));
}
function coolKey(key, e, env) {
  const ms = cooldownMsFor(e?.kind, e, env);
  if (ms > 0) cooldowns.set(key.id, { until: Date.now() + ms, kind: e?.kind }); else cooldowns.delete(key.id);
  return ms;
}
// Urutan kunci sehat, dimulai dari kunci ke-(from % jumlah kunci sehat). Kunci yang sedang cooldown tidak ikut antre.
function rotationOrder(keys, from, now = Date.now()) {
  const healthy = keys.filter(k => !isCooling(k, now));
  if (!healthy.length) return [];
  const start = ((Math.trunc(from) % healthy.length) + healthy.length) % healthy.length;
  return healthy.map((_, i) => healthy[(start + i) % healthy.length]);
}
// Dipakai hanya bila semua kunci sedang cooldown: kunci yang paling cepat bebas tetap dicoba, supaya permintaan tidak
// langsung menyerah (dan permintaan yang gagal tetap melapor seperti sebelumnya).
function soonestKey(keys, now = Date.now()) {
  let best = null;
  for (const key of keys) { const left = coolingLeft(key, now); if (!best || left < best.left) best = { key, left }; }
  return best ? best.key : null;
}
function keysSummary(keys, now = Date.now()) {
  const cooling = keys.filter(k => isCooling(k, now)).map(k => ({ label: k.label, name: k.name, reason: (cooldowns.get(k.id) || {}).kind || "-", retryInSec: Math.ceil(coolingLeft(k, now) / 1000) }));
  return { total: keys.length, ready: keys.length - cooling.length, cooling };
}
let leaseSeed = 0;                                         // agar permintaan beruntun tidak selalu mulai dari kunci pertama
function leaseStart(keys) { return keys.length > 1 ? leaseSeed++ % keys.length : 0; }
// Berapa foto yang boleh diproses sekaligus: AI_PARALLEL_KEYS ("auto" = min(4, kunci sehat), angka 1..4), dibatasi jumlah kunci
// sehat dan jumlah foto, supaya tidak ada dua foto yang berebut kunci yang sama.
function parallelLimit(env, keys, photoCount) {
  const healthy = Math.max(1, rotationOrder(keys, 0).length);
  const raw = String(env?.AI_PARALLEL_KEYS ?? "").trim().toLowerCase();
  const want = (raw === "" || raw === "auto") ? Math.min(MAX_PARALLEL_KEYS, healthy) : Math.round(Number(raw));
  if (!Number.isFinite(want)) return 1;
  return Math.max(1, Math.min(want, MAX_PARALLEL_KEYS, healthy, photoCount));
}

// Aturan pemakaian kunci (dipakai pembacaan foto maupun verifikasi tipe HP):
// - kunci sehat dipakai bergiliran; kunci yang baru kena cooldown dilewati selama cooldown itu berjalan.
// - error tingkat kunci (kunci ditolak / kuota habis) -> cooldown lalu pindah ke kunci berikutnya, tanpa membuang sisa model.
// - error tingkat model (404, permintaan ditolak, 5xx, balasan berformat aneh) -> model berikutnya pada kunci yang sama;
//   bila seluruh model di kunci itu gagal, permintaan pindah ke kunci berikutnya.
// attempt(key, model) mengembalikan hasil, atau melempar GeminiError.
async function withKeyRotation(ctx, env, label, warnings, attempt) {
  const rotation = rotationOrder(ctx.keys, ctx.lease++);
  const only = rotation.length ? null : soonestKey(ctx.keys);
  const candidates = rotation.length ? rotation : (only ? [only] : []);
  if (only && ctx.keys.length > 1) warnings.push(`${label}: semua kunci (${ctx.keys.length}) sedang cooldown; ${only.label} tetap dicoba (bebas ~${Math.ceil(coolingLeft(only) / 1000)} detik lagi).`);
  const multi = rotation.length > 1;
  let lastErr = null;
  for (const key of candidates.slice(0, MAX_KEY_ROTATIONS)) {
    if (rotation.length && isCooling(key)) continue;        // kunci ini baru saja kena cooldown dari foto lain
    let stopKey = false;
    for (const model of ctx.models) {
      if (ctx.tally && ctx.tally.n >= ctx.tally.max) { warnings.push(`${label}: batas ${ctx.tally.max} panggilan AI per permintaan tercapai; sisa foto memakai jalur cadangan.`); return { error: lastErr, reason: "budget" }; }
      try { return { result: await attempt(key, model) }; }
      catch (e) {
        if (!(e instanceof GeminiError)) throw e;
        lastErr = e;
        if (e.kind === "key") stopKey = true;               // kunci ditolak: semua model pasti gagal juga
        else if (e.kind === "quota") stopKey = multi;       // kunci lain tersedia: langsung pindah kunci
        else if (e.kind === "budget") return { error: e, reason: "budget" };
        if (stopKey) {
          const ms = coolKey(key, e, env);
          if (ms > 0) warnings.push(`${label}: ${key.label} ${e.kind === "quota" ? "kena batas kuota" : "ditolak Google"}; cooldown ${Math.max(1, Math.round(ms / 1000))} detik.`);
          break;
        }
      }
    }
  }
  return { error: lastErr, reason: "keys" };
}

// Daftar model diambil sekali per permintaan lewat kunci sehat pertama; bila kunci itu ditolak/limit, kunci berikutnya dipakai.
async function resolveModels(env, keys, warnings, tally) {
  const forced = forcedModels(env);
  if (forced.length) return forced;
  const rotation = rotationOrder(keys, 0);
  const only = rotation.length ? null : soonestKey(keys);
  const candidates = rotation.length ? rotation : (only ? [only] : []);
  let lastErr = null;
  for (const key of candidates.slice(0, MAX_KEY_ROTATIONS)) {
    try { return await pickGeminiModels(env, key, tally); }
    catch (e) {
      if (!(e instanceof GeminiError)) throw e;
      lastErr = e;
      const ms = coolKey(key, e, env);
      if (ms > 0 && keys.length > 1) warnings.push(`${key.label} tidak bisa memakai Gemini (${e.kind === "quota" ? "kuota habis" : "ditolak Google"}); cooldown ${Math.max(1, Math.round(ms / 1000))} detik.`);
    }
  }
  throw lastErr || new GeminiError("Tidak ada kunci Gemini yang bisa dipakai.", "key");
}

// ---------------------------------------------------------------- Gemini
// Bidang yang dipakai dari luar (kind, status, retryAfterMs) diisi di constructor, bukan ditempelkan setelah error dibuat:
// dengan begitu pemeriksa tipe di editor Worker mengenalnya (bidang yang tidak pernah dideklarasikan ditandai sebagai error),
// dan pembacaan bidang itu tidak pernah bertemu undefined.
class GeminiError extends Error {
  constructor(message, kind, status = 0) {
    super(message);
    this.kind = kind || "other";
    this.status = Number(status) || 0;
    this.retryAfterMs = 0;                                 // 0 = Google tidak menyebut kapan permintaan boleh dicoba lagi
  }
}
// kind: key (kunci salah/diblokir), quota (kuota habis), missing (model tidak ada), overload (sibuk), bad (permintaan ditolak), net, other
function classify(status, bodyText) {
  const t = String(bodyText || "");
  if (status === 400 && /API[_ ]KEY[_ ]INVALID|API key not valid|key expired/i.test(t)) return "key";
  if (status === 401 || status === 403) return /not (?:available|supported)|location|region/i.test(t) ? "other" : "key";
  if (status === 404) return "missing";
  if (status === 429) return "quota";
  if (status === 500 || status === 502 || status === 503 || status === 504) return "overload";
  if (status === 400) return "bad";
  return "other";
}
const apiMessage = bodyText => { try { return clip(JSON.parse(bodyText)?.error?.message || bodyText, 220); } catch (_) { return clip(bodyText, 220); } };
// Google kadang menyebut sendiri kapan permintaan boleh dicoba lagi lewat header Retry-After, dalam detik ("26")
// maupun tanggal HTTP ("Tue, 22 Dec 2026 01:00:00 GMT"). Pembacaan dibungkus pengaman: header yang tidak ada,
// kosong, atau berisi nilai aneh menghasilkan 0 (bukan NaN), dan hasilnya dipotong agar tidak melebihi batas atas.
function retryAfterMsOf(res) {
  try {
    const raw = String(res?.headers?.get?.("retry-after") ?? "").trim();
    if (!raw) return 0;
    const secs = Number(raw);
    if (Number.isFinite(secs) && secs > 0) return Math.min(Math.ceil(secs * 1000), COOLDOWN_MAX_MS);
    const at = Date.parse(raw);
    if (Number.isFinite(at)) return Math.max(0, Math.min(at - Date.now(), COOLDOWN_MAX_MS));
  } catch (_) { }
  return 0;
}

/** Satu objek mengatur jumlah panggilan penyedia untuk seluruh instance Worker. */
export class AiDailyBudget {
  constructor(ctx, env) { this.ctx = ctx; this.env = env; }
  async fetch(request) {
    if (request.method !== "POST") return new Response(null, { status: 405 });
    const raw = String(this.env.AI_DAILY_CALL_LIMIT ?? "");
    const limit = Number(raw);
    if (!/^\d+$/.test(raw) || !Number.isSafeInteger(limit) || limit < 1 || limit > 1000000)
      return new Response(null, { status: 503 });
    const day = new Date().toISOString().slice(0, 10);
    const granted = await this.ctx.storage.transaction(async txn => {
      const saved = await txn.get("daily");
      const count = saved?.day === day ? saved.count : 0;
      if (!Number.isSafeInteger(count) || count < 0 || count >= limit) return false;
      await txn.put("daily", { day, count: count + 1 });
      return true;
    });
    return new Response(null, { status: granted ? 204 : 429 });
  }
}

async function reserveAiCall(env) {
  if (!env?.AI_BUDGET) throw new GeminiError("Kuota global AI belum dikonfigurasi.", "budget");
  let response;
  try {
    const stub = env.AI_BUDGET.get(env.AI_BUDGET.idFromName("global-ai-v1"));
    response = await stub.fetch("https://budget.internal/reserve", { method: "POST" });
  } catch (_) { throw new GeminiError("Penyimpanan kuota AI tidak tersedia.", "budget"); }
  if (response.status === 429) throw new GeminiError("Batas panggilan AI harian tercapai.", "budget");
  if (!response.ok) throw new GeminiError("Penyimpanan kuota AI tidak tersedia.", "budget");
}
async function geminiFetch(env, key, path, init = {}, tally) {
  if (tally && tally.n >= tally.max) throw new GeminiError(`Batas ${tally.max} panggilan AI per permintaan tercapai.`, "budget");
  await reserveAiCall(env);
  if (tally) tally.n++;
  const ctl = new AbortController(); const timer = setTimeout(() => ctl.abort(), GEMINI_TIMEOUT_MS);
  let res, bodyText;
  try {
    res = await fetch(`${GEMINI_BASE}${path}`, { ...init, headers: { "x-goog-api-key": key.value, ...(init.body ? { "Content-Type": "application/json" } : {}) }, signal: ctl.signal });
    bodyText = await res.text();
  } catch (e) {
    throw new GeminiError(ctl.signal.aborted ? "Gemini terlalu lama membalas." : `Tidak dapat menghubungi Gemini: ${clip(e?.message || e, 120)}`, "net");
  } finally { clearTimeout(timer); }
  if (!res.ok) {
    const err = new GeminiError(`Gemini HTTP ${res.status}: ${apiMessage(bodyText)}`, classify(res.status, bodyText), res.status);
    err.retryAfterMs = retryAfterMsOf(res);                                    // saran Google disimpan sebagai angka pada error
    throw err;
  }
  try { return JSON.parse(bodyText); }
  catch (_) { throw new GeminiError("Balasan Gemini bukan JSON.", "other", res.status); }
}

// Urutan pilihan: Flash penuh > Flash-Lite > lainnya; versi stabil lebih dulu dari preview; versi lebih baru lebih dulu.
// Model berbayar yang tak bisa dipakai paket gratis akan ditolak Google, lalu Worker otomatis lanjut ke model berikutnya.
const EXCLUDED_MODEL = /(image|tts|audio|live|embed|transcribe|nano|banana|robotics|computer|research|veo|imagen|aqa|learnlm|gemma)/i;
function rankModels(list) {
  const rank = n => (/flash[-_]?lite/i.test(n) ? 2 : /flash/i.test(n) ? 3 : 1);
  const ver = n => Number((n.match(/^gemini-(\d+(?:\.\d+)?)/) || [])[1]) || 0;
  const preview = n => (/preview|exp|latest/i.test(n) ? 1 : 0);
  return (list || [])
    .filter(m => Array.isArray(m.supportedGenerationMethods) && m.supportedGenerationMethods.includes("generateContent"))
    .map(m => String(m.name || "").replace(/^models\//, ""))
    .filter(n => /^gemini-/i.test(n) && !EXCLUDED_MODEL.test(n))
    .sort((a, b) => rank(b) - rank(a) || preview(a) - preview(b) || ver(b) - ver(a) || a.localeCompare(b));
}
async function listGeminiModels(env, key, tally) {
  const all = []; let token = "";
  for (let page = 0; page < 6; page++) {
    const j = await geminiFetch(env, key, `/models?pageSize=200${token ? `&pageToken=${encodeURIComponent(token)}` : ""}`, {}, tally);
    all.push(...(Array.isArray(j.models) ? j.models : []));
    token = j.nextPageToken || ""; if (!token) break;
  }
  return all;
}
let modelCache = { at: 0, key: "", names: [] };
const forcedModels = env => String(env.GEMINI_MODEL || "").split(",").map(s => s.trim().replace(/^models\//, "")).filter(Boolean);
// Daftar model diambil sekali per jam (dan sekali per kunci berbeda). Kunci ditolak/limit tidak ditelan diam-diam: error itu
// dilaporkan supaya kunci tersebut bisa diberi cooldown dan permintaan pindah ke kunci berikutnya.
async function pickGeminiModels(env, key, tally) {
  const forced = forcedModels(env);
  if (forced.length) return forced;
  if (modelCache.names.length && modelCache.key === key.id && Date.now() - modelCache.at < 3600000) return modelCache.names;
  try {
    const names = rankModels(await listGeminiModels(env, key, tally));
    if (names.length) { modelCache = { at: Date.now(), key: key.id, names }; return names; }
  } catch (e) { if (e instanceof GeminiError && (e.kind === "key" || e.kind === "quota")) throw e; }
  return GEMINI_LAST_RESORT;
}

function dataUrlParts(dataUrl) {
  const m = /^data:image\/(png|jpeg|jpg|webp);base64,([A-Za-z0-9+/=\s]+)$/i.exec(String(dataUrl || ""));
  if (!m) throw new GeminiError("Data foto tidak valid.", "bad");
  return { mime: `image/${m[1].toLowerCase() === "jpg" ? "jpeg" : m[1].toLowerCase()}`, data: m[2].replace(/\s+/g, "") };
}

// Satu panggilan generateContent. Gambar lebih dulu, teks sesudahnya (anjuran dokumentasi Google untuk gambar + teks).
async function geminiGenerate(env, key, model, imageData, prompt, tally) {
  const { mime, data } = dataUrlParts(imageData);
  const body = (withRes) => JSON.stringify({
    contents: [{ role: "user", parts: [{ inline_data: { mime_type: mime, data } }, { text: prompt }] }],
    generationConfig: { temperature: 0, maxOutputTokens: 8192, ...(withRes ? { mediaResolution: "MEDIA_RESOLUTION_HIGH" } : {}) },
  });
  const run = async withRes => {
    for (let attempt = 0; ; attempt++) {
      try { return await geminiFetch(env, key, `/models/${encodeURIComponent(model)}:generateContent`, { method: "POST", body: body(withRes) }, tally); }
      catch (e) { if (e instanceof GeminiError && e.kind === "overload" && attempt === 0) { await sleep(Number(env.RETRY_DELAY_MS ?? 1500)); continue; } throw e; }
    }
  };
  let j;
  try { j = await run(true); }
  catch (e) { if (e instanceof GeminiError && e.kind === "bad") j = await run(false); else throw e; } // model yang menolak mediaResolution
  const cand = j?.candidates?.[0];
  const text = (cand?.content?.parts || []).filter(p => typeof p.text === "string" && !p.thought).map(p => p.text).join("\n").trim();
  if (!text) {
    const why = j?.promptFeedback?.blockReason ? `diblokir (${j.promptFeedback.blockReason})` : cand?.finishReason ? `berhenti: ${cand.finishReason}` : "balasan kosong";
    throw new GeminiError(`Gemini tidak memberi teks (${why}).`, "other");
  }
  return { text, finishReason: cand?.finishReason || "" };
}

// Membaca satu foto memakai kunci yang sedang sehat. Keberhasilan mengembalikan hasil; kegagalan melempar GeminiError terakhir
// (mis. kuota semua kunci habis) supaya pemanggil bisa melaporkan alasannya dan memakai jalur cadangan.
async function readPhotoWithGemini(ctx, env, imageData, label, warnings) {
  const out = await withKeyRotation(ctx, env, label, warnings, async (key, model) => {
    const { text, finishReason } = await geminiGenerate(env, key, model, imageData, READ_PROMPT, ctx.tally);
    const p = parseRead(text);
    if (!p.rows.length && !/^\s*NONE\s*$/i.test(text)) throw new GeminiError(`${model} membalas dengan format yang tidak dikenali.`, "other");
    if (p.dropped) warnings.push(`${label}: ${p.dropped} baris balasan AI rusak dan dibuang.`);
    if (/MAX_TOKENS/i.test(finishReason)) warnings.push(`${label}: balasan AI terpotong; baris terakhir mungkin hilang.`);
    return { source: "gemini", model, key: key.label, printedTotal: p.total, printedQty: p.qty, items: p.rows.map(finalizeRow) };
  });
  if (out.result) return out.result;
  throw out.error || new GeminiError("Tidak ada model Gemini yang bisa dipakai.", "missing");
}

// ---------------------------------------------------------------- Cadangan: Workers AI (Llama 3.2 Vision), logika v6
function modelText(r) {
  for (const v of [r?.response, r?.result?.response, r?.output_text, r?.text]) if (typeof v === "string" && v.trim()) return v.trim();
  return typeof r === "string" ? r : "";
}
const isLicenseError = e => /5016|agree|license|acceptable use/i.test(String(e?.message || e));
async function runLlama(env, model, input) {
  await reserveAiCall(env);
  try { return await env.AI.run(model, input); }
  catch (e) {
    if (!/llama-3\.2/.test(model) || !isLicenseError(e)) throw e;
    await reserveAiCall(env);
    try { await env.AI.run(model, { prompt: "agree" }); } catch (_) { /* mungkin sudah disetujui */ }
    await reserveAiCall(env);
    return await env.AI.run(model, input);
  }
}
async function askLlama(env, imageData, prompt) {
  const model = env.AI_MODEL || DEFAULT_LLAMA;
  const input = /llama-3\.2/.test(model)
    ? { messages: [{ role: "user", content: prompt }], image: imageData, max_tokens: 2048, temperature: 0 }
    : { messages: [{ role: "user", content: [{ type: "text", text: prompt }, { type: "image_url", image_url: { url: imageData } }] }], max_tokens: 2048, temperature: 0 };
  return modelText(await runLlama(env, model, input));
}
function checkPrompt(cands) {
  // Subtotal OCR ikut ditampilkan bila ada: angka yang tampak di nota sering kali JUMLAH BARIS (qty x harga),
  // jadi model bisa membandingkan dan membalas harga satuannya.
  const list = cands.map((c, i) => {
    const sub = num(c.line_total || 0);
    return `${i + 1}|${c.qty}|${c.buy_price}|${sub ? sub : "-"}|${clip(c.name, 60)}`;
  }).join("\n");
  return `Ini foto nota sparepart HP. Di bawah ini KANDIDAT barang hasil OCR (format: nomor|qty|harga_satuan_ocr|subtotal_ocr|nama singkat).
Cocokkan setiap kandidat dengan foto. Rupiah angka bulat tanpa titik, tanpa "Rp".

ARTI qty DAN HARGA:
- qty = kolom Qty pada nota (atau x1/x2). Jangan pakai nomor urut baris.
- harga_satuan = harga SATU SATUAN, bukan jumlah baris. Bila angka yang terlihat di nota adalah jumlah baris (qty x harga),
  BAGI dengan qty. Contoh: nota menulis "2 x LCD 12.000" (= jumlah baris 12.000) maka harga_satuan = 6.000.
- Bandingkan dengan subtotal_ocr: bila angka di foto sama dengan subtotal_ocr dan qty lebih dari 1, itu jumlah baris, bukan harga satuan.

ATURAN BALASAN (hanya baris, tanpa JSON, tanpa markdown, tanpa penjelasan):
- Untuk SETIAP kandidat: nomor|qty|harga_satuan
- Barang di foto yang tidak ada di kandidat: TAMBAH|qty|harga_satuan|nama lengkap
- Kandidat yang bukan barang (total, header): HAPUS|nomor
- Bila sebuah angka tidak terbaca jelas, tulis 0. Jangan menebak dan jangan mengarang harga.
- Untuk qty dan nama, bila ragu salin nilai kandidat.

KANDIDAT:
${list}`;
}
function scratchPrompt(ocr) {
  return `Baca foto nota sparepart HP ini. Balas HANYA satu baris per barang, format:
nomor|qty|harga_satuan|nama barang
Aturan: qty = jumlah unit (kolom Qty atau x1), bukan nomor urut. harga_satuan = harga satuan, bukan subtotal; rupiah angka bulat tanpa titik; 0 bila tidak jelas. Jangan masukkan baris Total. Tanpa JSON, tanpa markdown, tanpa penjelasan.
Teks OCR (mungkin salah baca, cocokkan dengan foto):
${clip(ocr, 3000) || "(tidak ada)"}`;
}
function parseLlamaReply(text) {
  const fix = {}, add = [], del = new Set();
  for (const raw of String(text).replace(/```/g, "").split(/\r?\n/)) {
    const line = raw.trim(); let m;
    if ((m = line.match(/^HAPUS\s*\|\s*(\d+)/i))) del.add(Number(m[1]));
    else if ((m = line.match(/^TAMBAH\s*\|\s*(\d{1,3})\s*\|\s*([\d.,]+)\s*\|\s*(.{4,})$/i))) add.push({ qty: num(m[1]), buy_price: num(m[2]), name: m[3].trim() });
    else if ((m = line.match(/^(\d{1,3})\s*[|:]\s*(\d{1,3})\s*[|:]\s*([\d.,]+)\s*(?:[|:]\s*(.{4,}))?$/))) fix[Number(m[1])] = { qty: num(m[2]), buy_price: num(m[3]), name: (m[4] || "").trim() };
  }
  return { fix, add, del };
}
const normLlama = it => {
  const qty = saneQty(it.qty) ? it.qty : 1, unit = Math.max(0, num(it.buy_price));
  return { no: 0, name: clip(it.name, MAX_NAME).trim(), category: it.category || "", phone_brand: it.phone_brand || "", part_brand: it.part_brand || "", qty, buy_price: unit, sell_price: 0, line_total: unit * qty, verified: !!it.verified && !!unit, price_kind: "unit", name_unsure: true, price_unsure: !unit };
};

async function readPhotoWithLlama(env, imageData, cands, ocr, label, warnings) {
  const hasCands = cands.length > 0;
  const prompt = hasCands ? checkPrompt(cands) : scratchPrompt(ocr);
  let parsed = null, aiError = null;
  for (let attempt = 0; attempt < 2 && !parsed; attempt++) {
    try {
      const p = parseLlamaReply(await askLlama(env, imageData, prompt));
      if (Object.keys(p.fix).length || p.add.length) parsed = p;
    } catch (e) { aiError = e; if (isLicenseError(e)) break; }
  }
  const base = { source: "workers-ai", model: env.AI_MODEL || DEFAULT_LLAMA, printedTotal: 0, printedQty: 0 };
  if (!parsed) {
    const why = aiError ? `AI error: ${clip(aiError.message || aiError, 160)}` : "AI tidak membalas dengan format yang benar";
    if (hasCands) { warnings.push(`${label}: ${why}; memakai hasil OCR apa adanya.`); return { ...base, source: "ocr", items: cands.map(normLlama) }; }
    throw new Error(`${label}: ${why}.`);
  }
  if (!hasCands) return { ...base, items: Object.values(parsed.fix).map(normLlama).concat(parsed.add.map(normLlama)).filter(x => x.name.length > 3) };
  const out = [];
  cands.forEach((c, i) => {
    if (parsed.del.has(i + 1)) return;
    const ai = parsed.fix[i + 1], item = normLlama(c);
    if (ai) {
      const qty = saneQty(ai.qty) ? ai.qty : item.qty;
      const sub = num(c.line_total || 0);
      // Angka di nota sering kali JUMLAH BARIS. Bila balasan AI sama dengan jumlah baris yang dikenali OCR dan
      // habis dibagi qty, angka itu dibagi dulu supaya harga tidak dobel (mis. 12.000 untuk qty 2 -> 6.000/unit).
      const asLine = sub > 0 && qty > 1 && ai.buy_price === sub && sub % qty === 0 && sub / qty >= 500;
      const near = !item.buy_price || (ai.buy_price >= item.buy_price * 0.4 && ai.buy_price <= item.buy_price * 2.5);
      if (asLine) {
        item.buy_price = sub / qty; item.price_unsure = true;
        warnings.push(`${label}: baris ${i + 1} angka ${sub} sama dengan jumlah baris nota, dipakai harga satuan ${sub / qty}; cek dengan foto.`);
      } else if (!c.verified && ai.buy_price >= 1000 && near) { item.buy_price = ai.buy_price; item.price_unsure = false; }
      else if (!item.buy_price && !ai.buy_price) item.price_unsure = true;
      if (!c.verified && saneQty(ai.qty)) item.qty = qty;
      if (c.verified && (ai.buy_price !== item.buy_price || ai.qty !== item.qty)) warnings.push(`${label}: baris ${i + 1} berbeda antara OCR dan AI (OCR lolos cek hitung, dipakai OCR).`);
      item.line_total = item.buy_price * item.qty;
      if (item.price_unsure && !item.buy_price) warnings.push(`${label}: baris ${i + 1} harganya belum terbaca; isi manual atau cek foto.`);
    }
    out.push(item);
  });
  parsed.add.forEach(a => out.push(normLlama(a)));
  return { ...base, items: out };
}

// ---------------------------------------------------------------- v8: verifikasi tipe HP (apakah tipe itu benar-benar ada)
const VERIFY_MAX_UNITS = 80, VERIFY_MAX_TEXT = 40, VERIFY_MAX_BRANDS = 60;
function verifyPrompt(units) {
  const list = units.map(u => `${u.n}|${u.brands}|${u.text}`).join("\n");
  return `Kamu memeriksa daftar tipe HP yang dibaca dari nota sparepart. Teks hasil baca bisa salah huruf atau angka (contoh salah baca: "AS1" seharusnya "A51", "Y2O" seharusnya "Y20", "SG" seharusnya "5G").
Setiap baris berformat: nomor|merek yang tampil pada nama di nota|tipe. Satu nama di nota memuat beberapa merek dan tidak setiap tipe diberi penanda mereknya, jadi tipe boleh milik salah satu merek itu atau merek HP/tablet lain. Kode model pabrik yang resmi (mis. Infinix X6525, Tecno KL8H) juga dianggap ada.
Gunakan pencarian Google bila perlu untuk memastikan tipe itu benar-benar pernah dirilis.

Jawab satu baris per nomor, tanpa penjelasan, tanpa markdown:
nomor|YA              (tipe itu benar-benar ada)
nomor|TIDAK|usulan    (tipe itu tidak ada; usulan = tulisan yang benar bila kamu yakin, jika tidak yakin tulis -)
nomor|RAGU            (tidak bisa memastikan; pakai ini untuk kode pabrik atau tipe langka yang tidak bisa kamu pastikan, JANGAN menjawab TIDAK untuk itu)

DAFTAR:
${list}`;
}

function parseVerify(text, valid) {
  const out = new Map(); let dropped = 0;
  for (const raw of String(text || "").replace(/```[a-z]*/gi, "").split(/\r?\n/)) {
    const line = raw.trim().replace(/^[-*•]\s+/, ""); if (!line) continue;
    const m = line.match(/^(\d{1,3})\s*\|\s*(YA|TIDAK|RAGU)\b\s*(?:\|\s*(.*))?$/i);
    if (!m) { dropped++; continue; }
    const n = Number(m[1]); if (!valid.has(n)) { dropped++; continue; }
    const v = m[2].toUpperCase(), fix = clip((m[3] || "").replace(/\s+/g, " ").trim(), VERIFY_MAX_TEXT);
    const verdict = v === "YA" ? "ok" : v === "TIDAK" ? "no" : "unsure", prev = out.get(n);
    if (prev && prev.verdict !== verdict) { out.set(n, { n, verdict: "unsure", fix: "" }); dropped++; continue; }   // jawaban bertentangan = tidak pasti
    out.set(n, { n, verdict, fix: v === "TIDAK" && fix !== "-" ? fix : "" });
  }
  return { results: [...out.values()], dropped };
}

// Permintaan teks (tanpa gambar). search=true memasang alat Google Search; bila model/kunci menolaknya (400) atau kuota alat itu habis (429),
// diulang tanpa alat dan grounded=false dilaporkan, supaya verifikasi tetap berjalan (dengan pengetahuan model saja).
async function geminiAsk(env, key, model, prompt, search, tally) {
  const body = withSearch => JSON.stringify({
    contents: [{ role: "user", parts: [{ text: prompt }] }],
    ...(withSearch ? { tools: [{ googleSearch: {} }] } : {}),
    generationConfig: { temperature: withSearch ? 1 : 0, maxOutputTokens: 4096 },   // Google menyarankan suhu 1.0 untuk grounding
  });
  const run = async withSearch => {
    for (let attempt = 0; ; attempt++) {
      try { return await geminiFetch(env, key, `/models/${encodeURIComponent(model)}:generateContent`, { method: "POST", body: body(withSearch) }, tally); }
      catch (e) { if (e instanceof GeminiError && e.kind === "overload" && attempt === 0) { await sleep(Number(env.RETRY_DELAY_MS ?? 1500)); continue; } throw e; }
    }
  };
  let j, usedSearch = false;
  if (search) {
    try { j = await run(true); usedSearch = true; }
    catch (e) { if (e instanceof GeminiError && (e.kind === "bad" || e.kind === "quota")) j = await run(false); else throw e; }
  } else j = await run(false);
  const cand = j?.candidates?.[0];
  const text = (cand?.content?.parts || []).filter(p => typeof p.text === "string" && !p.thought).map(p => p.text).join("\n").trim();
  if (!text) {
    const why = j?.promptFeedback?.blockReason ? `diblokir (${j.promptFeedback.blockReason})` : cand?.finishReason ? `berhenti: ${cand.finishReason}` : "balasan kosong";
    throw new GeminiError(`Gemini tidak memberi teks (${why}).`, "other");
  }
  const gm = cand?.groundingMetadata, grounded = usedSearch && !!gm && ((gm.webSearchQueries || []).length > 0 || (gm.groundingChunks || []).length > 0);
  return { text, grounded, finishReason: cand?.finishReason || "" };
}

async function handleVerify(body, env) {
  const keys = collectApiKeys(env);
  if (!keys.length) return reply({ ok: false, error: "Verifikasi tipe HP butuh Gemini: tambahkan Secret GEMINI_API_KEY (atau GEMINI_API_KEY1, GEMINI_API_KEY2, ... bila punya beberapa kunci) di Worker." }, 503);
  const raw = Array.isArray(body.units) ? body.units : [];
  if (!raw.length || raw.length > VERIFY_MAX_UNITS) return reply({ ok: false, error: `Jumlah tipe untuk diperiksa harus 1 sampai ${VERIFY_MAX_UNITS}.` }, 400);
  const units = [], valid = new Set();
  for (const u of raw) {
    const n = Number(u && u.n), text = clip(String(u && u.text || "").replace(/[\r\n|]+/g, " ").replace(/\s+/g, " ").trim(), VERIFY_MAX_TEXT);
    if (!Number.isInteger(n) || n < 1 || n > 999 || !text || valid.has(n)) continue;
    valid.add(n); units.push({ n, brands: clip(String(u.brands || "").replace(/[\r\n|]+/g, " ").replace(/\s+/g, " ").trim(), VERIFY_MAX_BRANDS) || "-", text });
  }
  if (!units.length) return reply({ ok: false, error: "Tidak ada tipe yang valid untuk diperiksa." }, 400);
  const warnings = [];
  const tally = { n: 0, max: MAX_GEMINI_CALLS };
  let models;
  try { models = (await resolveModels(env, keys, warnings, tally)).slice(0, MAX_MODELS_TRIED); }
  catch (e) { return reply({ ok: false, error: clip(gemmsg(e), 300) || "Verifikasi tipe HP gagal.", warnings }, 502); }
  const ctx = { keys, models, tally, lease: leaseStart(keys) };
  const out = await withKeyRotation(ctx, env, "Verifikasi tipe HP", warnings, async (key, model) => {
    const { text, grounded, finishReason } = await geminiAsk(env, key, model, verifyPrompt(units), true, tally);
    const p = parseVerify(text, valid);
    if (!p.results.length) throw new GeminiError(`${model} membalas dengan format yang tidak dikenali.`, "other");
    if (/MAX_TOKENS/i.test(finishReason)) warnings.push("Balasan AI terpotong; sebagian tipe belum terperiksa.");
    return { version: VERSION, model, grounded, requested: units.length, results: p.results, dropped: p.dropped };
  });
  if (!out.result) return reply({ ok: false, error: clip(gemmsg(out.error || new GeminiError("Tidak ada model Gemini yang bisa dipakai.", "missing")), 300) || "Verifikasi tipe HP gagal.", warnings }, 502);
  return reply({ ok: true, ...out.result, warnings, keys: keysSummary(keys) });
}

// ---------------------------------------------------------------- penanganan permintaan
const gemmsg = e => e instanceof GeminiError
  ? (e.kind === "key" ? "Kunci Gemini ditolak Google. Periksa Secret GEMINI_API_KEY1, GEMINI_API_KEY2, ... (kunci baru bisa dibuat di aistudio.google.com). "
    : e.kind === "quota" ? "Kuota gratis Gemini sedang habis (per menit atau per hari). Tunggu beberapa menit atau coba lagi besok. "
    : "") + e.message
  : String(e?.message || e);

// ---------------------------------------------------------------- baris kembar antar foto (foto bertumpuk)
// Foto nota yang bertumpuk (bagian bawah ikut terfoto di foto berikutnya) membuat baris yang sama terbaca dua kali
// sehingga total nota jadi dobel. Hanya baris dari foto TEPAT SEBELUMNYA dalam nota yang sama yang dibandingkan
// (nota dipisah oleh foto yang memuat "Total"), dan jatah jumlah baris dihitung supaya baris sah tidak hilang.
const rowKeyOf = it => [
  String((it && it.name) || "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim(),
  Math.max(1, Number(it && it.qty) || 1),
  Math.max(0, Number(it && it.buy_price) || 0),
  Math.max(0, Number(it && it.line_total) || 0)
].join("|");
const rowsQty = rows => (rows || []).reduce((s, it) => s + Math.max(1, Number(it && it.qty) || 1), 0);
function dedupeOverlappingRows(photos) {
  const dropped = [];
  let prev = null;
  const kept = (Array.isArray(photos) ? photos : []).map(p => {
    const rows = Array.isArray(p && p.items) ? p.items : [];
    const budget = new Map();
    if (prev) prev.forEach(k => budget.set(k, (budget.get(k) || 0) + 1));
    const mine = [];
    rows.forEach(it => {
      const key = rowKeyOf(it), left = budget.get(key) || 0;
      if (left > 0) { budget.set(key, left - 1); dropped.push({ foto: num(p && p.index) + 1, name: clip((it && it.name) || "", 60) }); return; }
      mine.push(it);
    });
    prev = mine.map(rowKeyOf);
    if (num(p && p.printedTotal) > 0) prev = null;        // "Total" tercetak: nota ini selesai, foto berikutnya nota baru
    return mine;
  });
  return { items: kept.reduce((all, mine) => all.concat(mine), []), dropped };
}

async function handle(request, env) {
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
  // Firebase Web API key mengidentifikasi proyek dan memang bersifat publik.
  if (request.method === "GET" && new URL(request.url).pathname === "/client-config") {
    return reply({ projectId: "stoky-ff1be", firebaseApiKey: FIREBASE_AUTH_API_KEY });
  }
  const keys = collectApiKeys(env);
  if (request.method === "GET") {
    // Health checks are public and never contact an AI provider.
    if (!request.headers.has("Authorization")) {
      return reply({ ok: true, worker: "StokHP", version: VERSION, aiBinding: !!env.AI, features: ["read", "verify"] });
    }
    const uid = await verifyFirebaseIdToken(request);
    if (!uid) return reply({ ok: false, error: "Sesi autentikasi AI tidak valid." }, 401);
    if (!allowAuthenticatedRequest(uid)) return reply({ ok: false, error: "Batas pemakaian AI sementara tercapai." }, 429);
    const out = { ok: true, worker: "StokHP", version: VERSION, aiBinding: !!env.AI, model: env.AI_MODEL || DEFAULT_LLAMA, features: ["read", "verify"], gemini: { configured: keys.length > 0 } };
    if (keys.length) {
      out.gemini.keys = keysSummary(keys);               // jumlah kunci siap + yang sedang cooldown (nilai kunci tidak pernah ditampilkan)
      const key = rotationOrder(keys, 0)[0] || soonestKey(keys);
      try {                                              // memanggil daftar model = sekaligus menguji kunci
        const all = await listGeminiModels(env, key), ranked = rankModels(all), forced = forcedModels(env);
        out.gemini.models = (forced.length ? forced : ranked).slice(0, MAX_MODELS_TRIED);
        if (!forced.length && ranked.length) modelCache = { at: Date.now(), key: key.id, names: ranked };
        const known = new Set(all.map(m => String(m.name || "").replace(/^models\//, "")));
        const missing = forced.filter(m => !known.has(m));
        if (missing.length) out.gemini.warning = `Model ini tidak ada di daftar kunci Anda: ${missing.join(", ")}. Kosongkan GEMINI_MODEL agar dipilih otomatis.`;
        if (!out.gemini.models.length) out.gemini.error = "Tidak ada model Gemini yang mendukung pembacaan gambar untuk kunci ini.";
      } catch (e) { out.gemini.error = clip(gemmsg(e), 300); if (e instanceof GeminiError) coolKey(key, e, env); }
      out.gemini.keys = keysSummary(keys);
    }
    out.ready = (out.gemini.configured && !out.gemini.error) || out.aiBinding;
    return reply(out);
  }
  if (request.method !== "POST") return reply({ ok: false, error: "Gunakan POST dari aplikasi StokHP (atau GET untuk tes)." }, 405);
  const length = request.headers.get("Content-Length");
  if (length !== null && (!/^\d+$/.test(length) || Number(length) > MAX_REQUEST_BYTES))
    return reply({ ok: false, error: "Permintaan terlalu besar atau ukuran tidak valid." }, 413);
  const uid = await verifyFirebaseIdToken(request);
  if (!uid) return reply({ ok: false, error: "Sesi autentikasi AI tidak valid. Periksa koneksi dan coba lagi." }, 401);
  if (!allowAuthenticatedRequest(uid)) return reply({ ok: false, error: "Batas pemakaian AI sementara tercapai. Coba lagi nanti." }, 429);
  if (!keys.length && !env.AI) return reply({ ok: false, error: "Belum ada pembaca AI. Tambahkan Secret GEMINI_API_KEY (kunci gratis dari aistudio.google.com), atau GEMINI_API_KEY1, GEMINI_API_KEY2, ... bila punya beberapa kunci, di Settings > Variables and Secrets; atau pasang binding Workers AI bernama AI." }, 500);

  let body;
  try { body = await readBoundedJson(request); }
  catch (error) {
    if (error instanceof RangeError) return reply({ ok: false, error: "Permintaan terlalu besar." }, 413);
    return reply({ ok: false, error: "Isi permintaan bukan JSON yang valid. Perbarui aplikasi StokHP ke versi terbaru." }, 400);
  }
  if (!body || typeof body !== "object" || Array.isArray(body)) return reply({ ok: false, error: "Body tidak valid." }, 400);

  if (body && body.action === "verify") return handleVerify(body, env);

  const images = Array.isArray(body.imageData) ? body.imageData : [body.imageData];
  const ocrTexts = Array.isArray(body.imageOcrTexts) ? body.imageOcrTexts : [];
  const cands = Array.isArray(body.imageCandidates) ? body.imageCandidates : [];
  if (!images.length || images.length > MAX_IMAGES || !images[0]) return reply({ ok: false, error: `Jumlah foto harus 1 sampai ${MAX_IMAGES}.` }, 400);
  for (let i = 0; i < images.length; i++)
    if (typeof images[i] !== "string" || !/^data:image\/(png|jpeg|jpg|webp);base64,/i.test(images[i])) return reply({ ok: false, error: `Data foto ke-${i + 1} tidak valid.` }, 400);

  const warnings = [];
  const tally = { n: 0, max: MAX_GEMINI_CALLS };         // batas panggilan-keluar per permintaan (paket gratis Cloudflare = 50)
  const ctx = { keys, models: [], tally, lease: leaseStart(keys) };
  if (keys.length) {
    try { ctx.models = (await resolveModels(env, keys, warnings, tally)).slice(0, MAX_MODELS_TRIED); }
    catch (e) { warnings.push(gemmsg(e)); }              // kunci bermasalah sejak awal: sisa pekerjaan lewat jalur cadangan
  }
  // Satu foto = satu pekerjaan. Foto yang gagal TIDAK menggagalkan foto lain, dan sampai parallelLimit(env, keys, ...) pekerjaan
  // dijalankan bersamaan, masing-masing pada kunci Gemini yang berbeda (karena itu jumlahnya dibatasi jumlah kunci sehat).
  const readOne = async i => {
    const label = `Foto ${i + 1}`; const local = [];
    let photo = null, firstErr = null;
    if (ctx.models.length) {
      try { photo = await readPhotoWithGemini(ctx, env, images[i], label, local); }
      catch (e) { firstErr = e; if (env.AI && e?.kind !== "budget") local.push(`${label}: ${gemmsg(e)} Memakai cadangan Workers AI.`); }
    }
    if (!photo && env.AI && firstErr?.kind !== "budget") {
      try { photo = await readPhotoWithLlama(env, images[i], Array.isArray(cands[i]) ? cands[i].slice(0, 40) : [], ocrTexts[i] || "", label, local); }
      catch (e) { if (!firstErr) firstErr = e; }
    }
    const budgetExceeded = firstErr?.kind === "budget";
    if (!photo) { local.push(`${label}: ${gemmsg(firstErr)}`); photo = { source: "none", model: "", printedTotal: 0, printedQty: 0, items: [], ...(budgetExceeded ? { budgetExceeded: true } : {}) }; }
    return { index: i, photo, local };
  };
  const parallel = parallelLimit(env, keys, images.length);
  const results = new Array(images.length);
  for (let i = 0; i < images.length; i += parallel) {
    const jobs = []; for (let j = i; j < Math.min(i + parallel, images.length); j++) jobs.push(readOne(j));
    (await Promise.all(jobs)).forEach(r => { results[r.index] = r; });
  }
  const photos = [];
  for (let i = 0; i < images.length; i++) { warnings.push(...results[i].local); photos.push({ index: i, ...results[i].photo }); }
  if (photos.every(p => p.source === "none")) {
    const allBudget = photos.every(p => p.budgetExceeded);
    const s = keysSummary(keys);
    const note = !allBudget && keys.length > 1 ? `Kunci Gemini: ${s.ready} dari ${s.total} siap; ${s.cooling.length ? s.cooling.map(k => `${k.label} cooldown ~${k.retryInSec} detik`).join(", ") : "kunci lain sedang cooldown"}. ` : "";
    return reply({ ok: false, error: clip(note + warnings.join(" "), 400) || "Semua foto gagal dibaca.", warnings }, allBudget ? 429 : 502);
  }
  let rows = photos.flatMap(p => p.items);
  const dedupe = dedupeOverlappingRows(photos);
  if (dedupe.dropped.length) {
    // Pengaman: bila hasil apa adanya sudah cocok dengan "Total Kuantitas" nota, baris tidak dibuang.
    const printedQty = photos.reduce((s, p) => s + Math.max(0, num(p && p.printedQty)), 0);
    const undone = printedQty > 0 && rowsQty(rows) === printedQty && rowsQty(dedupe.items) !== printedQty;
    if (undone) warnings.push(`${dedupe.dropped.length} baris kembar antar foto TIDAK dibuang karena jumlahnya sudah cocok dengan jumlah item di nota; periksa foto.`);
    else { rows = dedupe.items; warnings.push(`${dedupe.dropped.length} baris dobel dari foto yang bertumpuk dibuang otomatis (total tidak dobel).`); }
  }
  const items = rows.map((it, n) => ({ ...it, sku: `AI-${String(n + 1).padStart(3, "0")}` }));
  return reply({ ok: true, totalImages: images.length, totalItems: items.length, items, photos, warnings, keys: keysSummary(keys) });
}

export default {
  async fetch(request, env) {
    try { return await handle(request, env); }
    catch (error) { return reply({ ok: false, error: clip(error?.message || "Gagal memproses nota.", 300) }, 500); }
  },
};
