# Daftar Bug

Diperbarui: 23 Desember 2026

## Perbaikan B-01 sampai B-04

| ID | Tingkat | Perbaikan | Diuji |
|---|---|---|---|
| B-01 | High | Data tak terbaca disalin ke kunci terpisah dan diberi peringatan; tidak diganti data contoh. | Tes JS, browser desktop |
| B-02 | Medium | CSV tanpa kolom SKU mendapat SKU otomatis; kolom berjudul tidak lagi dipakai sebagai tebakan posisi. | Paritas JS dan Rust |
| B-03 | Low | Nama kosong/spasi ditolak. | Paritas JS dan Rust, browser desktop |
| B-04 | Low | Jual melebihi stok minta konfirmasi (di UI; inti Rust tetap membatasi ke 0). | Browser desktop |

Uji emulator Android 34 (commit `e8b9dea`): B-01 (termasuk pemilih simpan berkas), B-02, B-03, B-04, OCR nota buatan, dan geser tab lulus.
Baca nota AI: penolakan token sudah teratasi (22 Des).
Belum ada yang diuji di HP sungguhan.

## Perbaikan B-05 sampai B-07

| ID | Tingkat | Masalah |
|---|---|---|
| B-05 | High | Impor CSV: harga berdesimal (`10.500,00`) jadi 100x, `10.500,-` jadi 0. |
| B-06 | Medium | Kasir: nama yang cocok dengan beberapa barang langsung memasukkan yang pertama. |
| B-07 | Medium | Gagal menyimpan data tanpa peringatan. |

## Perbaikan B-08 dan B-09

| ID | Tingkat | Masalah |
|---|---|---|
| B-08 | Medium | Impor mode Timpa tidak mengganti Merek HP dan Merek Part. |
| B-09 | High | Impor mode Timpa dengan berkas tanpa kolom harga menghapus Modal dan Jual menjadi 0. |

## Temuan pengguna

| ID | Tingkat | Masalah | Perbaikan (commit `b0a0494`) |
|---|---|---|---|
| U-01 | Medium | Beberapa merek salah baca di mode OCR. | Koreksi merek otomatis. Contoh salah baca dari HP belum diterima. |
| U-02 | Low | Geser antar tab tidak halus. | Konten mengikuti jari, animasi masuk baru. |
| U-03 | Medium | Baca nota AI ditolak: token. | Token diterima pada CI. Fallback Workers AI berhasil di emulator. Pemeriksaan merek dapat gagal saat kuota Gemini habis. |

## Perbaikan B-10 sampai B-12 (issue #40)

| ID | Tingkat | Masalah | Diuji |
|---|---|---|---|
| B-10 | High | OCR mengubah tipe `A5S` menjadi `A55`. | Paritas JS dan Rust |
| B-11 | Medium | Harga yang menempel pada tulisan (`5G/120.000`) tidak terbaca. | Paritas JS dan Rust |
| B-12 | Medium | Baris di tepi foto bertumpuk terbaca dua kali. Dibuang hanya bila angka nota membuktikan. | Paritas JS dan Rust |

Belum: salah baca huruf pada tipe (misalnya `V11`, `N17`) tetap harus dicek pengguna.

## Belum dipastikan

| ID | Masalah |
|---|---|
| C-01 | Lengkungan gelap menimpa judul di layar Home pada potret emulator (terlihat lagi 22 Des, commit 40b5626). Perlu dibandingkan dengan Stoky asli di HP. Diperbaiki di `dc8a5b4` (cincin hias dihapus); tidak terlihat lagi di emulator, belum dicek di HP. |

## Terbuka: proyek migrasi

| ID | Masalah |
|---|---|
| M-01 | Pemeriksaan merek/tipe nota AI dapat tidak tersedia bila kuota Gemini 429; Workers AI fallback masih mengembalikan barang/harga dan UI memberi peringatan. Hasil emulator 23 Des: 3 baris, qty 4, total Rp393.000. |
| M-02 | Urutan daftar barang kembar untuk nama ber-huruf non-Latin bisa berbeda dari JavaScript (hanya urutan tampil). |
| M-04 | Resolved | APK debug memakai keystore persisten GitHub Actions Cache (`stoky-debug-keystore-v1`); run #51134885854 dan #51137303580 sama-sama cache hit dengan fingerprint `0b8e41aa080b1722193006df05324c1b22088c012474dc49e7332542c30815d6`. Build/emulator lulus. PR #29. |
| M-05 | Uji perangkat fisik tidak dilakukan. Pemilik menerima emulator Android 34 sebagai pengganti pada 23 Des 2026; variasi OEM/kamera/performa fisik tidak tercakup. |

## Sudah diperbaiki

| Masalah | Keterangan |
|---|---|
| M-03: `backend-py` belum mengikuti Worker banyak API key | Selesai di PR #12 |
| Rust gagal mengenali merek di teks berhuruf seperti "é" | Batas kata regex disamakan dengan JavaScript |
| Filter 5.000 barang lambat | Hasil pengenalan merek disimpan |
| Isi SKU massal lambat pada data besar | Nomor terakhir dihitung sekali |
| Pemeriksaan data uji di CI tidak bisa gagal | Perintah cadangan yang menutupi kegagalan dihapus |
| Warning Node 20 di CI | Action dinaikkan ke versi terbaru |

## Temuan uji acak (branch `uji/tahap-7`)

| ID | Tingkat | Masalah | Keadaan |
|---|---|---|---|
| T7-01 | Low | Pemangkasan spasi Rust beda dari JavaScript (U+FEFF, U+0085): SKU, pindai, riwayat, simpan. | Diperbaiki |
| T7-02 | Low | `add` di kasir menambah jumlah walau barangnya sudah tidak ada. | Diperbaiki |
| T7-03 | Low | Angka `0x..`, `0b..`, `0o..`, `Infinity` dibaca beda dari `Number()`. | Diperbaiki |
| T7-04 | Informational | Nota AI: regex `\s` menganggap U+0085 spasi, JavaScript tidak. | Resolved — PR #31 merged; tes paritas 20/20 lulus. |
| T7-05 | Informational | Simpan barang dengan teks "Infinity": Rust menulis 0, JavaScript menyimpan Infinity (menjadi null). | Resolved — PR #31 merged; tes paritas 20/20 lulus. |

## Keamanan

Tinjau visibilitas repo dan ganti nilai token AI setelah pengujian.

Token GitHub yang dipakai selama pengerjaan pernah dibagikan lewat chat. Cabut (revoke) setelah pekerjaan selesai.

## Temuan uji OCR di emulator (dipulihkan dari branch migrasi)

| ID | Tingkat | Masalah | Keadaan |
|---|---|---|---|
| U-04 | Medium | Mode OCR salah baca tipe HP, mis. A5S→A55, A16S→A165, A56→AS6. | Terbuka. Cek manual atau pakai baca nota AI. |
| U-05 | Medium | "Kuantitas cocok" bisa menipu bila barang tergabung dan barang dobel saling menutupi. | Penyebab gabung (`FLEXI`) diperbaiki; pemeriksaan belum diubah. |
| U-06 | Low | Gambar nota yang tumpang tindih menghasilkan baris dobel. | Aplikasi memberi peringatan; hapus manual. |
