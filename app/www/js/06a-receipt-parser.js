// Parser nota v6: fungsi murni (tanpa DOM) agar bisa diuji di Node.
// Dimuat sebelum 06-receipt-ocr.js. Mendukung 2 model nota:
//   (a) tabel "Daftar Item": No | Item | Qty | Harga satuan | Subtotal
//   (b) daftar "1. nama x1 Rp harga"  -> angka Rp di model ini adalah SUBTOTAL baris (dibuktikan dengan Total nota)
// Selain mem-parsing, modul ini: memperbaiki salah baca OCR yang aman, mencocokkan dengan nama yang sudah
// ada di stok, memeriksa hitungan per nota (bukan global), dan memberi tanda pada baris yang meragukan.

const RECEIPT_KEYWORDS = 'LCD|1CD|LC0|LCO|ICD|UCD|LED|LGD|BATERAI|BATRE|BATTERY|FLEX|FLEXIBLE|FLEXI|PAPAN|TOMBOL|KONEKTOR|KAMERA|SPEAKER|BUZZER|MIC|HOUSING|BACKDOOR|TUTUP|ANTENA|SENSOR|KACA|CASING|FRAME|SOKET|VIBRATOR|CHARGER|KABEL';
const RECEIPT_START = new RegExp('^[^A-Za-z0-9]*(?:(\\d{1,2})[^A-Za-z0-9]*)?(' + RECEIPT_KEYWORDS + ')(?![A-Za-z])', 'i');
const RECEIPT_SKIP = /^[^A-Za-z0-9]*(tot\w*|subtotal|grand|jumlah|tunai|cash|kembali|diskon|ppn|pembayaran|terima kasih|daftar item|no\s+item|item\s|qty|harga)/i;
const RECEIPT_TERM = /\bBLACK(?:\s+BLACK)?(?:\s+UNIVERSAL)?\s+(?:ORI(?:\s+SUPER)?|OG\s+SUPER|MEETOO)(?:\s*\/\s*\d+(?:\s*\/\s*\d+)*)?/i;

const amountOf = s => Number(String(s).replace(/[^\d]/g, '')) || 0;
const cleanTok = t => String(t).replace(/^[^\w]+|[^\w]+$/g, '').replace(/^(?:Rp|Ro|Fp|Re|Bp)(?=\d)/i, '');
// Angka rupiah yang digit terakhirnya terbaca simbol ("108.00)" -> "108.000") diperbaiki lebih dulu.
const fixAmountTok = t => {
  const m = String(t).match(/^(?:Rp|Ro|Fp|Re|Bp)?(\d{1,3})[.,](\d{2})[)\]}OoIl|]$/);
  return m ? `${m[1]}.${m[2]}0` : t;
};
const isAmountTok = t => {
  const c = cleanTok(t);
  if (!(/^\d{1,3}(?:[.,]\d{3})+$/.test(c) || /^\d{6}$/.test(c))) return false;
  const v = amountOf(c);
  return v >= 1000 && v <= 99999000 && v % 1000 === 0;
};
const isJunkTok = t => /^(?:r[pbo0]|ro|fo|fp|ag|an|p|pi|pp|i|[!|=:;.]+)$/i.test(String(t));

// ---------- pembersihan & koreksi nama ----------
const normalizeQuality = s => String(s)
  .replace(/\bMEET(?:CO|0O|O0|OC|C0)\b/gi, 'MEETOO')
  .replace(/\b(?:CRI|0RI|ORl)\s+SUPER\b/gi, 'ORI SUPER');

// Koreksi ringan yang aman: hanya pola yang hampir pasti salah baca (bukan tebakan).
const fixModelTokens = s => String(s)
  .replace(/\bSG\b/g, '5G')                          // "SG" tidak pernah menjadi istilah di nota ini
  .replace(/\bAG\b/g, '4G')
  .replace(/\b([ACY])S(?=\d)/g, '$15')               // CS5 -> C55, AS0 -> A50
  .replace(/\bAS(?=\s+20\d\d\b)/g, 'A5')             // "AS 2025" -> "A5 2025"
  .replace(/\b([AC])S[S5]\b/g, '$155')               // ASS -> A55, CSS -> C55; A5S tetap A5S
  .replace(/\bAS(?=[IX]\b)/g, 'A5')                  // ASI -> A5I, ASX -> A5X
  .replace(/\b([A-Z]\d)O(?=\/|\s|$)/g, '$10')        // Y2O -> Y20
  .replace(/\bY[O0]D(?=\d)/g, 'Y0')                  // Y0D2A -> Y02A
  .replace(/\bYO(?=\d)/g, 'Y0');                     // YO2T -> Y02T

