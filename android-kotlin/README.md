# android-kotlin (tahap berikutnya)

Berisi jembatan Kotlin→Rust (`StokyCore.kt`) dan model data. Untuk dipasang ke proyek Android native:

1. Tambahkan plugin `org.jetbrains.kotlin.plugin.serialization` dan dependensi `kotlinx-serialization-json`.
2. Jalankan build Rust (lihat `.github/workflows/ci.yml`) agar `libstoky_core.so` masuk ke `app/src/main/jniLibs/<abi>/`.
3. Pakai `StokyCore.analyzeReceipt(...)`, `parseBackup(...)`, `parseCsv(...)` dari ViewModel.

UI Jetpack Compose (layar Home, Stok, Kasir, Pengaturan) belum dibuat: itu tahap 2.
