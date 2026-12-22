// Geser antar tab (swipe) dengan animasi halus: berlaku untuk HP layar kecil/besar, tablet, dan desktop,
// termasuk sentuh, tetikus, dan trackpad dua jari. Berkas ini hanya MENAMBAH perilaku: tidak menyentuh
// perhitungan stok, kasir, tombol, atau isian, dan tidak pernah menghalangi scroll vertikal.
// Catatan penting untuk HP: browser hanya mengirimkan gerakan mendatar kalau kawasan utama sudah
// "memesan" sumbu mendatar lewat touch-action: pan-y (lihat www/css/styles.css dan baris TOUCH_ACTION
// di bawah). Tanpa itu Chrome/Android membatalkan gestur (pointercancel) begitu jari bergeser mendatar,
// sehingga geser antar tab tidak pernah jalan di HP walau di desktop terlihat normal.
// Bagian murni (swipeIsHorizontal, swipeTriggerPx, swipeDecide, swipeDamping, swipeOrderOf, swipeNeighbor)
// dipisah agar bisa diuji tanpa DOM (tests/swipe-tabs.test.js).

const SWIPE_MIN_PX = 56;              // jarak geser paling pendek untuk dianggap swipe (HP kecil)
const SWIPE_TRIGGER_RATIO = 0.17;     // atau 17% lebar layar, supaya di layar besar tidak terlalu sensitif
const SWIPE_TRIGGER_MAX_PX = 140;     // batas atas agar layar lebar tetap nyaman
const SWIPE_SLOP_PX = 10;             // ambang kecil sebelum arah gerakan ditentukan
const SWIPE_ANGLE_RATIO = 1.2;        // horizontal harus 1,2x lebih jauh dari vertikal, supaya scroll tetap aman
const SWIPE_DAMPING = 0.35;           // tarikan halus saat menggeser (bukan mengikuti jari penuh)
const SWIPE_DAMPING_MAX_PX = 28;
const SWIPE_WHEEL_MIN_PX = 34;        // akumulasi geser trackpad dua jari
const SWIPE_WHEEL_GAP_MS = 380;       // jeda yang memutus satu gerakan trackpad
const SWIPE_ANIM_MS = 420;
// Konten mengikuti jari; di tab paling ujung terasa seperti karet.
const swipeFollow = (dx, width, hasNext) => (hasNext ? dx * 0.9 : dx * 0.22);
// Kawasan utama memesan sumbu mendatar untuk aplikasi, sedangkan scroll vertikal dan cubit-zoom tetap
// milik browser. Dipasang dari berkas ini juga (bukan hanya CSS) supaya perilakunya tetap benar walau CSS
// tertinggal di cache, dan supaya bisa diuji tanpa peramban.
const SWIPE_TOUCH_ACTION = 'pan-y pinch-zoom';
const SWIPE_CLICK_GUARD_MS = 450;     // klik yang menyusul setelah geser mendatar dibatalkan selama ini
const SWIPE_RAIL_ORDER = ['viewDashboard', 'viewSearch', 'viewStock', 'viewSuggestions', 'viewCart', 'viewLogs', 'viewSettings'];
const SWIPE_TAB_ORDER = ['viewSearch', 'viewStock', 'viewDashboard', 'viewCart', 'viewSettings'];

// Gerakan ini horizontal (bukan scroll vertikal)? Dipakai juga saat awal gerakan, jadi ambangnya kecil.
const swipeIsHorizontal = (dx, dy) => Math.abs(dx) >= SWIPE_SLOP_PX && Math.abs(dx) >= Math.abs(dy) * SWIPE_ANGLE_RATIO;
// Jarak minimum sebelum tab benar-benar berpindah: 17% lebar layar, dijepit antara 56 px dan 140 px.
const swipeTriggerPx = width => Math.min(SWIPE_TRIGGER_MAX_PX, Math.max(SWIPE_MIN_PX, (Number(width) || 0) * SWIPE_TRIGGER_RATIO));
// Hasil gerakan: 1 = tab berikutnya (geser ke kiri), -1 = tab sebelumnya, 0 = bukan swipe tab.
const swipeDecide = (dx, dy, width) => (!swipeIsHorizontal(dx, dy) || Math.abs(dx) < swipeTriggerPx(width) ? 0 : (dx < 0 ? 1 : -1));
// Tarikan halus yang dibatasi, supaya konten tidak pernah bergeser jauh dari tempatnya.
const swipeDamping = dx => Math.max(-SWIPE_DAMPING_MAX_PX, Math.min(SWIPE_DAMPING_MAX_PX, (Number(dx) || 0) * SWIPE_DAMPING));
// Urutan tab yang aktif dipakai: rail (layar lebar) atau bottom-nav (HP); jatuh ke daftar bawaan bila kosong.
const swipeOrderOf = (navViews, fallback) => {
  const clean = list => (Array.isArray(list) ? list : []).filter((v, i, arr) => typeof v === 'string' && v && arr.indexOf(v) === i);
  const nav = clean(navViews);
  return nav.length ? nav : clean(fallback);
};
// Tab tetangga pada urutan tersebut; '' bila sudah di ujung (tidak memutar).
const swipeNeighbor = (order, current, step) => {
  const list = Array.isArray(order) ? order : [];
  if (step !== 1 && step !== -1) return '';                  // arah tidak jelas: tidak memindah tab
  const i = list.indexOf(current), j = i + step;
  return i < 0 || !list[j] ? '' : list[j];
};

