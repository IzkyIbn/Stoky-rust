// Verifikasi merek & tipe HP pada nama barang hasil baca AI. Fungsi murni (tanpa DOM) agar bisa diuji di Node.
// Dimuat sebelum 07-ai.js. Alur: (1) fixBrandTypos membetulkan salah-eja merek yang JELAS (OPPQ -> OPPO),
// (2) extractModelUnits memecah nama menjadi tipe-tipe HP, (3) Worker bertanya ke Gemini (dengan Google Search) apakah tiap tipe benar-benar ada,
// (4) applyModelVerdicts memakai jawabannya: koreksi otomatis HANYA bila usulan berbeda paling banyak 1 karakter dari tulisan asli,
// selain itu baris ditandai kuning dengan daftar tipe yang tidak ditemukan. Nama tidak pernah ditebak/diubah di luar aturan itu.

const BRAND_WORDS = ['OPPO', 'VIVO', 'REALME', 'XIAOMI', 'REDMI', 'POCO', 'SAMSUNG', 'SAM', 'INFINIX', 'TECNO', 'ITEL', 'HUAWEI', 'HONOR', 'NOKIA', 'ASUS', 'LENOVO', 'MOTOROLA', 'SONY', 'PHILIPS', 'ZTE', 'IPHONE', 'APPLE', 'MEIZU', 'ONEPLUS', 'GOOGLE', 'PIXEL'];
const BRAND_CANON = { SAM: 'Samsung', SAMSUNG: 'Samsung', REDMI: 'Xiaomi Redmi', POCO: 'Xiaomi Poco', XIAOMI: 'Xiaomi', IPHONE: 'Apple iPhone', APPLE: 'Apple iPhone', GOOGLE: 'Google', PIXEL: 'Google Pixel', ONEPLUS: 'OnePlus' };
// Kata seri/penanda yang bukan merek: tidak boleh "dikoreksi" menjadi merek.
const SERIES_WORDS = new Set(['HOT', 'SMART', 'NOTE', 'SPARK', 'POVA', 'CAMON', 'NARZO', 'PRO', 'PLUS', 'MAX', 'LITE', 'ULTRA', 'NEO', 'AIR', 'MUSIC', 'NUBIA', 'ZERO', 'PHANTOM', 'POP', 'VISION', 'FLEX', 'UNIV', 'UNIVERSAL', 'RENO', 'FIND', 'BLADE', 'GALAXY', 'MOTO', 'EDGE', 'PLAY', 'POWER', 'ITEM', 'BLACK', 'SUPER', 'MEETOO', 'ORI']);
const PRODUCT_PREFIX = /^(?:LCD\s*\+?\s*TS|LCD|BATERAI|BATRE|BATTERY|FLEX(?:IBLE)?(?:\s+(?:VOL|ON\/OFF|OFF|ON|POWER|TOMBOL))*|PAPAN\s+CAS|KONEKTOR(?:\s+CAS)?|TOMBOL(?:\s+LUAR)?|KAMERA|SPEAKER|BUZZER)\b\s*/i;
const QUALITY_TAIL = /\s+(?:BLACK\s+)*(?:UNIVERSAL\s+)?(?:ORI\s+SUPER|OG\s+SUPER|MEETOO|ORI\s+120\s*%.*|BLACK)\s*$/i;
const BATTERY_CODE = /^(?:BLP|BT|BN|BM|BP|HB|EB|BL|BLT|BLS)[-\s]?\d/i;       // kode baterai bukan tipe HP
const VERIFY_MAX_TEXT = 40;

// Jarak Levenshtein untuk string pendek.
const editDistance = (a, b) => {
  a = String(a); b = String(b);
  if (a === b) return 0;
  if (!a.length) return b.length; if (!b.length) return a.length;
  let prev = Array.from({ length: b.length + 1 }, (_, j) => j);
  for (let i = 1; i <= a.length; i++) {
    const cur = [i];
    for (let j = 1; j <= b.length; j++) cur[j] = Math.min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    prev = cur;
  }
  return prev[b.length];
};

