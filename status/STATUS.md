# Status Pengerjaan

Diperbarui: 23 Desember 2026
Branch kerja: `fix/appid-com-stoky-r` (turunan `main` setelah PR #36); PR perubahan ID aplikasi menunggu CI.
Sumber acuan: Stoky v1.6.20.1
Status keseluruhan: **PERUBAHAN ID APLIKASI MENUNGGU CI/PR; draft 1.7.0 memakai ID lama dan tidak boleh dipublikasikan**

## BACA DULU (untuk semua pekerja / sesi lain)

**Posisi per 23 Des 2026:** PR #36 sudah merged ke `main` (`ed2a1cf`) dan tag `rilis-1.7.0` menghasilkan draft yang signed APK-nya lulus smoke test. Pemilik menerima Android emulator 34 sebagai cakupan final; Test Lab fisik opsional. Pemilik kemudian meminta package Android berubah ke `com.stoky.r`; draft 1.7.0 memakai ID lama `com.stoky.kyy` dan harus tetap draft. PR baru akan mengubah application ID, verifikasi APK, smoke test, dan instruksi migrasi; setelah merged, tag `rilis-1.7.1` akan membuat draft yang benar. PR #31/#33 juga sudah merged, CI release sebelumnya hijau, dan key fingerprint tetap `0b8e41aa080b1722193006df05324c1b22088c012474dc49e7332542c30815d6`.

Sebelum mulai:
1. `git fetch`, lalu mulai dari `origin/main` terbaru. Jangan mulai dari branch kerja rilis lama atau `migrasi/sinkron-v1.6.20.1`.
2. Baca berkas ini, `BUG.md`, serta issue dan PR yang terbuka.
3. **Ambil tugas dengan membuat issue** (atau komentar "dikerjakan" di issue yang ada) sebelum menulis kode. Jangan kerjakan tugas yang sudah diambil.
4. Satu tugas satu branch, lalu PR ke `main`. Jangan push paksa.

Aturan:
- Push ke branch dulu. `main` dan rilis hanya setelah lulus final.
- Gabungkan PR setelah CI hijau, lalu tutup issue-nya secara manual (tidak tertutup otomatis karena basisnya bukan `main`).
- Perbarui `STATUS.md` dan `BUG.md` setiap selesai.
- Tampilan mengikuti Stoky asli, kecuali perubahan yang diminta pemilik (`modern.css`, `12b-motion.js`).
- Jika mengubah berkas di `app/www/js` yang ada salinannya di `parity/legacy-js`, salin juga ke sana (CI memeriksanya).
- Jangan tulis token atau kunci di repo, issue, atau PR.

## Yang masih menghalangi FINAL

| No | Hal | Siapa |
|---|---|---|
| 1 | Uji perangkat fisik dilepas oleh pemilik; emulator Android 34 diterima sebagai cakupan cukup. CI menguji Backup/Restore fixture, OCR nota, kasir, swipe, dan buka APK release. | Diterima pemilik 23 Des 2026 |
| 2 | Pembacaan AI pada emulator selesai: 3 baris, kuantitas 4, total Rp393.000 via Workers AI fallback. Gemini HTTP 429 membuat pemeriksaan merek/tipe tidak tersedia; aplikasi menampilkan peringatan. | Diterima sebagai batas layanan; dicatat di issue #30 |
| 3 | Package baru `com.stoky.r` dan kunci release berbeda dari Stoky lama. Android memasangnya sebagai aplikasi terpisah; pindah data perlu Backup JSON → uninstall → install → restore. | Catatan rilis diperbarui |
| 4 | Tampilan modern diminta pemilik dan emulator Android 34 lulus tes UI/swipe. Variasi OEM/fisik tidak tercakup. | Diterima pemilik 23 Des 2026 |
| 5 | Draft `rilis-1.7.0` dan APK bertanda tangan sudah lulus, tetapi memakai ID lama `com.stoky.kyy`. Setelah PR perubahan ID hijau, buat draft baru `rilis-1.7.1` dengan `com.stoky.r`. | Dalam pengerjaan |

Sengaja tetap JavaScript: penajaman foto (data piksel besar lewat jembatan WebView), ML Kit, kamera, panggilan Worker. T7-04 dan T7-05 sudah resolved di PR #31; merge selesai.

## Tahap 8: penyambungan UI ke Rust (SELESAI)

Transaksi, impor, restore, ekspor, olah nota OCR/AI, saran sparepart, Kesehatan Data (#14, #16), filter (sampai 3.000 barang), pilihan merek, rencana top-up dasbor, verifikasi tipe HP, dan koreksi merek OCR memakai Rust, dengan JavaScript sebagai cadangan. Grafik kategori dasbor masih dihitung JavaScript.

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
| 7 | Audit paritas seluruh inti | Selesai; T7-04/T7-05 resolved di PR #31: transaksi, SKU, nota AI diuji acak lewat `parity/fuzz.js`; modul lain diuji sebelumnya | `parity/` |
| 8 | Sambungkan UI asli ke Rust, uji, rilis | Penyambungan selesai; uji HP dan rilis belum | `app/www/js/` |

## Uji acak transaksi, SKU, nota AI (branch `uji/tahap-7`)

- Alat: `parity/fuzz.js` + `core-rs/tests/fuzz.rs`. 8 benih, sekitar 70.400 kasus, tanpa beda.
- PR #31 menambahkan regresi untuk U+0085 dan Infinity, serta memasukkan keduanya ke input parity fuzz. Data barang tetap dipakai dalam bentuk setelah dimuat aplikasi.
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

## Ikon modern dan uji HP asli (#24)

- Ikon antarmuka memakai Lucide 0.468.0 (ISC); logo header dan ikon launcher baru.
- Uji di HP asli: isi secret `FIREBASE_SA` (JSON service account proyek Firebase; aktifkan Cloud Testing API dan Cloud Tool Results API), lalu push commit berpesan `[hp]`. Belum pernah dijalankan.

## Baca nota AI di emulator (PR #25)

- Berhasil lewat model cadangan Workers AI (llama 3.2 vision): 3 baris, total cocok. Gemini menolak dengan HTTP 429 (kuota gratis habis), sehingga pemeriksaan merek/tipe gagal.

## Hasil pemeriksaan terakhir

- Tes paritas Rust: 20/20 (komputer dan emulator Android; termasuk U+0085 dan Infinity).
- Tes JavaScript aplikasi: lulus.
- CI pascamerge #51134885854 dan #51137303580: seluruh job lulus; APK debug/emulator dan release-check sukses. Keystore cache hit; fingerprint debug `0b8e41aa080b1722193006df05324c1b22088c012474dc49e7332542c30815d6`.
- HP sungguhan: **belum diuji**.
- Pemilik menerima emulator Android 34 sebagai uji final yang memadai (23 Des 2026). Run #51224012403 lulus seluruh job selain `hp-asli`, yang gagal saat mengunggah ke bucket Test Lab karena izin service account. Job ini opsional; tes emulator dan `android-release-check` lulus.
- Hasil AI emulator dari `ci-screenshots/hasil-ai.txt`: Workers AI fallback menghasilkan 3 baris, kuantitas 4, jumlah Rp393.000. Gemini HTTP 429 membuat pemeriksaan merek/tipe gagal dan UI menyuruh memeriksa baris dengan foto.

## Hal yang perlu diketahui

- "Selesai" pada tabel tahapan berarti modul ada di Rust dan hasilnya sama dengan JavaScript asli pada data uji.
- APK uji (folder `app/`) memakai UI asli Stoky, ID `com.stoky.r.uji`. Unduh dari artefak `stoky-uji-apk` di GitHub Actions.
- `android-kotlin/` tidak lagi dibangun. `core-py/` dibekukan. Cloudflare Worker tetap JavaScript.

## Uji acak transaksi, SKU, nota AI (branch `uji/tahap-7`)

- Diperbaiki di Rust: T7-01 pemangkasan spasi beda pada U+FEFF/U+0085; T7-02 keranjang menambah qty untuk barang yang sudah tidak ada; T7-03 angka `0x..`/`0b..` pada form.
- T7-04/T7-05 resolved di PR #31; post-merge CI #51134885854 lulus.
- U+0085 dan Infinity kini dicakup oleh regresi dan input parity fuzz di PR #31. Pengecualian tersisa: SKU bernomor sangat besar (inti membatasi 10^12), checkout keranjang kosong. Transaksi diuji dengan data yang sudah dirapikan saat dimuat.

## Langkah berikutnya

Lihat "Yang masih menghalangi FINAL". `main` dan rilis hanya setelah lulus final.
