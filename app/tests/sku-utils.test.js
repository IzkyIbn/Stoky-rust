// Jalankan: node tests/sku-utils.test.js  (Node 18+, tanpa dependensi)
// Menguji kebijakan SKU (lanjut tanpa reset & tanpa kembar), deteksi SKU kembar,
// saran penggabungan baris kembar, dan skrip rapikan CSV.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const vm = require('node:vm');
const { execFileSync } = require('node:child_process');

const root = path.join(__dirname, '..');
const js = name => fs.readFileSync(path.join(root, 'www/js', name), 'utf8');
let pass = 0, fail = 0;
const test = (name, fn) => { try { fn(); pass++; console.log('  ✓', name); } catch (e) { fail++; console.log('  ✗', name, '\n    ', e.message); } };

// Mesin murni: csv-utils + sku-utils, tanpa DOM. Ambang & merek disediakan seperti di aplikasi.
const STUBS = `const getItemBrands = it => String(it.phone_brand || it.brand || '').split(/[;,/|]+/).map(x => x.trim()).filter(Boolean);
const getPartBrands = it => String(it.part_brand || '').split(/[;,/|]+/).map(x => x.trim()).filter(Boolean);
const thresholdLow = it => Math.max(0, Number(it.min_qty) || 0);
const thresholdSafe = it => Math.max(thresholdLow(it) + 1, Number(it.safe_qty) || 0);`;
const ctx = { console };
vm.createContext(ctx);
vm.runInContext(js('csv-utils.js') + '\n' + js('sku-utils.js') + '\n' + STUBS + `
this.S = { SKU_PREFIX, skuKey, skuNumber, maxSkuNumber, nextSkuNumber, formatSku, isPreviewSku, skuTaken,
  makeSkuAllocator, nextSkuFrom, resolveImportedSku, detectDuplicateSkus, itemsWithoutSku,
  findMergeCandidates, mergeRowsConflict, mergeStockRows, consolidateStockRows,
  repairSkuSequence, repairDuplicateSkus, skuHealthSummary, buildCleanStockCsv };`, ctx);
const S = ctx.S;
const clone = value => JSON.parse(JSON.stringify(value));
const stockRow = (id, sku, name, qty, buy, extra) => Object.assign({
  id, sku, name, category: 'Fleksibel', phone_brand: 'Vivo', brand: 'Vivo', part_brand: '',
  qty, min_qty: 2, safe_qty: 6, buy_price: buy, sell_price: buy * 2, notes: ''
}, extra || {});
const series = (from, to) => Array.from({ length: to - from + 1 }, (_, i) => stockRow(String(from + i), S.formatSku(from + i), `Barang ${from + i}`, 3, 10000));

console.log('Kebijakan SKU: lanjut tanpa reset, tanpa kembar');
test('nomor lanjut dari SKU terakhir (SKU-045 → SKU-046), tidak pernah mulai lagi dari SKU-001', () => {
  const items = series(1, 45);
  assert.equal(S.maxSkuNumber(items), 45);
  assert.equal(S.nextSkuFrom(items), 'SKU-046');
  assert.equal(S.nextSkuNumber(items), 46);
  assert.equal(S.maxSkuNumber([]), 0);
  assert.equal(S.nextSkuFrom([]), 'SKU-001');
});
test('kode pratinjau OCR/AI dan SKU kosong digeser ke nomor lanjutan', () => {
  const items = series(1, 45), alloc = S.makeSkuAllocator(items);
  assert.equal(S.resolveImportedSku('OCR-8', alloc), 'SKU-046');
  assert.equal(S.resolveImportedSku('AI-2', alloc), 'SKU-047');
  assert.equal(S.resolveImportedSku('', alloc), 'SKU-048');
  assert.equal(S.resolveImportedSku('   ', alloc), 'SKU-049');
  assert.ok(S.isPreviewSku('NOTA-1') && !S.isPreviewSku('SKU-046'));
});
test('SKU dari berkas dipertahankan bila belum terpakai, dialihkan bila kembar', () => {
  const items = series(1, 45), alloc = S.makeSkuAllocator(items);
  assert.equal(S.resolveImportedSku('TMP-900', alloc), 'TMP-900');   // kode non-SKU tidak menggeser seri SKU
  assert.equal(S.resolveImportedSku('SKU-007', alloc), 'SKU-046');
  assert.equal(S.resolveImportedSku('TMP-900', alloc), 'SKU-047');
});
test('regresi bug: nota baru berisi SKU-001..SKU-033 tidak lagi menimpa nomor yang sudah ada', () => {
  const items = series(1, 45), alloc = S.makeSkuAllocator(items);
  const incoming = Array.from({ length: 33 }, (_, i) => S.resolveImportedSku(S.formatSku(i + 1), alloc));
  assert.equal(new Set(incoming.map(S.skuKey)).size, 33, 'nomor hasil impor harus unik');
  assert.ok(incoming.every(sku => S.skuNumber(sku) > 45), 'tidak boleh memakai nomor lama');
  assert.equal(incoming[0], 'SKU-046');
  assert.equal(incoming[32], 'SKU-078');
  assert.equal(S.detectDuplicateSkus(items.concat(incoming.map((sku, i) => stockRow(`n${i}`, sku, 'Baru', 1, 0)))).length, 0);
});
test('alokator tetap aman walau nomor tertinggi datang dari baris terakhir', () => {
  const items = [stockRow('a', 'SKU-001', 'A', 1, 0), stockRow('b', 'SKU-075', 'B', 1, 0), stockRow('c', '', 'C', 1, 0)];
  const alloc = S.makeSkuAllocator(items.filter(it => it.sku));
  assert.equal(alloc.next(), 'SKU-076');
  assert.equal(S.formatSku(7), 'SKU-007');
  assert.equal(S.formatSku(1234), 'SKU-1234');
});

