// Memuat data tersimpan lalu menampilkan aplikasi
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      // B-01: data tersimpan yang tidak terbaca disalin utuh dulu, tidak pernah diganti data contoh.
      const K_RESCUE = K_ITEMS + '_rusak';
      const rescueStored = () => {
        try {
          const raw = localStorage.getItem(K_ITEMS);
          if (raw === null) return;
          const old = localStorage.getItem(K_RESCUE);
          const key = old === null || old === raw ? K_RESCUE : K_RESCUE + '_' + Date.now();
          localStorage.setItem(key, raw);
          if (key !== K_RESCUE) localStorage.setItem(K_RESCUE, raw);
        } catch (_) { storageLocked = true; }
      };
      const isStockRow = x => !!x && typeof x === 'object' && !Array.isArray(x);
      try {
        const raw = localStorage.getItem(K_ITEMS);
        items = raw !== null ? JSON.parse(raw) : SEED.map(x => ({ ...x }));
        if (!Array.isArray(items)) throw new Error('Data stok bukan daftar');
        if (!items.every(isStockRow)) { rescueStored(); items = items.filter(isStockRow); }
        try { const savedSettings = JSON.parse(localStorage.getItem(K_STOCK_SETTINGS) || 'null'); if (savedSettings && Number.isInteger(savedSettings.low) && savedSettings.low >= 0 && Number.isInteger(savedSettings.safe) && savedSettings.safe > savedSettings.low) stockSettings = { low: savedSettings.low, safe: savedSettings.safe }; } catch (_) {}
        let migratedCategory = false, migratedThresholds = false;
        items.forEach(it => {
          if (!Number.isInteger(Number(it.min_qty)) || Number(it.min_qty) < 0) { it.min_qty = stockSettings.low; migratedThresholds = true; }
          if (!Number.isInteger(Number(it.safe_qty)) || Number(it.safe_qty) <= Number(it.min_qty)) { it.safe_qty = Math.max(stockSettings.safe, Number(it.min_qty) + 1); migratedThresholds = true; }
          if (/^universal$/i.test(String(it.brand || '').trim())) it.brand = '';
          if (String(it.category || '').toLowerCase() === 'lainnya') {
            const detected = detectCsvCategory('', it.name || '');
            if (detected !== 'Lainnya') { it.category = detected; migratedCategory = true; }
          }
        });
        const migratedNumbers = normalizeStockNumbers(items);
        if (migratedCategory || migratedThresholds || migratedNumbers) save();
      } catch (_) { rescueStored(); items = []; }
      // Riwayat bisa rusak (bukan larik) karena versi lama atau sunting manual: paksa jadi larik agar aplikasi tetap terbuka.
      try { logs = JSON.parse(localStorage.getItem(K_LOGS) || '[]'); } catch (_) { logs = []; }
      if (!Array.isArray(logs)) logs = [];
      try { recentQ = JSON.parse(localStorage.getItem(K_RECENT) || '[]'); } catch (_) { recentQ = []; }
      if (!Array.isArray(recentQ)) recentQ = [];
      renderAll();
      // Peringatan tetap tampil selama salinan data rusak masih ada.
      let rescued = null;
      try { rescued = localStorage.getItem(K_RESCUE); } catch (_) {}
      if (rescued !== null || storageLocked) {
        const box = document.createElement('div');
        box.id = 'rescueBanner'; box.setAttribute('role', 'alert');
        box.style.cssText = 'position:fixed;left:8px;right:8px;top:8px;z-index:99998;background:#7f1d1d;color:#fff;padding:12px;border-radius:10px;font:13px/1.4 system-ui,sans-serif';
        const text = document.createElement('div');
        text.textContent = storageLocked
          ? 'Data stok lama tidak terbaca dan tidak bisa disalin. Data itu tidak ditimpa, dan perubahan stok TIDAK disimpan.'
          : 'Sebagian atau seluruh data stok lama tidak terbaca. Salinannya disimpan. Simpan ke berkas, lalu pulihkan dari Backup JSON.';
        box.appendChild(text);
        const button = (label, fn) => { const b = document.createElement('button'); b.type = 'button'; b.className = 'btn btn-sm'; b.style.marginTop = '8px'; b.style.marginRight = '8px'; b.textContent = label; b.onclick = fn; box.appendChild(b); };
        if (rescued !== null) button('Simpan salinan', async () => {
          const filename = 'stoky-data-rusak.json';
          try {
            const native = getNativeCsvExport();
            if (native && typeof native.save === 'function') {
              const result = await native.save({ filename, content: rescued, mimeType: 'application/json' });
              if (result?.saved === false) return;
            } else {
              const href = URL.createObjectURL(new Blob([rescued], { type: 'application/json' })), a = document.createElement('a');
              a.href = href; a.download = filename; document.body.appendChild(a); a.click(); a.remove();
              setTimeout(() => URL.revokeObjectURL(href), 30000);
            }
            try { localStorage.removeItem(K_RESCUE); } catch (_) {}
            box.remove(); toast('Salinan data disimpan');
          } catch (_) { toast('Salinan gagal disimpan. Coba lagi.'); }
        });
        button('Tutup', () => box.remove());
        document.body.appendChild(box);
      }
