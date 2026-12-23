// Utilitas backup/restore JSON: murni (tanpa DOM) agar bisa diuji lewat tes regresi.
// Dimuat sebelum 05-export-settings.js oleh index.html.
      const BACKUP_SCHEMA = 2;
      const BACKUP_MAX_BYTES = 20 * 1024 * 1024;
      const backupSlug = s => String(s || 'toko').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'toko';
      const backupFilename = (storeName, date = new Date()) => {
        const p = n => String(n).padStart(2, '0');
        return `backup-${backupSlug(storeName)}-${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())}.json`;
      };
      const validStockSettings = s => !!s && Number.isInteger(s.low) && s.low >= 0 && Number.isInteger(s.safe) && s.safe > s.low;
      const buildBackupPayload = (storeName, items, stockSettings, now = new Date()) => ({
        meta: { app: 'Stoky', format: 'stoky-backup', schema: BACKUP_SCHEMA, version: '4.0', storeName, exportedAt: now.toISOString(), itemCount: items.length },
        stockSettings: validStockSettings(stockSettings) ? { low: stockSettings.low, safe: stockSettings.safe } : undefined,
        items: items.map(it => ({ ...it }))
      });
      const backupText = (v, max) => (typeof v === 'string' || typeof v === 'number') ? String(v).trim().slice(0, max) : '';
      const backupNum = v => { const n = Number(v); return Number.isFinite(n) ? n : 0; };
      // Nomor urut terakhir yang terlihat pada sebuah kode SKU (dipakai untuk melanjutkan penomoran, bukan mengulang).
      const backupSkuSeq = v => { const m = String(v ?? '').trim().match(/(\d+)\s*$/); return m ? Number(m[1]) : 0; };
      // Mengembalikan barang yang sudah dibersihkan, atau null bila baris tidak dapat dipakai (tanpa nama).
      const normalizeBackupItem = (raw, defaults, usedIds, skuState) => {
        if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
        const name = backupText(raw.name, 200); if (!name) return null;
        let id = backupText(raw.id, 60);
        if (!id || usedIds.has(id)) { let n = usedIds.size + 1; do { id = `r${Date.now().toString(36)}${n++}`; } while (usedIds.has(id)); }
        usedIds.add(id);
        // SKU cadangan memakai nomor lanjutan (bukan potongan id acak) supaya tidak pernah kembar.
        const state = skuState || { cursor: 0, used: new Set() };
        let sku = backupText(raw.sku, 60);
        if (!sku || state.used.has(sku.toUpperCase())) {
          do { state.cursor += 1; sku = `SKU-${String(state.cursor).padStart(3, '0')}`; } while (state.used.has(sku.toUpperCase()));
        }
        state.used.add(sku.toUpperCase());
        const seenNumber = backupSkuSeq(sku); if (seenNumber > state.cursor) state.cursor = seenNumber;
        const min = Number(raw.min_qty), safe = Number(raw.safe_qty);
        const min_qty = Number.isInteger(min) && min >= 0 ? min : defaults.low;
        const safe_qty = Number.isInteger(safe) && safe > min_qty ? safe : Math.max(defaults.safe, min_qty + 1);
        const brand = backupText(raw.brand, 60);
        return {
          id, sku, name,
          category: backupText(raw.category, 40) || 'Lainnya',
          phone_brand: backupText(raw.phone_brand, 60) || brand, part_brand: backupText(raw.part_brand, 60), brand,
          qty: Math.max(0, Math.floor(backupNum(raw.qty))), min_qty, safe_qty,
          buy_price: Math.max(0, backupNum(raw.buy_price)), sell_price: Math.max(0, backupNum(raw.sell_price)),
          notes: backupText(raw.notes, 1000)
        };
      };
      const parseBackupText = (text, defaults) => {
        let data;
        try { data = JSON.parse(String(text ?? '').replace(/^\uFEFF/, '')); }
        catch (_) { throw new Error('File bukan JSON yang valid.'); }
        const list = Array.isArray(data) ? data : (data && typeof data === 'object' ? data.items : null);
        if (!Array.isArray(list)) throw new Error('Format backup tidak dikenali: daftar barang tidak ditemukan.');
        const used = new Set(), items = [];
        const skuState = { cursor: list.reduce((max, r) => Math.max(max, backupSkuSeq(r && r.sku)), 0), used: new Set() };
        list.forEach(r => { const it = normalizeBackupItem(r, defaults, used, skuState); if (it) items.push(it); });
        if (!items.length) throw new Error(list.length ? 'Tidak ada barang yang valid di file backup.' : 'File backup tidak berisi barang.');
        const meta = !Array.isArray(data) && data.meta && typeof data.meta === 'object' ? data.meta : {};
        const settings = !Array.isArray(data) && validStockSettings(data.stockSettings) ? { low: data.stockSettings.low, safe: data.stockSettings.safe } : null;
        return { items, skipped: list.length - items.length, storeName: backupText(meta.storeName, 80), stockSettings: settings, newerSchema: Number(meta.schema) > BACKUP_SCHEMA };
      };
