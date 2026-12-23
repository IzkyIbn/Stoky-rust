// Ekspor, tema, pengaturan toko, impor berkas
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      const getExportData = () => {
        const src = expScope === 'FILTERED' ? getFiltered() : expScope === 'LOW_OUT' ? items.filter(it => statusOf(it) !== 'OK') : items;
        const p = $('expPreset').value;
        if (p === 'KASIR') return { headers: ['SKU', 'Nama', 'Stok', 'Jual'], rows: src.map(it => [it.sku, it.name, it.qty, it.sell_price]) };
        if (p === 'REIMPORT') return { headers: ['SKU', 'Nama', 'Kategori', 'Merek HP', 'Merek Part', 'Stok', 'Menipis ≤', 'Aman ≥', 'Modal', 'Jual'], rows: src.map(it => [it.sku, it.name, it.category, getItemBrands(it).join(' / '), getPartBrands(it).join(' / '), it.qty, thresholdLow(it), thresholdSafe(it), it.buy_price, it.sell_price]) };
        return { headers: ['Toko', 'SKU', 'Nama', 'Kategori', 'Merek HP', 'Merek Part', 'Stok', 'Menipis ≤', 'Aman ≥', 'Modal', 'Jual', 'Margin', 'Status'], rows: src.map(it => [storeName, it.sku, it.name, it.category, getItemBrands(it).join(' / '), getPartBrands(it).join(' / '), it.qty, thresholdLow(it), thresholdSafe(it), it.buy_price, it.sell_price, it.sell_price - it.buy_price, statusLabel(statusOf(it))]) };
      };
      // Di APK isi berkas CSV dan backup disusun inti Rust. Hasil null berarti pakai JavaScript.
      const rustFile = (method, list, opts) => {
        if (typeof window === 'undefined' || !window.StokyRust || !window.StokyRust[method]) return null;
        try { return JSON.parse(window.StokyRust[method](JSON.stringify(list), JSON.stringify(opts))).ok || null; } catch (_) { return null; }
      };
      // Jumlah baris dicocokkan: data yang tak terbaca Rust tidak boleh menghasilkan berkas kosong.
      const buildCsvContent = (delimiter, withBom) => {
        const { headers, rows } = getExportData();
        const src = expScope === 'FILTERED' ? getFiltered() : expScope === 'LOW_OUT' ? items.filter(it => statusOf(it) !== 'OK') : items;
        const native = rustFile('exportCsv', src, { scope: 'ALL', preset: $('expPreset').value, store: storeName, delimiter, bom: withBom, low: stockSettings.low, safe: stockSettings.safe });
        if (native && native.rows.length === rows.length) return native.csv;
        return (withBom ? '\uFEFF' : '') + serializeCsv([headers, ...rows], delimiter);
      };
      const buildBackupContent = () => {
        const now = new Date();
        const native = rustFile('makeBackup', items, { store: storeName, low: stockSettings.low, safe: stockSettings.safe, now: now.toISOString() });
        if (native) return native.content;
        return JSON.stringify(buildBackupPayload(storeName, items, stockSettings, now), null, 2);
      };
      let expFilenameTouched = false;
      const defaultCsvFilename = () => `stok-${slugify(storeName)}-${expScope.toLowerCase()}.csv`;
      // Pemisah kolom ikut ditampilkan: mengubah pilihan pemisah harus punya efek yang terlihat.
      const csvDelimiterLabel = () => ($('expDelim').value === ',' ? 'koma (,)' : 'titik koma (;)');
      const updateCsvFilenameHint = () => {
        const safe = sanitizeCsvFilename($('expFilename').value);
        $('expFilenameHint').textContent = (safe ? `Nama file: ${safe}` : 'Masukkan nama file, ekstensi .csv ditambahkan otomatis.') + ` Pemisah kolom: ${csvDelimiterLabel()}.`;
        $('expFilenameHint').classList.toggle('filename-invalid', !safe);
      };
      const syncDefaultCsvFilename = () => { if (!expFilenameTouched) $('expFilename').value = defaultCsvFilename(); updateCsvFilenameHint(); };
      const getNativeCsvExport = () => {
        try { const C = window.Capacitor; if (!C || (C.isNativePlatform && !C.isNativePlatform())) return null; return (C.Plugins && C.Plugins.CsvExport) || (C.registerPlugin ? C.registerPlugin('CsvExport') : null); } catch (_) { return null; }
      };
      const saveCsvFile = async (filename, content) => {
        const safeName = sanitizeCsvFilename(filename);
        if (!safeName) throw new Error('Nama file CSV tidak valid.');
        const native = getNativeCsvExport();
        if (native && typeof native.save === 'function') return await native.save({ filename: safeName, content: String(content) });
        const blob = new Blob([String(content)], { type: 'text/csv;charset=utf-8;' });
        const href = URL.createObjectURL(blob), a = document.createElement('a');
        a.href = href; a.download = safeName; a.style.display = 'none'; document.body.appendChild(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(href), 30000);
        return { saved: true, filename: safeName };
      };
      const renderExport = () => {
        const { headers, rows } = getExportData();
        $('expCount').textContent = `${rows.length} baris`; $('downloadCsvBtn').disabled = rows.length === 0;
        $('expHead').innerHTML = `<tr>${headers.map(h => `<th>${esc(h)}</th>`).join('')}</tr>`;
        $('expBody').innerHTML = rows.slice(0, 5).map(r => `<tr>${r.map(v => `<td class="item-name-wrap">${esc(v)}</td>`).join('')}</tr>`).join('') || `<tr><td colspan="${headers.length}" class="empty">Tidak ada data.</td></tr>`;
      };
      $('expFilename').oninput = () => { expFilenameTouched = true; updateCsvFilenameHint(); };
      $('expFilename').onblur = () => { const safe = sanitizeCsvFilename($('expFilename').value); if (safe) $('expFilename').value = safe; updateCsvFilenameHint(); };
      $('openExportBtn').onclick = () => { expScope = 'ALL'; expFilenameTouched = false; document.querySelectorAll('#scopeGroup .scope-btn').forEach(b => b.classList.toggle('active', b.dataset.scope === 'ALL')); syncDefaultCsvFilename(); renderExport(); openModal('exportModal'); };
      document.querySelectorAll('#scopeGroup .scope-btn').forEach(b => { b.onclick = () => { expScope = b.dataset.scope; document.querySelectorAll('#scopeGroup .scope-btn').forEach(x => x.classList.toggle('active', x === b)); syncDefaultCsvFilename(); renderExport(); }; });
      $('expPreset').onchange = renderExport;
      $('expDelim').onchange = () => updateCsvFilenameHint();
      $('downloadCsvBtn').onclick = async () => {
        const { headers, rows } = getExportData(); if (!rows.length) return;
        const filename = sanitizeCsvFilename($('expFilename').value);
        if (!filename) { $('expFilename').focus(); updateCsvFilenameHint(); toast('Isi nama file CSV terlebih dahulu'); return; }
        $('expFilename').value = filename; updateCsvFilenameHint();
        const d = $('expDelim').value, bom = $('expBom').checked;
        try {
          const result = await saveCsvFile(filename, buildCsvContent(d, bom));
          if (result?.saved === false) { toast('Penyimpanan CSV dibatalkan'); return; }
          addLog(`Export CSV (${rows.length} baris)`, 'BACKUP'); toast(`CSV disimpan: ${filename}`);
        } catch (err) { console.error(err); toast('CSV gagal disimpan. Coba lagi.'); }
      };

      /* Global default thresholds, optional bulk apply */
      $('stockThresholdBtn').onclick = () => { $('defaultLowInput').value = stockSettings.low; $('defaultSafeInput').value = stockSettings.safe; $('applyThresholdsAll').checked = false; openModal('thresholdModal'); };
      $('thresholdForm').onsubmit = e => {
        e.preventDefault();
        const low = Number($('defaultLowInput').value), safe = Number($('defaultSafeInput').value);
        if (!Number.isInteger(low) || low < 0 || !Number.isInteger(safe) || safe <= low) { toast('Batas aman harus bilangan bulat dan lebih tinggi dari batas menipis.'); $('defaultSafeInput').focus(); return; }
        stockSettings = { low, safe };
        if ($('applyThresholdsAll').checked) items.forEach(it => { it.min_qty = low; it.safe_qty = safe; });
        save(); renderAll(); closeModal('thresholdModal'); addLog($('applyThresholdsAll').checked ? `Ambang stok diterapkan ke ${items.length} barang` : 'Default ambang stok diperbarui', 'EDIT'); toast('Ambang stok tersimpan');
      };

      /* CRUD & Filters */
      $('tbody').onclick = (e) => {
        const b = e.target.closest('button[data-act]'); if (!b) return;
        const { act, id } = b.dataset, i = items.findIndex(x => x.id === id); if (i === -1) return;
        // Hanya barang yang ditekan yang dikirim ke Rust, supaya daftar besar tetap ringan.
        const native = act === 'inc' || act === 'dec' ? rustTx({ action: act, id, items: [items[i]] }) : null;
        if (native) { if (native.log) { items[i] = native.items[0]; renderAll(); addLog(native.log.text, native.log.kind); } }
        else if (act === 'inc') { items[i].qty++; renderAll(); addLog(`+1 ${items[i].name}`, 'RESTOCK'); }
        else if (act === 'dec' && items[i].qty > 0) { items[i].qty--; renderAll(); addLog(`-1 ${items[i].name}`, 'SALE'); }
        else if (act === 'cart') addToCart(id);
        else if (act === 'edit') { const it = items[i]; $('crudTitle').textContent = 'Edit Barang'; $('cId').value = it.id; $('cName').value = it.name; $('cSku').value = it.sku; $('cCat').value = it.category; $('cPhoneBrand').value = it.phone_brand || it.brand || ''; $('cBrand').value = it.part_brand || ''; $('cQty').value = it.qty; $('cBuy').value = it.buy_price; $('cSell').value = it.sell_price; $('cMinQty').value = thresholdLow(it); $('cSafeQty').value = thresholdSafe(it); $('cNotes').value = it.notes || ''; openModal('crudModal'); }
        else if (act === 'del') openConfirm('Hapus Barang?', `Hapus "${items[i].name}"?`, () => {
          const at = items.findIndex(x => x.id === id); if (at === -1) return;
          const done = rustTx({ action: 'delete', id, items: [items[at]], cart });
          const text = done ? done.log.text : `Hapus ${items[at].name}`;
          items.splice(at, 1); cart = done ? done.cart : cart.filter(c => c.id !== id);
          renderAll(); addLog(text, 'EDIT'); toast('Dihapus');
        });
      };
      $('shortcutBtn').onclick = async () => {
        const C = window.Capacitor;
        if (!C || (C.isNativePlatform && !C.isNativePlatform())) {
          alert('Permintaan pintasan layar utama hanya tersedia dari APK Stoky yang terpasang.');
          return;
        }
        try {
          const bridge = (C.Plugins && C.Plugins.HomeShortcut) || (C.registerPlugin && C.registerPlugin('HomeShortcut'));
          if (!bridge || typeof bridge.requestPinShortcut !== 'function') {
            alert('Dukungan pintasan native tidak ditemukan. Pasang APK Stoky versi terbaru lalu coba lagi.');
            return;
          }
          const result = await bridge.requestPinShortcut();
          if (result && result.alreadyPinned) {
            toast('Pintasan Stoky sudah ada di layar utama.');
          } else if (result && result.supported && result.requested) {
            toast('Permintaan dikirim ke launcher. Konfirmasi Tambahkan bila dialog Android muncul.');
          } else {
            alert('Launcher Android perangkat ini tidak menerima permintaan pin pintasan dari aplikasi.');
          }
        } catch (_) {
          alert('Launcher tidak dapat menampilkan permintaan pintasan sekarang. Pastikan Stoky terbuka normal, lalu coba lagi.');
        }
      };

      $('openAddBtn').onclick = () => { $('crudTitle').textContent = 'Tambah Barang'; $('crudForm').reset(); $('cId').value = ''; $('cQty').value = 1; $('cMinQty').value = stockSettings.low; $('cSafeQty').value = stockSettings.safe; openModal('crudModal'); };
      $('crudForm').onsubmit = (e) => {
        e.preventDefault(); const id = $('cId').value;
        const lowRaw = $('cMinQty').value, safeRaw = $('cSafeQty').value;
        const low = Number(lowRaw), safe = Number(safeRaw);
        if (!Number.isInteger(low) || low < 0 || !Number.isInteger(safe) || safe <= low) { toast('Batas aman harus bilangan bulat dan lebih tinggi dari batas menipis.'); $('cSafeQty').focus(); return; }
        // SKU manual: ditolak bila sudah dipakai barang lain, dan diisi nomor lanjutan bila dikosongkan.
        // nextSkuFrom sudah mengembalikan nomor bebas (mis. "SKU-014"), jadi tidak boleh dibungkus formatSku lagi:
        // dulu hasilnya selalu "SKU-001" sehingga nomor yang disarankan justru nomor terpakai (buntu).
        // Barang lama yang kodenya sudah kembar tetap bisa diedit selama kodenya sendiri tidak diubah.
        if (!$('cName').value.trim()) { toast('Nama barang tidak boleh kosong.'); $('cName').focus(); return; }
        const others = items.filter(x => x.id !== id);
        const typedSku = $('cSku').value.trim();
        const currentSku = id ? String((items.find(x => x.id === id) || {}).sku || '').trim() : '';
        const keepOwnSku = !!id && !!typedSku && skuKey(typedSku) === skuKey(currentSku);
        if (typedSku && !keepOwnSku && skuTaken(others, typedSku)) {
          const suggested = nextSkuFrom(others);
          $('cSku').value = suggested;
          toast(`SKU ${typedSku} sudah dipakai barang lain. Dipakai nomor bebas berikutnya: ${suggested}`);
          return;
        }
        // Di APK baris barang disusun inti Rust; validasi dan pesan di atas tetap dari JavaScript.
        const form = Object.fromEntries(Object.entries({ id: 'cId', sku: 'cSku', name: 'cName', category: 'cCat', phone_brand: 'cPhoneBrand', part_brand: 'cBrand', qty: 'cQty', min_qty: 'cMinQty', safe_qty: 'cSafeQty', buy_price: 'cBuy', sell_price: 'cSell', notes: 'cNotes' }).map(([k, el]) => [k, $(el).value]));
        const native = rustTx({ action: 'save', items: items.map(x => ({ id: x.id, sku: x.sku })), form, newId: String(Date.now()) });
        const rec = native ? native.item : { id: id || String(Date.now()), sku: (!typedSku || isPreviewSku(typedSku)) ? nextSkuFrom(others) : typedSku, name: $('cName').value.trim(), category: $('cCat').value, phone_brand: $('cPhoneBrand').value.trim(), part_brand: $('cBrand').value.trim(), brand: $('cPhoneBrand').value.trim(), qty: Math.max(0, Number($('cQty').value) || 0), min_qty: low, safe_qty: safe, buy_price: Math.max(0, Number($('cBuy').value) || 0), sell_price: Math.max(0, Number($('cSell').value) || 0), notes: $('cNotes').value.trim() };
        if (id) { const i = items.findIndex(x => x.id === id); if (i !== -1) items[i] = rec; addLog(`Edit ${rec.name}`, 'EDIT'); }
        else { items.unshift(rec); addLog(`Tambah ${rec.name}`, 'RESTOCK'); }
        renderAll(); closeModal('crudModal'); toast('Tersimpan');
      };
      $('clearAllBtn').onclick = () => { if (!items.length) return toast('Sudah kosong'); openConfirm('Kosongkan Stok?', 'Hapus semua barang dari localStorage?', () => { items = []; cart = []; renderAll(); addLog('Kosongkan stok', 'EDIT'); }); };
      $('fCat').onchange = $('fBrand').onchange = $('fStatus').onchange = renderInventory;
      $('resetFilterBtn').onclick = () => { $('qInput').value = ''; $('fCat').value = $('fBrand').value = $('fStatus').value = 'ALL'; renderInventory(); };

      /* Kasir & Logs */
      $('modeOutBtn').onclick = () => { cartMode = 'OUT'; $('modeOutBtn').classList.add('active'); $('modeInBtn').classList.remove('active'); renderCart(); };
      $('modeInBtn').onclick = () => { cartMode = 'IN'; $('modeInBtn').classList.add('active'); $('modeOutBtn').classList.remove('active'); renderCart(); };
      $('cartPick').onchange = (e) => { if (e.target.value) { addToCart(e.target.value); e.target.value = ''; } };
      $('cartList').onclick = (e) => { const b = e.target.closest('button[data-ca]'); if (!b) return; const i = cart.findIndex(c => c.id === b.dataset.id); if (i === -1) return; if (b.dataset.ca === 'inc') cart[i].qty++; else if (b.dataset.ca === 'dec') { cart[i].qty--; if (cart[i].qty <= 0) cart.splice(i, 1); } else cart.splice(i, 1); renderCart(); };
      $('clearCartBtn').onclick = () => { cart = []; renderCart(); };
      const doCheckout = () => {
        const touched = [...new Set(cart.map(c => items.find(x => x.id === c.id)).filter(Boolean))];
        const native = rustTx({ action: 'checkout', items: touched, cart, mode: cartMode, note: $('cartNote').value });
        if (native) {
          native.items.forEach(next => { items[items.findIndex(x => x.id === next.id)] = next; });
          cart = []; $('cartNote').value = ''; renderAll(); addLog(native.log.text, native.log.kind); toast('Transaksi selesai'); return;
        }
        const note = $('cartNote').value.trim(); let pcs = 0; cart.forEach(c => { const it = items.find(x => x.id === c.id); if (!it) return; it.qty = cartMode === 'OUT' ? Math.max(0, it.qty - c.qty) : it.qty + c.qty; pcs += c.qty; }); cart = []; $('cartNote').value = ''; renderAll(); addLog(`${cartMode === 'OUT' ? 'Jual' : 'Restock'} ${pcs} pcs${note ? ' (' + note + ')' : ''}`, cartMode === 'OUT' ? 'SALE' : 'RESTOCK'); toast('Transaksi selesai'); };
      // B-04: jual melebihi stok harus dikonfirmasi dulu.
      $('checkoutBtn').onclick = () => {
        const short = cartMode === 'OUT' ? cart.map(c => ({ c, it: items.find(x => x.id === c.id) })).filter(x => x.it && x.c.qty > x.it.qty) : [];
        if (!short.length) return doCheckout();
        openConfirm('Stok Tidak Cukup', `${short.map(x => `${x.it.name}: dijual ${x.c.qty}, stok ${x.it.qty}`).join('; ')}. Lanjutkan? Stok akan menjadi 0.`, doCheckout);
      };
      $('logFilter').onchange = $('logSearch').oninput = renderLogs;
      $('exportLogsBtn').onclick = () => {
        const rows = getFilteredLogs(); if (!rows.length) return toast('Log kosong');
        const csv = '\uFEFF' + serializeCsv([['Waktu','Jenis','Pesan'], ...rows.map(l => [l.ts, l.kind, l.text])], ';');
        saveCsvFile(`log-${slugify(storeName)}.csv`, csv).catch(() => toast('CSV log gagal disimpan.'));
      };
      $('clearLogsBtn').onclick = () => { logs = []; try { localStorage.removeItem(K_LOGS); } catch (_) {} renderLogs(); renderAnalytics(); };

      /* JSON & Label Print */
      const saveBackupFile = async (filename, content) => {
        const native = getNativeCsvExport();
        if (native && typeof native.save === 'function') return await native.save({ filename, content, mimeType: 'application/json' });
        const href = URL.createObjectURL(new Blob([content], { type: 'application/json' })), a = document.createElement('a');
        a.href = href; a.download = filename; a.style.display = 'none'; document.body.appendChild(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(href), 30000);
        return { saved: true, filename };
      };
      let backupBusy = false;
      $('backupJsonBtn').onclick = async () => {
        if (backupBusy) return;
        if (!items.length) { toast('Belum ada barang untuk dibackup'); return; }
        backupBusy = true;
        const filename = backupFilename(storeName);
        try {
          const result = await saveBackupFile(filename, buildBackupContent());
          if (result?.saved === false) { toast('Backup dibatalkan'); return; }
          addLog(`Backup JSON (${items.length} barang)`, 'BACKUP'); toast(`Backup disimpan: ${filename}`);
        } catch (err) { console.error(err); toast('Backup gagal disimpan. Coba lagi.'); }
        finally { backupBusy = false; }
      };
      $('restoreJsonInput').onchange = (e) => {
        const input = e.target, f = input.files && input.files[0]; if (!f) return;
        const reset = () => { try { input.value = ''; } catch (_) {} };
        if (f.size > BACKUP_MAX_BYTES) { toast('File backup terlalu besar (maksimal 20 MB).'); reset(); return; }
        const r = new FileReader();
        r.onerror = () => { toast('File backup tidak dapat dibaca.'); reset(); };
        r.onload = () => {
          let parsed;
          try { const text = String(r.result); parsed = rustCall('parseBackup', text, stockSettings.low, stockSettings.safe) || parseBackupText(text, stockSettings); }
          catch (err) { toast(err.message || 'JSON tidak valid'); reset(); return; }
          reset();
          const extra = (parsed.skipped ? ` ${parsed.skipped} baris tanpa nama dilewati.` : '') + (parsed.newerSchema ? ' File dibuat oleh versi aplikasi yang lebih baru.' : '');
          openConfirm('Pulihkan Backup?', `Stok saat ini (${items.length} barang) akan DIGANTI dengan ${parsed.items.length} barang dari file backup${parsed.storeName ? ` "${parsed.storeName}"` : ''}.${extra} Log aktivitas tidak berubah. Lanjutkan?`, () => {
            if (parsed.storeName) applyStoreName(parsed.storeName);
            if (parsed.stockSettings) stockSettings = parsed.stockSettings;
            items = parsed.items; cart = [];
            renderAll(); addLog(`Restore JSON (${items.length} barang)`, 'BACKUP'); toast(`Restore berhasil: ${items.length} barang`);
          });
        };
        r.readAsText(f);
      };
      document.querySelector('.restore-json-action').addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); $('restoreJsonInput').click(); } });
      $('printBtn').onclick = () => { $('labelGrid').innerHTML = items.map(it => `<div class="label-card"><div class="label-store item-name-wrap">${esc(storeName)}</div><strong class="item-name-wrap">${esc(it.name)}</strong><div class="mono" style="color:var(--muted)">${esc(getItemBrands(it).join(' / ') || it.brand || '')}</div><div class="label-barcode">${esc(it.sku)}</div><div class="label-price num">${rp(it.sell_price)}</div></div>`).join(''); openModal('labelModal'); };

      /* Theme: follow the operating system unless the user explicitly chooses light/dark. */
      const systemThemeQuery = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;
      let themeMode = 'system';
      try {
        const savedMode = localStorage.getItem(K_THEME_MODE);
        if (savedMode === 'light' || savedMode === 'dark') themeMode = savedMode;
        else if (savedMode !== null) localStorage.removeItem(K_THEME_MODE);
        // The previous release stored a light/dark toggle here. It is legacy and must not override system-follow mode.
        if (localStorage.getItem(K_THEME) !== null) localStorage.removeItem(K_THEME);
      } catch (_) { themeMode = 'system'; }
      const currentSystemIsDark = () => !!(systemThemeQuery && systemThemeQuery.matches);
      const applyTheme = () => {
        const dark = themeMode === 'system' ? currentSystemIsDark() : themeMode === 'dark';
        document.documentElement.setAttribute('data-theme', themeMode);
        document.documentElement.setAttribute('data-theme-effective', dark ? 'dark' : 'light');
        $('themeSystemBtn').setAttribute('aria-checked', themeMode === 'system' ? 'true' : 'false');
        $('themeLightBtn').setAttribute('aria-checked', themeMode === 'light' ? 'true' : 'false');
        $('themeDarkBtn').setAttribute('aria-checked', themeMode === 'dark' ? 'true' : 'false');
        const meta = $('themeColorMeta'); if (meta) meta.content = dark ? '#08111e' : '#f2f6fb';
        try {
          const cap = window.Capacitor;
          const bridge = cap && ((cap.Plugins && cap.Plugins.AppTheme) || (cap.registerPlugin && cap.registerPlugin('AppTheme')));
          if (bridge && typeof bridge.setTheme === 'function') Promise.resolve(bridge.setTheme({ dark })).catch(() => {});
        } catch (_) {}
      };
      const setThemeMode = (mode) => {
        if (!['system','light','dark'].includes(mode)) return;
        themeMode = mode;
        try { if (mode === 'system') localStorage.removeItem(K_THEME_MODE); else localStorage.setItem(K_THEME_MODE, mode); } catch (_) {}
        applyTheme();
      };
      applyTheme();
      $('themeSystemBtn').onclick = () => setThemeMode('system');
      $('themeLightBtn').onclick = () => setThemeMode('light');
      $('themeDarkBtn').onclick = () => setThemeMode('dark');
      if (systemThemeQuery) {
        const handleSystemThemeChange = () => { if (themeMode === 'system') applyTheme(); };
        if (systemThemeQuery.addEventListener) systemThemeQuery.addEventListener('change', handleSystemThemeChange);
        else if (systemThemeQuery.addListener) systemThemeQuery.addListener(handleSystemThemeChange);
      }
      /* Store logo: local-only square crop, with validation and a built-in reset. */
      const defaultLogoMarkup = '<svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="5.5" y="2.5" width="13" height="19" rx="3"/><path d="M9 8h6M9 11.5h6M9 15h3.5" stroke="#74E3EA" stroke-width="1.7"/><path d="M10.5 18.3h3" stroke-width="1.4"/></svg>';
      let savedLogo = '';
      try {
        const candidate = localStorage.getItem(K_STORE_LOGO) || '';
        if (/^data:image\/(?:png|jpeg|webp);base64,[A-Za-z0-9+/]+=*$/.test(candidate) && candidate.length <= 1800000) savedLogo = candidate;
        else if (candidate) localStorage.removeItem(K_STORE_LOGO);
      } catch (_) {}
      const applyStoreLogo = (dataUrl) => {
        const brand = $('brandMark'), profile = $('settingsProfileLogo');
        const paint = (container, sizeClass) => {
          if (!container) return;
          if (!dataUrl) { container.innerHTML = defaultLogoMarkup; container.removeAttribute('data-custom-logo'); return; }
          container.innerHTML = `<img class="${sizeClass}" alt="" src="${dataUrl}">`;
          container.setAttribute('data-custom-logo', 'true');
        };
        paint(brand, 'brand-photo'); paint(profile, 'settings-avatar-photo');
      };
      applyStoreLogo(savedLogo);
      let pendingLogo = savedLogo;
      const showLogoPreview = (dataUrl) => {
        pendingLogo = dataUrl;
        $('storeLogoPreview').classList.toggle('hidden', !dataUrl);
        $('storeLogoDefaultPreview').classList.toggle('hidden', !!dataUrl);
        if (dataUrl) $('storeLogoPreview').src = dataUrl;
        $('storeLogoStatus').classList.remove('error');
        $('storeLogoStatus').textContent = dataUrl ? 'Pratinjau siap. Tekan Simpan logo untuk menerapkan.' : 'Logo bawaan akan digunakan setelah disimpan.';
      };
      const closeLogoEditor = () => { $('storeLogoModal').classList.remove('open'); $('storeLogoFile').value = ''; };
      const openLogoEditor = () => { showLogoPreview(savedLogo); $('storeLogoModal').classList.add('open'); };
      const prepareLogoImage = (file) => new Promise((resolve, reject) => {
        const allowed = ['image/png','image/jpeg','image/webp'];
        if (!file || !allowed.includes(file.type)) return reject(new Error('Pilih gambar PNG, JPG, atau WebP.'));
        if (file.size <= 0 || file.size > 5 * 1024 * 1024) return reject(new Error('Ukuran gambar harus lebih kecil dari 5 MB.'));
        const reader = new FileReader();
        reader.onerror = () => reject(new Error('Gambar tidak dapat dibaca.'));
        reader.onload = () => {
          const image = new Image();
          image.onerror = () => reject(new Error('File bukan gambar yang valid.'));
          image.onload = () => {
            const width = image.naturalWidth || image.width, height = image.naturalHeight || image.height;
            if (!width || !height || width > 8192 || height > 8192 || width * height > 16777216) return reject(new Error('Dimensi gambar terlalu besar. Pilih gambar maksimal 16 megapiksel.'));
            const side = Math.min(width, height), sx = Math.floor((width - side) / 2), sy = Math.floor((height - side) / 2);
            const canvas = document.createElement('canvas'); canvas.width = 512; canvas.height = 512;
            const ctx = canvas.getContext('2d');
            if (!ctx) return reject(new Error('Pratinjau gambar tidak tersedia di perangkat ini.'));
            ctx.clearRect(0, 0, 512, 512); ctx.imageSmoothingEnabled = true; ctx.imageSmoothingQuality = 'high';
            ctx.drawImage(image, sx, sy, side, side, 0, 0, 512, 512);
            let result = canvas.toDataURL('image/webp', .86);
            if (!result.startsWith('data:image/webp;base64,')) result = canvas.toDataURL('image/png');
            if (result.length > 1800000) result = canvas.toDataURL('image/jpeg', .84);
            if (!result || result.length > 1800000) return reject(new Error('Hasil gambar terlalu besar untuk penyimpanan lokal. Coba gambar yang lebih sederhana.'));
            resolve(result);
          };
          image.src = String(reader.result || '');
        };
        reader.readAsDataURL(file);
      });
      $('settingsEditLogoBtn').onclick = openLogoEditor;
      $('chooseStoreLogoBtn').onclick = () => $('storeLogoFile').click();
      $('storeLogoFile').onchange = async (event) => {
        const file = event.target.files && event.target.files[0]; if (!file) return;
        $('storeLogoStatus').classList.remove('error'); $('storeLogoStatus').textContent = 'Memproses gambar…';
        try { showLogoPreview(await prepareLogoImage(file)); }
        catch (error) { $('storeLogoStatus').classList.add('error'); $('storeLogoStatus').textContent = error.message || 'Gambar tidak dapat digunakan.'; toast(error.message || 'Gambar tidak dapat digunakan.'); }
        finally { $('storeLogoFile').value = ''; }
      };
      $('resetStoreLogoBtn').onclick = () => showLogoPreview('');
      $('cancelStoreLogoBtn').onclick = closeLogoEditor;
      $('saveStoreLogoBtn').onclick = () => {
        try {
          if (pendingLogo) localStorage.setItem(K_STORE_LOGO, pendingLogo); else localStorage.removeItem(K_STORE_LOGO);
          savedLogo = pendingLogo; applyStoreLogo(savedLogo); closeLogoEditor(); toast(savedLogo ? 'Logo toko disimpan di perangkat ini' : 'Logo bawaan dipulihkan');
        } catch (_) { $('storeLogoStatus').classList.add('error'); $('storeLogoStatus').textContent = 'Penyimpanan penuh. Hapus sebagian data browser lalu coba lagi.'; toast('Logo gagal disimpan. Ruang penyimpanan perangkat mungkin penuh.'); }
      };

      /* Import */
      $('openImportBtn').onclick = () => { prevItems = []; selectedReceiptFiles = []; photoOcrTexts = []; $('photoFileInput').value = ''; $('photoCameraInput').value = ''; $('photoText').value = ''; $('photoLabel').textContent = 'Belum ada foto nota dipilih'; $('ocrStatus').textContent = 'Siap membaca nota.'; renderPreview(); openModal('importModal'); };
      $('chooseReceiptPhotosBtn').onclick = () => $('photoFileInput').click();
      document.querySelectorAll('.seg-tab').forEach(b => { b.onclick = () => { document.querySelectorAll('.seg-tab').forEach(x => x.classList.remove('active')); document.querySelectorAll('.tab-pane').forEach(p => p.classList.remove('active')); b.classList.add('active'); $(b.dataset.pane).classList.add('active'); }; });
