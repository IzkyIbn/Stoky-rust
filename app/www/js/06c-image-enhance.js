// Penajaman foto nota sebelum dibaca AI. Fungsi murni pada data piksel RGBA (tanpa DOM) agar bisa diuji di Node;
// pembungkus kanvas untuk peramban ada di bagian bawah. Dimuat sebelum 07-ai.js.
//
// Prinsip: hanya operasi DETERMINISTIK (penskalaan, peregangan kontras, unsharp mask). Foto TIDAK digambar ulang oleh AI generatif,
// karena AI generatif bisa "mengarang" huruf yang tidak ada di nota. Detail yang memang hilang tidak bisa dipulihkan oleh penajaman
// mana pun; karena itu nama tipe HP yang dibaca tetap diperiksa lagi oleh langkah verifikasi (06d-model-verify.js).

const ENH_METRIC_MAX = 1000;          // ukuran terpanjang (px) saat mengukur ketajaman; foto kamera besar diperkecil dulu agar adil
const ENH_SHARP_MIN = 0.55;           // >= ini: tajam
const ENH_SOFT_MIN = 0.30;            // antara ENH_SOFT_MIN dan ENH_SHARP_MIN: agak lembut; di bawahnya: buram
const ENH_AMOUNT = { sharp: 0.5, soft: 1.0, blurry: 1.6 };

const lumOf = (rgba, w, h) => {
  const out = new Float32Array(w * h);
  for (let i = 0, p = 0; i < out.length; i++, p += 4) out[i] = 0.299 * rgba[p] + 0.587 * rgba[p + 1] + 0.114 * rgba[p + 2];
  return out;
};

// Persentil dari histogram 256 kotak (nilai 0..255 dibulatkan).
const histPercentile = (hist, total, frac) => {
  const target = total * frac; let acc = 0;
  for (let v = 0; v < 256; v++) { acc += hist[v]; if (acc >= target) return v; }
  return 255;
};

// Ukuran ketajaman tepi: persentil ke-97 dari selisih piksel bertetangga (maks horizontal/vertikal), dibagi rentang kontras gambar.
// Teks tajam ~0.6-0.9; teks yang dikaburkan ringan ~0.4; kabur sedang <0.3. Mengembalikan 0 untuk gambar rata/terlalu kecil.
const edgeSharpness = (rgba, w, h) => {
  if (!(w > 2 && h > 2) || !rgba || rgba.length < w * h * 4) return 0;
  const lum = lumOf(rgba, w, h), hist = new Uint32Array(256), mag = new Uint32Array(256);
  for (let i = 0; i < lum.length; i++) { const v = (lum[i] + 0.5) | 0; hist[v > 255 ? 255 : v < 0 ? 0 : v]++; }
  const range = histPercentile(hist, lum.length, 0.995) - histPercentile(hist, lum.length, 0.005);
  if (range < 20) return 0;
  let n = 0;
  for (let y = 0; y < h - 1; y++) for (let x = 0; x < w - 1; x++) {
    const i = y * w + x, d = Math.max(Math.abs(lum[i + 1] - lum[i]), Math.abs(lum[i + w] - lum[i]));
    const m = (d + 0.5) | 0; mag[m > 255 ? 255 : m]++; n++;
  }
  return histPercentile(mag, n, 0.97) / range;
};

const classifyBlur = s => (s >= ENH_SHARP_MIN ? 'sharp' : s >= ENH_SOFT_MIN ? 'soft' : 'blurry');

// Regangkan kontras (persentil 0.5% - 99.5% -> 0..255) pada semua saluran dengan gain/offset yang sama (warna tidak bergeser).
// Dilewati bila kontras sudah penuh atau gambar hampir rata. Mengubah rgba di tempat; mengembalikan true bila diterapkan.
const stretchContrast = (rgba, w, h) => {
  const lum = lumOf(rgba, w, h), hist = new Uint32Array(256);
  for (let i = 0; i < lum.length; i++) { const v = (lum[i] + 0.5) | 0; hist[v > 255 ? 255 : v < 0 ? 0 : v]++; }
  const lo = histPercentile(hist, lum.length, 0.005), hi = histPercentile(hist, lum.length, 0.995);
  if (hi - lo < 30 || hi - lo > 235) return false;
  const lut = new Uint8Array(256), gain = 255 / (hi - lo);          // tabel pencarian: satu perkalian per nilai, bukan per piksel
  for (let v = 0; v < 256; v++) lut[v] = Math.min(255, Math.max(0, Math.round((v - lo) * gain)));
  for (let p = 0; p < rgba.length; p += 4) { rgba[p] = lut[rgba[p]]; rgba[p + 1] = lut[rgba[p + 1]]; rgba[p + 2] = lut[rgba[p + 2]]; }
  return true;
};

