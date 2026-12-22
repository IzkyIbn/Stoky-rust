// Uji acak paritas transaksi, SKU, dan nota AI: JavaScript ASLI = acuan.
// Pakai: node parity/fuzz.js <seed> <jumlah> > kasus.jsonl
//        STOKY_FUZZ=$PWD/kasus.jsonl cargo test --release --test fuzz -- --nocapture
const fs = require('fs'), vm = require('vm'), path = require('path');
const gen = fs.readFileSync(path.join(__dirname, 'generate-golden.js'), 'utf8');
const cut = (a, b) => { const i = gen.indexOf(a), j = gen.indexOf(b, i); if (i < 0 || j < 0) throw new Error('penanda hilang: ' + a); return gen.slice(i, j); };
// Siapkan konteks dengan potongan generate-golden.js yang sama (satu sumber).
const env = new Function('require', '__dirname', 'fs', 'vm', 'path',
  cut('const L = f', 'const attempt') + (gen.match(/^const slice[\s\S]*?;\r?\n(?=\S)/m) || [''])[0] +
  'const g = {};' + cut('  const t = {}; vm.createContext(t);', '  const base = [{') + 'return { X, J, t, run };')(require, __dirname, fs, vm, path);
const { X, J, t, run } = env;

let seed = Number(process.argv[2] || 1) >>> 0 || 1;
const rnd = n => { seed ^= seed << 13; seed >>>= 0; seed ^= seed >>> 17; seed ^= seed << 5; seed >>>= 0; return seed % n; };
const pick = a => a[rnd(a.length)], many = (max, f) => Array.from({ length: rnd(max + 1) }, f);
const odd = ['', ' ', '\u00a0',  '\ufeff', /* U+0085 dikecualikan: temuan T7-04 */ 'İ', 'ß', 'ǅ', 'Σ', 'é', '"', '/', '\t'];
const word = () => pick(['LCD', 'lcd', 'Baterai', 'Flex', 'Oppo', 'A57', 'Redmi', 'ori', 'x', ...odd]);
const text = () => pick(['', pick(odd)]) + many(3, word).join(pick([' ', ' ', '-'])) + pick(['', '', pick(odd)]);
const sku = () => pick(['', 'SKU-001', 'sku-002', ' SKU-007 ', 'SKU-999', 'SKU-0', 'SKU-99999', 'AI-003', 'ocr-1', 'CSV-', 'DUP', 'dup', 'X 9', pick(odd) + 'SKU-005' + pick(odd), text()]);
const numText = () => pick(['', '0', '1', '2', '5', '10', '-3', '1.5', ' 9 ', 'abc', '1e3', '0x10', '0b11', '+4', '.5', '5.', /* JSON.stringify maps non-finite values to null. */ 'Infinity', '+Infinity', '-Infinity', 'NaN', '007', '999999999999', '\u00a07', '1_0']);
const num = () => pick([0, 1, 2, 3, 6, -2, 1.5, 100000, '4', 'x', '', null, undefined]);
const clean = o => JSON.parse(JSON.stringify(o));
const ids = ['a', 'b', 'c', 'd', 'e'];
const messy = id => clean({ id, sku: sku(), name: text(), category: pick(['LCD', 'Baterai', 'Lainnya', 'lainnya', '', undefined]), brand: pick([undefined, '', ' Universal ', 'Oppo']), qty: num(), min_qty: num(), safe_qty: num(), buy_price: num(), sell_price: num() });
// Barang seperti setelah dimuat aplikasi (angka sudah dirapikan). --kotor memakai data mentah.
const dirty = process.argv.includes('--kotor');
const item = id => { if (dirty) return messy(id); const min = rnd(5); return clean({ id, sku: sku(), name: text(), category: pick(['LCD', 'Baterai', 'Lainnya']), brand: pick(['', 'Oppo']), qty: rnd(7), min_qty: min, safe_qty: min + 1 + rnd(4), buy_price: pick([0, 1500, 100000]), sell_price: pick([0, 2000]) }); };
const items = () => ids.slice(0, rnd(6)).map(item);
const cart = () => many(4, () => clean({ id: pick([...ids, 'zz']), qty: pick(dirty ? [1, 2, 5, 99, 0, -1] : [1, 2, 5, 99]) }));
const state = () => ({ items: J(t.items), cart: J(t.cart), log: t.logs.length ? { text: t.logs[0].text, kind: t.logs[0].kind } : null });
const set = (it, c) => { t.items = clean(it); t.cart = clean(c || []); t.logs = []; run("said=''; picked=''"); };
const click = (el, act, id) => t.$(el).onclick({ target: { closest: () => ({ dataset: { act, ca: act, id } }) } });
const FIELDS = { id: 'cId', sku: 'cSku', name: 'cName', category: 'cCat', phone_brand: 'cPhoneBrand', part_brand: 'cBrand', qty: 'cQty', min_qty: 'cMinQty', safe_qty: 'cSafeQty', buy_price: 'cBuy', sell_price: 'cSell', notes: 'cNotes' };

