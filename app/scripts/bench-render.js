// Tolok ukur ringan untuk pengoptimalan Stokynew: kecepatan render daftar stok dan
// jumlah penulisan localStorage saat tidak ada data yang berubah.
//
// Jalankan (Opsional):
//   node scripts/bench-render.js                 # 2000 barang, 20 render/ronde, tanpa kata kunci
//   node scripts/bench-render.js 5000 10         # 5000 barang
//   node scripts/bench-render.js 2000 20 12      # dengan kata kunci pencarian
//   BENCH_ROUNDS=9 node scripts/bench-render.js  # ronde lebih banyak (angka lebih stabil)
//
// Skrip ini memakai DOM tiruan (seperti tests/run-tests.js) dan data contoh buatan sendiri:
// tidak membaca maupun mengubah data stok asli toko, dan tidak mengirim apa pun ke jaringan.
const fs = require('fs'), path = require('path'), vm = require('vm');
const root = path.join(__dirname, '..');
const N = Number(process.argv[2]) || 2000, ITER = Number(process.argv[3]) || 20, Q = process.argv[4] || '';
const ROUNDS = Math.max(1, Number(process.env.BENCH_ROUNDS) || 5);
const SAVE_ROUNDS = ITER * 10;

const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
const ids = new Set([...html.matchAll(/\bid="([^"]+)"/g)].map(m => m[1]));
const order = [...html.matchAll(/<script src="(js\/[^"]+)"/g)].map(m => m[1]);
const els = {}, store = {}, htmlAttrs = {};
let writes = 0;
const any = () => new Proxy(function () {}, { get: (t, k) => k === Symbol.toPrimitive ? () => '' : k === 'classList' ? { add() {}, remove() {}, toggle() {}, contains: () => false } : k === 'style' || k === 'dataset' ? {} : k === 'files' ? [] : k === 'value' || k === 'textContent' || k === 'innerHTML' ? '' : any(), set: () => true, apply: () => any() });
const mkEl = id => { const classes = new Set(); const classList = { add: (...v) => v.forEach(x => classes.add(x)), remove: (...v) => v.forEach(x => classes.delete(x)), contains: v => classes.has(v), toggle: (v, force) => { const add = force === undefined ? !classes.has(v) : !!force; if (add) classes.add(v); else classes.delete(v); return add; } }; return new Proxy({ id, classList, attrs: {}, textContent: '', innerHTML: '', value: '', disabled: false, onclick: null, onchange: null, click() { return this.onclick && this.onclick(); }, setAttribute(k, v) { this.attrs[k] = String(v); }, removeAttribute(k) { delete this.attrs[k]; }, getAttribute(k) { return this.attrs[k] ?? null; } }, { get: (t, k) => k in t ? t[k] : any(), set: (t, k, v) => { t[k] = v; return true; } }); };
const htmlRoot = { setAttribute(n, v) { htmlAttrs[n] = String(v); }, getAttribute(n) { return htmlAttrs[n] ?? null; } };

// Data contoh buatan sendiri (bukan data toko nyata).
const brands = ['Oppo', 'Vivo', 'Realme', 'Xiaomi', 'Samsung', 'Infinix', 'Itel', 'Advance'];
const types = ['A15', 'A16', 'A57', 'Y35', 'C55', '12', 'M13', 'A04E', 'Y15', 'A60', 'C35', '9A'];
const parts = ['BLACK MEETOO', 'ORI SUPER', 'TSC', 'GORILLA', 'ORIGINAL'];
const cats = ['LCD', 'Baterai', 'Fleksibel', 'Papan Cas', 'Tombol Luar', 'Aksesoris'];
const seed = Array.from({ length: N }, (_, i) => ({
  id: 'p' + i, sku: 'SKU-' + String((i % 9999) + 1).padStart(4, '0'),
  name: `LCD+TS ${brands[i % brands.length]} ${types[i % types.length]}/${types[(i + 3) % types.length]} ${parts[i % parts.length]}`,
  category: cats[i % cats.length], phone_brand: brands[i % brands.length], brand: brands[i % brands.length], part_brand: parts[i % parts.length],
  qty: i % 9, min_qty: 2, safe_qty: 6, buy_price: 45000 + (i % 50000), sell_price: 65000 + (i % 70000), notes: i % 4 === 0 ? 'stok lama' : ''
}));
store.stok_hp_v4_items = JSON.stringify(seed);

const doc = { getElementById: id => ids.has(id) ? (els[id] || (els[id] = mkEl(id))) : null, querySelectorAll: () => [], querySelector: () => any(), createElement: () => any(), addEventListener() {}, body: any(), head: any(), documentElement: htmlRoot };
const g = { console, document: doc, window: {}, addEventListener() {}, localStorage: { getItem: k => store[k] ?? null, setItem: (k, v) => { writes++; store[k] = String(v); }, removeItem: k => delete store[k] }, navigator: {}, matchMedia: () => ({ matches: false, addEventListener() {} }), setTimeout, clearTimeout, URL, Image: function () {}, FileReader: function () {}, requestAnimationFrame: f => f(), prompt: () => null, confirm: () => false, alert() {}, fetch: async () => ({}), location: { hash: '' } };
g.window = g; vm.createContext(g);
order.forEach(f => vm.runInContext(fs.readFileSync(path.join(root, 'www', f), 'utf8'), g, { filename: f }));
// Filter disamakan dengan keadaan awal aplikasi (semua kategori/merek/status) agar perbandingan adil.
vm.runInContext("['qInput','fCat','fBrand','fStatus'].forEach(id => { $(id).value = id === 'qInput' ? " + JSON.stringify(Q) + " : 'ALL'; })", g);

const round = (code, n) => { const t0 = process.hrtime.bigint(); for (let i = 0; i < n; i++) vm.runInContext(code, g); return Number(process.hrtime.bigint() - t0) / 1e6; };
const stats = (times) => { const s = [...times].sort((a, b) => a - b); return { best: s[0], median: s[Math.floor(s.length / 2)] }; };

for (let i = 0; i < 3; i++) vm.runInContext('renderInventory()', g);
const renderTimes = [];
for (let r = 0; r < ROUNDS; r++) renderTimes.push(round('renderInventory()', ITER) / ITER);
const rs = stats(renderTimes);
const rows = (els.tbody.innerHTML.match(/<tr /g) || []).length;
console.log(`${N} barang · ${rows} baris HTML · kata kunci "${Q || '(kosong)'}" · render tercepat ${rs.best.toFixed(2)} ms/ronde · median ${rs.median.toFixed(2)} ms/ronde`);

// save() dipanggil renderAll() setiap kali tampilan diperbarui, padahal data belum tentu berubah.
writes = 0;
const saveTimes = [];
for (let r = 0; r < ROUNDS; r++) saveTimes.push(round('renderAll()', SAVE_ROUNDS / ROUNDS) / (SAVE_ROUNDS / ROUNDS));
const ss = stats(saveTimes);
console.log(`${N} barang · ${SAVE_ROUNDS}x renderAll() tanpa perubahan data · tercepat ${ss.best.toFixed(2)} ms/ronde · median ${ss.median.toFixed(2)} ms/ronde · ${writes} penulisan localStorage`);
