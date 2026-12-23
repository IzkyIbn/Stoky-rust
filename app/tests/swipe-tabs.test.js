// Jalankan: node tests/swipe-tabs.test.js   (butuh Node 18+, tanpa dependensi)
// Uji fitur geser antar tab (v1.6.19): bagian murni (ambang jarak, arah gerakan, tetangga tab) dan
// sambungannya ke DOM (sentuh/tetikus/trackpad, isian yang dikecualikan, modal, dan preferensi kurangi gerak).
// Yang diuji di sini adalah perilaku berkasnya sendiri; animasi CSS terlihat langsung di aplikasi.
const fs = require('fs'), path = require('path'), vm = require('vm'), assert = require('assert');
let pass = 0, fail = 0;
const test = (name, fn) => { try { fn(); pass++; console.log('  ✓', name); } catch (e) { fail++; console.log('  ✗', name, '\n    ', e.message); } };

const root = path.join(__dirname, '..');
const file = 'www/js/13-swipe-tabs.js';
const src = fs.readFileSync(path.join(root, file), 'utf8');

// Bagian murni dijalankan tanpa DOM: blok sambungan (IIFE) berhenti sendiri karena document tidak ada.
const pure = vm.createContext({});
vm.runInContext(src, pure, { filename: file });
const run = expr => vm.runInContext(expr, pure);

// DOM tiruan: cukup untuk pointer/tetikus, roda, kelas, dan switchView. Tidak menirukan tata letak.
function harness(opts = {}) {
  const width = opts.width === undefined ? 1200 : opts.width, reduce = !!opts.reduceMotion;
  const switched = [], scrolled = [], handlers = {};
  const node = (view, blocked) => ({ getAttribute: k => (k === 'data-view' ? view : null), closest: () => (blocked ? { tag: 'INPUT' } : null) });
  const classes = new Set();
  const main = {
    handlers: {}, style: {}, offsetWidth: 1,
    classList: { add: (...v) => v.forEach(c => classes.add(c)), remove: (...v) => v.forEach(c => classes.delete(c)), contains: c => classes.has(c), toggle: (c, on) => { if (on) classes.add(c); else classes.delete(c); } },
    addEventListener(name, fn) { (this.handlers[name] ||= []).push(fn); }
  };
  const active = { id: opts.current === undefined ? 'viewStock' : opts.current };
  const docHandlers = {};
  const doc = {
    addEventListener(name, fn) { (docHandlers[name] ||= []).push(fn); },
    querySelector(sel) { if (sel === 'main.main-col') return main; if (sel === '.view.active') return active; if (sel === '.backdrop.open') return opts.modal ? {} : null; return null; },
    querySelectorAll(sel) { const list = (opts.navViews || []).map(v => node(v)); return sel.indexOf('bottom-nav') >= 0 ? list : list; }
  };
  const g = {
    console, document: doc, setTimeout, clearTimeout, getComputedStyle: undefined,
    window: { innerWidth: width, matchMedia: () => ({ matches: reduce }), scrollTo: o => scrolled.push(o), PointerEvent: function PointerEvent() {} }
  };
  vm.createContext(g);
  g.switchView = id => { switched.push(id); active.id = id; };
  vm.runInContext(src, g, { filename: file });
  const fire = (name, ev) => (main.handlers[name] || []).forEach(fn => fn(ev));
  return { switched, scrolled, main, classes, fire, active, fireDoc: (name, ev) => (docHandlers[name] || []).forEach(fn => fn(ev)) };
}
const pointer = (type, x, y, target, extra) => Object.assign({ pointerType: type, pointerId: 1, button: 0, clientX: x, clientY: y, target: target || node('', false) }, extra || {});
const node = (view, blocked) => ({ getAttribute: k => (k === 'data-view' ? view : null), closest: () => (blocked ? { tag: 'INPUT' } : null) });
const drag = (h, from, to, target, extra) => {
  h.fire('pointerdown', pointer('touch', from[0], from[1], target, extra));
  h.fire('pointermove', pointer('touch', to[0], to[1], target, extra));
  h.fire('pointerup', pointer('touch', to[0], to[1], target, extra));
};