console.log('Deteksi masalah data');
test('deteksi SKU kembar mengelompokkan kode yang dipakai lebih dari sekali', () => {
  const items = series(1, 30).concat(Array.from({ length: 33 }, (_, i) => stockRow(`d${i}`, S.formatSku(i + 1), `Kembar ${i}`, 1, 0)));
  const duplicates = S.detectDuplicateSkus(items);
  assert.equal(duplicates.length, 30);
  assert.equal(duplicates[0].count, 2);
  assert.equal(duplicates.reduce((sum, d) => sum + d.count, 0), 60);
  const summary = S.skuHealthSummary(items);
  assert.equal(summary.total, 63);
  assert.equal(summary.problems, 30);
  assert.equal(summary.sequential, false);
});
test('barang tanpa SKU terdeteksi dan ikut dihitung sebagai masalah', () => {
  const items = [stockRow('a', '', 'Tanpa SKU', 1, 0), stockRow('b', 'SKU-002', 'Ada', 1, 0)];
  assert.equal(S.itemsWithoutSku(items).length, 1);
  assert.equal(S.skuHealthSummary(items).missing, 1);
});
test('data rapi dilaporkan bersih dan urut', () => {
  const summary = S.skuHealthSummary(series(1, 75));
  assert.equal(summary.problems, 0);
  assert.equal(summary.sequential, true);
  assert.equal(summary.nextSku, 76);
});

console.log('Saran & penggabungan baris kembar (Vivo Y91, Redmi 10)');
const y91 = [
  stockRow('y1', 'SKU-042', 'Fleksibel Vivo Y91', 1, 0, { category: 'Fleksibel' }),
  stockRow('y2', 'SKU-070', 'Fleksibel Vivo Y91', 3, 4000, { category: 'Fleksibel' })
];
const redmi = [
  stockRow('r1', 'SKU-043', 'Fleksibel Redmi 10', 2, 0, { category: 'Fleksibel', phone_brand: 'Xiaomi' }),
  stockRow('r2', 'SKU-071', 'Fleksibel Redmi 10', 4, 5000, { category: 'Fleksibel', phone_brand: 'Xiaomi' })
];
test('baris kembar nama+model yang sama disarankan untuk digabung', () => {
  const candidates = S.findMergeCandidates(y91.concat(redmi, series(1, 3)));
  assert.equal(candidates.length, 2);
  const vivo = candidates.find(c => /Y91/.test(c.name));
  assert.equal(vivo.count, 2);
  assert.equal(vivo.qty, 4);
  assert.deepEqual(clone(vivo.modals), [0, 4000]);
  assert.deepEqual(clone(vivo.skus), ['SKU-042', 'SKU-070']);
});
test('baris dengan merek berbeda tidak disarankan untuk digabung', () => {
  const rows = [
    stockRow('a', 'SKU-001', 'Fleksibel Vivo Y91', 1, 0),
    stockRow('b', 'SKU-002', 'Fleksibel Vivo Y91', 1, 0, { phone_brand: 'Oppo' })
  ];
  assert.equal(S.mergeRowsConflict(rows[0], rows[1]), true);
  assert.equal(S.findMergeCandidates(rows).length, 0);
});
test('penggabungan: stok dijumlahkan, modal/jual berbobot stok, ambang paling konservatif', () => {
  const merged = S.mergeStockRows(y91);
  assert.equal(merged.qty, 4);
  assert.equal(merged.buy_price, 4000);
  assert.equal(merged.sell_price, 8000);
  assert.equal(merged.sku, 'SKU-042');             // SKU terkecil dipertahankan
  assert.equal(merged.min_qty, 2);
  assert.equal(merged.merged_from, 'SKU-042 + SKU-070');
  const redmiMerged = S.mergeStockRows(redmi);
  assert.equal(redmiMerged.qty, 6);
  assert.equal(redmiMerged.buy_price, 5000);
  assert.equal(redmiMerged.sell_price, 10000);
});
test('modal 0 dianggap belum tercatat sehingga tidak menurunkan modal barang yang sudah tercatat', () => {
  const merged = S.mergeStockRows([stockRow('a', 'SKU-001', 'Fleksibel Vivo Y91', 5, 0), stockRow('b', 'SKU-002', 'Fleksibel Vivo Y91', 5, 5000)]);
  assert.equal(merged.buy_price, 5000);
  assert.equal(merged.qty, 10);
  assert.equal(S.mergeStockRows([stockRow('a', 'SKU-001', 'X', 5, 0), stockRow('b', 'SKU-002', 'X', 5, 0)]).buy_price, 0);
});
test('penggabungan massal melaporkan barang dan id yang dihapus', () => {
  const rows = y91.concat(redmi, series(1, 3));
  const result = S.consolidateStockRows(rows);
  assert.equal(result.items.length, rows.length - 2);
  assert.equal(result.merged.length, 2);
  assert.deepEqual(clone(result.removedIds).sort(), ['r2', 'y2']);
  assert.equal(result.merged.find(m => /Y91/.test(m.name)).qty, 4);
});
test('daftar tanpa baris kembar dilewatkan tanpa perubahan', () => {
  const rows = series(1, 5), result = S.consolidateStockRows(rows);
  assert.equal(result.merged.length, 0);
  assert.deepEqual(clone(result.items), clone(rows));
});

