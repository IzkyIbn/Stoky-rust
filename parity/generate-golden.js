// Ground truth: menjalankan kode JavaScript ASLI Stoky lalu merekam hasilnya ke golden.json.
// Dipakai sebagai kontrak paritas oleh port Python dan Rust. Jalankan: node parity/generate-golden.js
const fs = require('fs'), vm = require('vm'), path = require('path');
const L = f => fs.readFileSync(path.join(__dirname, 'legacy-js', f), 'utf8');
const FX = f => fs.readFileSync(path.join(__dirname, 'fixtures', f), 'utf8');
const ctx = { console }; vm.createContext(ctx);
const src = L('01-config.js') + "\nconst rp=n=>'Rp '+(Number(n)||0).toLocaleString('id-ID');\nlet stockSettings={low:3,safe:6};\n" +
  L('csv-utils.js') + L('backup-utils.js') + L('sku-utils.js') + L('08-csv-import.js').split('const parseCsvRow')[0] +
  L('06a-receipt-parser.js') + L('06b-ai-receipt.js') + L('status-part.js').split('const statusLabel')[0] +
  "\nthis.X={nextSkuFrom,skuTaken,isPreviewSku,parseCsvRows,detectCsvDelimiter,serializeCsv,sanitizeCsvFilename,buildStockCsvTemplate,detectCsvCategory,parseBackupText,backupSlug,validStockSettings,statusOf,thresholdLow,thresholdSafe,analyzeReceiptText,analyzeAiPhotos,cleanAiName,diceSim,receiptStockNameKey,snapReceiptName,scoreReceiptOcrCandidate,splitReceiptName,cleanReceiptName,rp};";
vm.runInContext(src, ctx);
const X = ctx.X, J = v => JSON.parse(JSON.stringify(v === undefined ? null : v));
const attempt = fn => { try { return { ok: J(fn()) }; } catch (e) { return { err: e.message }; } };
const g = {};

const csvIn = [
  ['SKU,Nama,Stok\r\nA1,LCD Oppo,3\r\n', ','], ['a;b;c\n1;"x;y";3', ';'], ['\uFEFFa,b\n"q""r",2', ','],
  ['x,"unclosed', ','], ['', ','], ['a,b\n\n\n1,2\n', ','], ['a\tb\n1\t2', '\t'], ['"multi\nline",z', ','],
  ['  a , b  \r\n 1 , 2 ', ','], ['a,b\r1,2\r\n3,4', ','], ['a, "b,c" ,d', ','], ['x,  "y"\n', ',']
];
g.csv_parse = csvIn.map(([t, d]) => ({ text: t, delim: d, ...attempt(() => X.parseCsvRows(t, d)) }));
g.csv_detect = ['a,b,c', 'a;b;c;d', 'a\tb\tc', 'x', '"a;b",c', ''].map(t => ({ text: t, ok: X.detectCsvDelimiter(t) }));
g.csv_serialize = [[[['a', 'b"c'], ['1', null]], ';'], [[['x', 'y']], ','], [[], ';']].map(([r, d]) => ({ rows: r, delim: d, ok: X.serializeCsv(r, d) }));
g.csv_filename = [' Agustus / Toko: 1.csv ', 'laporan', 'CON', '.../\\:*?"<>|', 'a'.repeat(120), 'lpt1.CSV', '', null, 'x  y', 'abc. '].map(n => ({ name: n, ok: X.sanitizeCsvFilename(n) }));
g.csv_template = X.buildStockCsvTemplate();
const cats = [['', 'LCD Oppo A57'], ['', 'Baterai BN59'], ['', 'Papan Cas Infinix'], ['', 'Tombol Luar Samsung'], ['', 'Flexible Power'], ['Aksesoris', 'Tempered Glass'], ['lainnya', 'xyz'], ['lcd', ''], ['', 'Charger 20W'], ['', 'PCB sub board'], ['', 'Outer button oppo'], ['', 'OLED display'], ['Baterai', 'foo'], [null, null]];
g.category = cats.map(([c, n]) => ({ cat: c, name: n, ok: X.detectCsvCategory(c, n) }));
g.status = [{ qty: 0 }, { qty: 2, min_qty: 3 }, { qty: 3, min_qty: 3 }, { qty: 4, min_qty: 3, safe_qty: 6 }, { qty: 6, min_qty: 3, safe_qty: 6 }, { qty: 5 }, { qty: -4 }, { qty: '7' }, {}, { qty: 1, min_qty: 0, safe_qty: 1 }]
  .map(it => ({ item: it, ok: X.statusOf(it) }));