// Kaburkan satu baris/kolom dengan jendela rata-rata (jumlah berjalan); tepi diperpanjang dengan menjepit indeks.
const boxBlur1D = (src, dst, len, stride, offset, r) => {
  const last = len - 1, div = 2 * r + 1; let sum = 0;
  for (let i = -r; i <= r; i++) sum += src[offset + (i < 0 ? 0 : i > last ? last : i) * stride];
  for (let i = 0; i < len; i++) {
    dst[offset + i * stride] = sum / div;
    const add = i + r + 1, sub = i - r;
    sum += src[offset + (add > last ? last : add) * stride] - src[offset + (sub < 0 ? 0 : sub) * stride];
  }
};
const boxBlur = (lum, w, h, r, passes) => {
  let a = Float32Array.from(lum), b = new Float32Array(lum.length);
  for (let k = 0; k < passes; k++) {
    for (let y = 0; y < h; y++) boxBlur1D(a, b, w, 1, y * w, r);
    for (let x = 0; x < w; x++) boxBlur1D(b, a, h, w, x, r);
  }
  return a;
};

// Unsharp mask pada luminans: selisih (asli - kabur) ditambahkan ke ketiga saluran sehingga warna tidak berubah.
// Selisih kecil (derau JPEG, <= threshold) diabaikan agar derau tidak ikut dipertajam.
const unsharpMask = (rgba, w, h, amount, radius, threshold) => {
  const r = Math.max(1, Math.round(radius)), th = threshold == null ? 3 : threshold;
  const lum = lumOf(rgba, w, h), blur = boxBlur(lum, w, h, r, 2);
  for (let i = 0, p = 0; i < lum.length; i++, p += 4) {
    let d = lum[i] - blur[i]; if (d <= th && d >= -th) continue;
    d *= amount;
    let v = rgba[p] + d; rgba[p] = v < 0 ? 0 : v > 255 ? 255 : v;
    v = rgba[p + 1] + d; rgba[p + 1] = v < 0 ? 0 : v > 255 ? 255 : v;
    v = rgba[p + 2] + d; rgba[p + 2] = v < 0 ? 0 : v > 255 ? 255 : v;
  }
};

// Skala yang dipakai sebelum dikirim ke AI: foto kecil (screenshot ~500 px) diperbesar ke ~1800 px (maks 4x), foto sangat besar diperkecil ke 2200 px.
const enhanceScale = longest => (!(longest > 0) ? 1 : longest < 1500 ? Math.min(4, 1800 / longest) : longest > 2200 ? 2200 / longest : 1);

// Pipeline pada piksel yang SUDAH diskalakan. level = hasil classifyBlur dari foto ASLI; scale = faktor pembesaran yang sudah dipakai.
// Radius mengikuti skala: tepi yang dibesar 3.5x melebar ~2 px. Mengembalikan ringkasan untuk status.
const enhanceRgba = (rgba, w, h, level, scale) => {
  const lv = ENH_AMOUNT[level] ? level : 'soft';
  const stretched = stretchContrast(rgba, w, h);
  unsharpMask(rgba, w, h, ENH_AMOUNT[lv], Math.min(3, Math.max(1, (scale || 1) * 0.6)), 3);
  return { level: lv, stretched, amount: ENH_AMOUNT[lv] };
};

// ---------- pembungkus peramban (tidak dijalankan di Node) ----------
const loadImageEl = file => new Promise((resolve, reject) => {
  const url = URL.createObjectURL(file), img = new Image();
  img.onload = () => { URL.revokeObjectURL(url); resolve(img); };
  img.onerror = () => { URL.revokeObjectURL(url); reject(new Error('Foto nota tidak dapat diproses')); };
  img.src = url;
});
const drawToCanvas = (img, width, height) => {
  const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(width)); c.height = Math.max(1, Math.round(height));
  const ctx = c.getContext('2d', { willReadFrequently: true });
  ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, c.width, c.height); ctx.imageSmoothingEnabled = true; ctx.imageSmoothingQuality = 'high';
  ctx.drawImage(img, 0, 0, c.width, c.height);
  return { c, ctx };
};
// File foto -> { dataUrl (JPEG), level, sharpness, scale, stretched }. Jika pemrosesan gagal, dilempar galat berpesan jelas.
const enhanceForAi = async file => {
  const img = await loadImageEl(file), W = img.naturalWidth, H = img.naturalHeight, longest = Math.max(W, H);
  if (!longest) throw new Error('Foto nota tidak dapat diproses');
  const mScale = longest > ENH_METRIC_MAX ? ENH_METRIC_MAX / longest : 1;
  const m = drawToCanvas(img, W * mScale, H * mScale), mData = m.ctx.getImageData(0, 0, m.c.width, m.c.height);
  const sharpness = edgeSharpness(mData.data, mData.width, mData.height), level = classifyBlur(sharpness);
  const scale = enhanceScale(longest), { c, ctx } = drawToCanvas(img, W * scale, H * scale);
  const frame = ctx.getImageData(0, 0, c.width, c.height), info = enhanceRgba(frame.data, c.width, c.height, level, scale);
  ctx.putImageData(frame, 0, 0);
  return { dataUrl: c.toDataURL('image/jpeg', 0.92), level, sharpness, scale, stretched: info.stretched };
};