console.log('Perbaikan nomor SKU');
test('rapikan menyeluruh: kembar dan kosong menjadi urut SKU-001..SKU-N tanpa kembar', () => {
  const rows = [stockRow('c', 'SKU-003', 'C', 1, 0), stockRow('a', '', 'A', 1, 0), stockRow('b', 'SKU-001', 'B', 1, 0)];
  const result = S.repairSkuSequence(rows);
  // Nomor urut mengikuti kode lama yang paling kecil, baris tanpa kode ditempatkan terakhir.
  assert.deepEqual(clone(result.items.map(it => it.sku)), ['SKU-002', 'SKU-003', 'SKU-001']);
  assert.equal(result.changed, 2);
  assert.equal(S.detectDuplicateSkus(result.items).length, 0);
  assert.equal(S.skuHealthSummary(result.items).sequential, true);
});
test('rapikan menyeluruh menjaga urutan asli saat nomor duplikat', () => {
  const rows = [stockRow('a', 'SKU-001', 'A', 1, 0), stockRow('b', 'SKU-001', 'B', 1, 0), stockRow('c', 'SKU-002', 'C', 1, 0)];
  assert.deepEqual(clone(S.repairSkuSequence(rows).items.map(it => it.sku)), ['SKU-001', 'SKU-002', 'SKU-003']);
});
test('perbaikan minimal hanya menggeser SKU kembar/kosong, nomor lain tidak disentuh', () => {
  const rows = [stockRow('a', 'SKU-001', 'A', 1, 0), stockRow('b', 'SKU-001', 'B', 1, 0), stockRow('c', '', 'C', 1, 0), stockRow('d', 'SKU-009', 'D', 1, 0)];
  const result = S.repairDuplicateSkus(rows);
  assert.deepEqual(clone(result.items.map(it => it.sku)), ['SKU-001', 'SKU-010', 'SKU-011', 'SKU-009']);
  assert.equal(result.changed, 2);
  assert.equal(S.detectDuplicateSkus(result.items).length, 0);
});
test('rapikan menyeluruh pada 75 baris dengan 33 kembar menghasilkan 75 SKU unik dan urut', () => {
  const rows = series(1, 42).concat(Array.from({ length: 33 }, (_, i) => stockRow(`d${i}`, S.formatSku(i + 1), `Kembar ${i}`, 1, 0)));
  const result = S.repairSkuSequence(rows);
  const skus = clone(result.items.map(it => it.sku));
  assert.equal(result.items.length, 75);
  assert.equal(new Set(skus).size, 75, 'tidak boleh ada SKU kembar setelah dirapikan');
  assert.deepEqual(skus.slice().sort(), Array.from({ length: 75 }, (_, i) => S.formatSku(i + 1)));
  const seriesSkus = skus.slice(0, 42);
  assert.deepEqual(seriesSkus, seriesSkus.slice().sort(), 'urutan nomor lama tetap naik');
  assert.equal(S.detectDuplicateSkus(result.items).length, 0);
  assert.equal(S.skuHealthSummary(result.items).sequential, true);
});