const cleanReceiptName = raw => {
  let name = String(raw).replace(/\s+/g, ' ');
  const tm = name.match(RECEIPT_TERM);
  // sisa noise di antara "ORI" dan "SUPER" (": p 120.") dibuang sebelum nama dipotong di akhir mutu
  name = name.replace(/\b(ORI|OG)(?:\s+(?:[:;!|,=.]+|[A-Za-z]{1,2}\d{0,3}\.?|\d{1,3}\.))+\s+SUPER\b/i, '$1 SUPER');
  name = name.replace(/\s+[:;!|,=]+(?=\s|$)/g, ' ').replace(/\s\d{1,3}\.(?=\s|$)/g, ' ');
  const tm2 = name.match(RECEIPT_TERM) || tm;
  if (tm2) name = name.slice(0, tm2.index + tm2[0].length);
  name = name
    .replace(/^(?:LCD|1CD|LC0|LCO|ICD|UCD|LED|LGD)[^A-Za-z]*[T7]S\b/i, 'LCD+TS')
    .replace(/^[\s|,:;.\-=]+|[\s|,:;.\-=]+$/g, '').trim();
  return fixModelTokens(normalizeQuality(name)).replace(/\s+/g, ' ');
};

// Pecah nama: daftar model (head) dan mutu+kode pemasok (tail). Produk dengan mutu berbeda TIDAK boleh disamakan.
const splitReceiptName = name => {
  const s = String(name || '');
  const m = s.match(/\bBLACK\b/i);
  const head = m ? s.slice(0, m.index).trim() : s.trim();
  const tail = m ? s.slice(m.index) : '';
  const qual = (tail.match(/MEETOO|ORI\s+SUPER|OG\s+SUPER|ORI\s+120\s*%/i) || [''])[0].toUpperCase().replace(/\s+/g, ' ');
  const codes = [...tail.matchAll(/\/(\d{4,6})/g)].map(x => x[1]);
  return { head, tail, qual, codes };
};
const bigrams = s => { const t = String(s).toUpperCase().replace(/[^A-Z0-9/]+/g, ''); const m = new Map(); for (let i = 0; i < t.length - 1; i++) { const g = t.slice(i, i + 2); m.set(g, (m.get(g) || 0) + 1); } return m; };
const diceSim = (a, b) => {
  const A = bigrams(a), B = bigrams(b); let inter = 0, na = 0, nb = 0;
  A.forEach(v => na += v); B.forEach(v => nb += v);
  A.forEach((v, g) => { if (B.has(g)) inter += Math.min(v, B.get(g)); });
  return na + nb ? (2 * inter) / (na + nb) : 0;
};

// Kunci nama untuk variasi aman: kapitalisasi, aksen, spasi/tanda baca, LCD+TS, dan tanda hubung kode.
// Kata, digit, mutu, dan model tetap dipertahankan agar barang berbeda tidak digabung.
const receiptStockNameKey = name => {
  let s = String(name || '').normalize('NFKD').replace(/[\u0300-\u036f]/g, '').toUpperCase().trim();
  s = s.replace(/\bLCD\s*\+?\s*TS\b/g, 'LCDTS');
  s = s.replace(/\b([A-Z]{1,3})[\s-]+([A-Z0-9]*\d[A-Z0-9]*)\b/g, '$1$2');
  return s.replace(/[^A-Z0-9]+/g, ' ').replace(/\s+/g, ' ').trim();
};
const receiptStockEntries = knownNames => (Array.isArray(knownNames) ? knownNames : [])
  .map((entry, index) => typeof entry === 'string' ? { name: entry, id: null, sku: '' } : { name: String(entry && entry.name || ''), id: entry && entry.id != null ? entry.id : null, sku: String(entry && entry.sku || ''), index })
  .filter(entry => entry.name);