const bk = [
  JSON.stringify({ meta: { storeName: 'Toko A', schema: 2 }, stockSettings: { low: 2, safe: 5 }, items: [{ id: '1', name: 'LCD A', qty: 3.7, buy_price: '1000', sell_price: 2000, category: 'LCD', brand: 'Oppo', notes: 'x' }, { id: '1', name: 'Dup id', qty: 1 }, { name: '' }, null, { id: '9', name: 'BAT', qty: -2, min_qty: 4, safe_qty: 3 }] }),
  JSON.stringify([{ id: 'a', name: 'Satu', qty: 1 }]), 'bukan json', JSON.stringify({ x: 1 }), JSON.stringify({ items: [] }), JSON.stringify({ items: [{ id: 'z' }] }),
  JSON.stringify({ meta: { schema: 9 }, items: [{ id: 'q', name: 'N', min_qty: 'abc' }] }),
  JSON.stringify([{ id: '1', name: 'A', sku: 'SKU-005' }, { id: '2', name: 'B', sku: 'sku-005' }, { id: '3', name: 'C' }, { id: '4', name: 'D', sku: 'SKU-007' }, { id: '5', name: 'E', sku: 'X' }])
];
g.backup = bk.map(t => ({ text: t, ...attempt(() => { const r = X.parseBackupText(t, { low: 3, safe: 6 }); r.items.forEach(i => { if (/^r[0-9a-z]+\d+$/.test(i.id) && !['a','z','q','9'].includes(i.id)) i.id = '<generated>'; }); return r; }) }));
g.backup_slug = ['Toko Saya!', '', null, 'ÄÖ 123'].map(s => ({ s, ok: X.backupSlug(s) }));
g.dice = [['A3 PRO', 'A3 PRO'], ['abc', 'abd'], ['', 'x'], ['LCD OPPO A15', 'LCD OPPO A16']].map(([a, b]) => ({ a, b, ok: X.diceSim(a, b) }));
g.name_key = ['LCD+TS Oppo A15', 'lcd + ts oppo a-15', 'Baterai BN-59', 'Tést Ñ', ''].map(n => ({ n, ok: X.receiptStockNameKey(n) }));
g.ai_clean = ['1. LCD+TS A15 x1', '  lcd ts oppo  Rp 108.000 ', 'x', '', null, '2) foo bar x 2 Rp. 1.000'].map(n => ({ n, ok: X.cleanAiName(n) }));
g.rp = [0, 1500, 1234567, '9'].map(n => ({ n, ok: X.rp(n) }));

const known = [{ id: 'k1', name: 'LCD+TS OPPO UNIV A15/A15S/A16K/A16E/A35 2021/REALME C11/C12/C15 QUALCOMM/NARZO 20/NARZO 30A/A16/A16S/REALME C25/NARZO 50A/OPPO A17/A17K/OPPO A18 4G/A38 4G/A54S/A55 5G/A56 5G/A57S/A57 4G 2022/A77S/A78 5G BLACK MEETOO', sku: 'S1' }, { id: 'k2', name: 'Baterai BN59 Redmi Note 10', sku: 'S2' }];
g.receipt_ocr = ['f1', 'f2', 'f3', 'f4', 'f5'].flatMap(f => [[], known].map((k, i) => ({ fixture: f + '.txt', known: i ? 'known' : 'none', ...attempt(() => X.analyzeReceiptText(FX(f + '.txt'), k)) })));
g.receipt_score = ['f1', 'f3', 'f5'].map(f => ({ fixture: f + '.txt', ok: J((({ text, ...r }) => r)(X.scoreReceiptOcrCandidate(FX(f + '.txt'), [], 70))) }));
const aiPhotos = f => { const out = []; let cur = { items: [], printedTotal: 0, printedQty: 0 };
  for (const line of FX(f).split(/\r?\n/)) { let m;
    if ((m = line.match(/^TOTAL\|(\d+)/))) { cur.printedTotal = Number(m[1]); }
    else if ((m = line.match(/^QTY\|(\d+)/))) { cur.printedQty = Number(m[1]); }
    else if ((m = line.match(/^ROW\|(\d*)\|(\d+)\|(\d*)\|(\d*)\|(.+)$/))) cur.items.push({ name: m[5], qty: Number(m[2]), buy_price: Number(m[3]) || 0, line_total: Number(m[4]) || 0 }); }
  out.push(cur); return out; };
g.receipt_ai = ['ai-A1.txt', 'ai-A2.txt', 'ai-C.txt'].flatMap(f => [[], known].map((k, i) => ({ fixture: f, known: i ? 'known' : 'none', photos: aiPhotos(f), ...attempt(() => X.analyzeAiPhotos(aiPhotos(f), k)) })));
const row = (name, qty, buy_price, line_total, extra) => ({ name, qty, buy_price, line_total, ...extra });
const A = row('Baterai Poco X3', 1, 50000, 50000), B = row('LCD Lenovo Legion Duel', 2, 100000, 200000), C = row('Case Moto G5 Apple', 1, 0, 0, { price_unsure: true });
const overlap = [
  [{ items: [A, B] }, { items: [B, C], printedTotal: 250000, printedQty: 4 }],
  [{ items: [A, B] }, { items: [B], printedTotal: 450000, printedQty: 5 }],
  [{ items: [A], printedTotal: 50000 }, { items: [A], printedTotal: 50000 }],
  [{ items: [A, A] }, { items: [A, row('Pocophone F1 Pineapple', 1, 0, 30000), row('Fleksibel Motorola Edge', 3, 10000, 0, { name_unsure: true })] }],
];
g.receipt_ai_overlap = overlap.map(p => ({ photos: p, ...attempt(() => X.analyzeAiPhotos(p, [])) }));
const skuLists = [[], ['SKU-001', 'SKU-002'], ['sku-009', 'X-500', 'OCR-004'], ['SKU-999'], [' SKU-012 ', 'SKU-3'], ['', 'ABC']];
g.sku_next = skuLists.map(skus => ({ skus, ok: X.nextSkuFrom(skus) }));
g.sku_taken = [[['SKU-001'], ' sku-001 '], [['SKU-001'], 'SKU-002'], [['A'], ''], [[], 'A']].map(([skus, value]) => ({ skus, value, ok: X.skuTaken(skus, value) }));
g.sku_preview = ['OCR-001', 'ai-2', 'NOTA-10', 'FOTO-1', 'CSV-7', 'SKU-001', 'AI-', 'XAI-1', ''].map(v => ({ value: v, ok: X.isPreviewSku(v) }));
// Impor CSV dan commit dijalankan dari kode asli dengan DOM tiruan.
const slice = (f, from, to) => { const s = L(f), a = s.indexOf(from), b = s.indexOf(to, a); if (a < 0 || b < 0) throw new Error('potongan tidak ditemukan di ' + f); return s.slice(a, b); };
const els = {}; ctx.$ = id => els[id] || (els[id] = {});
vm.runInContext(`var items=[], prevItems=[]; const renderPreview=()=>{}, renderAll=()=>{}, closeModal=()=>{}, addLog=()=>{}, toast=()=>{};
  class FileReader { readAsText(t) { this.result = t; this.onload(); } }`, ctx);