console.log('CSV bersih (format template-stokhp.csv)');
test('CSV bersih memakai header template v1, baris digabung, dan SKU urut', () => {
  const rows = y91.concat(redmi, [stockRow('c', '', 'Fleksibel Samsung A12', 2, 7000, { category: 'Fleksibel', phone_brand: 'Samsung' })]);
  const { csv, rows: count, items: cleaned } = S.buildCleanStockCsv(rows);
  const lines = csv.replace(/^\uFEFF/, '').split('\r\n');
  assert.equal(lines[0], '"SKU","Nama","Kategori","Merek HP","Merek Part","Stok","Menipis ≤","Aman ≥","Modal","Jual"');
  assert.equal(count, 3);
  assert.deepEqual(clone(cleaned.map(it => it.sku)), ['SKU-001', 'SKU-002', 'SKU-003']);
  assert.match(lines[1], /"Fleksibel Vivo Y91","Fleksibel","Vivo","","4","2","6","4000","8000"/);
  assert.match(lines[2], /"Fleksibel Redmi 10","Fleksibel","Xiaomi","","6","2","6","5000","10000"/);
  assert.equal(lines.length, 4);
});
test('skrip scripts/rapikan-stok-csv.mjs menulis CSV bersih dari berkas masukan', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'stoky-csv-'));
  const input = path.join(dir, 'masuk.csv'), output = path.join(dir, 'stok-hp-bersih.csv');
  const source = [
    'SKU,Nama,Kategori,Merek HP,Merek Part,Stok,Menipis ≤,Aman ≥,Modal,Jual',
    'SKU-001,Fleksibel Vivo Y91,Fleksibel,Vivo,,1,2,6,0,9000',
    'SKU-002,Fleksibel Vivo Y91,Fleksibel,Vivo,,3,2,6,4000,9000',
    'SKU-070,Fleksibel Redmi 10,Fleksibel,Xiaomi,,4,2,6,5000,11000',
    'SKU-002,Fleksibel Redmi 10,Fleksibel,Xiaomi,,2,2,6,0,11000'
  ].join('\r\n');
  fs.writeFileSync(input, '\uFEFF' + source, 'utf8');
  const report = execFileSync(process.execPath, [path.join(root, 'scripts/rapikan-stok-csv.mjs'), input, output], { encoding: 'utf8' });
  assert.match(report, /Baris kembar : 2 barang digabung/);
  assert.match(report, /Keluaran     : 2 baris bersih/);
  const lines = fs.readFileSync(output, 'utf8').replace(/^\uFEFF/, '').split('\r\n').filter(line => line !== '');
  assert.equal(lines[0], '"SKU","Nama","Kategori","Merek HP","Merek Part","Stok","Menipis ≤","Aman ≥","Modal","Jual"');
  assert.match(lines[1], /^"SKU-001","Fleksibel Vivo Y91"/);
  assert.match(lines[1], /"4","2","6","4000"/);
  assert.match(lines[2], /^"SKU-002","Fleksibel Redmi 10"/);
  assert.match(lines[2], /"6","2","6","5000"/);
  assert.equal(lines.length, 3);
  fs.rmSync(dir, { recursive: true, force: true });
});

