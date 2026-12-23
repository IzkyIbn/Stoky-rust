// Kategori otomatis dan impor CSV
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      // Kenali kategori dari kolom kategori maupun nama barang; dukung variasi penulisan CSV.
      const detectCsvCategory = (rawCategory, name) => {
        const source = `${rawCategory || ''} ${name || ''}`.toLowerCase();
        if (/tombol\s*luar|outer\s*button|external\s*button/i.test(name || '')) return 'Tombol Luar';
        // Papan Cas hanya untuk istilah papan/PCB/charging board. Tombol Luar adalah kategori tersendiri.
        if (/papan\s*cas|papan\s*charger|\bpcb\b|charging\s*board|sub\s*board|konektor\s*cas|flex(ible)?\s*(papan\s*)?cas|cas\s*flex(ible)?/i.test(source) && !/tombol\s*luar|outer\s*button|external\s*button/i.test(source)) return 'Papan Cas';
        if (/tombol\s*luar|outer\s*button|external\s*button/i.test(source)) return 'Tombol Luar';
        if (/fleksibel|flexible|\bflex\b/i.test(source)) return 'Fleksibel';
        if (/lcd|display|touchscreen|incell|oled/i.test(source)) return 'LCD';
        if (/baterai|battery|\bbat\b/i.test(source)) return 'Baterai';
        if (/case|tempered|glass|charger|kabel|earphone|speaker|kamera|aksesoris/i.test(source)) return 'Aksesoris';
        const normalized = String(rawCategory || '').trim().toLowerCase();
        return CATS.find(v => v.toLowerCase() === normalized) || 'Lainnya';
      };
      const parseCsvRow = (line, delimiter) => parseCsvRows(line, delimiter)[0] || [];
      $('csvInput').onchange = (e) => {
        const f = e.target.files?.[0]; if (!f) return;
        const r = new FileReader();
        r.onload = () => {
          let raw, records, delimiter, first;
          try {
            raw = String(r.result || '').replace(/^\uFEFF/, '');
            delimiter = detectCsvDelimiter(raw);
            records = parseCsvRows(raw, delimiter);
            if (!records.length) throw new Error('CSV kosong.');
          } catch (err) {
            prevItems = []; renderPreview(); toast(err.message || 'CSV tidak valid'); e.target.value = ''; return;
          }
          first = records[0].map(x => x.toLowerCase().replace(/[^a-z0-9]/g, ''));
          const knownHeaders = ['nosku','kodesku','kodeproduk','sku','kode','kodebarang','nama','name','namabarang','kategori','category','merekhp','brandhp','merekpart','brandpart','merek','brand','merk','stok','stock','qty','jumlah','modal','hargabeli','buyprice','jual','hargajual','sellprice','menipis','batasmenipis','ambangmenipis','aman','batasaman','ambangaman','minqty','safeqty'];
          const hasHeader = first.some(x => knownHeaders.includes(x));
          const dataRows = hasHeader ? records.slice(1) : records;
          // Kolom yang judulnya sudah dikenali tidak boleh dipakai ulang sebagai tebakan posisi (B-02).
          const claimed = [...knownHeaders, 'nosku', 'kodesku', 'kodeproduk', 'jenis', 'namaproduk', 'model', 'namalcd', 'merekponsel', 'brandponsel', 'merekitem', 'branditem', 'minstock', 'safestock'];
          const headerIndex = (aliases, fallback) => { const i = first.findIndex(x => aliases.includes(x)); if (i >= 0) return i; return claimed.includes(first[fallback]) ? -1 : fallback; };
          const ix = hasHeader ? {
            sku: headerIndex(['sku','kode','kodebarang','nosku','kodesku','kodeproduk'], -1), name: headerIndex(['nama','name','namabarang','namaproduk','model','namalcd'], claimed.includes(first[1]) ? 0 : 1),
            category: headerIndex(['kategori','category','jenis'], 2), brand: headerIndex(['merekhp','brandhp','merekponsel','brandponsel','merek','brand','merk'], 3), part_brand: headerIndex(['merekpart','brandpart','merekitem','branditem'], -1),
            qty: headerIndex(['stok','stock','qty','jumlah'], 4), low: headerIndex(['menipis','batasmenipis','ambangmenipis','minqty','minstock'], -1), safe: headerIndex(['aman','batasaman','ambangaman','safeqty','safestock'], -1), buy: headerIndex(['modal','hargabeli','buyprice'], 5), sell: headerIndex(['jual','hargajual','sellprice'], 6)
          } : { sku:0, name:1, category:2, brand:3, part_brand:-1, qty:4, low:-1, safe:-1, buy:5, sell:6 };
          // B-05: ekor desimal (",00") dan ",-" dibuang dulu; titik/koma ribuan diikuti tiga angka jadi aman.
          const numberCell = v => Number(String(v || '').trim().replace(/[.,](\d{1,2}|-)$/, '').replace(/[^0-9-]/g, '')) || 0;
          // Stok dan harga tidak boleh negatif: nilai minus di berkas/nota diperlakukan sebagai 0,
          // sama seperti form barang dan restore backup yang sudah membatasi di 0.
          const countCell = v => Math.max(0, numberCell(v));
          const moneyCell = v => Math.max(0, numberCell(v));
          prevItems = rustCall('importCsv', raw, JSON.stringify(stockSettings)) || dataRows.map(c => {
            const name = c[ix.name] || c[ix.sku] || '';
            if (!name.trim()) return null;
            const rawBrand = c[ix.brand] || '';
            const phoneSource = `${rawBrand} ${name}`;
            const detectedPhones = PHONE_BRAND_ALIASES.filter(([, re]) => re.test(phoneSource)).map(([b]) => b);
            const manualPhones = rawBrand.split(/[;,/|]+/).map(x => x.trim()).filter(Boolean);
            const brand = [...new Set([...manualPhones, ...detectedPhones])].join(' / ');
            const rawPartBrand = ix.part_brand >= 0 ? (c[ix.part_brand] || '') : '';
            const partSource = `${rawPartBrand} ${name}`;
            const detectedParts = PART_BRAND_ALIASES.filter(([, re]) => re.test(partSource)).map(([b]) => b);
            const manualParts = rawPartBrand.split(/[;,/|]+/).map(x => x.trim()).filter(Boolean);
            const part_brand = [...new Set([...manualParts, ...detectedParts])].join(' / ');
            const rawCategory = c[ix.category] || '';
            const category = detectCsvCategory(rawCategory, name);
            const low = ix.low >= 0 && c[ix.low] !== '' ? Math.max(0, numberCell(c[ix.low])) : stockSettings.low;
            const safe = ix.safe >= 0 && c[ix.safe] !== '' ? Math.max(low + 1, numberCell(c[ix.safe])) : Math.max(low + 1, stockSettings.safe);
            return { sku: c[ix.sku] || '', name: name.trim(), category, brand, phone_brand: brand, part_brand, qty: countCell(c[ix.qty]), min_qty: low, safe_qty: safe, buy_price: moneyCell(c[ix.buy]), sell_price: moneyCell(c[ix.sell]) };
          }).filter(Boolean);
          renderPreview(); toast(`${prevItems.length} baris CSV terbaca`); e.target.value = '';
        };
        r.readAsText(f);
      };
      $('tplBtn').onclick = async () => {
        try {
          const content = '\uFEFF' + buildStockCsvTemplate();
          const result = await saveCsvFile('template-stokhp.csv', content);
          if (result?.saved !== false) toast('Template CSV disimpan');
        } catch (err) { console.error(err); toast('Template CSV gagal disimpan.'); }
      };

      /* Init (seed only if localStorage is empty) */
      try { applyStoreName(localStorage.getItem(K_STORE) || 'Toko Sparepart'); } catch (_) { applyStoreName('Toko Sparepart'); }
