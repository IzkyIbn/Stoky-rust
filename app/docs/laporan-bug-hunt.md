# Laporan Bug Hunt — Stokynew

Dokumen ini merangkum hasil audit bug, perbaikan, dan pengoptimalan pada aplikasi stok HP (Stoky) di repo ini.

## 1. Ringkasan

- Audit menemukan **13 temuan**: 1 tinggi, 6 sedang, 6 rendah. Tidak ada temuan kritis.
- **12 temuan diperbaiki** dengan perubahan minimal (BUG-01 s.d. BUG-12), masing-masing punya uji regresi.
- **1 temuan sengaja tidak diperbaiki** (BUG-13) karena nomor versi memang ditulis ulang oleh workflow saat build.
- Setelah perbaikan dan pengoptimalan: `npm test` hijau — **137 lulus / 0 gagal** (`tests/run-tests.js`), **26 lulus / 0 gagal** (`tests/sku-utils.test.js`), plus uji release-hardening dan permissions lulus.

## 2. Daftar bug dan status perbaikan

| ID | Tingkat | Temuan (ringkas) | Bukti | Status |
|----|---------|------------------|-------|--------|
| BUG-01 | tinggi | Tombol "Isi SKU Otomatis" memanggil `smartHealthFillSku()` yang belum ada | `www/js/12-smart-stock.js` (pemanggilan ada, fungsi tidak) | diperbaiki |
| BUG-02 | sedang | Impor CSV menerima stok/harga negatif dan menyimpannya | `www/js/08-csv-import.js` `numberCell()` tanpa batas bawah | diperbaiki |
| BUG-03 | sedang | `logs`/`recentQ` dari penyimpanan bisa bukan larik → aplikasi gagal terbuka | `www/js/09-init.js` | diperbaiki |
| BUG-04 | sedang | OCR nota dan analisis AI bisa berjalan bersamaan memakai data bersama | `www/js/06-receipt-ocr.js`, `www/js/07-ai.js` | diperbaiki |
| BUG-05 | sedang | Pesan 401 Worker mengarah ke menu "Pengaturan AI" yang tidak ada, dan tidak menjelaskan cara mencocokkan token | `worker.js`, `www/worker/worker.js` | diperbaiki |
| BUG-06 | sedang | Stok lama bertipe teks ("5") dihitung sebagai teks, bukan angka | data lama pada `K_ITEMS` | diperbaiki |
| BUG-07 | sedang | Filter/pencarian merek part tidak ikut menjangkau kolom merek part | `www/js/03-inventory.js` | diperbaiki |
| BUG-08 | rendah | Konfirmasi "Ekspor CSV Bersih" salah menghitung jumlah baris hasil | `www/js/12-smart-stock.js` | diperbaiki |
| BUG-09 | rendah | Uji keystore gagal di mesin tanpa JDK sehingga seluruh rangkaian uji ikut merah | `tests/release-hardening.test.js` | diperbaiki |
| BUG-10 | rendah | Field merek pada form barang tidak dirapikan spasi sehingga merek ".." kembar | `www/js/05-export-settings.js` | diperbaiki |
| BUG-11 | rendah | Pilihan pemisah kolom CSV tidak punya efek yang terlihat pengguna | `www/js/05-export-settings.js` | diperbaiki |
| BUG-12 | rendah | Field CSV berapit kutip yang diawali spasi terbaca sebagai kolom terpisah | `www/js/csv-utils.js` | diperbaiki |
| BUG-13 | rendah | `versionCode`/`versionName` di `android/app/build.gradle` selalu tertinggal dari nomor rilis | `.github/workflows/build-apk.yml` menulis ulang nilainya tiap build | tidak diperbaiki (lihat catatan) |

### Catatan BUG-13

Workflow `Build Release APK` menulis `versionCode` dan `versionName` sendiri dari nomor run sebelum `assembleRelease`, jadi nilai di berkas Gradle hanya nilai cadangan untuk build lokal. Mengubahnya tidak memperbaiki perilaku apa pun dan justru berisiko bentrok saat merge dengan perubahan lain, jadi dibiarkan apa adanya.

## 3. Hasil pengujian setelah perbaikan

Perintah: `npm test` (menjalankan empat berkas uji berurutan).

- `tests/run-tests.js` — 137 lulus, 0 gagal
- `tests/sku-utils.test.js` — 26 lulus, 0 gagal
- `tests/release-hardening.test.js` — lulus (uji signing keystore dilewati bila JDK tidak ada; tetap wajib di CI)
- `tests/permissions.test.js` — lulus (manifest hanya meminta INTERNET)

Uji regresi baru ditambahkan untuk tiap perbaikan, termasuk penjaga agar `worker.js` di akar repo dan salinannya di `www/worker/worker.js` tidak pernah berbeda isi.

## 4. Pengoptimalan (dilakukan setelah semua perbaikan selesai)

1. `renderAll()` hanya menulis ulang kunci penyimpanan yang isinya benar-benar berubah, dan cache dianggap basi bila data dihapus dari tab lain.
2. Hasil pemetaan merek (`getItemBrands`/`getPartBrands`) disimpan per barang memakai `WeakMap` dengan tanda tangan isi, sehingga tidak menambah kolom ke data barang dan tetap ikut berubah saat nama/catatan/merek diedit.
3. Pola sorotan pencarian disusun sekali per kata kunci, bukan sekali per baris/kolom.

### Bukti sebelum/sesudah (`scripts/bench-render.js`, data contoh buatan sendiri)

| Skenario | Sebelum | Sesudah |
|----------|---------|---------|
| Penulisan penyimpanan saat 200x render tanpa perubahan data (2.000 barang) | 621 | 0 |
| Penulisan penyimpanan saat 100x render tanpa perubahan data (5.000 barang) | 324 | 0 |
| Render daftar penuh 2.000 barang (tercepat dari 9 ronde) | 22,49 ms | 18,60 ms |

Catatan: selisih waktu render untuk pencarian berkata kunci masih dalam kisaran derau antar-ronde, jadi yang bisa dipegang adalah hilangnya penulisan penyimpanan berulang dan perbaikan render daftar penuh di atas.

## 5. Verifikasi dan ketentuan

- Perubahan dikerjakan di branch kerja, bukan langsung di `main`.
- Tidak ada keystore baru; Secrets repo tidak diubah.
- Tidak ada rahasia/berkas kunci yang ikut ke repo.
- README dan dokumen di repo dipertahankan gaya penulisan biasa.

## 6. Status pengiriman

Perbaikan, uji, dan pengoptimalan sudah selesai di ruang kerja. Pengiriman ke GitHub (branch, pull request, merge ke `main`, lalu menjalankan `Build Release APK` sampai hijau) belum dijalankan pada dokumen versi ini, sehingga tautan PR/commit/run workflow belum ada di sini dan akan ditambahkan setelah pengiriman selesai.