console.log('Geser antar tab: aturan gerakan');
test('arah gerakan: hanya gerakan mendatar yang dianggap geser tab', () => {
  assert.equal(run('swipeIsHorizontal(60, 5)'), true);
  assert.equal(run('swipeIsHorizontal(-60, 5)'), true);
  assert.equal(run('swipeIsHorizontal(60, 70)'), false, 'gerakan miring 60x70 masih dianggap scroll vertikal');
  assert.equal(run('swipeIsHorizontal(9, 0)'), false, 'di bawah ambang awal: belum menentukan arah');
});
test('ambang jarak: 17% lebar layar, dijepit 56-140 px, jadi nyaman di HP kecil sampai desktop', () => {
  assert.equal(run('swipeTriggerPx(320)'), 56);
  assert.equal(Math.round(run('swipeTriggerPx(800)')), 136);
  assert.equal(run('swipeTriggerPx(2000)'), 140);
  assert.equal(run('swipeTriggerPx(0)'), 56, 'lebar tidak terbaca tetap punya ambang minimum');
  assert.equal(run('swipeTriggerPx("abc")'), 56);
});
test('keputusan geser: ke kiri tab berikutnya, ke kanan tab sebelumnya, kurang jauh tidak pindah', () => {
  assert.equal(run('swipeDecide(-120, 4, 360)'), 1);
  assert.equal(run('swipeDecide(120, 4, 360)'), -1);
  assert.equal(run('swipeDecide(-40, 4, 360)'), 0);
  assert.equal(run('swipeDecide(-200, -320, 360)'), 0, 'gerakan dominan vertikal tidak memindah tab');
});
test('tarikan saat menyeret dibatasi (bukan mengikuti jari penuh)', () => {
  assert.equal(run('swipeDamping(0)'), 0);
  assert.equal(run('swipeDamping(20)'), 7);
  assert.equal(run('swipeDamping(400)'), 28);
  assert.equal(run('swipeDamping(-400)'), -28);
});
test('urutan tab: daftar dari DOM dipakai lebih dulu, daftar bawaan hanya cadangan', () => {
  assert.deepEqual(JSON.parse(run('JSON.stringify(swipeOrderOf(["b","a","b","",null], ["x"]))')), ['b', 'a']);
  assert.deepEqual(JSON.parse(run('JSON.stringify(swipeOrderOf([], ["x","y"]))')), ['x', 'y']);
  assert.deepEqual(JSON.parse(run('JSON.stringify(swipeOrderOf(null, ["x"]))')), ['x']);
  assert.deepEqual(JSON.parse(run('JSON.stringify(swipeOrderOf("bukan daftar", []))')), []);
});
test('tetangga tab: tidak memutar di ujung, dan tab tak dikenal tidak memindah apa pun', () => {
  const order = '["viewSearch","viewStock","viewDashboard"]';
  assert.equal(run(`swipeNeighbor(${order}, "viewStock", 1)`), 'viewDashboard');
  assert.equal(run(`swipeNeighbor(${order}, "viewStock", -1)`), 'viewSearch');
  assert.equal(run(`swipeNeighbor(${order}, "viewSearch", -1)`), '');
  assert.equal(run(`swipeNeighbor(${order}, "viewDashboard", 1)`), '');
  assert.equal(run(`swipeNeighbor(${order}, "viewCart", 1)`), '');
  assert.equal(run(`swipeNeighbor(${order}, "viewStock", 0)`), '');
});