vm.runInContext(slice('08-csv-import.js', "$('csvInput').onchange", "$('tplBtn')") + slice('06-receipt-ocr.js', "$('commitImportBtn').onclick", 'const setReceiptFiles'), ctx);
const csvFiles = [
  'SKU,Nama,Kategori,Merek HP,Merek Part,Stok,Menipis ≤,Aman ≥,Modal,Jual\r\nSKU-001,LCD Oppo A57,,,,3,2,5,Rp 135.000,220000\r\n,Baterai Redmi Note 10 ORI Super,,Xiaomi/POCO,,-4,,,75000,\r\n',
  'nama;stok;modal\nTempered Glass Moto G5;10;7500\n;3;1\nKode Saja;abc;1-2',
  'A1,Fleksibel Vivo Y17,x,,2,1000,2000\nA2,Case Itel\n',
  'Kode\tNama Barang\tJumlah\tMinQty\nZ\tPapan Cas Infinix\t4\t9', 'a,"b', '',
  'Nama,Stok,Modal,Jual\nLCD Oppo A57,3,100,200', 'Nama,SKU,Stok\nBaterai,B-1,2', 'Nama Produk,No SKU,Stok\nFlex,N-9,4', 'Stok,Jual,Kategori\n1,2,LCD', 'Nama;Stok;Modal;Jual\nA;2,0;10.500,00;Rp 12.000,-\nB;1.000;10500.00;10,500'
];
g.csv_import = csvFiles.map(text => ({ text, ...attempt(() => { ctx.prevItems = []; let msg = ''; vm.runInContext('parseCsvRows', ctx); const raw = text.replace(/^\uFEFF/, ''); const rec = X.parseCsvRows(raw, X.detectCsvDelimiter(raw)); if (!rec.length) throw new Error('CSV kosong.'); ctx.$('csvInput').onchange({ target: { files: [text || ' '] } }); return ctx.prevItems; }) }));
const stok = [{ id: 'a', sku: 'SKU-001', name: 'LCD Oppo A57', category: 'LCD', brand: 'Oppo', phone_brand: 'Oppo', part_brand: 'Lama', qty: 2, min_qty: 3, safe_qty: 6, buy_price: 100, sell_price: 200 }, { id: 'b', sku: 'SKU-007', name: 'Dobel', qty: 1 }, { id: 'c', sku: 'SKU-008', name: 'dobel', qty: 1 }];
const rows = [{ sku: 'SKU-001', name: 'LCD Oppo A57', category: 'LCD', brand: 'Realme', phone_brand: 'Realme', qty: 3, min_qty: 1, safe_qty: 4, buy_price: 0, sell_price: 250 }, { sku: 'SKU-001', name: 'Baru Satu', category: 'aneh', qty: 1 }, { sku: 'X-9', name: 'Baru Dua', phone_brand: 'Vivo', qty: 2, min_qty: 5 }, { sku: 'AI-001', name: 'Dobel', qty: 1 }, { sku: '', name: 'Baru Satu', qty: 4, buy_price: 50 }, { name: 'Nama Nota Lain', stock_match_id: 'a', qty: 2 }, { name: 'Dobel', stock_match_id: 'c', qty: 3 }];
rows.forEach(r => { r.category = r.category || 'Lainnya'; r.brand = r.brand || ''; });
g.merge = ['MERGE', 'OVERWRITE', 'SKIP'].map(mode => { ctx.items = JSON.parse(JSON.stringify(stok)); ctx.prevItems = JSON.parse(JSON.stringify(rows)); ctx.$('conflictMode').value = mode; ctx.$('commitImportBtn').onclick(); return { mode, items: stok, rows, ok: J(ctx.items).map(i => ({ ...i, id: /^\d+$/.test(i.id) ? '<baru>' : i.id })) }; });
// Katalog: merek, filter, dan dasbor dijalankan dari kode asli atas data acak yang tetap (seed).
vm.runInContext(slice('03-inventory.js', 'const brandCache', 'const saveRecent') + slice('03-inventory.js', 'const brandOptions', 'const renderChips'), ctx);
const analytics = slice('03-inventory.js', 'const renderAnalytics', 'const maxA').replace(/^[^\n]*\n/, '');
const plan = slice('03-inventory.js', 'const critical = items.filter', "$('smartRestockPcs')");
vm.runInContext(`this.dash = () => { ${analytics} const maxAsset = Math.max(1, ...Object.values(map).map(v => v.asset)); ${plan}
  return { categories: CATS.map(c => ({ category: c, ...(map[c] || { qty: 0, asset: 0, margin: 0 }) })), maxAsset, critical: critical.length,
    out: critical.filter(it => statusOf(it) === 'OUT').length, totalUnits, totalSpend,
    plan: plan.map(p => ({ index: items.indexOf(p.it), target: p.target, need: p.need, spend: p.spend, out: p.out })) }; };
  this.brandApi = { getItemBrands, getPartBrands, getFiltered, brandOptions };`, ctx);