console.log('Pemasangan di aplikasi');
test('aplikasi memuat sku-utils & panel kesehatan data, dan tidak lagi memakai SKU dari Date.now', () => {
  const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
  const names = fs.readdirSync(path.join(root, 'www/js')).filter(n => n.endsWith('.js'));
  const all = names.map(js).join('\n');
  assert.ok(html.includes('<script src="js/sku-utils.js"></script>'), 'sku-utils.js harus dimuat index.html');
  assert.ok(html.includes('<script src="js/12-smart-stock.js"></script>'), '12-smart-stock.js harus dimuat index.html');
  assert.match(html, /id="smartStockHealth"/);
  assert.match(html, /id="previewSkuWarning"/);
  assert.ok(names.includes('sku-utils.js') && names.includes('12-smart-stock.js'));
  assert.doesNotMatch(all, /'SKU-'\s*\+\s*String\(Date\.now/, 'SKU tidak boleh lagi dibuat dari Date.now');
  assert.match(js('06-receipt-ocr.js'), /const skuAllocator = makeSkuAllocator\(items\)/);
  assert.match(js('06-receipt-ocr.js'), /resolveImportedSku\(providedSku, skuAllocator\)/);
  assert.match(js('05-export-settings.js'), /skuTaken\(others, typedSku\)/);
  assert.match(js('03-inventory.js'), /renderSmartStockHealth\(\)/);
  assert.match(js('09-init.js'), /renderAll\(\)/);
});

console.log('Alur nyata di aplikasi (DOM ditiru)');
const appHtml = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
const appIds = new Set([...appHtml.matchAll(/\bid="([^"]+)"/g)].map(m => m[1]));
const appOrder = [...appHtml.matchAll(/<script src="(js\/[^"]+)"/g)].map(m => m[1]);
const buildApp = (seedStore = {}) => {
  const els = {}, store = { ...seedStore }, listeners = {};
  const any = () => new Proxy(function () {}, { get: (t, k) => k === Symbol.toPrimitive ? () => '' : k === 'classList' ? { add() {}, remove() {}, toggle() {}, contains: () => false } : k === 'style' || k === 'dataset' ? {} : k === 'files' ? [] : k === 'value' || k === 'textContent' || k === 'innerHTML' ? '' : any(), set: () => true, apply: () => any() });
  const mkEl = id => {
    const classes = new Set();
    const classList = { add: (...v) => v.forEach(x => classes.add(x)), remove: (...v) => v.forEach(x => classes.delete(x)), contains: v => classes.has(v), toggle: (v, force) => { const add = force === undefined ? !classes.has(v) : !!force; if (add) classes.add(v); else classes.delete(v); return add; } };
    const target = { id, classList, textContent: '', innerHTML: '', value: '', disabled: false, onclick: null, handlers: {}, addEventListener(type, fn) { this.handlers[type] = fn; }, click() { return this.onclick && this.onclick(); } };
    return new Proxy(target, { get: (t, k) => (k in t ? t[k] : any()), set: (t, k, v) => { t[k] = v; return true; } });
  };
  const doc = { getElementById: id => appIds.has(id) ? (els[id] || (els[id] = mkEl(id))) : null, querySelectorAll: () => [], querySelector: () => any(), createElement: () => any(), addEventListener() {}, body: any(), head: any(), documentElement: any() };
  const g = { console, document: doc, window: {}, addEventListener(type, fn) { (listeners[type] ||= []).push(fn); }, localStorage: { getItem: k => store[k] ?? null, setItem: (k, v) => store[k] = String(v), removeItem: k => delete store[k] }, navigator: {}, matchMedia: () => ({ matches: false, addEventListener() {} }), setTimeout, clearTimeout, URL: { createObjectURL: () => 'blob:x', revokeObjectURL() {} }, requestAnimationFrame: f => f(), confirm: () => false, alert() {}, fetch: async () => ({}), location: { hash: '' }, Image: function () {}, FileReader: function () {} };
  g.window = g; vm.createContext(g);
  appOrder.forEach(file => vm.runInContext(fs.readFileSync(path.join(root, 'www', file), 'utf8'), g, { filename: file }));
  return { g, els, store, read: code => JSON.parse(vm.runInContext(`JSON.stringify(${code})`, g)), run: code => vm.runInContext(code, g) };
};
const stockSeed = (from, to, nameOf) => Array.from({ length: to - from + 1 }, (_, i) => ({
  id: `s${from + i}`, sku: S.formatSku(from + i), name: nameOf ? nameOf(from + i) : `Barang ${from + i}`,
  category: 'Fleksibel', phone_brand: 'Vivo', brand: 'Vivo', part_brand: '',
  qty: 2, min_qty: 2, safe_qty: 6, buy_price: 12000, sell_price: 25000, notes: ''
}));

test('impor nota baru saat stok sudah SKU-045: pratinjau memperingatkan dan hasilnya SKU-046..SKU-078', () => {
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(stockSeed(1, 45)) });
  const incoming = Array.from({ length: 33 }, (_, i) => ({
    sku: S.formatSku(i + 1), name: `LCD Nota Baru ${i + 1}`, category: 'LCD', phone_brand: 'Vivo', part_brand: '', qty: 2, min_qty: 2, safe_qty: 6, buy_price: 50000, sell_price: 90000
  }));
  app.run(`prevItems = ${JSON.stringify(incoming)}; renderPreview();`);
  assert.match(app.els.previewSkuWarning.innerHTML, /Penomoran SKU/, 'pratinjau harus memperingatkan penomoran');
  assert.match(app.els.previewSkuWarning.innerHTML, /SKU-046/);
  assert.match(app.els.previewSkuWarning.innerHTML, /sudah dipakai di Stok/);
  assert.match(app.els.previewSkuWarning.innerHTML, /otomatis memakai nomor berikutnya/);
  app.els.commitImportBtn.click();
  const all = app.read('items');
  const imported = all.filter(it => it.notes === 'Impor');
  assert.equal(imported.length, 33);
  assert.deepEqual(imported.map(it => it.sku).sort(), Array.from({ length: 33 }, (_, i) => S.formatSku(46 + i)));
  assert.equal(new Set(all.map(it => S.skuKey(it.sku))).size, all.length, 'tidak boleh ada SKU kembar setelah impor');
  assert.equal(all.length, 78);
});

