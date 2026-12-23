# Kebijakan SKU & Data Stok

Dokumen ini menjelaskan aturan penomoran SKU, deteksi data kembar, dan cara menghasilkan CSV stok bersih.
Semua logika di dokumen ini hidup di `www/js/sku-utils.js` dan diuji oleh `tests/sku-utils.test.js`.

## 1. Penomoran SKU lanjut, tidak pernah reset

Masalah lama: file nota baru selalu mulai dari `SKU-001`, padahal stok sudah sampai `SKU-045`. Akibatnya muncul
33 kode kembar (`SKU-001` s.d. `SKU-035`) walau nama dan jumlah barangnya tidak tertukar.

Aturan sekarang:

- Nomor baru selalu **lanjut dari nomor SKU tertinggi** yang ada di Stok (`maxSkuNumber()`), jadi stok terakhir
  `SKU-045` membuat nota berikutnya memakai `SKU-046`, `SKU-047`, dan seterusnya.
- Satu impor memakai **satu alokator** (`makeSkuAllocator()`), sehingga nomor tidak mungkin berulang di dalam
  batch yang sama walau diproses baris demi baris.
- Kode sementara hasil OCR/AI (`OCR-…`, `AI-…`, `NOTA-…`, `CSV-…`, `FOTO-…`) dianggap pratinjau dan **selalu
  diganti** nomor seri saat data disimpan (`resolveImportedSku()`).
- SKU yang benar-benar tertulis di berkas impor **dipertahankan** bila belum dipakai. Bila sudah dipakai barang
  lain, nomor dialihkan otomatis ke nomor lanjutan dan jumlah pengalihan dilaporkan setelah impor.
- Hanya kode berpola `SKU-<angka>` yang dipakai sebagai patokan seri. Kode lain (mis. `LCD-1`) tidak menggeser
  penomoran, tetapi urutan tabel tetap mengikuti angka di belakang kode.

## 2. Peringatan pratinjau impor

Panel pratinjau impor nota/CSV menampilkan blok **Penomoran SKU** sebelum tombol simpan ditekan:

- berapa baris yang akan memakai nomor lanjutan (mis. mulai `SKU-046`),
- SKU kembar di dalam berkas impor (hanya baris pertama yang dipertahankan),
- SKU yang bentrok dengan stok yang sudah ada (nomor akan digeser otomatis).

### 1a. Nomor pada dialog Tambah/Edit Barang

Dialog Tambah Barang dan Edit memakai `nextSkuFrom(others)` di `www/js/sku-utils.js`: nomor yang disarankan adalah
**nomor bebas berikutnya** di luar daftar `others` (nomor tertinggi + 1, atau celah bebas bila ada nomor kosong).
Sebelumnya perhitungan ini terkena `formatSku()` dobel sehingga selalu menghasilkan `SKU-001` dan melahirkan kode
kembar baru. Karena generator kini sadar daftar nomor yang sudah terpakai:

- barang baru tidak lagi mendapat nomor yang sudah dipakai,
- barang lama yang sudah kembar tetap **bisa dibuka dan diedit** (dialog memakai nomor bebas, bukan menolak),
- saran pada `Rapikan SKU` juga memakai nomor bebas, jadi tidak menawarkan nomor yang masih terpakai.

## 3. Deteksi masalah di Dashboard

Panel **Kesehatan Data** (`#smartStockHealth`) menampilkan:

| Sinyal | Arti | Aksi |
| --- | --- | --- |
| SKU kembar | kode yang dipakai lebih dari satu barang | `Rapikan SKU` → urut ulang `SKU-001` s.d. `SKU-N` |
| Barang tanpa SKU | baris stok tanpa kode | `Isi SKU Otomatis` → nomor lanjutan, tidak menyentuh nomor lain |
| Baris kembar | nama + model sama (mis. Fleksibel Vivo Y91, Redmi 10) | `Gabungkan` per barang atau semua sekaligus |
| CSV bersih | unduh data bersih sesuai template | `Ekspor CSV Bersih` |

`Rapikan SKU` memakai `repairSkuSequence()`: nomor lama yang masih unik tetap, hanya kode kembar/kosong yang
digeser, dan hasil akhirnya selalu urut tanpa kembar. `repairDuplicateSkus()` melakukan hal yang sama tetapi selalu
melanjutkan dari nomor tertinggi (nomor lama tidak diturunkan).

## 4. Penggabungan baris kembar

`findMergeCandidates()` menyarankan penggabungan bila **nama yang dinormalkan sama** dan **merek tidak bentrok**.
`mergeStockRows()` lalu:

- **stok** = jumlah seluruh baris,
- **modal/jual** = rata-rata berbobot stok dari baris yang nilainya > 0. Modal `0` diperlakukan sebagai
  "belum tercatat" (bukan gratis) supaya tidak menurunkan modal barang yang sudah tercatat; bila semua baris `0`,
  hasilnya `0`.
- **menipis ≤ / aman ≥** = nilai paling konservatif (menipis terkecil, aman terbesar),
- **SKU** = nomor terkecil yang dipertahankan, kolom `merged_from` mencatat asal kodenya,
- kolom catatan gabungan berisi ringkasan baris yang disatukan.

## 5. CSV bersih

Di dalam aplikasi: tombol **Ekspor CSV Bersih** pada panel Kesehatan Data menulis `stok-hp-bersih.csv` dengan
header template v1 (`SKU, Nama, Kategori, Merek HP, Merek Part, Stok, Menipis ≤, Aman ≥, Modal, Jual`).

Di komputer (tanpa aplikasi):

```bash
node scripts/rapikan-stok-csv.mjs stok-masuk.csv stok-hp-bersih.csv
node scripts/rapikan-stok-csv.mjs stok-masuk.csv      # hanya laporan, tanpa menulis file
```

Skrip memakai fungsi yang sama dengan aplikasi (`www/js/sku-utils.js`) sehingga hasilnya konsisten, dan
melaporkan: jumlah baris masukan, SKU kembar sebelum/sesudah, barang yang digabung beserta stok & modal hasil
konsolidasi, serta jumlah baris keluaran.

## 6. Berkas contoh

`docs/contoh/stok-masuk-contoh.csv` adalah data **contoh** (bukan data toko) yang meniru kasus lapangan: stok lama
sampai `SKU-045`, 33 baris nota baru yang mengulang `SKU-001` s.d. `SKU-033`, dan baris kembar Fleksibel Vivo Y91
serta Fleksibel Redmi 10 dengan modal `0` dan modal baru. Hasil olahannya ada di
`docs/contoh/stok-hp-bersih-contoh.csv` dan bisa dibuat ulang dengan:

```bash
node scripts/rapikan-stok-csv.mjs docs/contoh/stok-masuk-contoh.csv docs/contoh/stok-hp-bersih-contoh.csv
```

Catatan pada contoh: pasangan `Fleksibel Redmi 10` yang satu bertanda merek `Redmi` dan satu `Xiaomi` **tidak**
digabung karena mereknya bentrok; baris kembar hanya digabung bila nama **dan** merek konsisten.