// Cocokkan ke stok: nama ternormalisasi yang unik selalu aman. Fuzzy hanya diizinkan bila mutu sama,
// model sangat mirip, dan satu kandidat menang jelas. Hasil seri/duplikat meminta pilihan manual.
const snapReceiptName = (name, knownNames) => {
  const entries = receiptStockEntries(knownNames);
  const key = receiptStockNameKey(name);
  const exact = entries.filter(entry => receiptStockNameKey(entry.name) === key);
  if (exact.length === 1) return { status: 'matched', ...exact[0], exact: true, sim: 1 };
  if (exact.length > 1) return { status: 'ambiguous', candidates: exact, exact: true };

  const cur = splitReceiptName(name);
  if (!cur.head || !cur.qual) return null;
  const candidates = [];
  for (const entry of entries) {
    const kn = splitReceiptName(entry.name);
    if (!kn.head || kn.qual !== cur.qual) continue;
    if (cur.codes.length && kn.codes.length && !cur.codes.some(c => kn.codes.includes(c))) continue;
    const sim = diceSim(cur.head, kn.head);
    const codeHit = cur.codes.some(c => kn.codes.includes(c));
    if (sim >= 0.92 || (codeHit && sim >= 0.7)) candidates.push({ ...entry, sim });
  }
  candidates.sort((a, b) => b.sim - a.sim);
  if (!candidates.length) return null;
  const close = candidates.filter(candidate => candidates[0].sim - candidate.sim < 0.06);
  if (close.length > 1) return { status: 'ambiguous', candidates: close, exact: false };
  return { status: 'matched', ...candidates[0], exact: false };
};

const alignReceiptItemsToStock = (list, knownNames) => (Array.isArray(list) ? list : []).map(item => {
  const it = { ...item };
  const priorMatchFlag = it.stock_match_flag;
  const baseFlags = String(it.flag || '').split('; ').filter(flag => flag && flag !== priorMatchFlag);
  delete it.stock_match_id; delete it.stock_match_name; delete it.stock_match_candidates; delete it.stock_match_ambiguous; delete it.stock_match_flag;
  const match = snapReceiptName(it.name, knownNames);
  if (!match) { it.flag = baseFlags.join('; '); return it; }
  if (match.status === 'matched') {
    if (match.id != null) it.stock_match_id = match.id;
    it.stock_match_name = match.name;
    if (match.name !== it.name) {
      it.ocr_name = it.ocr_name || it.name; it.name = match.name;
      it.stock_match_flag = 'nama disesuaikan dengan stok yang sudah ada'; baseFlags.push(it.stock_match_flag);
    }
    it.flag = baseFlags.join('; '); return it;
  }
  it.stock_match_ambiguous = true; it.stock_match_candidates = match.candidates;
  it.stock_match_flag = 'nama mirip beberapa barang di Stok; pilih barang yang benar';
  baseFlags.push(it.stock_match_flag); it.flag = baseFlags.join('; '); return it;
});

// ---------- parsing blok per barang ----------
const lineTotalOf = it => (Number(it.line_total) > 0 ? Number(it.line_total) : (Number(it.qty) || 1) * (Number(it.buy_price) || 0));

const parseReceiptBlock = (lines, idx) => {
  const toks = lines.join(' ').split(' ').filter(Boolean).map(fixAmountTok);
  const drop = new Set(); const amtIdx = [];
  toks.forEach((t, i) => { if (isAmountTok(t)) { amtIdx.push(i); drop.add(i); } });
  const vals = amtIdx.map(i => amountOf(cleanTok(toks[i])));
  let qty = 0, explicitX = false;
  for (let i = 0; i < toks.length && !qty; i++) {
    const x = toks[i].match(/^[xX×](\d{1,2})$/);
    if (x) { qty = Number(x[1]); explicitX = true; drop.add(i); }
    else if (/^x[t]$/.test(toks[i])) { qty = 1; explicitX = true; drop.add(i); }
    else if (/^[xX×]$/.test(toks[i]) && /^\d{1,2}$/.test(toks[i + 1] || '')) { qty = Number(toks[i + 1]); explicitX = true; drop.add(i); drop.add(i + 1); }
  }
  if (!qty && amtIdx.length) {
    for (let j = amtIdx[0] - 1; j >= Math.max(0, amtIdx[0] - 3); j--) {
      if (/^\d{1,2}$/.test(toks[j])) { qty = Number(toks[j]); drop.add(j); break; }
      if (!isJunkTok(toks[j])) break;
    }
  }
  let unit = 0, lineTotal = 0, verified = false, mode = 'single';
  if (vals.length >= 2) {
    const a = vals[0], b = vals[vals.length - 1]; mode = 'table'; lineTotal = b;
    if (a && b % a === 0 && b / a <= 99) { unit = a; qty = b / a; verified = true; }          // satuan x qty = subtotal
    else { qty = qty || 1; unit = b % qty === 0 ? b / qty : b; }
  } else if (vals.length === 1) {
    if (explicitX) { mode = 'line'; lineTotal = vals[0]; qty = qty || 1; unit = qty > 1 ? Math.round(vals[0] / qty) : vals[0]; verified = qty === 1 || vals[0] % qty === 0; }
    else { qty = qty || 1; unit = vals[0]; lineTotal = unit * qty; }
  }
  qty = Math.max(1, qty || 1);
  amtIdx.forEach(i => { for (let k = i - 3; k <= i + 2; k++) if (k >= 0 && k < toks.length && k !== i && isJunkTok(toks[k]) && !drop.has(k)) drop.add(k); });
  toks.forEach((t, i) => { if (/^(?:Rp|Ro|Fp|Re|Bp)$/i.test(t)) drop.add(i); });
  const name = cleanReceiptName(toks.filter((_, i) => !drop.has(i)).join(' '));
  const brand = PHONE_BRAND_ALIASES.filter(([, re]) => re.test(name)).map(([b]) => b).join(' / ');
  const part_brand = PART_BRAND_ALIASES.filter(([, re]) => re.test(name)).map(([b]) => b).join(' / ');
  const sp = splitReceiptName(name);
  return { sku: `OCR-${String(idx + 1).padStart(3, '0')}`, name, category: detectCsvCategory('', name), brand, phone_brand: brand, part_brand, qty, buy_price: unit, sell_price: 0, verified, mode, line_total: lineTotal || unit * qty, amounts: vals, codes: sp.codes, flag: '' };
};

