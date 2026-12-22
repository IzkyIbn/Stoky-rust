# Status Pengerjaan

Diperbarui: 22 Desember 2026
Branch kerja: `fix/bug-b01-b04` (turunan `migrasi/sinkron-v1.6.20.1`) (`main` belum diubah, belum ada rilis)
Sumber acuan: Stoky v1.6.20.1
Status keseluruhan: **BELUM LULUS FINAL**

## Tahap 8 bagian 3 (branch `fitur/ekspor-rust`, commit `d731693`, belum digabung)

- Isi CSV stok dan backup JSON di APK disusun inti Rust, dengan JavaScript sebagai cadangan.
- CI dan emulator Android 34 lulus, termasuk `rustExportMatchesJs` dan `exportFallsBackForBrokenText`.
- Tombol simpan sampai berkas tertulis belum diuji otomatis.

## Kemajuan terbaru

- PR #4 (ekspor lewat Rust) dan #6 (B-05..B-07) sudah digabung ke `fix/bug-b01-b04`. `main` belum diubah.
- Berikutnya: B-08, B-09 (`fix/bug-b08-b09`), lalu lanjut cari bug di restore dan sisa tahap 8 (issue #2).
- Baca nota AI dilewati dulu (issue #1).
- Penggabungan impor dan olah nota OCR lewat Rust: branch `fitur/gabung-impor-rust`.
- Baca CSV impor dan restore backup lewat Rust: branch `fitur/impor-restore-rust`. Gabung hasil impor ke stok masih JavaScript (`import.rs` belum menangani `stock_match_id`).

## Tahapan inti (UI menunggu inti selesai)

| Tahap | Isi | Status | Berkas |
|---|---|---|---|
| 0 | Samakan modul awal dengan v1.6.20.1, penomoran SKU, impor CSV | Selesai | `core-rs/src/{sku,import}.rs` |
| 1 | Merek, pencarian/filter, dasbor | Selesai | `core-rs/src/catalog.rs` |
| 2 | SKU lanjutan, Kesehatan Data | Selesai | `core-rs/src/health.rs` |
| 3 | Transaksi, riwayat, data lama | Selesai | `core-rs/src/tx.rs` |
| 4 | Buat backup dan ekspor CSV | Selesai | `core-rs/src/export.rs` |
| 5 | Sisa logika nota dan penajaman foto | Selesai | `core-rs/src/{enhance,verify,ocr}.rs` |
| 6 | Saran sparepart | Selesai | `core-rs/src/suggest.rs` |
| 7 | Audit paritas seluruh inti | Selesai dengan catatan (T7-04 terbuka): transaksi, SKU, nota AI diuji acak lewat `parity/fuzz.js` di `uji/tahap-7`; modul lain diuji sebelumnya | `parity/` |
| 8 | Sambungkan UI asli ke Rust, uji, rilis | Sebagian: tombol +/-, checkout kasir, simpan dan hapus barang memakai Rust di APK (JavaScript sebagai cadangan; validasi form tetap JavaScript); impor, ekspor, nota belum; belum rilis | `app/www/js/` |

## Uji acak transaksi, SKU, nota AI (branch `uji/tahap-7`)

- Alat: `parity/fuzz.js` + `core-rs/tests/fuzz.rs`. 8 benih, sekitar 70.400 kasus, tanpa beda.
- Dikecualikan dari uji: T7-04 dan T7-05 (lihat BUG.md). Data barang dipakai dalam bentuk setelah dimuat aplikasi.
- Tahap 7 untuk tiga bagian ini selesai; sudah digabung ke branch kerja.

## Perubahan di aplikasi uji (JavaScript, commit `b0a0494`)

- Mode OCR membetulkan salah baca merek (`fixOcrBrands`) dan menandai barisnya.
- Geser antar tab mengikuti jari, dengan animasi masuk baru.

## Tampilan baru (commit `dc8a5b4`, branch `fix/bug-b01-b04`, belum dirilis)

- Kartu nilai aset jadi fokus Home (kilau saat dibuka); angka stok menghitung naik.
- Penanda tab meluncur, tombol mengecil saat ditekan, dialog naik dari bawah, batang stok bergerak.
- Berkas: `app/www/css/modern.css`, `app/www/js/12b-motion.js`.
- CI termasuk emulator Android 34 lulus. Animasi belum dinilai di HP.
- Di layar sempit, filter "Habis" turun ke baris sendiri.
- Baca nota AI masih gagal di emulator: token Worker belum cocok (U-03/M-01).
- Uji acak tambahan: 96 putaran tanpa beda (transaksi, SKU, nota AI belum).

## Hasil pemeriksaan terakhir

- Tes paritas Rust: 19/19 (komputer dan emulator Android).
- Tes JavaScript aplikasi: lulus.
- CI commit `dc8a5b4`: lulus.
- HP sungguhan: **belum diuji**.

## Hal yang perlu diketahui

- "Selesai" berarti modul ada di Rust dan hasilnya sama dengan JavaScript asli pada data uji.
  Aplikasi **belum memakainya**: di APK uji yang dihitung Rust baru penomoran SKU, tombol +/-, dan checkout kasir.
- Modul tahap 4–6 belum disambungkan ke JNI/UI. Isi backup dari Rust sama, urutan kunci JSON-nya abjad.
- Skala gambar, JPEG, ML Kit, dan panggilan Worker tetap di sisi aplikasi.
- `fixOcrBrands` sudah diport ke Rust (belum disambungkan ke JNI/UI).
- APK uji (folder `app/`) memakai UI asli Stoky, ID `com.stoky.kyy.uji`. Unduh dari artefak `stoky-uji-apk` di GitHub Actions.
- `android-kotlin/` (UI Compose) tidak lagi dibangun. `core-py/` dibekukan. Cloudflare Worker tetap JavaScript.

## Uji acak transaksi, SKU, nota AI (branch `uji/tahap-7`)

- Diperbaiki di Rust: T7-01 pemangkasan spasi beda pada U+FEFF/U+0085; T7-02 keranjang menambah qty untuk barang yang sudah tidak ada; T7-03 angka `0x..`/`0b..` pada form.
- Terbuka (Low): T7-04 `\s` pada regex nama nota AI memperlakukan U+0085 beda dari JavaScript.
- Dikecualikan dari uji: U+0085, teks "Infinity" di form, SKU bernomor sangat besar (inti membatasi 10^12), checkout keranjang kosong. Transaksi diuji dengan data yang sudah dirapikan saat dimuat.

## Langkah berikutnya

1. Uji APK di HP: OCR dengan nota asli, baca nota AI, geser tab.
2. Tahap 7, lalu tahap 8.
3. Masuk `main` dan rilis hanya setelah lulus final.
