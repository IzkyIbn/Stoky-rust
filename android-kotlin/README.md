# Android Kotlin — aplikasi native

Modul ini berisi aplikasi Android native berbasis Kotlin dan Jetpack Compose. Modul ini terpisah dari aplikasi Capacitor di `app/android` dan belum menggantikan APK produksi.

## Implementasi saat ini

- Entry point Android: `MainActivity`.
- UI Jetpack Compose dengan Material 3.
- Layar Dasbor, Stok, Kasir/Restock, Riwayat, dan Pengaturan.
- ViewModel untuk state dan operasi inventaris.
- Penyimpanan Room/SQLite dengan tabel barang, pengaturan toko, dan log.
- Impor satu kali dari `filesDir/stoky.json` ke Room saat database baru dibuat.
- File JSON lama tidak dihapus atau diubah setelah impor. Jika file lama rusak, aplikasi mengunci penulisan agar tidak menimpa data; pengguna dapat memulihkan dari backup JSON.
- Penulisan snapshot Room dan ledger pergerakan stok dilakukan dalam satu transaksi SQLite.
- Ledger `stock_movements` menyimpan delta, stok sebelum/sesudah, snapshot SKU/nama, tipe, harga satuan, waktu, catatan, dan referensi transaksi; perubahan kuantitas pada simpan barang, kasir/restock, impor, restore, dan penghapusan terdeteksi dari perbandingan snapshot.
- Migrasi Room eksplisit versi 1 ke 2 menambahkan ledger beserta indeks tanpa destructive migration.
- Model barang dan format backup JSON tetap kompatibel dengan format Stoky lama.
- Jembatan Kotlin→Rust (`StokyCore.kt`) untuk status stok, SKU, CSV, backup, dan analisis nota.

## Build dan pengujian

Memerlukan JDK 17, Android SDK, dan Gradle 8.7. Dari root repository:

```sh
gradle -p android-kotlin :app:testDebugUnitTest --no-daemon
gradle -p android-kotlin :app:connectedDebugAndroidTest --no-daemon
gradle -p android-kotlin :app:assembleDebug --no-daemon
```

Unit test memeriksa logika stok dan backup JSON. Instrumentation test memeriksa impor JSON lama ke Room, retensi file asli, dan perilaku saat file lama rusak.

Workflow [Android Kotlin native validation](../.github/workflows/android-kotlin.yml) menjalankan unit test dan build APK debug pada push/PR yang mengubah modul ini. Instrumentation test memerlukan emulator/device dan belum dijalankan oleh workflow CI saat ini.

APK debug menggunakan application ID `com.stoky.kyy.uji` agar tidak menimpa aplikasi yang terpasang. Konfigurasi release modul ini menggunakan `com.stoky.kyy`; aplikasi Capacitor yang saat ini didokumentasikan sebagai rilis memakai `com.stoky.r`. Jangan mengubah application ID atau mengganti jalur rilis sebelum strategi migrasi data dan identitas aplikasi disetujui serta diuji.

## Batasan yang masih terbuka

- Ledger stok native sudah direkam secara transaksional, tetapi layar Riwayat belum menampilkan rincian ledger; histori lama sebelum ledger tidak dapat direkonstruksi.
- Instrumentation test Room sudah disiapkan, tetapi harus dijalankan di emulator/device.
- Modul native belum menjadi jalur build APK produksi utama.
- Integrasi UI, OCR kamera, backup/restore, dan seluruh fitur produksi harus diverifikasi terhadap aplikasi Capacitor sebelum migrasi.
- Skema Room saat ini versi 1; setiap perubahan skema berikutnya harus menyertakan migrasi eksplisit. Jangan memakai destructive migration.

Jangan menghapus modul atau data lama selama proses modernisasi sebelum jalur migrasi dan pemulihan berhasil diverifikasi.