const detectReceiptItems = (raw) => {
  const rows = String(raw || '').split(/\r?\n/).map(x => x.replace(/[|]/g, ' ').replace(/\/(?=\d{1,3}\.\d{3}(?:\s|$))/g, '/ ').replace(/\s+/g, ' ').trim()).filter(Boolean);
  const blocks = []; let cur = null;
  for (const line of rows) {
    if (/^=====/.test(line)) { if (cur) blocks.push(cur); cur = null; continue; }
    if (RECEIPT_SKIP.test(line)) continue;
    const m = line.match(RECEIPT_START);
    if (m) { if (cur) blocks.push(cur); cur = [line.slice(m[0].length - m[2].length)]; }
    else if (cur) cur.push(line.replace(/^[^A-Za-z0-9]*\d{1,2}\s+(?!Rp|R[op0]\b)(?=\S)/, '')); // nomor baris kadang ikut terbaca di baris lanjutan
  }
  if (cur) blocks.push(cur);
  return blocks.map(parseReceiptBlock).filter(item => item.name.length > 3);
};

// ---------- pemeriksaan per nota ----------
const printedTotalsOf = text => [...String(text || '').matchAll(/^\W*Tot\w*\s*:?\s*Rp\s*([\d.,]+)/gim)].map(m => amountOf(m[1])).filter(Boolean);
const printedQtysOf = text => [...String(text || '').matchAll(/Total\s*Kuantitas\s*:\s*(\d+)/gi)].map(m => Number(m[1]));
const sumLines = list => list.reduce((s, i) => s + lineTotalOf(i), 0);

// Coba perbaiki hitungan bila tidak cocok dengan Total di nota. Hanya perubahan yang membuat total PERSIS cocok yang dipakai.
const reconcileReceipt = (list, printedTotal) => {
  const notes = []; let out = list;
  if (!printedTotal || !list.length || sumLines(list) === printedTotal) return { items: out, notes };
  const lineRows = list.filter(i => i.mode === 'line' && i.qty > 1);
  if (lineRows.length) {                                   // hipotesis: harga di nota adalah harga satuan, bukan subtotal
    const alt = list.map(i => (i.mode === 'line' && i.qty > 1) ? { ...i, buy_price: i.amounts[0], line_total: i.amounts[0] * i.qty, flag: i.flag } : i);
    if (sumLines(alt) === printedTotal) { notes.push('harga baris x>1 dibaca sebagai harga satuan'); return { items: alt, notes }; }
  }
  const diff = printedTotal - sumLines(list); const fixes = [];
  list.forEach((it, idx) => {                              // hipotesis: satu angka salah baca, pilih angka lain pada baris yang sama
    if (it.verified || it.amounts.length < 2) return;
    it.amounts.forEach(a => {
      if (a !== it.line_total && a * it.qty - it.line_total === diff) fixes.push({ idx, a });
    });
  });
  if (fixes.length === 1) {
    const { idx, a } = fixes[0];
    out = list.map((it, i) => i === idx ? { ...it, buy_price: a, line_total: a * it.qty, flag: 'harga dikoreksi agar cocok dengan Total nota' } : it);
    notes.push(`baris ${idx + 1} dikoreksi dari Total nota`);
  }
  return { items: out, notes };
};

