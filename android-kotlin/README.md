# Stoky Android (Kotlin)

Proyek Android native ini memuat UI Jetpack Compose, model data, dan jembatan Kotlin ke Rust (`StokyCore.kt`). Paket debug-nya `com.stoky.kyy.uji`. Jika laporan menyebut paket `com.stoky.r.uji`, gunakan [panduan aplikasi Capacitor](../app/README.md); itu proyek Android yang berbeda.

## Persiapan lokal

- Gunakan JDK 17, Android SDK Platform 34, SDK Platform-Tools (`adb`), dan Android Emulator.
- Gunakan versi Gradle yang dipakai untuk proyek Kotlin di [workflow CI](../.github/workflows/ci.yml). Folder `android-kotlin` tidak memiliki wrapper sendiri; jalankan `gradle` dari folder ini, bukan wrapper milik `app/android`. Periksa versi Gradle dan JVM dengan `gradle --version`.
- Gunakan satu AVD khusus tes dengan API 34 dan ABI yang bisa dibangun dengan langkah Rust di CI. API 34 menjadi konfigurasi verifikasi panduan ini; `minSdk` aplikasi tetap 26. Gunakan AVD tanpa data penting karena smoke test menyiapkan ulang data aplikasi debug.

## 1. Rakit kedua APK

Dari `android-kotlin/`, ikuti langkah build Rust untuk proyek Kotlin di workflow CI dengan NDK dan target yang sesuai dengan ABI AVD. Tempatkan hasil `libstoky_core.so` di `app/src/main/jniLibs/<abi>/` sebelum merakit APK. Gradle modul ini tidak membangun library Rust.

```sh
gradle :app:assembleDebug :app:assembleDebugAndroidTest
```

Tahap ini tidak memerlukan emulator yang sedang berjalan. Jika gagal, catat task Gradle dan pesan galat pertama sebelum mencoba instalasi.

## 2. Periksa ABI dan instal APK

Setelah AVD selesai boot dan layar terbuka, jalankan dari `android-kotlin/`:

```sh
adb devices -l
adb -e shell getprop sys.boot_completed
adb -e shell getprop ro.build.version.sdk
adb -e shell getprop ro.product.cpu.abilist
```

Pastikan hanya satu emulator yang aktif, statusnya `device`, dan `sys.boot_completed` bernilai `1`. Periksa bahwa APK aplikasi berisi library Rust untuk ABI utama AVD:

```sh
abi=$(adb -e shell getprop ro.product.cpu.abi | tr -d '\r')
unzip -Z1 app/build/outputs/apk/debug/app-debug.apk | grep -Fx "lib/$abi/libstoky_core.so"
```

Jika tidak ada entri yang cocok, periksa target build Rust dan direktori `jniLibs`, lalu rakit ulang APK. Setelah cocok, instal APK aplikasi dan APK tes secara terpisah:

```sh
adb -e install -r app/build/outputs/apk/debug/app-debug.apk
adb -e install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

Kedua perintah harus menghasilkan `Success`. Jika gagal, catat pesan `INSTALL_FAILED_*` beserta APK yang ditolak. Jika tanda tangan APK debug bentrok dengan instalasi lama, ulangi pada AVD khusus tes yang bersih; jangan hapus aplikasi produksi.

## 3. Jalankan smoke test

```sh
adb -e shell am instrument -w -r \
  -e class com.stoky.kyy.SmokeTest \
  com.stoky.kyy.uji.test/androidx.test.runner.AndroidJUnitRunner
```

Pastikan ringkasan runner menunjukkan ketiga tes lulus, termasuk `csvImportThroughRustBridge`. `Success` dari instalasi saja tidak membuktikan JNI dapat dimuat. Jika muncul `UnsatisfiedLinkError`, cocokkan pesan linker di `adb -e logcat -d` dengan ABI AVD dan entri library di APK.

Saat melaporkan hasil, sertakan nama AVD, API dan ABI, versi JDK dan Gradle, serta hasil masing-masing tahap: build, instalasi kedua APK, dan instrumentasi. Lampirkan galat pertama pada tahap yang gagal.
