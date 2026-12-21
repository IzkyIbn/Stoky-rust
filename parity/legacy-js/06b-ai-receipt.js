// Hasil baca AI (Gemini lewat Worker) -> baris stok. Fungsi murni (tanpa DOM) agar bisa diuji di Node.
// Dimuat setelah 06a-receipt-parser.js. Nama barang diambil APA ADANYA dari AI (bukan dari OCR); angka tetap
// diperiksa terhadap Total nota yang tercetak, dan nama yang tampak terpotong ditandai.

const AI_NAME_MAX = 1000;
const AI_QUALITY_END = /(?:MEETOO|ORI\s+SUPER|OG\s+SUPER|ORI\s+120\s*%[^/]*)(?:\s*\/\s*\d+)*\s*$/i;

// Bersihkan nama dari AI: spasi ganda, nomor urut/"x1"/"Rp ..." yang ikut tersalin, dan seragamkan awalan "LCD+TS".
const cleanAiName = raw => {
  let s = String(raw == null ? '' : raw).replace(/[\u00A0\u2000-\u200B\uFEFF]/g, ' ').replace(/\s+/g, ' ').trim();
  s = s.replace(/^\d{1,3}\s*[.)]\s+(?=\S)/, '');
  for (let i = 0; i < 3; i++) s = s.replace(/\s+x\s?\d{1,2}$/i, '').replace(/\s+Rp\.?\s*[\d.,]+$/i, '').trim();
  s = s.replace(/^LCD\s*\+?\s*TS\b/i, 'LCD+TS');
  s = s.replace(/[\s|,:;.\-=]+$/, '').replace(/^[\s|,:;.\-=]+/, '');
  return s.slice(0, AI_NAME_MAX);
};

const toInt = v => { const n = Math.round(Number(v)); return Number.isFinite(n) && n > 0 ? n : 0; };

// Satu baris dari Worker ({ name, qty, buy_price, line_total, price_kind }) -> baris pratinjau.
const aiRowToItem = (r, idx) => {
  const name = cleanAiName(r && r.name);
  if (name.length < 4) return null;
  const qty = Math.min(99, Math.max(1, toInt(r.qty) || 1));
  let unit = toInt(r.buy_price), total = toInt(r.line_total);
  const kind = r.price_kind || (unit && total ? 'table' : total ? 'line' : 'unit');
  let verified = false, mode = 'single', amounts = [];
  if (kind === 'line' && total) { mode = 'line'; verified = total % qty === 0; unit = verified ? total / qty : total; amounts = [total]; }     // hanya subtotal tercetak
  else if (unit && total) { mode = 'table'; verified = unit * qty === total; amounts = [unit, total]; }                                  // satuan & subtotal tercetak
  else { mode = 'single'; total = unit * qty; verified = r.verified === true; amounts = unit ? [unit] : []; }                              // hanya satuan
  const flags = [];
  if (/^LCD\+TS\b/i.test(name) && !AI_QUALITY_END.test(name)) flags.push('nama mungkin terpotong: tidak diakhiri mutu (MEETOO / ORI SUPER)');
  if (r && r.name_unsure) flags.push('AI ragu pada tulisan nama, cek dengan foto');
  const brand = PHONE_BRAND_ALIASES.filter(([, re]) => re.test(name)).map(([b]) => b).join(' / ');
  const part_brand = PART_BRAND_ALIASES.filter(([, re]) => re.test(name)).map(([b]) => b).join(' / ');
  const sp = splitReceiptName(name);
  return { sku: `AI-${String(idx + 1).padStart(3, '0')}`, name, category: detectCsvCategory('', name), brand, phone_brand: brand, part_brand, qty, buy_price: unit, sell_price: 0, verified, mode, line_total: total || unit * qty, amounts, codes: sp.codes, flag: flags.join('; ') };
};

// photos = [{ printedTotal, printedQty, items: [...] }] sesuai urutan foto. Satu nota bisa terbagi di beberapa foto:
// baris dikumpulkan sampai ada foto yang memuat "Total", lalu nota itu diperiksa sendiri (sama seperti jalur OCR).
const analyzeAiPhotos = (photos, knownNames) => {
  const groups = []; let cur = []; let n = 0;
  (Array.isArray(photos) ? photos : []).forEach(p => {
    (p && Array.isArray(p.items) ? p.items : []).forEach(r => { const it = aiRowToItem(r, n); if (it) { cur.push(it); n++; } });
    const total = toInt(p && p.printedTotal);
    if (total) { groups.push({ items: cur, total, qtyPrinted: toInt(p.printedQty) }); cur = []; }
  });
  if (cur.length) groups.push({ items: cur, total: 0, qtyPrinted: 0 });
  const res = finalizeReceiptGroups(groups, knownNames);
  res.items = res.items.map((it, i) => ({ ...it, sku: `AI-${String(i + 1).padStart(3, '0')}` }));
  return res;
};