console.log('Geser antar tab: sambungan ke aplikasi');
test('geser ke kiri di layar lebar memindah ke tab berikutnya, indikator ikut lewat switchView, animasi dipasang', () => {
  const h = harness({ width: 1200, current: 'viewStock' });
  drag(h, [900, 400], [760, 404]);
  assert.deepEqual(h.switched, ['viewSuggestions']);
  assert.equal(h.classes.has('swipe-next'), true);
  assert.equal(h.classes.has('swipe-prev'), false);
  assert.equal(h.classes.has('swipe-dragging'), false, 'kelas seret dibersihkan setelah dilepas');
  assert.equal(h.main.style.transform, '', 'transformasi dikembalikan');
  assert.deepEqual(h.scrolled, [{ top: 0, behavior: 'smooth' }], 'halaman kembali ke atas tanpa lompat kasar');
});
test('geser ke kanan memindah ke tab sebelumnya dengan animasi arah berlawanan', () => {
  const h = harness({ width: 1200, current: 'viewStock' });
  drag(h, [300, 400], [460, 396]);
  assert.deepEqual(h.switched, ['viewSearch']);
  assert.equal(h.classes.has('swipe-prev'), true);
  assert.equal(h.classes.has('swipe-next'), false);
});
test('scroll vertikal tidak pernah dipindah tab, dan isian tidak memicu geser', () => {
  const h = harness({ width: 1200 });
  h.fire('pointerdown', pointer('touch', 400, 500));
  h.fire('pointermove', pointer('touch', 404, 660));
  h.fire('pointerup', pointer('touch', 404, 660));
  assert.deepEqual(h.switched, [], 'gerakan vertikal membiarkan scroll berjalan');
  assert.equal(h.main.style.transform, '', 'konten tidak ikut bergeser');
  drag(h, [900, 400], [700, 400], node('', true));
  assert.deepEqual(h.switched, [], 'gerakan yang dimulai di isian tidak memindah tab');
});
test('modal/ambang stok yang terbuka menahan geser, jarak pendek tidak cukup untuk pindah', () => {
  const modal = harness({ width: 1200, modal: true });
  drag(modal, [900, 400], [700, 400]);
  assert.deepEqual(modal.switched, [], 'selagi ada dialog terbuka, tidak ada pindah tab');
  const short = harness({ width: 1200 });
  drag(short, [900, 400], [880, 402]);
  assert.deepEqual(short.switched, [], 'geser 20 px belum dianggap niat pindah tab');
});
test('saat menyeret, konten mengikuti jari (90%) dengan sedikit mengecil', () => {
  const h = harness({ width: 1200 });
  h.fire('pointerdown', pointer('touch', 900, 400));
  h.fire('pointermove', pointer('touch', 700, 404));
  assert.equal(h.classes.has('swipe-dragging'), true);
  assert.equal(h.main.style.transform, 'translate3d(-180.0px,0,0) scale(0.9910)');
  h.fire('pointerup', pointer('touch', 700, 404));
  assert.deepEqual(h.switched, ['viewSuggestions']);
  assert.equal(h.classes.has('swipe-dragging'), false);
});
test('trackpad/tetikus: dua jari ke kiri mengumpul 40 px lalu pindah tab', () => {
  const h = harness({ width: 1200, current: 'viewSearch' });
  h.fire('wheel', { deltaX: 20, deltaY: 2, target: node('', false) });
  assert.deepEqual(h.switched, [], 'akumulasi belum cukup');
  h.fire('wheel', { deltaX: 20, deltaY: 2, target: node('', false) });
  assert.deepEqual(h.switched, ['viewStock']);
  const v = harness({ width: 1200 });
  v.fire('wheel', { deltaX: 4, deltaY: 120, target: node('', false) });
  v.fire('wheel', { deltaX: 4, deltaY: 130, target: node('', false) });
  assert.deepEqual(v.switched, [], 'roda vertikal tidak boleh memindah tab');
});
test('urutan tab mengikuti navigasi yang terlihat, dan berhenti di ujung (tidak memutar)', () => {
  const h = harness({ width: 1200, current: 'tabB', navViews: ['tabA', 'tabB', 'tabC'] });
  drag(h, [900, 400], [700, 400]);
  assert.deepEqual(h.switched, ['tabC']);
  const end = harness({ width: 1200, current: 'tabC', navViews: ['tabA', 'tabB', 'tabC'] });
  drag(end, [900, 400], [700, 400]);
  assert.deepEqual(end.switched, [], 'tab paling kanan tidak memutar ke tab pertama');
  const back = harness({ width: 400, current: 'tabA', navViews: ['tabA', 'tabB'] });
  drag(back, [300, 400], [180, 400]);
  assert.deepEqual(back.switched, ['tabB'], 'di HP ambangnya lebih pendek, tapi tetap butuh niat geser');
});
test('prefers-reduced-motion: tab tetap berpindah, animasi geser dimatikan, halaman naik seketika', () => {
  const h = harness({ width: 1200, current: 'viewStock', reduceMotion: true });
  drag(h, [900, 400], [700, 400]);
  assert.deepEqual(h.switched, ['viewSuggestions']);
  assert.equal(h.classes.has('swipe-next'), false, 'tanpa animasi saat pengguna memilih kurangi gerak');
  assert.deepEqual(h.scrolled, [{ top: 0, behavior: 'auto' }]);
});

