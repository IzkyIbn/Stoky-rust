// State aplikasi dan fungsi bantu (toast, simpan, modal, log)
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      let storeName = 'Toko Sparepart';
      let stockSettings = { ...STOCK_SETTINGS_DEFAULT };
      let selectedReceiptFiles = [];
      let photoOcrTexts = [];
      let items = [], logs = [], cart = [], cartMode = 'OUT', prevItems = [], recentQ = [];
      let expScope = 'ALL', confirmFn = null, toastTimer = null, invIdx = -1, cartIdx = -1;
      // Kunci bersama: OCR dan AI membaca nota memakai variabel yang sama (foto, teks OCR, pratinjau),
      // jadi keduanya tidak boleh berjalan bersamaan. Satu proses nota pada satu waktu.
      let receiptJobBusy = false;

      const $ = (id) => document.getElementById(id);
      const esc = (s) => String(s ?? '').replace(/[&<>"']/g, m => ({ '&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;' }[m]));
      const rp = (n) => 'Rp ' + (Number(n) || 0).toLocaleString('id-ID');
      const slugify = (s) => String(s || 'toko').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'toko';

      // Pola sorotan disusun sekali per kata kunci, bukan sekali per baris/kolom (daftar bisa ribuan baris).
      const hlCache = new Map();
      const hlPattern = (term) => {
        let re = hlCache.get(term);
        if (!re) {
          if (hlCache.size >= 32) hlCache.clear();
          re = new RegExp(`(${term.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')})`, 'i');
          hlCache.set(term, re);
        }
        return re;
      };
      const hl = (text, q) => {
        const raw = String(text ?? ''), term = String(q ?? '').trim();
        if (!term) return esc(raw);
        return raw.split(hlPattern(term)).map((p, i) => (i % 2 === 1 ? `<mark class="hl">${esc(p)}</mark>` : esc(p))).join('');
      };

      const toast = (msg) => {
        const el = $('toast'); el.textContent = msg; el.classList.add('show');
        clearTimeout(toastTimer); toastTimer = setTimeout(() => el.classList.remove('show'), 2200);
      };

      // renderAll() memanggil save() setiap kali tampilan diperbarui, padahal sebagian besar pemanggilan
      // tidak mengubah data sama sekali. Penulisan localStorage bersifat sinkron dan mahal di WebView HP,
      // jadi tiap kunci hanya ditulis ulang bila isinya memang berubah.
      const savedCache = { items: null, store: null, settings: null };
      // Terkunci = data stok lama tidak terbaca DAN gagal disalin: jangan ditimpa.
      let storageLocked = false;
      // B-07: kegagalan menyimpan harus terlihat; peringatan hilang setelah penyimpanan berhasil lagi.
      let saveWarningBox = null;
      const showSaveWarning = failed => {
        if (!failed) { if (saveWarningBox) saveWarningBox.remove(); saveWarningBox = null; return; }
        if (saveWarningBox) return;
        const box = saveWarningBox = document.createElement('div');
        box.id = 'saveWarning'; box.setAttribute('role', 'alert');
        box.style.cssText = 'position:fixed;left:8px;right:8px;bottom:96px;z-index:99997;background:#7f1d1d;color:#fff;padding:12px;border-radius:10px;font:13px/1.4 system-ui,sans-serif';
        box.textContent = 'Perubahan BELUM tersimpan: penyimpanan gagal atau penuh. Buat Backup JSON sekarang.';
        document.body.appendChild(box);
      };
      const save = () => {
        try {
          const payload = JSON.stringify(items);
          if (!storageLocked && payload !== savedCache.items) { localStorage.setItem(K_ITEMS, payload); savedCache.items = payload; }
          if (storeName !== savedCache.store) { localStorage.setItem(K_STORE, storeName); savedCache.store = storeName; }
          const settings = JSON.stringify(stockSettings);
          if (settings !== savedCache.settings) { localStorage.setItem(K_STOCK_SETTINGS, settings); savedCache.settings = settings; }
          showSaveWarning(false);
        } catch (_) { showSaveWarning(true); }
      };
      // Bila data di localStorage dihapus dari luar aplikasi (mis. tab lain), cache dianggap basi
      // supaya penulisan berikutnya benar-benar menulis ulang.
      const forgetSavedData = (key) => {
        if (!key) { savedCache.items = savedCache.store = savedCache.settings = null; return; }
        if (key === K_ITEMS) savedCache.items = null;
        if (key === K_STORE) savedCache.store = null;
        if (key === K_STOCK_SETTINGS) savedCache.settings = null;
      };

      // Data lama/berkas impor bisa menyimpan angka sebagai teks ("5"): hitungan stok wajib angka asli,
      // bukan penggabungan teks. Dipakai saat memuat data, saat impor tab lain, dan saat migrasi.
      const normalizeStockNumbers = (list) => {
        let changed = false;
        (Array.isArray(list) ? list : []).forEach((it) => {
          if (!it || typeof it !== 'object') return;
          [['qty', true], ['buy_price', false], ['sell_price', false]].forEach(([field, isCount]) => {
            const n = Number(it[field]);
            const clean = Number.isFinite(n) ? (isCount ? Math.max(0, Math.floor(n)) : Math.max(0, n)) : 0;
            if (typeof it[field] !== 'number' || it[field] !== clean) { it[field] = clean; changed = true; }
          });
        });
        return changed;
      };

      const applyStoreName = (name) => {
        storeName = String(name || '').trim() || 'Toko Sparepart';
        document.title = `${storeName} — Manajemen Stok HP v4.0`;
        $('storeNameDisplay').textContent = storeName;
        $('footerStoreName').textContent = storeName;
        const settingsName = $('settingsProfileName'); if (settingsName) settingsName.textContent = storeName;
        try { localStorage.setItem(K_STORE, storeName); } catch (_) {}
      };

      const addLog = (text, kind = 'EDIT') => {
        const dot = (kind === 'RESTOCK' || kind === 'IMPORT' || kind === 'BACKUP') ? 'ok' : kind === 'SALE' ? 'warn' : 'info';
        logs.unshift({ ts: new Date().toLocaleString('id-ID', { dateStyle: 'short', timeStyle: 'short' }), text, kind, dot });
        logs = logs.slice(0, 120);
        try { localStorage.setItem(K_LOGS, JSON.stringify(logs)); } catch (_) {}
        renderLogs(); renderAnalytics();
      };

      window.closeModal = (id) => $(id).classList.remove('open');
      const openModal = (id) => $(id).classList.add('open');
      const openConfirm = (title, msg, fn) => { $('cfTitle').textContent = title; $('cfMsg').textContent = msg; confirmFn = fn; openModal('confirmModal'); };
      $('cfOk').onclick = () => { if (confirmFn) confirmFn(); confirmFn = null; closeModal('confirmModal'); };

      const switchView = (viewId) => {
        if (viewId === 'viewCart') renderCart();
        document.querySelectorAll('.view').forEach(v => v.classList.toggle('active', v.id === viewId));
        document.querySelectorAll('.rail-btn, .m-tab').forEach(b => {
          const active = b.dataset.view === viewId;
          b.classList.toggle('active', active);
          if (b.classList.contains('m-tab')) {
            if (active) b.setAttribute('aria-current', 'page'); else b.removeAttribute('aria-current');
          }
        });
        closePopovers();
      };
      document.querySelectorAll('[data-view]').forEach(b => { b.onclick = () => switchView(b.dataset.view); });

