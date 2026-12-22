// Memuat data tersimpan lalu menampilkan aplikasi
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      try {
        const raw = localStorage.getItem(K_ITEMS);
        items = raw !== null ? JSON.parse(raw) : SEED.map(x => ({ ...x }));
        if (!Array.isArray(items)) items = SEED.map(x => ({ ...x }));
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
      } catch (_) { items = SEED.map(x => ({ ...x })); }
      // Riwayat bisa rusak (bukan larik) karena versi lama atau sunting manual: paksa jadi larik agar aplikasi tetap terbuka.
      try { logs = JSON.parse(localStorage.getItem(K_LOGS) || '[]'); } catch (_) { logs = []; }
      if (!Array.isArray(logs)) logs = [];
      try { recentQ = JSON.parse(localStorage.getItem(K_RECENT) || '[]'); } catch (_) { recentQ = []; }
      if (!Array.isArray(recentQ)) recentQ = [];
      renderAll();