console.log('Geser antar tab: keandalan di HP');
test('HP: kawasan utama memesan sumbu mendatar (touch-action) supaya browser tidak membatalkan gestur', () => {
  const h = harness({ width: 393 });
  assert.equal(h.main.style.touchAction, 'pan-y pinch-zoom', 'sumbu mendatar dipesan dari sisi berkas geser');
  const css = fs.readFileSync(path.join(root, 'www/css/styles.css'), 'utf8');
  assert.ok(/\.main-col\{[^}]*touch-action:pan-y pinch-zoom/.test(css), 'CSS menjaga aturan itu walau skrip belum jalan');
  assert.ok(/\.view\{[^}]*touch-action:pan-y pinch-zoom/.test(css), 'setiap panel tab ikut memesan sumbu mendatar');
  assert.ok(/const SWIPE_TOUCH_ACTION = 'pan-y pinch-zoom'/.test(src));
});
test('browser membatalkan gestur di tengah geser: tab tetap berpindah memakai gerakan terakhir yang tercatat', () => {
  const h = harness({ width: 393, current: 'viewStock' });
  h.fire('pointerdown', pointer('touch', 330, 400));
  h.fire('pointermove', pointer('touch', 210, 402));
  h.fire('pointercancel', pointer('touch', 0, 0), undefined);
  assert.deepEqual(h.switched, ['viewDashboard'], 'geser yang sudah jelas mendatar tidak hilang saat pointercancel');
  assert.equal(h.main.style.transform, '', 'tarikan dibersihkan');
  assert.equal(h.classes.has('swipe-dragging'), false);
});
test('geser boleh dimulai dari kartu/tombol (seluruh layar HP), dan klik yang menyusul dibatalkan', () => {
  const h = harness({ width: 393, current: 'viewStock' });
  const tombol = { getAttribute: () => null, closest: sel => (String(sel).split(',').indexOf('button') >= 0 ? { tag: 'BUTTON' } : null) };   // seperti <button> sungguhan
  h.fire('pointerdown', pointer('touch', 330, 400, tombol));
  h.fire('pointermove', pointer('touch', 150, 402, tombol));
  h.fire('pointerup', pointer('touch', 150, 402, tombol));
  assert.deepEqual(h.switched, ['viewDashboard'], 'geser dari atas tombol tetap berpindah tab');
  let stopped = 0, prevented = 0;
  h.fireDoc('click', { stopPropagation: () => stopped++, preventDefault: () => prevented++ });
  assert.equal(stopped, 1, 'klik setelah geser tidak diteruskan ke tombol di bawah jari');
  assert.equal(prevented, 1);
  h.fireDoc('click', { stopPropagation: () => stopped++, preventDefault: () => prevented++ });
  assert.equal(stopped, 1, 'klik berikutnya yang bukan bagian dari geser tetap normal');
});
test('ketukan tanpa geser tidak pernah dibatalkan, dan wilayah geser mendatar tetap aman', () => {
  const h = harness({ width: 393, current: 'viewStock' });
  h.fire('pointerdown', pointer('touch', 300, 400));
  h.fire('pointerup', pointer('touch', 302, 402));
  let stopped = 0;
  h.fireDoc('click', { stopPropagation: () => stopped++, preventDefault: () => {} });
  assert.equal(stopped, 0, 'ketukan biasa harus tetap sampai ke tombol');
  const scroller = { getAttribute: () => null, closest: sel => (String(sel).indexOf('table-scroll') >= 0 ? { tag: 'TABLE' } : null) };
  drag(h, [340, 600], [120, 600], scroller);
  assert.deepEqual(h.switched, [], 'menggeser tabel lebar tidak boleh memindah tab');
});

