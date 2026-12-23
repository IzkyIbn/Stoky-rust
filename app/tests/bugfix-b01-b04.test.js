// Jalankan: node tests/bugfix-b01-b04.test.js  — menjalankan berkas aplikasi asli dengan DOM tiruan.
const fs = require('fs'), path = require('path'), vm = require('vm'), assert = require('assert');
const read = f => fs.readFileSync(path.join(__dirname, '..', 'www/js', f), 'utf8');
const slice = (f, a, b) => { const s = read(f), i = s.indexOf(a), j = s.indexOf(b, i); assert(i >= 0 && j > i, `${f}: ${a}`); return s.slice(i, j); };
let pass = 0;
const test = (name, fn) => { fn(); pass++; console.log('  ✓', name); };

function init(stored, { failWrite = false } = {}) {
  const store = stored === null ? {} : { k: stored };
  const els = [];
  const el = () => { const e = { style: {}, children: [], appendChild(c) { this.children.push(c); }, setAttribute() {}, remove() {} }; els.push(e); return e; };
  const ctx = vm.createContext({
    store, K_ITEMS: 'k', K_STOCK_SETTINGS: 's', K_LOGS: 'l', K_RECENT: 'r', K_STORE: 'n', SEED: [{ id: 'contoh', name: 'Contoh' }],
    localStorage: { getItem: k => (k in store ? store[k] : null), setItem: (k, v) => { if (failWrite) throw new Error('penuh'); store[k] = String(v); }, removeItem: k => { delete store[k]; } },
    document: { createElement: el, body: el() },
    detectCsvCategory: () => 'Lainnya', normalizeStockNumbers: () => false,
  });
  vm.runInContext("let items=[],logs=[],recentQ=[],storeName='T',stockSettings={low:3,safe:6};" + slice('02-core.js', 'const savedCache', '// Bila data di localStorage') +
    'const renderAll=()=>save();', ctx);
  vm.runInContext(read('09-init.js'), ctx);
  return { store, items: JSON.parse(vm.runInContext('JSON.stringify(items)', ctx)) };
}

test('B-01: JSON rusak disalin, tidak diganti data contoh', () => {
  const r = init('{rusak');
  assert.deepStrictEqual(r.items, []); assert.strictEqual(r.store.k_rusak, '{rusak');
});
test('B-01: bukan daftar juga disalin', () => assert.strictEqual(init('{"a":1}').store.k_rusak, '{"a":1}'));
test('B-01: baris rusak disaring, baris baik tetap ada, asli disalin', () => {
  const raw = '[null,{"id":"1","name":"A"}]', r = init(raw);
  assert.deepStrictEqual(r.items.map(x => x.id), ['1']); assert.strictEqual(r.store.k_rusak, raw);
});
test('B-01: bila salinan gagal ditulis, data asli tidak ditimpa', () => assert.strictEqual(init('{rusak', { failWrite: true }).store.k, '{rusak'));
test('B-01: pemasangan baru tetap mendapat data contoh', () => assert.strictEqual(init(null).items[0].id, 'contoh'));
console.log(`${pass} lulus`);