// Satu kata merek di awal bagian nama -> merek baku, atau null. Salah-eja 1 karakter (OPPQ, REALMF, VlVO) dipulihkan hanya untuk kata
// berhuruf saja, bukan kata seri (HOT, SPARK...), dan hanya bila kata berikutnya terlihat seperti tipe (mengandung angka atau kata seri).
const matchBrandWord = (word, nextWord) => {
  const w = String(word || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (!w) return null;
  if (BRAND_WORDS.includes(w)) return { word: w, fixed: false };
  const typoShape = /^[A-Z01Il]{4,10}$/i.test(String(word || '')), nextLooksModel = /\d/.test(String(nextWord || '')) || SERIES_WORDS.has(String(nextWord || '').toUpperCase());
  if (!typoShape || !nextLooksModel || SERIES_WORDS.has(w)) return null;
  const norm = w.replace(/0/g, 'O').replace(/1/g, 'I');
  const hit = BRAND_WORDS.filter(b => b.length >= 4 && b.length === norm.length && editDistance(norm, b) <= 1);
  return hit.length === 1 ? { word: hit[0], fixed: true } : null;
};

// Pecah nama menjadi bagian-bagian "/" dan lepaskan awalan jenis barang, kata merek, dan mutu. Tiap unit memuat teks tipe plus
// prefix/suffix persis agar bagian aslinya bisa disusun ulang (parts[k] === prefix + text + suffix).
const scanNameParts = name => {
  const parts = String(name || '').split('/'), units = [], brands = []; let ctxBrand = '';
  parts.forEach((raw, k) => {
    if (/^\s*\d{3,6}\s*$/.test(raw)) return;                                   // kode pemasok (/42949)
    let rest = raw, prefix = '', suffix = '', brandTok = '', brandFixed = false;
    let m = /^\s*/.exec(rest); prefix += m[0]; rest = rest.slice(m[0].length);
    if (k === 0) for (let i = 0; i < 3; i++) { m = PRODUCT_PREFIX.exec(rest); if (!m || !m[0]) break; prefix += m[0]; rest = rest.slice(m[0].length); }
    const t = QUALITY_TAIL.exec(rest); if (t) { suffix = rest.slice(t.index) + suffix; rest = rest.slice(0, t.index); }
    m = /\s+$/.exec(rest); if (m) { suffix = m[0] + suffix; rest = rest.slice(0, rest.length - m[0].length); }
    const toks = /^(\S+)(\s+)(\S[\s\S]*)$/.exec(rest);
    if (toks) {
      const b = matchBrandWord(toks[1], toks[3].split(/\s+/)[0]);
      if (b) { brandTok = toks[1]; brandFixed = b.fixed; ctxBrand = b.word; if (!brands.includes(b.word)) brands.push(b.word); prefix += toks[1] + toks[2]; rest = toks[3]; }
      const u = /^(UNIV(?:ERSAL)?)(\s+)(\S[\s\S]*)$/i.exec(rest); if (u) { prefix += u[1] + u[2]; rest = u[3]; }
    }
    const text = rest.trim();
    const modelLike = /\d/.test(text) || (/\s/.test(text) && /\b(?:PRO|PLUS|MAX|LITE|ULTRA|NEO|AIR)\b/i.test(text));
    const skip = !text || text.length > VERIFY_MAX_TEXT || !modelLike || /^[45]G$/i.test(text) || /^\d+$/.test(text) || BATTERY_CODE.test(text);
    if (prefix + rest + suffix !== raw) return;
    units.push({ k, prefix, text: rest, suffix, brand: ctxBrand, brandTok, brandFixed, skip });
  });
  return { parts, units, brands };
};

// Membetulkan salah-eja merek yang jelas di awal tiap bagian nama (mis. "OPPQ A60" -> "OPPO A60"). Mengembalikan { name, fixes }.
const fixBrandTypos = name => {
  const { parts, units } = scanNameParts(name), fixes = [];
  units.forEach(u => {
    if (!u.brandFixed || !u.brandTok) return;
    const right = matchBrandWord(u.brandTok, u.text.split(/\s+/)[0]); if (!right || !right.fixed) return;
    const casing = u.brandTok === u.brandTok.toUpperCase() ? right.word : right.word.charAt(0) + right.word.slice(1).toLowerCase();
    parts[u.k] = parts[u.k].replace(u.brandTok, casing); fixes.push({ from: u.brandTok, to: casing });
  });
  return { name: parts.join('/'), fixes };
};

// Unit yang layak diperiksa (tanpa duplikat). Mengembalikan { list: [{ n, brands, text, key }], byKey }.
const unitKey = text => String(text || '').toUpperCase().replace(/\s+/g, ' ').trim();
const extractModelUnits = name => scanNameParts(name).units.filter(u => !u.skip);
const brandLabel = w => BRAND_CANON[w] || (w ? w.charAt(0) + w.slice(1).toLowerCase() : '');
// Satu nama memuat beberapa merek dan tidak setiap tipe diberi penanda mereknya, jadi konteks merek per-tipe menyesatkan.
// Yang dikirim ke AI: tipe + SEMUA merek yang tampil di nama itu (digabung bila tipe yang sama muncul di beberapa nama).
const nativeVerify = request => (typeof rustTx === 'function' ? rustTx(request) : null);
const buildVerifyUnits = (names, maxUnits) => {
  const native = nativeVerify({ action: 'verify-units', names: (Array.isArray(names) ? names : []).map(n => String(n || '')), max: maxUnits || 0 });
  if (native) return { list: native, byKey: new Map(native.map(e => [e.key, e])) };
  const byKey = new Map(), list = [], cap = maxUnits || 300;
  (Array.isArray(names) ? names : []).forEach(nm => {
    const sc = scanNameParts(nm), labels = sc.brands.map(brandLabel);
    sc.units.filter(u => !u.skip).forEach(u => {
      const key = unitKey(u.text); let e = byKey.get(key);
      if (!e) { if (list.length >= cap) return; e = { n: list.length + 1, brands: [], text: u.text.trim(), key }; byKey.set(key, e); list.push(e); }
      labels.forEach(l => { if (!e.brands.includes(l)) e.brands.push(l); });
    });
  });
  return { list: list.map(e => ({ n: e.n, brands: e.brands.join(', '), text: e.text, key: e.key })), byKey };
};

// Usulan dari AI -> teks pengganti, atau '' bila tidak boleh dipakai otomatis. Aturan: harus mengandung angka, tidak memuat merek di
// depan (dibuang), gaya huruf mengikuti nama asli, dan berbeda paling banyak 1 karakter (spasi diabaikan) dari tulisan asli.
const acceptableFix = (orig, fix) => {
  let f = String(fix || '').replace(/\s+/g, ' ').trim(); if (!f || f === '-') return '';
  const first = f.split(' ')[0].toUpperCase(); if (BRAND_WORDS.includes(first) && f.includes(' ')) f = f.slice(first.length).trim();
  if (!/\d/.test(f) || f.length > VERIFY_MAX_TEXT) return '';
  if (orig === orig.toUpperCase()) f = f.toUpperCase();
  const a = orig.toUpperCase().replace(/\s+/g, ''), b = f.toUpperCase().replace(/\s+/g, '');
  return a !== b && editDistance(a, b) <= 1 ? f : '';
};

// Terapkan hasil verifikasi. verdictByKey: { [kunci]: { verdict: 'ok'|'no'|'unsure', fix } }. Mengembalikan { items, stats }.
// Setiap item mendapat model_check { checked, ok, fixed:[{from,to}], unknown:[{text,fix}], unsure } dan, bila ada masalah, flag kuning.
const applyModelVerdicts = (items, verdictByKey) => {
  const native = nativeVerify({ action: 'verify-apply', items: Array.isArray(items) ? items : [], verdicts: verdictByKey || {} });
  if (native) return native;
  const stats = { checked: 0, ok: 0, fixed: 0, unknown: 0, unsure: 0, noAnswer: 0, brandFixed: 0 };
  const out = (Array.isArray(items) ? items : []).map(it => {
    const b0 = fixBrandTypos(it.name), scan = scanNameParts(b0.name), parts = scan.parts.slice();
    const check = { checked: 0, ok: 0, fixed: [], unknown: [], unsure: 0, brandFixed: b0.fixes };
    stats.brandFixed += b0.fixes.length;
    scan.units.filter(u => !u.skip).forEach(u => {
      const v = verdictByKey && verdictByKey[unitKey(u.text)];
      if (!v) { stats.noAnswer++; return; }
      check.checked++; stats.checked++;
      if (v.verdict === 'ok') { check.ok++; stats.ok++; }
      else if (v.verdict === 'no') {
        const fix = acceptableFix(u.text, v.fix);
        if (fix) { parts[u.k] = u.prefix + fix + u.suffix; check.fixed.push({ from: u.text, to: fix }); stats.fixed++; }
        else { check.unknown.push({ text: u.text, fix: String(v.fix || '').replace(/^-$/, '') }); stats.unknown++; }
      } else { check.unsure++; stats.unsure++; }
    });
    const name = parts.join('/'), flags = it.flag ? [it.flag] : [];
    if (b0.fixes.length) flags.push(`merek dibetulkan: ${b0.fixes.map(f => `${f.from}→${f.to}`).join(', ')}`);
    if (check.fixed.length) flags.push(`tipe dikoreksi AI setelah dicek: ${check.fixed.slice(0, 4).map(f => `${f.from}→${f.to}`).join(', ')}${check.fixed.length > 4 ? '…' : ''}`);
    if (check.unknown.length) flags.push(`tipe HP tidak ditemukan: ${check.unknown.slice(0, 4).map(x => x.fix ? `${x.text} (mungkin ${x.fix})` : x.text).join(', ')}${check.unknown.length > 4 ? ` +${check.unknown.length - 4} lagi` : ''}; cek dengan foto`);
    const next = { ...it, name, model_check: check, flag: flags.join('; ') };
    if (name !== it.name && typeof splitReceiptName === 'function') { try { next.codes = splitReceiptName(name).codes; } catch (_) { /* biarkan kode lama */ } }
    return next;
  });
  return { items: out, stats };
};

const describeVerifyStats = (s, grounded) => {
  if (!s) return '';
  const parts = [`${s.checked} tipe HP diperiksa${grounded === false ? ' (tanpa pencarian web)' : ''}`, `${s.ok} terkonfirmasi ada`];
  if (s.fixed) parts.push(`${s.fixed} dikoreksi otomatis`);
  if (s.brandFixed) parts.push(`${s.brandFixed} merek dibetulkan`);
  if (s.unknown) parts.push(`${s.unknown} tidak ditemukan (baris kuning)`);
  if (s.unsure) parts.push(`${s.unsure} belum pasti`);
  return parts.join(', ');
};

// Koreksi merek untuk OCR lokal (tanpa AI). Hanya kata yang "kerangkanya" sama dengan merek setelah huruf yang sering
// tertukar disamakan (0/Q=O, 1/L/|=I, 5=S, 8=B, RN=M), atau beda satu huruf untuk merek panjang. Tipe HP tidak disentuh.
const OCR_BRANDS = ['OPPO', 'VIVO', 'REALME', 'XIAOMI', 'REDMI', 'POCO', 'SAMSUNG', 'INFINIX', 'TECNO', 'ITEL', 'HUAWEI', 'HONOR', 'NOKIA', 'ASUS', 'LENOVO', 'IPHONE'];
const ocrSkeleton = w => w.toUpperCase().replace(/RN/g, 'M').replace(/[0Q]/g, 'O').replace(/[1L|!]/g, 'I').replace(/5/g, 'S').replace(/6/g, 'G').replace(/8/g, 'B');
const fixOcrBrands = name => {
  const native = nativeVerify({ action: 'ocr-brands', name: String(name || '') });
  if (native) return native;
  const fixes = [];
  const text = String(name || '').replace(/[^\s\/+()]+/g, word => {
    const up = word.toUpperCase();
    if (word.length < 4 || word.length > 8 || OCR_BRANDS.includes(up)) return word;
    const skel = ocrSkeleton(word);
    let hit = OCR_BRANDS.filter(b => ocrSkeleton(b) === skel);
    if (!hit.length && /^[A-Z01|]{6,}$/i.test(word)) hit = OCR_BRANDS.filter(b => b.length >= 6 && b.length === word.length && editDistance(skel, ocrSkeleton(b)) <= 1);
    if (hit.length !== 1) return word;
    fixes.push({ from: word, to: hit[0] });
    return hit[0];
  });
  return { name: text, fixes };
};

// Rapikan teks mentah ML Kit sebelum diurai: harga "15.00o", "Rp" menempel, dan merek yang terpecah/menempel.
const normalizeOcrText = text => String(text || '')
  .replace(/Rp\s?\d[\d.oO]*/g, m => m.replace(/[oO]/g, '0'))
  .replace(/(\S)Rp(?=\s?\d)/g, '$1 Rp')
  .replace(/\bO PPO\b/g, 'OPPO').replace(/\bVVO\b/g, 'VIVO').replace(/\bUNV\b/g, 'UNIV')
  .replace(/\b(VOL|PRO|QUALCOMM)(?=(?:OPPO|VIVO|REALME|NARZO)\b)/g, '$1 ')
  .replace(/\b(OPPO|REALME|REDMI)(?=[A-Z]\d)/g, '$1 ');