test('panel Kesehatan Data mendeteksi baris kembar dan tombol Gabungkan Semua benar-benar menggabungkannya', () => {
  const rows = [
    { id: 'y1', sku: 'SKU-042', name: 'Fleksibel Vivo Y91', category: 'Fleksibel', phone_brand: 'Vivo', brand: 'Vivo', part_brand: '', qty: 1, min_qty: 2, safe_qty: 6, buy_price: 0, sell_price: 9000, notes: '' },
    { id: 'y2', sku: 'SKU-070', name: 'Fleksibel Vivo Y91', category: 'Fleksibel', phone_brand: 'Vivo', brand: 'Vivo', part_brand: '', qty: 3, min_qty: 2, safe_qty: 6, buy_price: 4000, sell_price: 9000, notes: '' },
    { id: 'r1', sku: 'SKU-043', name: 'Fleksibel Redmi 10', category: 'Fleksibel', phone_brand: 'Xiaomi', brand: 'Xiaomi', part_brand: '', qty: 2, min_qty: 2, safe_qty: 6, buy_price: 0, sell_price: 11000, notes: '' },
    { id: 'r2', sku: 'SKU-044', name: 'Fleksibel Redmi 10', category: 'Fleksibel', phone_brand: 'Xiaomi', brand: 'Xiaomi', part_brand: '', qty: 4, min_qty: 2, safe_qty: 6, buy_price: 5000, sell_price: 11000, notes: '' }
  ];
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(rows) });
  app.run('renderSmartStockHealth()');
  assert.match(app.els.smartStockHealth.innerHTML, /2 barang punya baris kembar/);
  assert.match(app.els.smartStockHealth.innerHTML, /Nomor SKU berikutnya otomatis/);
  app.els.smartStockHealth.handlers.click({ target: { closest: selector => (selector === '[data-smart-act]' ? { dataset: { smartAct: 'merge-all' } } : null) } });
  app.els.cfOk.click();
  const after = app.read('items');
  assert.equal(after.length, 2);
  const y91 = after.find(it => /Y91/.test(it.name));
  assert.equal(y91.qty, 4); assert.equal(y91.buy_price, 4000); assert.equal(y91.merged_from, 'SKU-042 + SKU-070');
  const redmi = after.find(it => /Redmi 10/.test(it.name));
  assert.equal(redmi.qty, 6); assert.equal(redmi.buy_price, 5000);
  assert.deepEqual(after.map(it => it.sku).sort(), ['SKU-042', 'SKU-043']);
  assert.equal(app.read('items.length'), 2);
  assert.match(app.els.smartStockHealth.innerHTML, /Data stok rapi/);
  assert.match(app.els.smartStockHealth.innerHTML, /SKU-044/, 'nomor berikutnya setelah baris digabung');
});

test('tombol Rapikan SKU mengurutkan ulang tanpa kembar dan tetap mempertahankan jumlah barang', () => {
  const rows = stockSeed(1, 30).concat(Array.from({ length: 33 }, (_, i) => Object.assign(stockSeed(i + 1, i + 1)[0], { id: `d${i}`, name: `Nota Kembar ${i}` , sku: S.formatSku(i + 1) })));
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(rows) });
  app.run('renderSmartStockHealth()');
  assert.match(app.els.smartStockHealth.innerHTML, /kode SKU kembar/);
  app.els.smartStockHealth.handlers.click({ target: { closest: selector => (selector === '[data-smart-act]' ? { dataset: { smartAct: 'fix-sku' } } : null) } });
  assert.match(app.els.cfMsg.textContent, /diurutkan ulang/);
  app.els.cfOk.click();
  const after = app.read('items');
  assert.equal(after.length, 63);
  assert.equal(S.detectDuplicateSkus(after).length, 0);
  const skus = after.map(it => it.sku).sort();
  assert.deepEqual(skus, Array.from({ length: 63 }, (_, i) => S.formatSku(i + 1)));
  assert.equal(new Set(after.map(it => it.id)).size, 63);
});


