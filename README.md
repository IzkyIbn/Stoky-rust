<div align="center">

# STOKY

**Smart Stock & Service Assistant untuk Teknisi & Toko Sparepart HP**

Aplikasi Android native (*offline-first*, **tanpa login**) dengan antarmuka **Cyber Obsidian**, manajemen inventaris berbasis folder, kasir (POS), pelacak servis HP, pemindai nota OCR, dan **Smart Phone Scanner**.

[![Android Native](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-4F6EFF?style=flat-square&logo=android&logoColor=white)](android-kotlin/)
[![Database](https://img.shields.io/badge/Room-SQLite%20v4-7C3AED?style=flat-square)](android-kotlin/app/schemas/)
[![Versi](https://img.shields.io/badge/Versi-2.1.0-22C55E?style=flat-square)](#build--pengujian)
[![Mode](https://img.shields.io/badge/Mode-Offline--First%20%2F%20Tanpa%20Login-06B6D4?style=flat-square)](#keamanan--privasi)

</div>

---

## Tentang Aplikasi

**STOKY** dirancang khusus untuk **toko sparepart dan teknisi servis HP** agar seluruh alur kerja—mulai dari cek stok komponen, pencocokan model HP pelanggan, transaksi kasir, pemesanan supplier & kargo, hingga pelacakan progres servis—berjalan cepat, rapi, dan akurat dalam satu aplikasi tanpa perlu membuat akun atau login.

Seluruh data bisnis disimpan lokal di perangkat menggunakan **Room (SQLite)** dengan transaksi atomik dan jurnal audit lengkap.

---

## Fitur Utama

### 1. Beranda Cerdas (`Beranda`)
- Sapaan kerja cepat tanpa login dengan ringkasan **Omzet Hari Ini** + *mini bar sparkline* 7 hari nyata.
- Kartu **Laba Bersih** dan **Utang Supplier** yang terhitung otomatis dari jurnal transaksi.
- Pintasan cepat: **Scan HP**, **Pindai Nota OCR**, **Saran Part**, dan **Stok Kritis**.
- Grafik donat animasi **Distribusi Kesehatan Stok** (`Aman`, `Pantau`, `Habis`) dan daftar **Aktivitas Terbaru**.

### 2. Inventaris Folder & Komponen (`Inventaris`)
- Tampilan awal berbasis **folder kategori berwarna** (`LCD`, `Baterai`, `Fleksibel`, `Casing`, `Backdoor`, `Aksesoris`, dll.) dengan jumlah item & total pcs.
- Tap folder untuk membuka daftar komponen lengkap dengan **filter merek HP dinamis**, sortir, dan tombol bulat **`+`** ke Kasir.
- Mendukung SKU otomatis/manual, barcode, kualitas, harga modal & jual, ambang `menipis`/`aman`, lokasi rak, supplier, data kompatibilitas model/kode/varian, arsip/pulihkan produk, serta riwayat stok & harga per barang.

### 3. Kasir / POS (`Kasir`)
- Mode ganda **Keluar / Jual** dan **Masuk / Restock**.
- Stepper jumlah `− 1 +`, diskon per item, diskon transaksi, pajak, metode pembayaran (`Tunai`, `Transfer`, `QRIS`, `Campuran`), uang diterima & kembalian otomatis.
- Transaksi atomik yang menolak stok minus dan mendukung **pembatalan penjualan (void)** satu kali yang memulihkan stok secara otomatis.

### 4. Servis HP (`Servis`)
- Tab khusus teknisi untuk mencatat keluhan, estimasi biaya, biaya jasa, garansi, status bayar, dan kondisi fisik perangkat.
- **Progress stepper 3 tahap** (`Diterima → Proses → Selesai`) dengan warna status yang jelas.
- Pemakaian sparepart langsung mengurangi stok dan tercatat pada jurnal servis secara atomik.

### 5. Smart Phone Scanner (`Scan HP`)
- Viewfinder kamera (**CameraX**) dengan tombol **flash/torch**, pilihan foto galeri, atau input manual.
- Mengenali merek & kode model fisik di bagian belakang HP secara lokal menggunakan **ML Kit Text Recognition** (file sementara otomatis dihapus).
- Mencocokkan hasil ke **katalog sparepart lokal** (`sparepart-catalog.json`) dengan skor **Match nyata** dan ke database stok STOKY dengan status eksplisit:
  - **TERSEDIA** *(stok > 0 unit)*
  - **TIDAK TERSEDIA** *(terdaftar, stok 0 unit)*
  - **BELUM TERDAFTAR** *(belum ada komponen di database stok)*
- Mendukung tombol **`+ Kasir`** langsung dan pencarian info spesifikasi online melalui tautan **HTTPS** opsional tanpa mengirim data stok/pribadi.

### 6. Laporan & Ekspor (`Laporan`)
- Tab **Penjualan | Stok | Servis** (+ laporan lengkap Pembelian, Retur, Opname, Supplier, Keuangan, Biaya Operasional, Laba Kotor, Barang Rusak).
- Grafik garis *bezier* halus untuk rentang **`7D` / `30D` / `90D` / `1Y`** (atau rentang tanggal manual) berbasis data nyata.
- Ekspor ke **PDF**, **XLSX**, dan **CSV** serta berbagi langsung melalui **Android Sharesheet** (`FileProvider`).

### 7. Lainnya, Operasional & Pengaturan (`Lainnya`)
- **Operasional:** manajemen Supplier, Kargo (resi/kurir/ETA/status `Bermasalah`), Pembelian multi-item & pelunasan bertahap, Retur karantina, Opname stok fisik, Kategori, Pelanggan & Teknisi, serta Biaya Operasional.
- **Pindai Nota OCR:** pembacaan nota lokal (ML Kit) dengan koreksi otomatis OCR (`A5S`, `ASS→A55`, `CSS→C55`, harga menempel `/`, peringatan baris duplikat) serta opsi **AI daring** dengan persetujuan eksplisit per pengiriman.
- **Color Studio & Glass Lab:** default **Cyber Obsidian (`#070A16`)** dengan aksen **Cyber Blue (`#4F6EFF`)**; tersedia mode Terang/Gelap/Sistem, 6 preset warna + HEX kustom dengan **penjaga kontras WCAG 2.2 AA otomatis**, 3 tingkat efek kaca kartu, dan **logo toko kustom**.
- **Database & Pemulihan:** Backup/Restore JSON (skema v5, kompatibel v1–v4), Impor/Ekspor CSV & XLSX, pemeriksaan integritas database (`WorkManager` + `PRAGMA quick_check`), pengingat stok minimum, dan migrasi WebView dari aplikasi lama.

---

## Arsitektur & Teknologi

| Komponen | Teknologi |
| --- | --- |
| Aplikasi Utama | Kotlin 2.2.21, Jetpack Compose (Material 3), Navigation Compose (`android-kotlin/`) |
| Penyimpanan | Room 2.8.4 (SQLite skema v4, migrasi `1→4`), DataStore Preferences |
| Dependency Injection & Background | Hilt 2.57.2, WorkManager 2.10.5 |
| Kamera & OCR | CameraX 1.4.2, ML Kit Text Recognition 16.0.1 |
| Backend AI Opsional | Cloudflare Worker (`app/worker.js`) + Durable Object `AI_BUDGET` (100 panggilan/hari UTC) |
| Target SDK | Android `minSdk 26` (Android 8.0) – `targetSdk/compileSdk 36`, JDK 17, Gradle 8.13 |

---

## Build & Pengujian

```powershell
cd android-kotlin
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:bundleRelease --no-daemon
```

Untuk tes instrumentasi pada emulator/perangkat Android:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest --no-daemon
```

Panduan migrasi data, signing rilis, dan verifikasi lengkap tersedia di [android-kotlin/README.md](android-kotlin/README.md), [status/AUDIT-NATIVE-ANDROID.md](status/AUDIT-NATIVE-ANDROID.md), dan [STATE.md](STATE.md).

---

## Keamanan & Privasi

- **Offline-first & tanpa login lokal:** data inventaris, penjualan, dan servis hanya tersimpan di perangkat.
- **Koneksi aman:** `android:usesCleartextTraffic="false"`, `allowBackup="false"`, `fullBackupContent="false"`, dan `FileProvider` `exported="false"`.
- **Anti-XXE:** parser XLSX (`Spreadsheet.kt`) menonaktifkan seluruh entitas eksternal & DTD SAX.
- **AI daring opsional:** hanya mengirim foto nota setelah persetujuan pengguna, memakai HTTPS tanpa *redirect*, token Firebase anonim hanya di memori (`Reset sesi AI daring` tersedia), dan dibatasi kuota global Durable Object.

---

## Struktur Repositori

```text
├── android-kotlin/     # Aplikasi utama Android native (Kotlin + Compose + Room)
├── app/                # Arsip aplikasi Capacitor lama & Cloudflare Worker AI
├── core-rs/            # Referensi logika Rust lama
├── core-py/            # Referensi logika Python lama
├── backend-py/         # Referensi backend Python lama
├── parity/             # Golden test parity lintas bahasa
├── status/             # Dokumen audit & catatan teknis
├── AGENTS.md           # Konteks kerja proyek
└── STATE.md            # Status quality gate terbaru
```

> **Catatan:** Simpan backup aplikasi lama sebelum memperbarui ke versi native. Informasi batas verifikasi perangkat fisik dan benchmark OCR tercatat jujur di [STATE.md](STATE.md).