// Tahap akhir yang dipakai bersama oleh jalur OCR dan jalur AI: periksa tiap nota terhadap Total, samakan nama
// dengan stok, tandai baris ganda, dan susun ringkasan. groups = [{ items, total, qtyPrinted }].
const finalizeReceiptGroups = (groups, knownNames) => {
  const summary = []; let all = [];
  groups.forEach((g, gi) => {
    const rec = reconcileReceipt(g.items, g.total); g.items = rec.items;
    const label = groups.filter(x => x.items.length).length > 1 ? `Nota ${gi + 1}: ` : '';
    const sum = sumLines(g.items), q = g.items.reduce((s, i) => s + i.qty, 0);
    if (g.total) summary.push(`${label}${sum === g.total ? `total cocok ${rp(g.total)} ✓` : `PERIKSA: total nota ${rp(g.total)}, hasil baca ${rp(sum)}, selisih ${rp(Math.abs(g.total - sum))}`}`);
    if (g.qtyPrinted) summary.push(`${label}${q === g.qtyPrinted ? 'total kuantitas sesuai; periksa tiap baris' : `PERIKSA: nota mencantumkan ${g.qtyPrinted} item, terbaca ${q}`}`);
    rec.notes.forEach(n => summary.push(`${label}${n}`));
    all = all.concat(g.items);
  });
  // Nama dicocokkan dengan stok yang sudah ada, tanpa menggabungkan hasil ambigu secara otomatis.
  all = alignReceiptItemsToStock(all, knownNames);
  const ambiguousMatches = all.filter(it => it.stock_match_ambiguous).length;
  if (ambiguousMatches) summary.push(`${ambiguousMatches} nama mirip beberapa barang di Stok; pilih pasangan yang benar di pratinjau`);
  // baris yang tampak ganda (mis. nota yang sama difoto dua kali)
  const seen = new Map();
  all.forEach((it, i) => {
    const sp = splitReceiptName(it.name);
    for (const [j, o] of seen) { if (o.qual === sp.qual && diceSim(o.head, sp.head) >= 0.9 && (!o.codes.length || !sp.codes.length || o.codes.some(c => sp.codes.includes(c)))) { it.flag = it.flag || `sama dengan baris ${j + 1}: mungkin ganda`; break; } }
    seen.set(i, sp);
  });
  const dups = all.filter(i => /mungkin ganda/.test(i.flag || '')).length;
  const doubt = all.filter(i => !i.verified && i.mode !== 'line').length;
  if (dups) summary.push(`PERIKSA: ${dups} baris sama dengan baris lain (nota yang sama terpilih dua kali? Jika ya, hapus salah satunya agar stok tidak dobel)`);
  if (doubt) summary.push(`${doubt} baris harganya belum terbukti (satuan × qty ≠ subtotal), cek manual`);
  const noPrice = all.filter(i => !i.buy_price).length; if (noPrice) summary.push(`${noPrice} baris tanpa harga`);
  const totalQty = all.reduce((s, i) => s + i.qty, 0);
  return { items: all, groups, summary: [`${all.length} baris barang`, `kuantitas ${totalQty}`, `jumlah harga ${rp(sumLines(all))}`, ...summary].join(' · ') };
};

// Foto yang bertumpuk membaca baris yang sama dua kali: akhir foto sebelumnya = awal foto berikutnya.
const sameOverlapRow = (a, b) => diceSim(receiptStockNameKey(a.name), receiptStockNameKey(b.name)) >= 0.95
  && (a.buy_price === b.buy_price || !a.buy_price || !b.buy_price);
const overlapRows = (prev, next) => {
  for (let k = Math.min(prev.length, next.length, 5); k > 0; k--) {
    if (prev.slice(-k).every((row, i) => sameOverlapRow(row, next[i]))) return prev.slice(-k);
  }
  return [];
};