// ---------- Bug hunt fase 2: regresi perbaikan bug ----------
test('BUG-01: tombol "Isi SKU Otomatis" mengisi baris tanpa SKU dengan nomor lanjutan (tidak error)', () => {
  const rows = stockSeed(1, 3).concat([
    { id: 'x1', sku: '', name: 'LCD Oppo A57', category: 'LCD', phone_brand: 'Oppo', brand: 'Oppo', part_brand: '', qty: 1, min_qty: 2, safe_qty: 6, buy_price: 0, sell_price: 9000, notes: '' },
    { id: 'x2', sku: '', name: 'Baterai Vivo Y15', category: 'Baterai', phone_brand: 'Vivo', brand: 'Vivo', part_brand: '', qty: 2, min_qty: 2, safe_qty: 6, buy_price: 5000, sell_price: 12000, notes: '' }
  ]);
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(rows) });
  app.run('renderSmartStockHealth()');
  assert.match(app.els.smartStockHealth.innerHTML, /2 barang tanpa kode SKU/);
  app.els.smartStockHealth.handlers.click({ target: { closest: s => (s === '[data-smart-act]' ? { dataset: { smartAct: 'fill-sku' } } : null) } });
  assert.match(app.els.cfMsg.textContent, /2 barang tanpa kode/);
  app.els.cfOk.click();
  const after = app.read('items');
  assert.equal(after.length, 5, 'jumlah barang tidak berubah');
  assert.equal(after.filter(it => !it.sku).length, 0, 'tidak ada lagi barang tanpa SKU');
  assert.deepEqual(after.slice(0, 3).map(it => it.sku), ['SKU-001', 'SKU-002', 'SKU-003'], 'nomor SKU lama tidak diubah');
  assert.deepEqual(after.slice(3).map(it => it.sku), ['SKU-004', 'SKU-005'], 'nomor lanjutan dari SKU terakhir');
  assert.equal(new Set(after.map(it => it.sku)).size, 5, 'SKU tetap unik');
  assert.equal(S.detectDuplicateSkus(after).length, 0);
  assert.match(app.els.smartStockHealth.innerHTML, /Data stok rapi/);
});

test('BUG-08: konfirmasi "Ekspor CSV Bersih" menghitung baris hasil gabung dengan benar (grup 3 baris)', () => {
  const base = stockSeed(1, 1)[0];
  const rows = [
    Object.assign({}, base, { id: 'g1', sku: 'SKU-001', qty: 1, buy_price: 3000 }),
    Object.assign({}, base, { id: 'g2', sku: 'SKU-002', qty: 2, buy_price: 3000 }),
    Object.assign({}, base, { id: 'g3', sku: 'SKU-003', qty: 3, buy_price: 3000 })
  ];
  assert.equal(S.buildCleanStockCsv(rows).rows, 1, '3 baris kembar menjadi 1 baris');
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(rows) });
  app.run('renderSmartStockHealth()');
  app.els.smartStockHealth.handlers.click({ target: { closest: s => (s === '[data-smart-act]' ? { dataset: { smartAct: 'clean-csv' } } : null) } });
  assert.match(app.els.cfMsg.textContent, /File CSV akan berisi 1 baris/);
});

console.log('Bug lapangan: SKU kembar pada form barang (BG-01/BG-02) & saran nomor bebas (BG-04)');
const dupRows = () => ([
  { id: 'd1', sku: 'SKU-001', name: 'LCD Oppo A57', category: 'LCD', phone_brand: 'Oppo', brand: 'Oppo', part_brand: '', qty: 5, min_qty: 2, safe_qty: 6, buy_price: 1000, sell_price: 2000, notes: '' },
  { id: 'd2', sku: 'SKU-001', name: 'LCD Oppo A74', category: 'LCD', phone_brand: 'Oppo', brand: 'Oppo', part_brand: '', qty: 2, min_qty: 2, safe_qty: 6, buy_price: 1000, sell_price: 2000, notes: '' }
]);
// Isi form barang seperti kasir mengisinya: nilai tiap kotak ditulis lewat elemen yang sama dipakai aplikasi.
const fillCrud = (app, values) => app.run(Object.entries(values).map(([id, v]) => `$('${id}').value=${JSON.stringify(String(v))}`).join(';') + ';');
const submitCrud = (app) => app.els.crudForm.onsubmit({ preventDefault() {} });

test('BG-01: nomor lanjutan mengambil nomor bebas setelah nomor terakhir yang terpakai (tidak pernah mengulang SKU-001)', () => {
  assert.equal(S.nextSkuFrom(dupRows()), 'SKU-002', 'dua SKU-001 -> nomor bebas berikutnya adalah SKU-002');
  assert.equal(S.nextSkuFrom([{ sku: 'SKU-001' }, { sku: 'SKU-003' }, { sku: 'SKU-004' }]), 'SKU-005');
  assert.equal(S.nextSkuFrom([{ sku: 'SKU-005' }, { sku: 'SKU-006' }, { sku: 'SKU-007' }]), 'SKU-008');
  const list = dupRows().concat([{ sku: 'SKU-002' }]);
  assert.equal(S.skuTaken(list, S.nextSkuFrom(list)), false, 'nomor yang disarankan tidak boleh sudah terpakai');
});

