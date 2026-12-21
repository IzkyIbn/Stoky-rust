// Worker StokHP v8 (Cloudflare Workers).
// Pembaca nota utama: Google Gemini (paket gratis Google AI Studio) lewat API resmi generativelanguage.googleapis.com.
// Cadangan: Workers AI (Llama 3.2 Vision) bila binding "AI" dipasang. Worker SELALU membalas JSON valid, termasuk saat error.
// Model tidak diminta membuat JSON: ia membalas baris sederhana "ROW|no|qty|harga_satuan|subtotal|nama"; Worker yang menyusun JSON.
// Baris terpotong atau rusak dibuang dan dilaporkan sebagai peringatan, tidak pernah ditebak.
// GET pada URL Worker = tes koneksi.
// v8: POST {action:"verify", units:[{n, brands, text}]} memeriksa apakah tiap tipe HP benar-benar ada (Gemini + Google Search; bila alat
// pencarian ditolak, memakai pengetahuan model saja dan melaporkan grounded:false). Dipanggil aplikasi setelah foto dibaca.
//
// Pengaturan di dashboard Worker (Settings > Variables and Secrets):
//   GEMINI_API_KEY  (Secret, wajib untuk Gemini)  kunci dari https://aistudio.google.com/
//   GEMINI_MODEL    (opsional) satu atau beberapa nama model dipisah koma; bila kosong, model dipilih otomatis dari
//                   daftar model yang tersedia untuk kunci Anda (nama model Google sering berganti).
//   APP_TOKEN       (opsional, Secret) bila diisi, aplikasi wajib mengirim token yang sama (cegah orang lain memakai kuota Anda).
//   AI              (opsional) binding Workers AI untuk cadangan Llama; AI_MODEL (opsional) mengganti model Llama.
const VERSION = "8";
const CORS = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Methods": "GET, POST, OPTIONS", "Access-Control-Allow-Headers": "Content-Type, X-App-Token" };
const GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta";
// Dipakai HANYA bila daftar model tidak bisa diambil (mis. jaringan putus). Nama dari dokumentasi Google (Des 2026).
const GEMINI_LAST_RESORT = ["gemini-3.8-flash", "gemini-3.5-flash-lite"];
const DEFAULT_LLAMA = "@cf/meta/llama-3.2-11b-vision-instruct";
const MAX_IMAGES = 10, MAX_NAME = 1000, MAX_MODELS_TRIED = 4, GEMINI_TIMEOUT_MS = 70000;

const reply = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: { ...CORS, "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" } });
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