let seed = 7; const rnd = n => (seed = (seed * 48271) % 2147483647) % n; const pick = a => a[rnd(a.length)];
const words = ['LCD', 'Baterai', 'oppo', 'OPPO', 'éoppo', 'Vivoé', 'ñitel', 'itel', 'Legion', 'Pocong', 'Pocophone', 'Pineapple', 'Apple', 'Moto G5', 'Real me', 'Meetoo', 'ORI Super', 'ORI 120%', 'Galaxy', 'RedmiNote', 'Pixel 7', 'asusé', 'Zenfone', 'A57', 'Honor', '中vivo'];
const manual = ['', '', 'Oppo/Realme', 'itel; ITEL', 'xiaomi', 'Merek Lain|oppo', ' , ', 'ori super'];
const catalog = Array.from({ length: 60 }, (_, i) => ({ id: String(i), sku: pick(['SKU-' + i, '', 'x-oppo']), name: [pick(words), pick(words), pick(words)].join(' '),
  category: pick(['LCD', 'Baterai', 'Fleksibel', 'Lainnya', 'Aneh', '']), brand: pick(manual), phone_brand: pick(manual), part_brand: pick(manual), notes: pick(['', '', pick(words)]),
  qty: rnd(9), min_qty: rnd(5), safe_qty: rnd(9), buy_price: rnd(4) * 2500, sell_price: rnd(5) * 3000 }));
ctx.items = catalog;
vm.runInContext('stockSettings = { low: 3, safe: 6 }', ctx);
const run = (query, category, brand, status) => { ctx.$('qInput').value = query; ctx.$('fCat').value = category; ctx.$('fBrand').value = brand; ctx.$('fStatus').value = status;
  return { query, category, brand, status, ok: ctx.brandApi.getFiltered().map(it => catalog.indexOf(it)) }; };
g.catalog = { items: catalog,
  brands: catalog.map(it => ({ phone: J(ctx.brandApi.getItemBrands(it)), part: J(ctx.brandApi.getPartBrands(it)) })),
  options: J(ctx.brandApi.brandOptions()),
  filters: [...['', ' oppo ', 'É', 'meetoo', 'sku-1', 'xiaomi', 'zzz', 'real'].map(q => run(q, 'ALL', 'ALL', 'ALL')),
    ...['LCD', 'Aneh'].map(c => run('', c, 'ALL', 'ALL')), ...['Oppo', 'ITEL', 'Merek Lain', 'iPhone'].map(b => run('', 'ALL', b, 'ALL')),
    ...['OUT', 'LOW', 'WATCH', 'OK', 'CRITICAL'].map(s => run('', 'ALL', 'ALL', s)), run('a', 'Baterai', 'Vivo', 'CRITICAL')],
  dashboard: J(ctx.dash()) };
// Ekspor CSV dan backup: kode asli atas katalog acak yang sama.
vm.runInContext(slice('02-core.js', 'const slugify', '\n') + '\n' + slice('03-inventory.js', 'const statusLabel', 'const statusBadgeClass')
  + slice('05-export-settings.js', 'const getExportData', 'let expFilenameTouched').replace('const getExportData', 'var getExportData') + "\nvar expScope='ALL', storeName='';", ctx);