test('BG-02: menambah barang baru saat sudah ada dua SKU-001 menghasilkan nomor unik, bukan kembar lagi', () => {
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(dupRows()) });
  fillCrud(app, { cId: '', cSku: '', cName: 'Baterai BN59 Redmi Note 10', cCat: 'Baterai', cPhoneBrand: 'Xiaomi', cBrand: '', cQty: '3', cMinQty: '2', cSafeQty: '6', cBuy: '5000', cSell: '12000', cNotes: '' });
  submitCrud(app);
  const rows = app.read('items');
  const added = rows.find(x => x.name === 'Baterai BN59 Redmi Note 10');
  assert.ok(added, 'barang baru tersimpan');
  assert.notEqual(S.skuKey(added.sku), 'SKU-001', 'nomor barang baru tidak boleh mengulang SKU-001');
  assert.equal(rows.filter(x => S.skuKey(x.sku) === S.skuKey(added.sku)).length, 1, 'nomor baru hanya dipakai satu barang');
  assert.equal(app.els.crudModal.classList.contains('open'), false, 'dialog ditutup setelah tersimpan');
});

test('BG-02: barang lama berkode kembar tetap bisa diedit walau kodenya sendiri tidak diubah', () => {
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(dupRows()) });
  app.run("$('crudModal').classList.add('open');");
  fillCrud(app, { cId: 'd2', cSku: 'SKU-001', cName: 'LCD Oppo A74 (harga baru)', cCat: 'LCD', cPhoneBrand: 'Oppo', cBrand: '', cQty: '2', cMinQty: '2', cSafeQty: '6', cBuy: '1500', cSell: '2200', cNotes: 'cek' });
  submitCrud(app);
  const rows = app.read('items');
  assert.equal(rows.length, 2, 'mengedit tidak menambah barang');
  const edited = rows.find(x => x.id === 'd2');
  assert.equal(edited.name, 'LCD Oppo A74 (harga baru)');
  assert.equal(edited.buy_price, 1500);
  assert.equal(edited.sku, 'SKU-001', 'kode sendiri yang sudah dipakai ganda tidak diubah saat mengedit');
  assert.equal(app.els.crudModal.classList.contains('open'), false, 'dialog ditutup: pengeditan tidak lagi ditolak');
});

test('BG-04: mengisi SKU milik barang lain ditolak, dan nomor penggantinya benar-benar bebas (bukan nomor terpakai)', () => {
  const app = buildApp({ stok_hp_v4_items: JSON.stringify(dupRows()) });
  fillCrud(app, { cId: '', cSku: 'SKU-001', cName: 'Fleksibel Vivo Y91', cCat: 'Fleksibel', cPhoneBrand: 'Vivo', cBrand: '', cQty: '4', cMinQty: '2', cSafeQty: '6', cBuy: '3000', cSell: '9000', cNotes: '' });
  submitCrud(app);
  const suggested = String(app.els.cSku.value);
  assert.notEqual(S.skuKey(suggested), 'SKU-001', 'saran tidak boleh nomor yang sudah terpakai');
  assert.match(suggested, /^SKU-\d+$/, 'saran tetap berbentuk nomor SKU');
  assert.equal(S.skuTaken(dupRows(), suggested), false, 'nomor yang disarankan bebas');
  assert.equal(app.read('items').length, 2, 'barang tidak tersimpan selagi SKU bentrok');
  assert.match(app.els.toast.textContent, /sudah dipakai barang lain/);
});

test('BG-04: "Rapikan SKU" menawarkan nomor bebas, bukan nomor yang sudah terpakai', () => {
  const rows = dupRows().map((r, i) => ({ ...r, id: 'x' + i }));
  const fixed = S.repairDuplicateSkus(rows);
  assert.equal(fixed.items.length, rows.length);
  assert.equal(new Set(fixed.items.map(it => S.skuKey(it.sku))).size, rows.length, 'semua nomor jadi unik');
  assert.equal(fixed.items.filter(it => S.skuKey(it.sku) === 'SKU-001').length, 1, 'hanya satu yang menyimpan SKU-001');
  assert.equal(S.detectDuplicateSkus(fixed.items).length, 0);
});

console.log(`\n${pass} lulus, ${fail} gagal`);
process.exit(fail ? 1 : 0);
