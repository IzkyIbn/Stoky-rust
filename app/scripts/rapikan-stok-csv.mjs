#!/usr/bin/env node
// Merapikan CSV stok hasil ekspor StokHP menjadi "stok-hp-bersih.csv":
//   1) baris kembar (nama + model sama, mis. Vivo Y91 dan Redmi 10) digabung jadi satu baris,
//      stok dijumlahkan dan modal menjadi rata-rata berbobot stok,
//   2) nomor SKU diurutkan ulang mulai SKU-001 tanpa kembar.
// Logika yang dipakai sama persis dengan aplikasi (www/js/sku-utils.js), jadi hasilnya konsisten.
//
// Pakai:
//   node scripts/rapikan-stok-csv.mjs stok-masuk.csv stok-hp-bersih.csv
//   node scripts/rapikan-stok-csv.mjs stok-masuk.csv            # laporan saja, tanpa menulis file
// Format masukan: CSV dengan header template-stokhp.csv (SKU, Nama, Kategori, Merek HP, Merek Part,
// Stok, Menipis ≤, Aman ≥, Modal, Jual) atau header yang dikenali impor StokHP.
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.join(here, '..');
const HEADER = ['SKU', 'Nama', 'Kategori', 'Merek HP', 'Merek Part', 'Stok', 'Menipis ≤', 'Aman ≥', 'Modal', 'Jual'];

const loadEngine = () => {
  const context = { console };
  vm.createContext(context);
  const code = ['csv-utils.js', 'sku-utils.js'].map(f => fs.readFileSync(path.join(root, 'www', 'js', f), 'utf8')).join('\n');
  vm.runInContext(`${code}\nthis.ENGINE = { parseCsvRows, detectCsvDelimiter, serializeCsv, consolidateStockRows, repairSkuSequence, skuHealthSummary, detectDuplicateSkus, formatSku, maxSkuNumber, findMergeCandidates, sortBySku };`, context);
  return context.ENGINE;
};

const numberCell = value => Number(String(value ?? '').replace(/[^0-9-]/g, '')) || 0;
const csvObjects = (engine, text) => {
  const raw = String(text).replace(/^\uFEFF/, '');
  const delimiter = engine.detectCsvDelimiter(raw);
  const records = engine.parseCsvRows(raw, delimiter).filter(row => row.some(cell => String(cell ?? '').trim() !== ''));
  if (!records.length) throw new Error('CSV kosong atau tidak terbaca.');
  const first = records[0].map(x => String(x ?? '').toLowerCase().replace(/[^a-z0-9]/g, ''));
  const known = ['sku', 'kode', 'kodebarang', 'nama', 'name', 'namabarang', 'kategori', 'category', 'merekhp', 'brandhp', 'merekpart', 'brandpart', 'merek', 'brand', 'merk', 'stok', 'stock', 'qty', 'jumlah', 'modal', 'hargabeli', 'buyprice', 'jual', 'hargajual', 'sellprice', 'menipis', 'aman', 'minqty', 'safeqty'];
  const hasHeader = first.some(x => known.includes(x));
  const rows = hasHeader ? records.slice(1) : records;
  const at = (aliases, fallback) => { const i = first.findIndex(x => aliases.includes(x)); return i >= 0 ? i : fallback; };
  const ix = hasHeader
    ? { sku: at(['sku', 'kode', 'kodebarang'], 0), name: at(['nama', 'name', 'namabarang'], 1), category: at(['kategori', 'category'], 2), brand: at(['merekhp', 'brandhp', 'merek', 'brand', 'merk'], 3), part: at(['merekpart', 'brandpart'], -1), qty: at(['stok', 'stock', 'qty', 'jumlah'], 4), low: at(['menipis', 'batasmenipis', 'minqty'], -1), safe: at(['aman', 'batasaman', 'safeqty'], -1), buy: at(['modal', 'hargabeli', 'buyprice'], 5), sell: at(['jual', 'hargajual', 'sellprice'], 6) }
    : { sku: 0, name: 1, category: 2, brand: 3, part: -1, qty: 4, low: -1, safe: -1, buy: 5, sell: 6 };
  return rows.map((cells, index) => {
    const name = String(cells[ix.name] ?? '').trim();
    if (!name) return null;
    const low = ix.low >= 0 && String(cells[ix.low] ?? '').trim() !== '' ? Math.max(0, numberCell(cells[ix.low])) : 0;
    const safe = ix.safe >= 0 && String(cells[ix.safe] ?? '').trim() !== '' ? Math.max(low + 1, numberCell(cells[ix.safe])) : low + 1;
    const brand = String(cells[ix.brand] ?? '').trim();
    return {
      id: `c${index + 1}`, sku: String(cells[ix.sku] ?? '').trim(), name,
      category: String(cells[ix.category] ?? '').trim() || 'Lainnya',
      phone_brand: brand, brand, part_brand: ix.part >= 0 ? String(cells[ix.part] ?? '').trim() : '',
      qty: numberCell(cells[ix.qty]), min_qty: low, safe_qty: safe,
      buy_price: numberCell(cells[ix.buy]), sell_price: numberCell(cells[ix.sell])
    };
  }).filter(Boolean);
};

const main = () => {
  const [input, output] = process.argv.slice(2).filter(arg => !arg.startsWith('--'));
  if (!input) {
    console.error('Pakai: node scripts/rapikan-stok-csv.mjs <stok-masuk.csv> [stok-hp-bersih.csv]');
    process.exit(1);
  }
  const engine = loadEngine();
  const source = csvObjects(engine, fs.readFileSync(input, 'utf8'));
  const before = engine.skuHealthSummary(source);
  const merged = engine.consolidateStockRows(source);
  const repaired = engine.repairSkuSequence(merged.items);
  const sorted = engine.sortBySku(repaired.items);
  repaired.items = sorted;
  const after = engine.skuHealthSummary(repaired.items);

  console.log(`Masukan      : ${input} (${source.length} baris)`);
  console.log(`SKU kembar   : ${before.duplicates.length} kode (${before.duplicateRows} baris) → setelah rapikan: ${after.duplicates.length}`);
  console.log(`Baris kembar : ${merged.merged.length} barang digabung`);
  merged.merged.forEach(entry => console.log(`  - ${entry.name}: ${entry.rows} baris → ${entry.qty} pcs @ modal ${entry.buy_price} (SKU ${entry.sku})`));
  console.log(`Nomor SKU    : ${repaired.changed} nomor diubah, kini urut SKU-001 s.d. ${engine.formatSku(after.total)}`);
  console.log(`Keluaran     : ${repaired.items.length} baris bersih`);

  if (!output) { console.log('Tidak ada file keluaran (mode laporan). Tambahkan nama file keluaran untuk menulis CSV.'); return; }
  const csv = engine.serializeCsv([HEADER, ...repaired.items.map(it => [it.sku, it.name, it.category, it.phone_brand, it.part_brand, it.qty, it.min_qty, it.safe_qty, it.buy_price, it.sell_price])], ',') + '\r\n';
  fs.writeFileSync(output, '\uFEFF' + csv, 'utf8');
  console.log(`File bersih  : ${output}`);
};

main();