// Analisis satu paket foto (teks OCR): tiap nota (diakhiri foto yang memuat "Total") diperiksa sendiri-sendiri.
const analyzeReceiptText = (raw, knownNames) => {
  const parts = String(raw || '').split(/^=====.*$/m).map(s => s.trim()).filter(Boolean);
  const photos = parts.length ? parts : [String(raw || '')];
  const groups = []; let cur = [], doubled = [], last = [], dropped = 0;
  const flush = (total, qtyPrinted) => {
    // Baris dobel hanya dibuang bila angka tercetak di nota membuktikannya.
    if (doubled.length) {
      const kept = cur.filter(row => !doubled.includes(row));
      const qty = list => list.reduce((s, i) => s + i.qty, 0);
      const proven = qtyPrinted ? qty(cur) !== qtyPrinted && qty(kept) === qtyPrinted : total > 0 && sumLines(cur) !== total && sumLines(kept) === total;
      if (proven) { dropped += cur.length - kept.length; cur = kept; }
    }
    groups.push({ items: cur, total, qtyPrinted }); cur = []; doubled = []; last = [];
  };
  photos.forEach(p => {
    const found = detectReceiptItems(p);
    doubled.push(...overlapRows(last, found));
    last = found;
    cur.push(...found);
    const totals = printedTotalsOf(p);
    if (totals.length) flush(totals.reduce((a, b) => a + b, 0), printedQtysOf(p).reduce((a, b) => a + b, 0));
  });
  if (cur.length) flush(0, 0);
  const result = finalizeReceiptGroups(groups, knownNames);
  if (dropped) result.summary += ` · ${dropped} baris dobel dari foto yang bertumpuk dibuang (cocok dengan nota)`;
  return result;
};

// Kompatibilitas dengan pemanggil lama (07-ai.js): ringkasan pemeriksaan untuk teks + hasil parse.
const getReceiptCheck = (raw, parsed) => {
  const text = String(raw || ''); const totalQty = parsed.reduce((s, i) => s + (Number(i.qty) || 0), 0);
  const checks = [`${parsed.length} baris barang`, `kuantitas ${totalQty}`, `jumlah harga ${rp(sumLines(parsed))}`];
  const pq = printedQtysOf(text); if (pq.length) { const q = pq.reduce((a, b) => a + b, 0); checks.push(q === totalQty ? 'total kuantitas sesuai; periksa tiap baris' : `PERIKSA: nota mencantumkan ${q} item`); }
  const pt = printedTotalsOf(text); if (pt.length) { const t = pt.reduce((a, b) => a + b, 0), s = sumLines(parsed); checks.push(t === s ? 'total cocok dengan nota ✓' : `PERIKSA: total nota ${rp(t)}, selisih ${rp(Math.abs(t - s))}`); }
  const noPrice = parsed.filter(i => !i.buy_price).length; if (noPrice) checks.push(`${noPrice} baris tanpa harga`);
  return checks.join(' · ');
};
const getKnownReceiptNames = () => { try { return (typeof items !== 'undefined' ? items : []).filter(x => x && x.name).map(x => ({ id: x.id, name: x.name, sku: x.sku || '' })); } catch (_) { return []; } };

// Rangking lokal untuk memilih varian OCR yang struktur nota dan hitungannya paling masuk akal.
// Skor bukan probabilitas akurasi; selisih harga/nama tetap harus diperiksa sebelum commit.
const scoreReceiptOcrCandidate = (text, knownNames, engineConfidence = 0) => {
  const source = String(text || '').trim();
  const analysis = analyzeReceiptText(source, knownNames || []);
  let score = Math.min(source.length, 1200) * 0.015;
  for (const item of analysis.items) {
    score += 18;
    if (item.name && item.name.length >= 8) score += 3;
    if (item.buy_price > 0) score += 6;
    if (item.verified) score += 10;
    else if (item.mode === 'line') score += 4;
    if (item.qty > 1) score += 2;
    if (item.flag) score -= /mungkin ganda|disesuaikan/.test(item.flag) ? 2 : 7;
  }
  const totalMatches = (analysis.summary.match(/total cocok/g) || []).length;
  const checks = (analysis.summary.match(/PERIKSA:/g) || []).length;
  score += totalMatches * 30 - checks * 24;
  score += Math.max(0, Math.min(100, Number(engineConfidence) || 0)) * 0.08;
  if (!analysis.items.length) score -= 30;
  return { text: source, score, analysis, confidence: Math.max(0, Math.min(100, Number(engineConfidence) || 0)) };
};
const chooseReceiptOcrCandidate = (candidates, knownNames) => (Array.isArray(candidates) ? candidates : [])
  .map(c => scoreReceiptOcrCandidate(c && c.text, knownNames, c && c.confidence))
  .filter(c => c.text)
  .sort((a, b) => b.score - a.score || b.confidence - a.confidence)[0] || null;
