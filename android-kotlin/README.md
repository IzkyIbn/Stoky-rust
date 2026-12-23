# Android Kotlin — aplikasi native

Modul ini berisi prototipe aplikasi Android native berbasis Kotlin dan Jetpack Compose. Modul ini terpisah dari aplikasi Capacitor di `app/android` dan belum menggantikan APK produksi.

## Implementasi saat ini

- Entry point Android: `MainActivity`.
- UI Jetpack Compose dengan Material 3.
- Layar Dasbor, Stok, Kasir/Restock, Riwayat, dan Pengaturan.
- ViewModel untuk state dan operasi inventaris.
- Model barang dan format backup JSON yang kompatibel dengan format Stoky lama.
- Penyimpanan lokal saat ini memakai berkas JSON di direktori privat aplikasi (`filesDir/stoky.json`), bukan Room.
- Jembatan Kotlin→Rust (`StokyCore.kt`) untuk status stok, SKU, CSV, backup, dan analisis nota.

## Build dan pengujian

Memerlukan JDK 17, Android SDK, dan Gradle 8.7. Dari root repository:

```sh
gradle -p android-kotlin :app:testDebugUnitTest --no-daemon
gradle -p android-kotlin :app:assembleDebug --no-daemon
```

Workflow [Android Kotlin native validation](../.github/workflows/android-kotlin.yml) menjalankan unit test dan build APK debug pada push/PR yang mengubah modul ini.

APK debug menggunakan application ID `com.stoky.kyy.uji` agar tidak menimpa aplikasi yang terpasang. Konfigurasi release modul ini menggunakan `com.stoky.kyy`; aplikasi Capacitor yang saat ini didokumentasikan sebagai rilis memakai `com.stoky.r`. Jangan mengubah application ID atau mengganti jalur rilis sebelum strategi migrasi data dan identitas aplikasi disetujui serta diuji.

## Batasan yang masih terbuka

- Penyimpanan masih berupa JSON file; migrasi ke Room dengan jalur migrasi yang mempertahankan data lama belum selesai.
- Riwayat transaksi native masih berupa ringkasan log, belum ledger pergerakan stok yang lengkap.
- Modul native belum menjadi jalur build APK produksi utama.
- Integrasi UI, OCR kamera, backup/restore, dan seluruh fitur produksi harus diverifikasi terhadap aplikasi Capacitor sebelum migrasi.

Jangan menghapus modul atau data lama selama proses modernisasi sebelum jalur migrasi dan pemulihan berhasil diverifikasi.
