# Stoky Android

Aplikasi Android native untuk inventaris sparepart HP. UI menggunakan Kotlin dan Jetpack Compose Material 3. Room menyimpan data bisnis, DataStore menyimpan tema, dan Hilt menyediakan dependensi. CameraX dan ML Kit membaca nota di perangkat. WorkManager menjalankan pemeriksaan integritas database atas permintaan pengguna.

## Build

Gunakan JDK 17 dan Android SDK platform 36 beserta build tools. Atur `ANDROID_HOME` atau buat `local.properties` lokal dengan lokasi SDK.

```powershell
cd android-kotlin
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:assembleRelease :app:bundleRelease
```

Tes instrumentasi memerlukan perangkat atau emulator. Debug memakai ID `com.stoky.r.uji`, sehingga dapat dipasang berdampingan dengan aplikasi utama. Release memakai `com.stoky.r` dan versionCode 100006.

Build release tanpa konfigurasi signing menghasilkan artefak unsigned. Untuk signing lokal atau CI, sediakan keempat variabel lingkungan `STOKY_KEYSTORE_FILE`, `STOKY_KEYSTORE_PASSWORD`, `STOKY_KEY_ALIAS`, dan `STOKY_KEY_PASSWORD`. Gunakan keystore yang sesuai dengan aplikasi yang sudah terpasang. Jangan menyimpan rahasia di repository.

## Struktur

- `data/` memuat model Room v4 (`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`), DAO, transaksi inventaris terpusat (termasuk POS `checkoutSale`, `voidSale`, pembayaran pembelian, dan `verifyIntegrity`), validasi backup v5 (kompatibel v1–v4), impor CSV/XLSX, OCR parser (header & item), dan laporan.
- `ui/` memuat layar Compose dan navigasi (Dashboard periode, Stok dengan sort/arsip/riwayat, Kasir POS lengkap, Operasional berseksi, Laporan dengan Sharesheet `FileProvider`, Pindai nota dengan deteksi duplikasi invoice, Kontak, Biaya ops, Saran, Riwayat, Pengaturan).
- `StokViewModel` menghubungkan UI dengan repository melalui StateFlow dan callback penyelesaian asinkron agar dialog hanya tertutup bila penyimpanan berhasil.
- `LegacyStorageReader` membaca origin WebView lama secara lokal untuk migrasi yang diminta pengguna.
- `DatabaseCheckWorker` memeriksa integritas SQLite, stok negatif, selisih saldo vs jurnal mutasi, dan tautan yatim melalui WorkManager.

Perubahan jumlah stok dicatat dalam jurnal melalui transaksi Room. Pembelian, penjualan, pemakaian servis, retur, dan opname memiliki pemeriksaan jumlah. Riwayat harga disimpan terpisah.

## Migrasi

1. Buat backup JSON dari aplikasi lama dan simpan di tempat aman sebelum memperbarui aplikasi.
2. Untuk pembaruan in-place, ID aplikasi dan sertifikat signing harus sama. Jangan mencopot aplikasi lama sebelum backup diverifikasi.
3. Pada database native yang kosong, buka Pengaturan lalu pilih **Impor data aplikasi lama**. Periksa jumlah barang dan log sebelum mengonfirmasi.
4. Aplikasi membaca localStorage origin `https://localhost` melalui WebView sementara tanpa jaringan. Sumber tetap dipertahankan. Arsip lokal dibuat sebelum transaksi impor.
5. Bila origin atau sertifikat berbeda, gunakan **Pulihkan JSON** dari backup lama. Backup lama hanya memuat barang dan pengaturan stok. Migrasi langsung juga memulihkan tema dan ID saran tersimpan. Logo dan pencarian lama tersimpan dalam arsip sumber.

Restore JSON memvalidasi format dan membuat salinan pemulihan sebelum perubahan. Riwayat lokal dipertahankan. Barang yang tidak ada dalam backup diarsipkan. Uji migrasi pada salinan data sebelum memasang pembaruan pada perangkat produksi.

## Nota dan laporan

Pemindai menerima foto kamera, JPEG, PNG, dan PDF hingga 10 halaman. OCR lokal tersedia untuk semua pilihan tersebut. AI daring dapat membaca foto JPEG atau PNG terakhir hingga 8 MB setelah persetujuan pengiriman. Pilih produk dan periksa harga, jumlah, serta biaya sebelum menerima pembelian. Alias supplier hanya disimpan setelah konfirmasi. Skor kandidat merupakan nilai heuristik, belum hasil kalibrasi pada nota nyata.

Laporan dapat diekspor ke CSV, XLSX, dan PDF. Impor mendukung CSV dan XLSX satu lembar tanpa formula. Pemetaan kolom, pratinjau, penyesuaian, dan opname tersedia sebelum konfirmasi. Impor tidak menghapus barang yang tidak tercantum. AI daring memerlukan Worker dengan konfigurasi terbaru, Firebase Anonymous Auth, dan binding kuota global. Integrasi produksi belum diaktifkan.

## Persiapan rilis

Periksa tes perangkat, migrasi dengan data nyata yang disalin, sertifikat, versionCode, ukuran artefak, dan kebijakan privasi sebelum distribusi. Tidak ada deployment atau publikasi otomatis dari proyek ini. Lihat [audit dan hasil verifikasi](../status/AUDIT-NATIVE-ANDROID.md).

CI menguji aplikasi native dan menyiapkan APK serta AAB bertanda tangan ketika tag `rilis-<versionName>` dibuat. Job tersebut memerlukan secret signing dan membuat draft rilis untuk ditinjau. Build Capacitor lama tetap tersedia untuk pengujian kompatibilitas.