// ---------------------------------------------------------------- Gemini
class GeminiError extends Error {
  constructor(message, kind, status) { super(message); this.kind = kind; this.status = status || 0; }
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

async function geminiFetch(env, path, init = {}) {
  const ctl = new AbortController(); const timer = setTimeout(() => ctl.abort(), GEMINI_TIMEOUT_MS);
  let res, bodyText;
  try {
    res = await fetch(`${GEMINI_BASE}${path}`, { ...init, headers: { "x-goog-api-key": env.GEMINI_API_KEY, ...(init.body ? { "Content-Type": "application/json" } : {}) }, signal: ctl.signal });
    bodyText = await res.text();
  } catch (e) {
    throw new GeminiError(ctl.signal.aborted ? "Gemini terlalu lama membalas." : `Tidak dapat menghubungi Gemini: ${clip(e?.message || e, 120)}`, "net");
  } finally { clearTimeout(timer); }
  if (!res.ok) throw new GeminiError(`Gemini HTTP ${res.status}: ${apiMessage(bodyText)}`, classify(res.status, bodyText), res.status);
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
async function listGeminiModels(env) {
  const all = []; let token = "";
  for (let page = 0; page < 6; page++) {
    const j = await geminiFetch(env, `/models?pageSize=200${token ? `&pageToken=${encodeURIComponent(token)}` : ""}`);
    all.push(...(Array.isArray(j.models) ? j.models : []));
    token = j.nextPageToken || ""; if (!token) break;
  }
  return all;
}
let modelCache = { at: 0, key: "", names: [] };
const forcedModels = env => String(env.GEMINI_MODEL || "").split(",").map(s => s.trim().replace(/^models\//, "")).filter(Boolean);
async function pickGeminiModels(env, fresh = false) {
  const forced = forcedModels(env);
  if (forced.length) return forced;
  if (!fresh && modelCache.names.length && modelCache.key === env.GEMINI_API_KEY && Date.now() - modelCache.at < 3600000) return modelCache.names;
  try {
    const names = rankModels(await listGeminiModels(env));
    if (names.length) { modelCache = { at: Date.now(), key: env.GEMINI_API_KEY, names }; return names; }
  } catch (e) { if (e instanceof GeminiError && (e.kind === "key" || e.kind === "quota")) throw e; }
  return GEMINI_LAST_RESORT;
}

function dataUrlParts(dataUrl) {
  const m = /^data:image\/(png|jpeg|jpg|webp);base64,([A-Za-z0-9+/=\s]+)$/i.exec(String(dataUrl || ""));
  if (!m) throw new GeminiError("Data foto tidak valid.", "bad");
  return { mime: `image/${m[1].toLowerCase() === "jpg" ? "jpeg" : m[1].toLowerCase()}`, data: m[2].replace(/\s+/g, "") };
}

// Satu panggilan generateContent. Gambar lebih dulu, teks sesudahnya (anjuran dokumentasi Google untuk gambar + teks).
async function geminiGenerate(env, model, imageData, prompt) {
  const { mime, data } = dataUrlParts(imageData);
  const body = (withRes) => JSON.stringify({
    contents: [{ role: "user", parts: [{ inline_data: { mime_type: mime, data } }, { text: prompt }] }],
    generationConfig: { temperature: 0, maxOutputTokens: 8192, ...(withRes ? { mediaResolution: "MEDIA_RESOLUTION_HIGH" } : {}) },
  });
  const run = async withRes => {
    for (let attempt = 0; ; attempt++) {
      try { return await geminiFetch(env, `/models/${encodeURIComponent(model)}:generateContent`, { method: "POST", body: body(withRes) }); }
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

async function readPhotoWithGemini(env, imageData, label, warnings) {
  const models = (await pickGeminiModels(env)).slice(0, MAX_MODELS_TRIED);
  let lastErr = null;
  for (const model of models) {
    try {
      const { text, finishReason } = await geminiGenerate(env, model, imageData, READ_PROMPT);
      const p = parseRead(text);
      if (!p.rows.length && !/^\s*NONE\s*$/i.test(text)) { lastErr = new GeminiError(`${model} membalas dengan format yang tidak dikenali.`, "other"); continue; }
      if (p.dropped) warnings.push(`${label}: ${p.dropped} baris balasan AI rusak dan dibuang.`);
      if (/MAX_TOKENS/i.test(finishReason)) warnings.push(`${label}: balasan AI terpotong; baris terakhir mungkin hilang.`);
      return { source: "gemini", model, printedTotal: p.total, printedQty: p.qty, items: p.rows.map(finalizeRow) };
    } catch (e) {
      if (!(e instanceof GeminiError)) throw e;
      lastErr = e;
      if (e.kind === "key") throw e;                // kunci salah: model lain pasti gagal juga
    }
  }
  throw lastErr || new GeminiError("Tidak ada model Gemini yang bisa dipakai.", "missing");
}

// ---------------------------------------------------------------- Cadangan: Workers AI (Llama 3.2 Vision), logika v6
function modelText(r) {
  for (const v of [r?.response, r?.result?.response, r?.output_text, r?.text]) if (typeof v === "string" && v.trim()) return v.trim();
  return typeof r === "string" ? r : "";
}
const isLicenseError = e => /5016|agree|license|acceptable use/i.test(String(e?.message || e));
async function runLlama(env, model, input) {
  try { return await env.AI.run(model, input); }
  catch (e) {
    if (!/llama-3\.2/.test(model) || !isLicenseError(e)) throw e;
    try { await env.AI.run(model, { prompt: "agree" }); } catch (_) { /* mungkin sudah disetujui */ }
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
  const list = cands.map((c, i) => `${i + 1}|${c.qty}|${c.buy_price}|${clip(c.name, 60)}`).join("\n");
  return `Ini foto nota sparepart HP. Di bawah ini KANDIDAT barang hasil OCR (format: nomor|qty|harga_satuan|nama singkat).
Cocokkan setiap kandidat dengan foto. qty = kolom Qty (atau x1/x2). harga_satuan = harga SATUAN, bukan subtotal. Rupiah angka bulat tanpa titik.

ATURAN BALASAN (hanya baris, tanpa JSON, tanpa markdown, tanpa penjelasan):
- Untuk SETIAP kandidat: nomor|qty|harga_satuan
- Barang di foto yang tidak ada di kandidat: TAMBAH|qty|harga_satuan|nama lengkap
- Kandidat yang bukan barang (total, header): HAPUS|nomor
- Jika ragu pada sebuah angka, salin angka kandidat. Jangan menebak.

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
const normLlama = it => { const qty = saneQty(it.qty) ? it.qty : 1, unit = Math.max(0, num(it.buy_price)); return { no: 0, name: clip(it.name, MAX_NAME).trim(), category: it.category || "", phone_brand: it.phone_brand || "", part_brand: it.part_brand || "", qty, buy_price: unit, sell_price: 0, line_total: unit * qty, verified: !!it.verified, price_kind: "unit", name_unsure: true }; };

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
      const near = !item.buy_price || (ai.buy_price >= item.buy_price * 0.4 && ai.buy_price <= item.buy_price * 2.5);
      if (!c.verified && ai.buy_price >= 1000 && near) item.buy_price = ai.buy_price;
      if (!c.verified && saneQty(ai.qty)) item.qty = ai.qty;
      if (c.verified && (ai.buy_price !== item.buy_price || ai.qty !== item.qty)) warnings.push(`${label}: baris ${i + 1} berbeda antara OCR dan AI (OCR lolos cek hitung, dipakai OCR).`);
      item.line_total = item.buy_price * item.qty;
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
async function geminiAsk(env, model, prompt, search) {
  const body = withSearch => JSON.stringify({
    contents: [{ role: "user", parts: [{ text: prompt }] }],
    ...(withSearch ? { tools: [{ googleSearch: {} }] } : {}),
    generationConfig: { temperature: withSearch ? 1 : 0, maxOutputTokens: 4096 },   // Google menyarankan suhu 1.0 untuk grounding
  });
  const run = async withSearch => {
    for (let attempt = 0; ; attempt++) {
      try { return await geminiFetch(env, `/models/${encodeURIComponent(model)}:generateContent`, { method: "POST", body: body(withSearch) }); }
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
  if (!env.GEMINI_API_KEY) return reply({ ok: false, error: "Verifikasi tipe HP butuh Gemini: tambahkan Secret GEMINI_API_KEY di Worker." }, 503);
  const raw = Array.isArray(body.units) ? body.units : [];
  if (!raw.length || raw.length > VERIFY_MAX_UNITS) return reply({ ok: false, error: `Jumlah tipe untuk diperiksa harus 1 sampai ${VERIFY_MAX_UNITS}.` }, 400);
  const units = [], valid = new Set();
  for (const u of raw) {
    const n = Number(u && u.n), text = clip(String(u && u.text || "").replace(/[\r\n|]+/g, " ").replace(/\s+/g, " ").trim(), VERIFY_MAX_TEXT);
    if (!Number.isInteger(n) || n < 1 || n > 999 || !text || valid.has(n)) continue;
    valid.add(n); units.push({ n, brands: clip(String(u.brands || "").replace(/[\r\n|]+/g, " ").replace(/\s+/g, " ").trim(), VERIFY_MAX_BRANDS) || "-", text });
  }
  if (!units.length) return reply({ ok: false, error: "Tidak ada tipe yang valid untuk diperiksa." }, 400);
  const models = (await pickGeminiModels(env)).slice(0, MAX_MODELS_TRIED); let lastErr = null;
  for (const model of models) {
    try {
      const { text, grounded, finishReason } = await geminiAsk(env, model, verifyPrompt(units), true);
      const p = parseVerify(text, valid);
      if (!p.results.length) { lastErr = new GeminiError(`${model} membalas dengan format yang tidak dikenali.`, "other"); continue; }
      const warnings = [];
      if (/MAX_TOKENS/i.test(finishReason)) warnings.push("Balasan AI terpotong; sebagian tipe belum terperiksa.");
      return reply({ ok: true, version: VERSION, model, grounded, requested: units.length, results: p.results, dropped: p.dropped, warnings });
    } catch (e) {
      if (!(e instanceof GeminiError)) throw e;
      lastErr = e; if (e.kind === "key") break;
    }
  }
  return reply({ ok: false, error: clip(gemmsg(lastErr), 300) || "Verifikasi tipe HP gagal." }, 502);
}

// ---------------------------------------------------------------- penanganan permintaan
const gemmsg = e => e instanceof GeminiError
  ? (e.kind === "key" ? "Kunci Gemini (GEMINI_API_KEY) ditolak Google. Buat kunci baru di aistudio.google.com lalu simpan sebagai Secret Worker. "
    : e.kind === "quota" ? "Kuota gratis Gemini sedang habis (per menit atau per hari). Tunggu beberapa menit atau coba lagi besok. "
    : "") + e.message
  : String(e?.message || e);

async function handle(request, env) {
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
  if (env.APP_TOKEN && request.headers.get("X-App-Token") !== env.APP_TOKEN) return reply({ ok: false, error: "Token akses Worker salah atau belum diisi. Isi di aplikasi: Pengaturan AI." }, 401);
  if (request.method === "GET") {
    const out = { ok: true, worker: "StokHP", version: VERSION, aiBinding: !!env.AI, model: env.AI_MODEL || DEFAULT_LLAMA, features: ["read", "verify"], gemini: { configured: !!env.GEMINI_API_KEY } };
    if (env.GEMINI_API_KEY) {
      try {                                   // memanggil daftar model = sekaligus menguji kunci
        const all = await listGeminiModels(env), ranked = rankModels(all), forced = forcedModels(env);
        out.gemini.models = (forced.length ? forced : ranked).slice(0, MAX_MODELS_TRIED);
        if (!forced.length && ranked.length) modelCache = { at: Date.now(), key: env.GEMINI_API_KEY, names: ranked };
        const known = new Set(all.map(m => String(m.name || "").replace(/^models\//, "")));
        const missing = forced.filter(m => !known.has(m));
        if (missing.length) out.gemini.warning = `Model ini tidak ada di daftar kunci Anda: ${missing.join(", ")}. Kosongkan GEMINI_MODEL agar dipilih otomatis.`;
        if (!out.gemini.models.length) out.gemini.error = "Tidak ada model Gemini yang mendukung pembacaan gambar untuk kunci ini.";
      } catch (e) { out.gemini.error = clip(gemmsg(e), 300); }
    }
    out.ready = (out.gemini.configured && !out.gemini.error) || out.aiBinding;
    return reply(out);
  }
  if (request.method !== "POST") return reply({ ok: false, error: "Gunakan POST dari aplikasi StokHP (atau GET untuk tes)." }, 405);
  if (!env.GEMINI_API_KEY && !env.AI) return reply({ ok: false, error: "Belum ada pembaca AI. Tambahkan Secret GEMINI_API_KEY (kunci gratis dari aistudio.google.com) di Settings > Variables and Secrets, atau pasang binding Workers AI bernama AI." }, 500);

  let body;
  try { body = await request.json(); }
  catch (_) { return reply({ ok: false, error: "Isi permintaan bukan JSON yang valid. Perbarui aplikasi StokHP ke versi terbaru." }, 400); }

  if (body && body.action === "verify") return handleVerify(body, env);

  const images = Array.isArray(body.imageData) ? body.imageData : [body.imageData];
  const ocrTexts = Array.isArray(body.imageOcrTexts) ? body.imageOcrTexts : [];
  const cands = Array.isArray(body.imageCandidates) ? body.imageCandidates : [];
  if (!images.length || images.length > MAX_IMAGES || !images[0]) return reply({ ok: false, error: `Jumlah foto harus 1 sampai ${MAX_IMAGES}.` }, 400);
  for (let i = 0; i < images.length; i++)
    if (typeof images[i] !== "string" || !/^data:image\/(png|jpeg|jpg|webp);base64,/i.test(images[i])) return reply({ ok: false, error: `Data foto ke-${i + 1} tidak valid.` }, 400);

  const warnings = [], photos = [];
  for (let i = 0; i < images.length; i++) {            // berurutan: menjaga batas permintaan per menit paket gratis
    const label = `Foto ${i + 1}`; let photo = null, firstErr = null;
    if (env.GEMINI_API_KEY) {
      try { photo = await readPhotoWithGemini(env, images[i], label, warnings); }
      catch (e) { firstErr = e; if (env.AI) warnings.push(`${label}: ${gemmsg(e)} Memakai cadangan Workers AI.`); }
    }
    if (!photo && env.AI) {
      try { photo = await readPhotoWithLlama(env, images[i], Array.isArray(cands[i]) ? cands[i].slice(0, 40) : [], ocrTexts[i] || "", label, warnings); }
      catch (e) { if (!firstErr) firstErr = e; }
    }
    if (!photo) { warnings.push(`${label}: ${gemmsg(firstErr)}`); photo = { source: "none", model: "", printedTotal: 0, printedQty: 0, items: [] }; }
    photos.push({ index: i, ...photo });
  }
  if (photos.every(p => p.source === "none")) return reply({ ok: false, error: clip(warnings.join(" "), 400) || "Semua foto gagal dibaca.", warnings }, 502);
  const items = photos.flatMap(p => p.items).map((it, n) => ({ ...it, sku: `AI-${String(n + 1).padStart(3, "0")}` }));
  return reply({ ok: true, totalImages: images.length, totalItems: items.length, items, photos, warnings });
}

export default {
  async fetch(request, env) {
    try { return await handle(request, env); }
    catch (error) { return reply({ ok: false, error: clip(error?.message || "Gagal memproses nota.", 300) }, 500); }
  },
};
