# Stoky

Stoky mengelola inventaris sparepart HP, penjualan, pembelian, dan servis.

## Android native

Proyek utama berada di [android-kotlin](android-kotlin/README.md). Aplikasi menggunakan Kotlin, Jetpack Compose, Room, Hilt, DataStore, WorkManager, CameraX, dan ML Kit.

```powershell
cd android-kotlin
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

Panduan migrasi, signing, dan pengujian tersedia di [panduan Android](android-kotlin/README.md). Temuan dan batas verifikasi tercatat dalam [audit native](status/AUDIT-NATIVE-ANDROID.md).

## Proyek lama

Folder [app](app/) mempertahankan aplikasi Capacitor, UI lama, dan Worker AI. [core-rs](core-rs/), [core-py](core-py/), [backend-py](backend-py/), dan [parity](parity/) tetap tersedia sebagai acuan. Simpan backup aplikasi lama sebelum melakukan pembaruan.

Dokumentasi lama terdapat di [app/docs](app/docs/) dan [status](status/).
