// Kebijakan SKU & perawatan data stok (murni, tanpa DOM, bisa diuji lewat tes regresi).
// Dimuat setelah 02-core.js oleh index.html. Dipakai impor nota/CSV, form barang, restore backup, dan panel "Kesehatan Data".
// Aturan utama: satu deret nomor SKU global yang selalu lanjut dari SKU terakhir.
// Impor nota/CSV baru TIDAK pernah memulai lagi dari SKU-001, dan SKU kembar tidak pernah dibuat.
      const SKU_PREFIX = 'SKU';
      const SKU_DIGITS = 3;                       // SKU-001 ... SKU-999, di atas itu nomor tetap tumbuh
      const SKU_MAX = 9999;
      // Kode sementara dari pratinjau (OCR/AI/CSV), bukan SKU stok. Selalu diganti nomor lanjutan saat disimpan.
      const SKU_PREVIEW_CODE = /^(?:OCR|AI|NOTA|FOTO|CSV)-\d+$/i;
      const skuKey = value => String(value ?? '').trim().toUpperCase();
      const skuNumber = value => { const match = String(value ?? '').trim().match(/(\d+)\s*$/); return match ? Number(match[1]) : null; };
      const SKU_CODE = /^SKU-\d+$/i; // hanya kode seri SKU yang dipakai untuk melanjutkan penomoran
      const isSkuCode = value => SKU_CODE.test(String(value ?? '').trim());
      const skuNumberList = list => (Array.isArray(list) ? list : [])
        .map(entry => skuNumber(typeof entry === 'string' ? entry : (entry && entry.sku)))
        .filter(n => Number.isInteger(n) && n > 0);
      const maxSkuNumber = list => (Array.isArray(list) ? list : [])
        .map(entry => { const value = typeof entry === 'string' ? entry : (entry && entry.sku); return isSkuCode(value) ? skuNumber(value) : 0; })
        .reduce((a, b) => Math.max(a, b), 0);
      const formatSku = number => `${SKU_PREFIX}-${String(Math.max(1, Math.floor(Number(number) || 1))).padStart(SKU_DIGITS, '0')}`;
      const nextSkuNumber = list => maxSkuNumber(list) + 1; // selalu lanjut, tidak pernah reset ke 1
      const isPreviewSku = value => SKU_PREVIEW_CODE.test(String(value ?? '').trim());
      const skuTaken = (list, value) => { const key = skuKey(value); if (!key) return false; return (Array.isArray(list) ? list : []).some(it => skuKey(typeof it === 'string' ? it : (it && it.sku)) === key); };

      // Satu alokator per operasi impor: nomor tidak bentrok antar baris dalam satu batch maupun dengan stok lama.
      const makeSkuAllocator = list => {
        const used = new Set((Array.isArray(list) ? list : []).map(it => skuKey(typeof it === 'string' ? it : (it && it.sku))).filter(Boolean));
        let cursor = maxSkuNumber(list);
        const reserve = value => {
          const clean = String(value ?? '').trim();
          const key = skuKey(clean);
          if (key) used.add(key);
          const n = isSkuCode(clean) ? skuNumber(clean) : 0;
          if (n && n > cursor) cursor = n;
          return clean;
        };
        return {
          has: value => used.has(skuKey(value)),
          reserved: () => [...used],
          reserve,
          next: () => {
            let candidate;
            do { cursor += 1; candidate = formatSku(cursor); } while (used.has(skuKey(candidate)) && cursor < SKU_MAX * 10);
            used.add(skuKey(candidate));
            return candidate;
          }
        };
      };
      // Transaksi stok lewat inti Rust di APK; null = pakai JavaScript (browser, tes, atau inti gagal).
      const rustTx = request => {
        if (typeof window === 'undefined' || !window.StokyRust || !window.StokyRust.transact) return null;
        try { return JSON.parse(window.StokyRust.transact(JSON.stringify(request))).ok || null; } catch (_) { return null; }
      };
      // Panggilan baca berkas ke inti Rust. null (termasuk saat Rust menolak) berarti pakai JavaScript,
      // yang juga menyusun pesan kesalahan untuk pengguna.
      const rustCall = (method, ...args) => {
        if (typeof window === 'undefined' || !window.StokyRust || !window.StokyRust[method]) return null;
        try { return JSON.parse(window.StokyRust[method](...args)).ok || null; } catch (_) { return null; }
      };
      // Di APK nomor dihitung inti Rust (paritasnya diuji); di browser/tes memakai JavaScript.
      const nextSkuFrom = list => {
        if (typeof window !== 'undefined' && window.StokyRust) {
          const skus = (Array.isArray(list) ? list : []).map(it => String((typeof it === 'string' ? it : (it && it.sku)) || ''));
          const reply = JSON.parse(window.StokyRust.resolveSku(JSON.stringify(skus), '', ''));
          if (reply.ok) return reply.ok;
        }
        return makeSkuAllocator(list).next();
      };
      // SKU dari berkas dipakai apa adanya bila belum terpakai; kode pratinjau atau SKU kembar dialihkan ke nomor lanjutan.
      const resolveImportedSku = (value, allocator) => {
        const clean = String(value ?? '').trim();
        if (!clean || isPreviewSku(clean) || allocator.has(clean)) return allocator.next();
        return allocator.reserve(clean);
      };

      // --- deteksi masalah data ---
      const detectDuplicateSkus = list => {
        const groups = new Map();
        (Array.isArray(list) ? list : []).forEach(item => {
          const key = skuKey(item && item.sku);
          if (!key) return;
          if (!groups.has(key)) groups.set(key, []);
          groups.get(key).push(item);
        });
        return [...groups.entries()].filter(([, rows]) => rows.length > 1)
          .map(([sku, rows]) => ({
            sku, count: rows.length,
            ids: rows.map(it => String((it && it.id) ?? '')),
            names: rows.map(it => String((it && it.name) ?? ''))
          }))
          .sort((a, b) => b.count - a.count || a.sku.localeCompare(b.sku));
      };
      const itemsWithoutSku = list => (Array.isArray(list) ? list : []).filter(it => !String((it && it.sku) ?? '').trim());

      // --- saran penggabungan baris kembar (nama + kategori sama, merek tidak bertentangan) ---
      const mergeText = value => String(value ?? '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
      const mergeBrandWords = item => String((item && (item.phone_brand || item.brand)) || '').split(/[;,/|]+/).map(mergeText).filter(Boolean);
      const mergePartWords = item => String((item && item.part_brand) || '').split(/[;,/|]+/).map(mergeText).filter(Boolean);
      const mergeWordsConflict = (a, b) => {
        const left = a.filter(Boolean), right = b.filter(Boolean);
        return left.length > 0 && right.length > 0 && !left.some(x => right.some(y => x === y || x.includes(y) || y.includes(x)));
      };
      // Dua baris dianggap barang sama bila merek HP/part tidak saling bertentangan (kosong vs terisi tetap boleh).
      const mergeRowsConflict = (a, b) => mergeWordsConflict(mergeBrandWords(a), mergeBrandWords(b)) || mergeWordsConflict(mergePartWords(a), mergePartWords(b));
      const findMergeCandidates = list => {
        const groups = new Map();
        (Array.isArray(list) ? list : []).forEach(item => {
          const name = mergeText(item && item.name);
          if (!name) return;
          const key = `${name}|${mergeText(item && item.category)}`;
          if (!groups.has(key)) groups.set(key, []);
          groups.get(key).push(item);
        });
        return [...groups.entries()]
          .map(([key, rows]) => ({ key, rows }))
          .filter(({ rows }) => rows.length > 1 && !rows.some((a, i) => rows.some((b, j) => j > i && mergeRowsConflict(a, b))))
          .map(({ key, rows }) => {
            const skus = rows.map(it => String((it && it.sku) ?? '')).filter(Boolean);
            const brands = [...new Set(rows.map(it => String((it && (it.phone_brand || it.brand)) || '').trim()).filter(Boolean))];
            return {
              key, name: String((rows[0] && rows[0].name) || ''), category: String((rows[0] && rows[0].category) || ''),
              brands, rows: rows.slice(), count: rows.length, skus,
              qty: rows.reduce((sum, it) => sum + Math.max(0, Number(it && it.qty) || 0), 0),
              modals: rows.map(it => Math.max(0, Number(it && it.buy_price) || 0))
            };
          })
          .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name));
      };

      // --- gabungkan baris kembar ---
      // Jumlah stok dijumlahkan, modal/jual jadi rata-rata berbobot stok, ambang diambil paling konservatif,
      // dan SKU terkecil dipertahankan supaya label/pencarian lama tetap cocok.
      // Modal 0 dianggap "belum tercatat" (bukan gratis) sehingga tidak menurunkan rata-rata modal barang yang sudah tercatat.
      const mergeStockRows = rows => {
        const list = (Array.isArray(rows) ? rows : []).filter(Boolean);
        if (!list.length) return null;
        const native = rustTx({ action: 'merge-rows', items: list });
        if (native) return native;
        const base = list.slice().sort((a, b) => (skuNumber(a.sku) ?? Number.MAX_SAFE_INTEGER) - (skuNumber(b.sku) ?? Number.MAX_SAFE_INTEGER))[0];
        const weighted = field => {
          const withQty = list.filter(it => (Number(it.qty) || 0) > 0 && Number(it[field]) > 0);
          const totalQty = withQty.reduce((sum, it) => sum + Number(it.qty), 0);
          if (totalQty > 0) return Math.round(withQty.reduce((sum, it) => sum + Number(it[field]) * Number(it.qty), 0) / totalQty);
          const values = list.map(it => Number(it[field])).filter(v => v > 0);
          return values.length ? Math.round(values.reduce((a, b) => a + b, 0) / values.length) : 0;
        };
        const min_qty = list.reduce((max, it) => Math.max(max, Math.max(0, Number(it.min_qty) || 0)), 0);
        const safe_qty = Math.max(min_qty + 1, list.reduce((max, it) => Math.max(max, Number(it.safe_qty) || 0), 0));
        const notes = [...new Set(list.map(it => String(it.notes ?? '').trim()).filter(Boolean))].join(' · ');
        const brand = list.map(it => String((it.phone_brand || it.brand) || '').trim()).filter(Boolean)[0] || '';
        const part_brand = list.map(it => String(it.part_brand || '').trim()).filter(Boolean)[0] || '';
        return {
          ...base,
          sku: base.sku,
          qty: list.reduce((sum, it) => sum + Math.max(0, Number(it.qty) || 0), 0),
          min_qty, safe_qty,
          buy_price: weighted('buy_price'), sell_price: weighted('sell_price'),
          brand, phone_brand: brand, part_brand,
          notes: notes || base.notes || '',
          merged_from: list.map(it => String(it.sku ?? '').trim()).filter(Boolean).join(' + ')
        };
      };
      // Menggabungkan seluruh baris kembar pada satu daftar; baris pertama tiap grup menjadi wakilnya.
      const consolidateStockRows = list => {
        const rows = Array.isArray(list) ? list : [];
        const native = rustTx({ action: 'health', kind: 'merge-all', items: rows });
        if (native) return native;
        const candidates = findMergeCandidates(rows);
        if (!candidates.length) return { items: rows.slice(), merged: [], removedIds: [] };
        const indexInGroup = new Map();
        candidates.forEach(group => group.rows.forEach((row, index) => indexInGroup.set(row, { group, index })));
        const merged = [], removedIds = [], output = [];
        rows.forEach(row => {
          const entry = indexInGroup.get(row);
          if (!entry) { output.push(row); return; }
          if (entry.index > 0) { if (row && row.id != null) removedIds.push(row.id); return; }
          const combined = mergeStockRows(entry.group.rows);
          output.push(combined);
          merged.push({ name: combined.name, category: combined.category, sku: combined.sku, qty: combined.qty, buy_price: combined.buy_price, rows: entry.group.rows.length, skus: entry.group.skus });
        });
        return { items: output, merged, removedIds };
      };

      // --- perbaikan nomor SKU ---
      // Rapikan menyeluruh: urut naik, unik, mulai SKU-001 (dipakai tombol "Rapikan SKU" dan skrip CLI).
      const repairSkuSequence = list => {
        const rows = Array.isArray(list) ? list : [];
        const native = rustTx({ action: 'health', kind: 'fix-sku', items: rows });
        if (native) return native;
        const ordered = rows.map((item, index) => ({ item, index })).sort((a, b) =>
          ((skuNumber(a.item && a.item.sku) ?? Number.MAX_SAFE_INTEGER) - (skuNumber(b.item && b.item.sku) ?? Number.MAX_SAFE_INTEGER)) || (a.index - b.index));
        const mapping = new Map();
        ordered.forEach(({ item }, position) => mapping.set(item, formatSku(position + 1)));
        const items = rows.map(item => ({ ...item, sku: mapping.get(item) }));
        const changed = items.filter((item, index) => skuKey(item.sku) !== skuKey(rows[index] && rows[index].sku)).length;
        return { items, changed };
      };
      // Perbaikan minimal: hanya SKU kembar/kosong yang dipindah ke nomor bebas, nomor lain tidak disentuh.
      const repairDuplicateSkus = list => {
        const rows = Array.isArray(list) ? list : [];
        const native = rustTx({ action: 'health', kind: 'fix-duplicates', items: rows });
        if (native) return native;
        const allocator = makeSkuAllocator(rows);
        const seen = new Set(); let changed = 0;
        const items = rows.map(item => {
          const key = skuKey(item && item.sku);
          if (!key || seen.has(key)) { changed += 1; return { ...item, sku: allocator.next() }; }
          seen.add(key);
          allocator.reserve(key);
          return item;
        });
        return { items, changed };
      };
      // Ringkasan untuk panel "Kesehatan Data", notifikasi impor, dan laporan.
      const skuHealthSummary = list => {
        const rows = Array.isArray(list) ? list : [];
        const native = rustTx({ action: 'health-summary', items: rows });
        if (native) {
          // Baris kandidat harus objek asli: "gabung satu kelompok" mengenalinya lewat identitas objek.
          const byId = new Map(rows.map(it => [it && it.id, it]));
          if (byId.size === rows.length && native.mergeCandidates.every(c => c.rows.every(r => byId.has(r.id)))) {
            native.mergeCandidates.forEach(c => { c.rows = c.rows.map(r => byId.get(r.id)); });
            return native;
          }
        }
        const duplicates = detectDuplicateSkus(rows);
        const mergeCandidates = findMergeCandidates(rows);
        const missing = itemsWithoutSku(rows).length;
        const numbers = skuNumberList(rows).sort((a, b) => a - b);
        const sequential = numbers.length > 0 && numbers.length === rows.length && numbers.every((n, i) => n === i + 1);
        return {
          total: rows.length, missing, duplicates, duplicateRows: duplicates.reduce((sum, d) => sum + d.count, 0),
          mergeCandidates, mergeRows: mergeCandidates.reduce((sum, c) => sum + c.count, 0),
          lastSku: maxSkuNumber(rows), nextSku: nextSkuNumber(rows), sequential,
          problems: duplicates.length + mergeCandidates.length + missing
        };
      };
      // Urutkan baris menurut nomor SKU (baris tanpa nomor di paling belakang), stabil untuk nomor sama.
      const sortBySku = list => (Array.isArray(list) ? list.slice() : []).sort((a, b) =>
        ((skuNumber(a && a.sku) ?? Number.MAX_SAFE_INTEGER) - (skuNumber(b && b.sku) ?? Number.MAX_SAFE_INTEGER)));
      // Baris CSV "stok bersih" (gabung + urut SKU) tanpa mengubah data di perangkat.
      const buildCleanStockCsv = (list, scope) => {
        const rows = Array.isArray(list) ? list : [];
        // thresholdLow/Safe memakai pengaturan toko, jadi ikut dikirim.
        const native = typeof stockSettings === 'object' ? rustTx({ action: 'clean-csv', items: rows, low: stockSettings.low, safe: stockSettings.safe }) : null;
        if (native) return { ...native, ...scope };
        const consolidated = consolidateStockRows(rows).items;
        const cleaned = sortBySku(repairSkuSequence(consolidated).items);
        const header = ['SKU', 'Nama', 'Kategori', 'Merek HP', 'Merek Part', 'Stok', 'Menipis ≤', 'Aman ≥', 'Modal', 'Jual'];
        const brands = it => [...new Set([...getItemBrands(it), ...(it.brand ? [it.brand] : [])])].join(' / ');
        const data = cleaned.map(it => [it.sku, it.name, it.category, brands(it), getPartBrands(it).join(' / '), it.qty, thresholdLow(it), thresholdSafe(it), it.buy_price, it.sell_price]);
        return { csv: serializeCsv([header, ...data], ','), rows: data.length, items: cleaned, ...scope };
      };