(() => {
  try {
    const doc = typeof document === 'undefined' ? null : document;
    if (!doc || typeof doc.addEventListener !== 'function') return;
    const main = doc.querySelector('main.main-col');
    if (!main || typeof main.addEventListener !== 'function') return;

    // Sumbu mendatar dipesan untuk aplikasi; tanpa ini gestur dibatalkan browser di HP.
    try { main.style.touchAction = SWIPE_TOUCH_ACTION; } catch (_) {}

    // Klik yang menyusul setelah geser mendatar dibatalkan supaya tombol di bawah jari tidak ikut tertekan.
    let clickGuardUntil = 0;
    const clickGuard = e => {
      if (Date.now() > clickGuardUntil) return;
      clickGuardUntil = 0;
      try { e.stopPropagation(); } catch (_) {}
      try { e.preventDefault(); } catch (_) {}
    };
    try { doc.addEventListener('click', clickGuard, true); } catch (_) {}

    const reduceMotion = () => { try { return typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches; } catch (_) { return false; } };
    const viewWidth = () => (typeof window.innerWidth === 'number' ? window.innerWidth : 0);
    const viewsFrom = sel => { try { const list = doc.querySelectorAll(sel); return list && list.length ? Array.prototype.map.call(list, b => (b && b.getAttribute ? b.getAttribute('data-view') : '')) : []; } catch (_) { return []; } };
    const order = () => (viewWidth() >= 960
      ? swipeOrderOf(viewsFrom('.rail [data-view]'), SWIPE_RAIL_ORDER)
      : swipeOrderOf(viewsFrom('.bottom-nav [data-view]'), SWIPE_TAB_ORDER));
    const currentView = () => { try { const v = doc.querySelector('.view.active'); return v && typeof v.id === 'string' ? v.id : ''; } catch (_) { return ''; } };
    const modalOpen = () => { try { return !!doc.querySelector('.backdrop.open'); } catch (_) { return false; } };

    // Isian dan wilayah yang bisa digeser mendatar tidak boleh memicu pindah tab. Tombol dan tautan
    // sengaja TIDAK dikecualikan: di HP hampir seluruh layar tertutup kartu/tombol, dan kalau tombol
    // dikecualikan geser nyaris tidak bisa dipakai. Penekanan yang tidak sengaja dicegah dengan
    // membatalkan klik setelah geser mendatar (lihat CLICK GUARD di bawah).
    const SKIP = 'input,textarea,select,[contenteditable="true"],[data-swipe-ignore],.table-scroll,.preview-scroll,.filter-buttons,.popover,.modal,.backdrop,.bottom-nav,.rail,.chips-row,.recent-chip,.label-grid';
    const blocked = el => {
      try {
        if (!el || typeof el.closest !== 'function') return false;
        if (el.closest(SKIP)) return true;
        for (let n = el; n && n !== main; n = n.parentElement) {
          const st = typeof getComputedStyle === 'function' ? getComputedStyle(n) : null;
          if (st && /auto|scroll/.test(st.overflowX) && n.scrollWidth - n.clientWidth > 8) return true;   // mis. tabel lebar
        }
      } catch (_) {}
      return false;
    };

    const evt = (name, fn, opts) => { try { main.addEventListener(name, fn, opts); } catch (_) { try { main.addEventListener(name, fn); } catch (__) {} } };
    let animTimer = 0, frame = 0, pending = 0;
    const raf = typeof window.requestAnimationFrame === 'function' ? fn => window.requestAnimationFrame(fn) : fn => { fn(); return 0; };
    const paint = () => {
      frame = 0;
      try {
        const x = pending, w = viewWidth() || 1;
        main.style.transform = `translate3d(${x.toFixed(1)}px,0,0) scale(${(1 - Math.min(0.035, Math.abs(x) / w * 0.06)).toFixed(4)})`;
        main.style.opacity = String(1 - Math.min(0.35, Math.abs(x) / w * 0.5));
      } catch (_) {}
    };
    const release = () => {
      if (frame && typeof window.cancelAnimationFrame === 'function') window.cancelAnimationFrame(frame);
      frame = 0;
      try { main.classList.remove('swipe-dragging'); main.style.transform = ''; main.style.opacity = ''; } catch (_) {}
    };

    // Pindah tab + animasi halus; indikator tab ikut disinkronkan oleh switchView (rail dan bottom-nav).
    const go = (step) => {
      const next = swipeNeighbor(order(), currentView(), step);
      if (!next || typeof switchView !== 'function') return false;
      try { switchView(next); } catch (_) { return false; }
      if (!reduceMotion()) {
        try {
          main.classList.remove('swipe-next', 'swipe-prev');
          void main.offsetWidth;                                     // ulangi animasi walau kelasnya sama
          main.classList.add(step > 0 ? 'swipe-next' : 'swipe-prev');
          clearTimeout(animTimer);
          animTimer = setTimeout(() => { try { main.classList.remove('swipe-next', 'swipe-prev'); } catch (_) {} }, SWIPE_ANIM_MS);
        } catch (_) {}
      }
      try { if (typeof window.scrollTo === 'function') window.scrollTo({ top: 0, behavior: reduceMotion() ? 'auto' : 'smooth' }); } catch (_) { try { window.scrollTo(0, 0); } catch (__) {} }
      return true;
    };

    // ----- sentuh & tetikus (pointer events; jatuh ke touch/mouse bila browser belum mendukung) -----
    let st = null;
    const onDown = e => {
      if (!e) return;
      if (e.pointerType === 'mouse' && typeof e.button === 'number' && e.button !== 0) return;
      if (modalOpen() || blocked(e.target)) return;
      st = { id: e.pointerId, x: Number(e.clientX) || 0, y: Number(e.clientY) || 0, lock: false, lastDx: 0, lastDy: 0 };
    };
    const onMove = e => {
      if (!st || !e) return;
      if (st.id !== undefined && e.pointerId !== undefined && e.pointerId !== st.id) return;
      const dx = (Number(e.clientX) || 0) - st.x, dy = (Number(e.clientY) || 0) - st.y;
      st.lastDx = dx; st.lastDy = dy;       // dipakai bila browser membatalkan gestur di tengah jalan
      if (!st.lock) {
        if (Math.abs(dx) < SWIPE_SLOP_PX && Math.abs(dy) < SWIPE_SLOP_PX) return;
        if (!swipeIsHorizontal(dx, dy)) { st = null; return; }        // gerakan vertikal: biarkan scroll berjalan
        st.lock = true;
        try { main.classList.add('swipe-dragging'); } catch (_) {}
      }
      pending = reduceMotion() ? 0 : swipeFollow(dx, viewWidth(), !!swipeNeighbor(order(), currentView(), dx < 0 ? 1 : -1));
      if (!frame) frame = raf(paint);
    };
    const finish = (cur, dx, dy) => {
      release();
      if (!cur || !cur.lock) return false;
      clickGuardUntil = Date.now() + SWIPE_CLICK_GUARD_MS;
      const step = swipeDecide(dx, dy, viewWidth());
      return step ? go(step) : false;
    };
    const onUp = e => {
      const cur = st; st = null;
      if (!cur || !e) { release(); return; }
      finish(cur, (Number(e.clientX) || 0) - cur.x, (Number(e.clientY) || 0) - cur.y);
    };
    // Browser bisa membatalkan gestur (pointercancel) saat memutuskan mengambil alih gulir. Posisi akhir
    // tidak bisa dipercaya (biasanya 0), jadi keputusan memakai gerakan terakhir yang sempat tercatat;
    // geseran yang sudah jelas mendatar tetap berfungsi, bukan diam-diam hilang.
    const onCancel = () => { const cur = st; st = null; finish(cur, cur ? cur.lastDx : 0, cur ? cur.lastDy : 0); };
    const touchOf = (e, end) => {
      const list = (end ? e.changedTouches : e.touches) || [];
      const t = list[0];
      return { target: e.target, clientX: t ? t.clientX : 0, clientY: t ? t.clientY : 0, pointerId: 0 };
    };

    if (typeof window.PointerEvent === 'function') {
      evt('pointerdown', onDown);
      evt('pointermove', onMove);
      evt('pointerup', onUp);
      evt('pointercancel', onCancel);
    } else {
      evt('touchstart', e => onDown(touchOf(e)), { passive: true });
      evt('touchmove', e => onMove(touchOf(e)), { passive: true });
      evt('touchend', e => onUp(touchOf(e, true)), { passive: true });
      evt('touchcancel', () => onCancel(), { passive: true });
      evt('mousedown', onDown);
      evt('mousemove', e => { if (st) onMove(e); });
      evt('mouseup', onUp);
      evt('mouseleave', onUp);
    }

    // ----- trackpad/roda tetikus mendatar: deltaX saja, deltaX dominan, dan tidak saat scroll vertikal -----
    let wheelAcc = 0, lastWheel = 0;
    const onWheel = e => {
      if (!e || modalOpen() || blocked(e.target)) return;
      const dx = Number(e.deltaX) || 0, dy = Number(e.deltaY) || 0;
      if (Math.abs(dx) < 1 || Math.abs(dx) < Math.abs(dy) * SWIPE_ANGLE_RATIO) { wheelAcc = 0; return; }
      const now = Date.now();
      if (now - lastWheel > SWIPE_WHEEL_GAP_MS || wheelAcc * dx < 0) wheelAcc = 0;
      lastWheel = now; wheelAcc += dx;
      if (Math.abs(wheelAcc) < SWIPE_WHEEL_MIN_PX) return;
      const forward = wheelAcc > 0;                                    // geser ke kiri = tab berikutnya
      wheelAcc = 0;
      go(forward ? 1 : -1);
    };
    evt('wheel', onWheel, { passive: true });
  } catch (_) {}
})();