const cases = {
  save() { const it = items(); set(it);
    const form = { id: pick(['', '', ...ids, 'zz']), sku: sku(), name: text(), category: pick(['LCD', 'Lainnya']), phone_brand: text(), part_brand: text(), qty: numText(), min_qty: pick(['1', '2', numText()]), safe_qty: pick(['5', '9', numText()]), buy_price: numText(), sell_price: numText(), notes: text() };
    for (const [k, id] of Object.entries(FIELDS)) t.$(id).value = form[k];
    t.$('crudForm').onsubmit({ preventDefault() {} });
    const s = state(); return { req: { action: 'save', items: it, form, newId: '1000' }, expect: s.log ? { ok: { items: s.items, log: s.log } } : { err: true } }; },
  row() { const it = items(), c = cart(), act = pick(['inc', 'dec', 'del']), id = pick([...ids, 'zz']); set(it, c); click('tbody', act, id);
    const s = state(); if (act !== 'del') delete s.cart; return { req: { action: act === 'del' ? 'delete' : act, id, items: it, cart: c }, expect: { ok: s } }; },
  cart() { const it = items(), c = cart(), op = pick(['add', 'inc', 'dec', 'remove']), id = pick([...ids, 'zz']); set(it, c);
    if (op === 'add') { t.addTo = id; run('addToCart(addTo)'); } else click('cartList', op === 'remove' ? 'rm' : op, id);
    return { req: { action: 'cart', op, id, items: it, cart: c }, expect: { ok: J(t.cart) } }; },
  scan() { const it = items(), typed = pick([sku(), text(), word()]); set(it); t.$('scanInput').value = typed; run('scanCart()');
    const said = run('said'), picked = run('picked'), m = said.match(/\d+/);
    return { req: { action: 'scan', typed, items: it }, expect: { ok: picked ? { id: picked } : said === 'Tidak ditemukan' ? { notFound: true } : said ? { ambiguous: m ? Number(m[0]) : 2 } : {} } }; },
  checkout() { const it = items(), c = cart(), mode = pick(['OUT', 'IN']), note = text(); set(it, c); t.cartMode = mode; t.$('cartNote').value = note; t.$('checkoutBtn').onclick();
    // keranjang kosong: handler asli berhenti lebih awal, UI tidak akan memanggil inti
    if (!c.length) return null; return { req: { action: 'checkout', mode, note, items: it, cart: c }, expect: { ok: state() } }; },
  logs() { const logs = many(8, () => ({ ts: text(), text: text(), kind: pick(['SALE', 'EDIT', 'IMPORT']) })), kind = pick(['ALL', 'SALE', 'EDIT']), query = text();
    t.logs = clean(logs); t.$('logFilter').value = kind; t.$('logSearch').value = query;
    return { req: { action: 'filter-logs', logs, kind, query }, expect: { ok: J(run('getFilteredLogs()')) } }; },
  load() { const raw = JSON.stringify(many(4, () => pick([messy(pick(ids)), messy(pick(ids)), null, 7, [1]]))), settings = pick(['', '{"low":1,"safe":9}', '{"low":"1","safe":9}', '{"low":5,"safe":5}', '{"low":2.0,"safe":8}', 'rusak', 'null']);
    t.store = { stok_hp_v4_items: raw }; if (settings) t.store.stok_hp_v4_stock_settings = settings; run('stockSettings={low:3,safe:6}');
    const r = t.load(); return { req: { action: 'load', items: raw, settings }, expect: r ? { ok: J(r) } : { err: true } }; },
  sku() { const list = many(6, sku), value = sku(); return { req: { fn: 'sku', skus: list, value }, expect: { next: X.nextSkuFrom(list), taken: X.skuTaken(list, value), preview: X.isPreviewSku(value) } }; },
  ai() { const name = () => pick(['LCD+TS OPPO A15 MEETOO', 'lcd ts vivo y12 ori super', 'Baterai BN59 Redmi Note 10', '1. Flex Samsung A10 x2', 'Case Moto Rp 10.000', 'LCD+TS INFINIX HOT 9', text() + ' ' + text()]);
    const known = many(2, () => ({ id: 'k' + rnd(9), name: name(), sku: 'S' + rnd(9) }));
    const row = () => clean({ name: name(), qty: pick([1, 2, 3, 0, 120, '2', 1.5]), buy_price: pick([0, 50000, 33333, '12000', -1]), line_total: pick([0, 50000, 100000, 66666]), price_kind: pick([undefined, 'line', 'table', 'unit']), verified: pick([undefined, true, false]), name_unsure: pick([undefined, true]), price_unsure: pick([undefined, true]) });
    let last = [];
    const photos = many(3, () => { const its = many(4, row); if (last.length && rnd(2)) its.unshift(last[last.length - 1]); last = its;
      return { items: its, printedTotal: pick([0, 0, 50000, 150000, 100000]), printedQty: pick([0, 1, 2, 3, 4]) }; });
    let expect; try { expect = { ok: J(X.analyzeAiPhotos(clean(photos), clean(known))) }; } catch (e) { expect = { err: e.message }; }
    return { req: { fn: 'ai', photos, known }, expect }; },
};
const n = Number(process.argv[3] || 200);
for (const [kind, make] of Object.entries(cases)) for (let i = 0; i < n; i++) { const c = make(); if (c) console.log(JSON.stringify({ kind, ...c })); }