console.log('Geser antar tab: berkas aplikasi');
test('index.html memuat berkas geser setelah skrip lain, dan halaman punya navigasi yang dikenali', () => {
  const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
  const order = [...html.matchAll(/<script src="(js\/[^"]+)"/g)].map(m => m[1]);
  assert.ok(order.includes('js/13-swipe-tabs.js'), 'berkas geser ikut dimuat');
  assert.ok(order.indexOf('js/13-swipe-tabs.js') > order.indexOf('js/12-smart-stock.js'), 'dimuat paling akhir');
  assert.ok(order.indexOf('js/13-swipe-tabs.js') > order.indexOf('js/03-inventory.js'), 'switchView dan tab sudah ada saat berkas ini jalan');
  const main = html.indexOf('<main class="main-col">'), nav = html.indexOf('class="bottom-nav"');
  assert.ok(main >= 0 && nav > main && html.indexOf('</main>') < nav, 'navigasi bawah berada di luar kolom utama yang dianimasikan');
  assert.ok(/class="rail"/.test(html) && html.indexOf('class="rail"') < main, 'rail juga di luar kolom utama');
});
test('berkas geser tidak menyentuh data stok, penyimpanan, atau kasir', () => {
  assert.ok(!/localStorage|addToCart|renderCart|save\(\)/.test(src), 'tidak ada efek samping ke data');
  assert.ok(!/\bitems\b/.test(src), 'tidak membaca daftar barang');
  assert.ok(!/innerHTML/.test(src), 'tidak menulis markup apa pun');
});
test('lapisan pengaman: isian/wilayah geser mendatar dikecualikan, sentuh & tetikus & roda semuanya terpasang', () => {
  const skip = /const SKIP = '([^']+)'/.exec(src)[1].split(',');
  for (const sel of ['input', 'textarea', 'select', '.table-scroll', '.filter-buttons', '.popover', '.modal', '.backdrop', '.bottom-nav', '.rail'])
    assert.ok(skip.includes(sel), `daftar pengecualian memuat ${sel}`);
  // Tombol/tautan sengaja tidak dikecualikan: di HP hampir seluruh layar tertutup kartu dan tombol,
  // dan penekanan yang tidak sengaja dicegah lewat pembatalan klik setelah geser mendatar.
  assert.ok(!skip.includes('button') && !skip.includes('a'), 'tombol dan tautan boleh memulai geser');
  for (const ev of ['pointerdown', 'pointermove', 'pointerup', 'pointercancel', 'touchstart', 'touchmove', 'wheel'])
    assert.ok(src.indexOf(ev) >= 0, `penanganan ${ev} ada (sentuh, tetikus, dan trackpad)`);
  assert.ok(/prefers-reduced-motion: reduce/.test(src), 'preferensi kurangi gerak dihormati');
  assert.ok(/Math\.abs\(dx\) >= Math\.abs\(dy\) \* SWIPE_ANGLE_RATIO/.test(src), 'arah mendatar lebih ketat dari vertikal');
});
test('animasi slide ada di CSS dan dimatikan saat kurangi gerak atau saat dicetak', () => {
  const css = fs.readFileSync(path.join(root, 'www/css/styles.css'), 'utf8');
  assert.ok(/\.main-col\.swipe-next\{animation:swipe-in-right/.test(css));
  assert.ok(/\.main-col\.swipe-prev\{animation:swipe-in-left/.test(css));
  assert.ok(/@keyframes swipe-in-right\{from\{transform:translateX\(22px\)/.test(css));
  assert.ok(/@keyframes swipe-in-left\{from\{transform:translateX\(-22px\)/.test(css));
  assert.ok(/@media\(prefers-reduced-motion:reduce\)\{[^}]*swipe-next[^}]*animation:none/.test(css), 'kurangi gerak: animasi geser dimatikan');
  assert.ok(/@media print\{[^}]*swipe-next[^}]*animation:none/.test(css), 'saat dicetak animasi dimatikan');
  assert.ok(/\.main-col\.swipe-dragging\{transition:none\}/.test(css), 'tidak ada transisi yang melawan tarikan jari');
});

console.log(`\n${pass} lulus, ${fail} gagal`);
if (fail) process.exit(1);
