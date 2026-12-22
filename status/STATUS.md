# Status Pengerjaan

Diperbarui: 22 Desember 2026
Branch kerja: `fix/bug-b01-b04` (turunan `migrasi/sinkron-v1.6.20.1`) (`main` belum diubah, belum ada rilis)
Sumber acuan: Stoky v1.6.20.1
Status keseluruhan: **BELUM LULUS FINAL**

## BACA DULU (untuk semua pekerja / sesi lain)

**Posisi per 22 Des 2026 18.05 WITA:** branch kerja `fix/bug-b01-b04`. PR #15 sudah digabung. Tidak ada PR terbuka; issue terbuka hanya #1.

Sebelum mulai:
1. `git fetch`, lalu mulai dari `origin/fix/bug-b01-b04` terbaru. Jangan mulai dari `main` atau `migrasi/sinkron-v1.6.20.1` (sudah tertinggal).
2. Baca berkas ini, `BUG.md`, serta issue dan PR yang terbuka.
3. **Ambil tugas dengan membuat issue** (atau komentar "dikerjakan" di issue yang ada) sebelum menulis kode. Jangan kerjakan tugas yang sudah diambil.
4. Satu tugas satu branch, lalu PR ke `fix/bug-b01-b04`. Jangan push paksa.

Aturan:
- Push ke branch dulu. `main` dan rilis hanya setelah lulus final.
- Gabungkan PR setelah CI hijau, lalu tutup issue-nya secara manual (tidak tertutup otomatis karena basisnya bukan `main`).
- Perbarui `STATUS.md` dan `BUG.md` setiap selesai.
- Tampilan harus sama persis dengan Stoky asli.
- Jika mengubah berkas di `app/www/js` yang ada salinannya di `parity/legacy-js`, salin juga ke sana (CI memeriksanya).
- Jangan tulis token atau kunci di repo, issue, atau PR.

Tugas yang **belum diambil** (masih JavaScript di APK):
- Ringkasan Kesehatan Data, gabung satu kelompok, CSV bersih (`core-rs/src/health.rs`)
- Pencarian/filter dan dasbor (`core-rs/src/catalog.rs`)
- Verifikasi tipe HP dan koreksi merek OCR (`core-rs/src/verify.rs`)
- Penajaman foto (`core-rs/src/enhance.rs`)

Menunggu pemilik repo: issue #1 (samakan `APP_TOKEN` di Cloudflare) dan uji APK di HP.

## Sedang dikerjakan: Tahap 8 (sambungkan UI asli ke Rust)

| Bagian | Keadaan |
|---|---|
| Transaksi, simpan/hapus barang, kasir | Memakai Rust di APK |
| Impor CSV, restore, ekspor, olah nota OCR/AI, saran sparepart | Memakai Rust di APK |
| Perbaikan Kesehatan Data (gabung semua, rapikan SKU, SKU kembar) | Memakai Rust di APK (PR #15, issue #14 ditutup; CI lulus) |
| Ringkasan Kesehatan Data, gabung satu kelompok, CSV bersih | Masih JavaScript |
| Pencarian/filter, dasbor, verifikasi tipe HP, koreksi merek OCR, penajaman foto | Masih JavaScript |

JavaScript tetap menjadi cadangan di semua bagian. Satu-satunya issue lama yang terbuka: #1 (token Worker, perlu akses Cloudflare).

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
| 8 | Sambungkan UI asli ke Rust, uji, rilis | Sebagian: transaksi, simpan/hapus barang, impor, restore, ekspor, olah nota OCR/AI, dan saran sparepart memakai Rust di APK (JavaScript sebagai cadangan); sisanya lihat Kemajuan terbaru; belum rilis | `app/www/js/` |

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

- "Selesai" pada tabel tahapan berarti modul ada di Rust dan hasilnya sama dengan JavaScript asli pada data uji.
- APK uji (folder `app/`) memakai UI asli Stoky, ID `com.stoky.kyy.uji`. Unduh dari artefak `stoky-uji-apk` di GitHub Actions.
- `android-kotlin/` tidak lagi dibangun. `core-py/` dibekukan. Cloudflare Worker tetap JavaScript.

## Uji acak transaksi, SKU, nota AI (branch `uji/tahap-7`)

- Diperbaiki di Rust: T7-01 pemangkasan spasi beda pada U+FEFF/U+0085; T7-02 keranjang menambah qty untuk barang yang sudah tidak ada; T7-03 angka `0x..`/`0b..` pada form.
- Terbuka (Low): T7-04 `\s` pada regex nama nota AI memperlakukan U+0085 beda dari JavaScript.
- Dikecualikan dari uji: U+0085, teks "Infinity" di form, SKU bernomor sangat besar (inti membatasi 10^12), checkout keranjang kosong. Transaksi diuji dengan data yang sudah dirapikan saat dimuat.

## Langkah berikutnya

1. Uji APK di HP: OCR dengan nota asli, baca nota AI, geser tab.
2. Selesaikan sisa tahap 8.
3. Masuk `main` dan rilis hanya setelah lulus final.