ctx.items = catalog;
g.export_csv = ['ALL', 'FILTERED', 'LOW_OUT'].flatMap(scope => ['KASIR', 'REIMPORT', 'FULL'].map(preset => {
  ctx.expScope = scope; ctx.storeName = 'Toko "Jaya"; 1'; ctx.$('expPreset').value = preset;
  ctx.$('qInput').value = 'o'; ctx.$('fCat').value = 'ALL'; ctx.$('fBrand').value = 'ALL'; ctx.$('fStatus').value = 'CRITICAL';
  const { headers, rows } = vm.runInContext('getExportData()', ctx);
  return { scope, preset, store: ctx.storeName, query: 'o', status: 'CRITICAL', headers: J(headers),
    csv: '\uFEFF' + X.serializeCsv([headers, ...rows], ';'), filename: `stok-${vm.runInContext('slugify(storeName)', ctx)}-${scope.toLowerCase()}.csv` };
}));
const now = new Date(Date.UTC(2026, 11, 22, 12, 0, 0));
g.backup_make = [['Toko Saya!', { low: 2, safe: 5 }], ['', { low: 5, safe: 5 }]].map(([store, settings]) => {
  ctx.a = { store, items: catalog.slice(0, 8), settings, now };
  return { store, items: catalog.slice(0, 8), settings, now: now.toISOString(), date: '2026-12-22',
    ok: J(vm.runInContext('buildBackupPayload(a.store, a.items, a.settings, a.now)', ctx)),
    filename: vm.runInContext('backupFilename(a.store, a.now)', ctx) };
});
const logRows = [{ ts: '22/12/2026 10.00', kind: 'SALE', text: 'Jual "LCD"; 2' }, { ts: 'T', kind: 'EDIT' }];
g.export_logs = { logs: logRows, ok: '\uFEFF' + X.serializeCsv([['Waktu', 'Jenis', 'Pesan'], ...logRows.map(l => [l.ts, l.kind, l.text])], ';') };
// Foto nota: piksel buatan yang tetap, diolah oleh kode asli.
{
  const e = { Float32Array, Uint32Array, Uint8Array, Uint8ClampedArray, console }; vm.createContext(e);
  vm.runInContext(L('06c-image-enhance.js') + '\nthis.E={edgeSharpness,classifyBlur,enhanceScale,enhanceRgba};', e);
  let s = 11; const r = n => (s = (s * 48271) % 2147483647) % n;
  const hex = a => Buffer.from(a).toString('hex');
  const make = (w, h, kind) => { const a = new Uint8ClampedArray(w * h * 4); for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const i = (y * w + x) * 4;
    const base = kind === 'text' ? ((x % 6 < 2 && y % 8 < 5) ? 20 : 235) : kind === 'soft' ? 70 + ((x * 9 + y * 3) % 120) : kind === 'flat' ? 128 : r(256);
    for (let c = 0; c < 3; c++) a[i + c] = base + (kind === 'flat' ? 0 : r(7) - 3); a[i + 3] = 255; } return a; };
  g.enhance = [['text', 36, 24, 1], ['soft', 36, 24, 3.6], ['flat', 12, 9, 1], ['noise', 33, 21, 6], ['text', 3, 3, 0], ['soft', 2, 2, 1]].map(([kind, w, h, scale]) => {
    const input = make(w, h, kind), sharpness = e.E.edgeSharpness(input, w, h), level = e.E.classifyBlur(sharpness), out = input.slice();
    const info = e.E.enhanceRgba(out, w, h, level, scale);
    return { w, h, scale, input: hex(input), sharpness, level, stretched: info.stretched, amount: info.amount, output: hex(out) }; });
  g.enhance_scale = [0, -1, 100, 500, 1499, 1500, 2200, 4000].map(n => ({ n, ok: e.E.enhanceScale(n) }));
  g.ocr_variants = [['text', 36, 24], ['soft', 33, 21], ['flat', 9, 9], ['noise', 30, 30]].map(([kind, w, h]) => {
    const input = make(w, h, kind), shots = [], d = { Uint32Array, Uint8ClampedArray, URL: { createObjectURL: () => '', revokeObjectURL() {} } };
    d.Image = class { constructor() { this.naturalWidth = w / 3; this.naturalHeight = h / 3; } set src(_) { this.onload(); } };
    d.document = { createElement: () => ({ getContext: () => ({ fillRect() {}, drawImage() {}, getImageData: () => ({ data: input.slice() }), putImageData: f => shots.push(hex(f.data)) }) }) };
    vm.createContext(d);
    vm.runInContext(slice('06-receipt-ocr.js', 'const prepareReceiptImageCandidates', '// Parser nota dipindah') + 'prepareReceiptImageCandidates({});', d);
    return { input: hex(input), gray: shots[0], binary: shots[1] }; });
  const box = (text, left, top, bottom) => ({ text, left, top, bottom });
  const sets = [[], [box('B', 200, 10, 30), box('A', 5, 12, 32), box('  ', 0, 0, 9), box('C', 9, 40, 60)],
    ['x1 Rp 15.00o', 'C17Rp 125.000', 'O PPO A5S', 'VVO UNV', 'VOLOPPO PROREALME REALMEC11'].map((t, i) => box(t, 0, i * 40, i * 40 + 20)),
    Array.from({ length: 40 }, (_, i) => { const top = r(200); return box('t' + i, r(500), top, top + r(25)); })];
  const l = {}; vm.createContext(l); vm.runInContext(L('06d-model-verify.js'), l); vm.runInContext(slice('06-receipt-ocr.js', 'const linesToText', "$('runOcrBtn')").replace('const linesToText', 'var linesToText'), l);
  g.ocr_lines = sets.map(lines => ({ lines, ok: l.linesToText(lines) }));
}
// Verifikasi tipe HP.
{
  const v = { console }; vm.createContext(v);
  vm.runInContext(L('01-config.js') + L('06a-receipt-parser.js') + L('06d-model-verify.js') + '\nthis.V={fixOcrBrands,buildVerifyUnits,applyModelVerdicts,describeVerifyStats,fixBrandTypos,acceptableFix};', v);
  const names = ['LCD+TS OPPQ A60/A38 4G/REALMF C11 BLACK MEETOO', 'Baterai BN59 Redmi Note 10', 'LCD VlVO Y17/Y12/ITEL A70/42949', 'Flexible ON/OFF SAM A10 ORI SUPER',
    'TOMBOL LUAR Inf1nix HOT 30 / POCO X3 PRO', 'LCD UNIV A15/oppo A15s/5G', 'Papan Cas Spark Go 2023', 'Case', '', '  LCD  TS Pixel 7 / Narzo 50A ORI 120% asli'];
  const list = J(v.V.buildVerifyUnits(names).list);
  const verdicts = {}; list.forEach((u, i) => { if (i % 6 === 5) return; const t = u.key;
    verdicts[t] = i % 3 === 0 ? { verdict: 'ok' } : i % 3 === 1 ? { verdict: 'no', fix: i % 2 ? t.replace(/\d$/, d => (Number(d) + 1) % 10) : 'OPPO ' + t + '9' } : i % 4 === 2 ? { verdict: 'unsure' } : { verdict: 'no', fix: '-' }; });
  const items = names.map((name, i) => ({ name, qty: i, flag: i % 3 ? '' : 'cek harga' }));
  const res = J(v.V.applyModelVerdicts(items, verdicts));
  g.verify = { names, units: list, capped: J(v.V.buildVerifyUnits(names, 3).list), verdicts, items, ok: res,
    ocr_brands: ['LCD 0PP0 A57', 'OPPQ/REALMF C11', 'V1V0 Y17+VlVO', 'XIAOM1 REDM1', 'SAMSUNG A10', 'SAMSUMG A10', '1NF1N1X (P0C0)', 'RNE 5G A38', 'LENOV0 Tést', 'ASU5 H0N0R N0K1A', '1PH0NE 11', 'ITE1 A70 SAMSUG', '', null]
      .map(name => ({ name, ok: J(v.V.fixOcrBrands(name)) })),
    text: [v.V.describeVerifyStats(res.stats, false), v.V.describeVerifyStats(res.stats, true)],
    fixes: [['A60', 'A61'], ['A60', 'oppo a61'], ['Note 10', 'Note 11'], ['A60', 'A60'], ['A60', 'B71'], ['A60', '-'], ['A60', 'abc']].map(([a, b]) => ({ a, b, ok: v.V.acceptableFix(a, b) })) };
}
// Saran sparepart: data dan fungsi asli atas stok acak yang tetap.
{
  const v = { console }; vm.createContext(v);
  vm.runInContext('var items=[], stockSettings={low:3,safe:6};\n' + L('10-suggestions-data.js') + slice('11-suggestions.js', 'const suggestionConfidenceClass', 'const suggestionCard')
    + '\nthis.S={SUGGESTION_ITEMS,SUGGESTION_SOURCES,suggestionInventorySignal,suggestionEvidenceCount,suggestionPriority,suggestionRestockEntry};', v);
  let s = 5; const r = n => (s = (s * 48271) % 2147483647) % n;
  const cands = J(v.S.SUGGESTION_ITEMS);
  const terms = cands.flatMap(c => c.inventoryTerms || []), cats = cands.flatMap(c => c.inventoryCategories || []);
  const stock = Array.from({ length: 80 }, (_, i) => ({ sku: 'SKU-' + i, name: [cats[r(cats.length)], terms[r(terms.length)], ['', 'x', '5G', 'ori'][r(4)]].join(' ') + (r(4) ? '' : 'Z'),
    category: ['LCD', 'Baterai', 'Fleksibel', 'Lainnya'][r(4)], brand: ['', 'Samsung', 'Oppo'][r(3)], notes: r(5) ? '' : terms[r(terms.length)],
    qty: [0, 1, 3, 8, '2', 'abc'][r(6)], min_qty: [undefined, null, 0, 2, 5, -1][r(6)] }));
  v.items = stock;
  const ranked = ['lcd', 'battery', 'other'].flatMap(cat => v.S.SUGGESTION_ITEMS.filter(i => i.category === cat).slice().sort((a, b) => v.S.suggestionPriority(b) - v.S.suggestionPriority(a)))
    .map(i => { const sig = v.S.suggestionInventorySignal(i); return { id: i.id, category: i.category, priority: v.S.suggestionPriority(i), evidence: v.S.suggestionEvidenceCount(i),
      signal: { rank: sig.rank, label: sig.label, matches: sig.matches.map(m => ({ index: stock.indexOf(m.stock), qty: m.qty, threshold: m.threshold, low: m.low })) } }; });
  const now = new Date(Date.UTC(2026, 11, 22, 12, 0, 0));
  g.suggest = { candidates: cands, sources: J(v.S.SUGGESTION_SOURCES), stock: J(stock), ok: J(ranked), now: now.toISOString(),
    entries: J(v.S.SUGGESTION_ITEMS.map(i => v.S.suggestionRestockEntry(i, now))) };
}
// Kesehatan Data atas daftar acak yang sengaja berisi nama dan SKU kembar.
vm.runInContext('this.healthApi = { skuHealthSummary, consolidateStockRows, repairSkuSequence, repairDuplicateSkus, buildCleanStockCsv, findMergeCandidates, mergeStockRows, makeSkuAllocator, itemsWithoutSku };', ctx);
const names = ['LCD Oppo A57', 'lcd  oppo-a57', 'Baterai BN59', 'baterai bn59', 'Flex Vivo Y17', 'Case', 'Zé', '', '- Case', 'case 2'];
g.health = [0, 1, 2, 3, 4, 5, 6, 7].map(n => {
  const rows = Array.from({ length: n === 0 ? 0 : 6 + rnd(14) }, (_, i) => ({ id: 'r' + i, name: pick(names), category: pick(['LCD', 'lcd', 'Baterai']),
    sku: pick(['', 'SKU-001', 'sku-001', 'SKU-' + rnd(30), 'X-7', 'ABC', ' SKU-009 ']), brand: pick(['', 'Oppo', 'Vivo', 'Oppo/Vivo']), phone_brand: pick(['', '', 'oppo']),
    part_brand: pick(['', '', 'Meetoo', 'ORI Super']), qty: pick([0, 1, 3, 10, '4']), min_qty: rnd(5), safe_qty: rnd(9), buy_price: pick([0, 1000, 1500, 2333]),
    sell_price: pick([0, 3000, 4111]), notes: pick(['', 'a', 'b ']) }));
  const copy = () => JSON.parse(JSON.stringify(rows));
  const fill = copy(), alloc = ctx.healthApi.makeSkuAllocator(fill), miss = ctx.healthApi.itemsWithoutSku(fill); miss.forEach(it => { it.sku = alloc.next(); });
  const groups = ctx.healthApi.findMergeCandidates(rows);
  let one = null;
  if (groups.length) { const list = copy(), group = ctx.healthApi.findMergeCandidates(list)[0], merged = ctx.healthApi.mergeStockRows(group.rows), removed = new Set(group.rows.slice(1));
    one = { key: group.key, items: J(list.map(it => removed.has(it) ? null : it === group.rows[0] ? merged : it).filter(Boolean)) }; }
  const csv = ctx.healthApi.buildCleanStockCsv(copy());
  return { items: rows, summary: J(ctx.healthApi.skuHealthSummary(copy())), mergeAll: J(ctx.healthApi.consolidateStockRows(copy())),
    fixSku: J(ctx.healthApi.repairSkuSequence(copy())), fixDup: J(ctx.healthApi.repairDuplicateSkus(copy())), fill: { items: J(fill), changed: miss.length }, one,
    csv: J({ csv: csv.csv, rows: csv.rows, items: csv.items }) };
});
// Transaksi dan data lama: handler asli dijalankan di konteks terpisah dengan DOM tiruan.
{
  const t = {}; vm.createContext(t);
  const els = {}; t.$ = id => els[id] || (els[id] = { value: '', classList: { add() {}, remove() {} }, focus() {} });
  t.store = {}; t.localStorage = { getItem: k => (k in t.store ? t.store[k] : null), setItem(k, v) { t.store[k] = v; } };
  t.Date = class { static now() { return 1000; } toLocaleString() { return 'T'; } };
  vm.runInContext(`var items=[], logs=[], cart=[], cartMode='OUT', stockSettings={low:3,safe:6};
    const renderAll=()=>{}, renderCart=()=>{}, renderLogs=()=>{}, renderAnalytics=()=>{}, closeModal=()=>{}, openModal=()=>{}, closePopovers=()=>{}, pushRecent=()=>{}, save=()=>{};
    let said=''; const toast=m=>{said=m;}; const openConfirm=(a,b,fn)=>fn(); let picked=''; const renderPopover=()=>{};`, t);
  const run = c => vm.runInContext(c, t);
  run(L('01-config.js')); run(L('sku-utils.js'));
  run(slice('03-inventory.js', 'const thresholdLow', 'const statusLabel'));
  run(slice('08-csv-import.js', 'const detectCsvCategory', 'const parseCsvRow'));
  run(slice('02-core.js', 'const normalizeStockNumbers', 'const applyStoreName') + slice('02-core.js', 'const addLog', 'window.closeModal'));
  run(slice('04-cart.js', 'const addToCart', '/* Search'));
  run(slice('04-cart.js', 'const scanCart', "addToCart(f.id);") + 'picked = f.id; };');
  run(slice('05-export-settings.js', "$('crudForm').onsubmit", "$('clearAllBtn')") + slice('05-export-settings.js', "$('tbody').onclick", "$('shortcutBtn')")
    + slice('05-export-settings.js', "$('cartList').onclick", "$('clearCartBtn')") + slice('05-export-settings.js', 'const doCheckout', "$('logFilter')"));
  run(slice('03-inventory.js', 'const getFilteredLogs', 'const renderLogs'));
  const initSrc = L('09-init.js'), a = initSrc.indexOf('const raw', initSrc.indexOf('const isStockRow')), b = initSrc.indexOf('} catch (_) { rescueStored');
  run('const isStockRow = x => !!x && typeof x === "object" && !Array.isArray(x); let rescued = false; const rescueStored = () => { rescued = true; };');
  run(`this.load = () => { rescued = false; try { ${initSrc.slice(a, b)} return { items, settings: stockSettings, changed: migratedCategory || migratedThresholds || migratedNumbers, rescue: rescued }; } catch (_) { return null; } };`);

  const base = [{ id: 'a', sku: 'SKU-001', name: 'LCD A', category: 'LCD', qty: 2, min_qty: 3, safe_qty: 6 }, { id: 'b', sku: 'SKU-007', name: 'Baterai B', qty: 0, extra: 'x' },
    { id: 'c', sku: 'DUP', name: 'Flex C', qty: 5 }, { id: 'd', sku: 'dup', name: 'Case D', qty: 1 }];
  const reset = () => { t.items = J(base); t.logs = []; t.cart = []; run("said=''; picked=''"); };
  const state = () => ({ items: J(t.items), cart: J(t.cart), log: t.logs.length ? { text: t.logs[0].text, kind: t.logs[0].kind } : null });
  const form = { id: '', sku: '', name: ' Baru ', category: 'LCD', phone_brand: ' Oppo ', part_brand: '', qty: '4', min_qty: '2', safe_qty: '5', buy_price: '1000', sell_price: '-5', notes: ' n ' };
  g.tx_save = [{}, { sku: 'sku-001' }, { sku: 'AI-003' }, { sku: 'KODE' }, { id: 'a', sku: 'SKU-001', name: 'Ganti' }, { id: 'a', sku: 'sku-007' }, { id: 'c', sku: 'DUP' }, { id: 'b', sku: '' },
    { min_qty: '', safe_qty: '1' }, { min_qty: '5', safe_qty: '5' }, { min_qty: '1.5' }, { qty: 'abc', buy_price: '2.5', safe_qty: ' 9 ' }, { id: 'hilang' }, { name: '   ' }, { id: 'a', name: '' }].map(patch => {
    reset(); const f = { ...form, ...patch };
    for (const [k, id] of Object.entries({ id: 'cId', sku: 'cSku', name: 'cName', category: 'cCat', phone_brand: 'cPhoneBrand', part_brand: 'cBrand', qty: 'cQty', min_qty: 'cMinQty', safe_qty: 'cSafeQty', buy_price: 'cBuy', sell_price: 'cSell', notes: 'cNotes' })) t.$(id).value = f[k];
    t.$('crudForm').onsubmit({ preventDefault() {} });
    return { form: f, items: base, ...(t.logs.length ? { ok: state() } : { err: true }) };
  });
  const click = (el, act, id) => t.$(el).onclick({ target: { closest: () => ({ dataset: { act, ca: act, id } }) } });
  g.tx_row = [['inc', 'a'], ['dec', 'a'], ['dec', 'b'], ['del', 'c'], ['del', 'zz']].map(([act, id]) => { reset(); t.cart = [{ id: 'c', qty: 2 }]; click('tbody', act, id); return { act, id, items: base, cart: [{ id: 'c', qty: 2 }], ok: state() }; });
  g.tx_cart = [['add', 'a'], ['add', 'b'], ['add', 'zz'], ['inc', 'a'], ['dec', 'a'], ['dec', 'b'], ['remove', 'a']].map(([op, id]) => { reset(); const c = [{ id: 'a', qty: 1 }]; t.cart = J(c);
    if (op === 'add') t.addTo = id, run('addToCart(addTo)'); else click('cartList', op === 'remove' ? 'rm' : op, id); return { op, id, items: base, cart: c, ok: J(t.cart) }; });
  g.tx_scan = ['sku-007', 'dup', 'case', 'LCD a', 'tidak ada', '  ', 'flex'].map(typed => { reset(); t.$('scanInput').value = typed; t.$('scanClearBtn'); run('scanCart()');
    const said = run('said'), picked = run('picked'); return { typed, items: base, ok: picked ? { id: picked } : said === 'Tidak ditemukan' ? { notFound: true } : said ? { ambiguous: Number(said.match(/\d+/)[0]) } : {} }; });
  g.tx_checkout = [['OUT', '', [{ id: 'a', qty: 5 }, { id: 'c', qty: 2 }]], ['IN', ' dari A ', [{ id: 'b', qty: 3 }, { id: 'zz', qty: 9 }]], ['OUT', 'x', []]].map(([mode, note, c]) => {
    reset(); t.cart = J(c); t.cartMode = mode; t.$('cartNote').value = note; t.$('checkoutBtn').onclick(); return { mode, note, items: base, cart: c, ok: state() }; });
  reset(); for (let i = 0; i < 125; i++) { t.i = i; run("addLog('Aksi ' + i, ['SALE','RESTOCK','IMPORT','BACKUP','EDIT'][i % 5])"); }
  g.tx_logs = { all: J(t.logs), filters: [['ALL', ''], ['SALE', ''], ['ALL', ' aksi 12 '], ['EDIT', 't'], ['ALL', 'zzz']].map(([kind, query]) => { t.$('logFilter').value = kind; t.$('logSearch').value = query; return { kind, query, ok: J(run('getFilteredLogs()')) }; }) };
  const messy = [{ id: '1', name: 'LCD Oppo', category: 'Lainnya', brand: ' Universal ', qty: '5', buy_price: -3, sell_price: 'x' }, { id: '2', name: 'Barang', category: 'lainnya', qty: 2.7, min_qty: null, safe_qty: 'abc' },
    { id: '3', name: 'C', min_qty: '4', safe_qty: 2, qty: 1, buy_price: 1.5, sell_price: 2 }, { id: '4', name: 'D', category: 'LCD', qty: 1, min_qty: 0, safe_qty: 1, buy_price: 0, sell_price: 0 }];
  g.tx_load = [[JSON.stringify(messy), null], [JSON.stringify(messy), '{"low":1,"safe":9}'], [JSON.stringify(messy), '{"low":"1","safe":9}'], [JSON.stringify([messy[3]]), 'rusak'], ['[]', null], ['{rusak', null], ['[null]', null], ['[null,7,[1],{"id":"9","name":"X","qty":1}]', null], ['{"a":1}', null]].map(([items, settings]) => {
    t.store = { stok_hp_v4_items: items }; if (settings !== null) t.store.stok_hp_v4_stock_settings = settings; run('stockSettings={low:3,safe:6}');
    let isList = false; try { isList = Array.isArray(JSON.parse(items)); } catch (_) {}
    const r = isList ? t.load() : null; return { items, settings: settings || '', ...(r ? { ok: J(r) } : { err: true }) }; });
}
// Harga menempel pada nama, "xt", tipe A5S, dan foto yang bertumpuk.
{
  const p1 = '1. LCD OPPO A5S/A12 MEETOO x1 5G/120.000\n2. LCD OPPO ASS CPH MEETOO xt Rp 50.000\n3. TOMBOL VOL XIAOMI REDMI 10 BLUE x2 Rp 10.000\n4. FLEX VOL XIAOMI REDMI 9A/REDMI 10C//24436 Rp';
  const p2 = '3. TOMBOL VOL XIAOMI REDMI 10 BLUE x2 Rp 10.000\n4. FLEX VOL XIAOMI REDMI 9A/REDMI 10C//24436 x2 Rp 8.000\nTotal Kuantitas: 6 item\nTotal: Rp 188.000';
  const photos = (a, b) => `===== FOTO 1: a.jpg =====\n${a}\n\n===== FOTO 2: b.jpg =====\n${b}`;
  g.receipt_overlap = [photos(p1, p2), photos(p1, p2.replace('6 item', '10 item')), photos(p2, p1)].map(text => ({ text, ...attempt(() => X.analyzeReceiptText(text, [])) }));
}
g.known = known;
fs.writeFileSync(path.join(__dirname, 'golden.json'), JSON.stringify(g, null, 1));
console.log('golden.json:', Object.entries(g).map(([k, v]) => `${k}=${Array.isArray(v) ? v.length : 1}`).join(' '));
