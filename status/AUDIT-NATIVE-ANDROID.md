# Audit dan persiapan Android native

## Kondisi awal

- Aplikasi utama memakai Capacitor dengan UI HTML, CSS, dan JavaScript di `app/www`. Data stok, log, pengaturan, dan daftar saran tersimpan terpisah di localStorage.
- `android-kotlin` sebelumnya berisi eksperimen Compose dan jembatan JNI Rust. Penyimpanan eksperimen memakai berkas JSON. Aplikasi itu belum menjadi build Android utama.
- `core-rs` menangani parsing nota, CSV, pencocokan, dan fungsi bantu lewat JNI. `core-py` dan `backend-py` adalah jalur acuan. Untuk aplikasi baru, logika yang diperlukan dijalankan di Kotlin dan transaksi Room. Jembatan JNI eksperimen dihapus dari modul native. Sumber Rust dan aplikasi lama dipertahankan.
- ID aplikasi Capacitor yang ditemukan adalah `com.stoky.r`, dengan versionCode 100005. Build native memakai ID yang sama dan versionCode 100006. Debug memakai akhiran `.uji`.
- Tidak ditemukan database inventaris bersama pada aplikasi utama. Perubahan stok melalui beberapa jalur dan log ringkas menyulitkan rekonsiliasi.

## Status GitHub

Pemeriksaan melalui konektor GitHub menemukan issue terbuka [#43](https://github.com/IzkyIbn/Stoky-rust/issues/43) tentang tes emulator, [#40](https://github.com/IzkyIbn/Stoky-rust/issues/40) tentang OCR, dan [#39](https://github.com/IzkyIbn/Stoky-rust/issues/39) tentang peninjauan draft lama. PR terbuka [#44](https://github.com/IzkyIbn/Stoky-rust/pull/44) berisi dokumentasi tes modul Kotlin lama yang bergantung pada JNI. PR [#41](https://github.com/IzkyIbn/Stoky-rust/pull/41) memuat perbaikan OCR lama. Status tersebut belum diubah.

## Arsitektur

Compose Material 3 dan Navigation menyediakan UI adaptif. ViewModel mengelola state dan memanggil repository melalui coroutine. Room versi 4 menyimpan produk, kategori, kompatibilitas, supplier, kargo, pembelian, penjualan (`sales`), servis, retur, opname, jurnal stok, riwayat harga, alias supplier, kontak (pelanggan/teknisi), dan biaya operasional. Hilt menyediakan database dan repository. DataStore menyimpan tema, saran tersimpan, dan status pengingat stok. WorkManager menjalankan pemeriksaan integritas database (`PRAGMA quick_check`, stok negatif, kecocokan saldo vs jurnal mutasi, dan tautan yatim) serta pengingat stok minimum.

Repository mengelompokkan perubahan stok dan riwayat dalam transaksi Room. Penjualan (`checkoutSale`) mendukung diskon item/transaksi, pajak, metode pembayaran (`Tunai`, `Transfer`, `QRIS`, `Campuran`), uang diterima & kembalian, serta pembatalan (`voidSale`) atomik yang memulihkan stok satu kali. Pembelian melacak `paidAmount` dan sisa utang sebenarnya. Penerimaan pembelian memeriksa invoice duplikat dan batas kargo. Retur dibatasi jumlah transaksi asal. Opname memeriksa perubahan stok sejak snapshot dan menyimpan catatan selisih. Histori tetap dipertahankan ketika restore. Backup JSON menggunakan skema v5 dan kompatibel mundur dengan v1–v4.

Versi build menggunakan JDK 17, Gradle 8.13, AGP 8.13.2, Kotlin 2.2.21, Room 2.8.4, Compose BOM 2025.10.01, Hilt 2.57.2, CameraX 1.4.2, dan ML Kit Text Recognition 16.0.1. Dokumentasi rujukan meliputi [Room](https://developer.android.com/training/data-storage/room), [Compose](https://developer.android.com/develop/ui/compose), [Hilt](https://developer.android.com/training/dependency-injection/hilt-android), [CameraX](https://developer.android.com/media/camera/camerax), dan [ML Kit](https://developers.google.com/ml-kit/vision/text-recognition/v2/android).

## Data dan pemulihan

Migrasi langsung tersedia melalui Pengaturan pada database native kosong. Pembaca WebView sementara memakai origin `https://localhost`, mematikan akses jaringan, dan membaca hanya key data aplikasi. Token Firebase tidak disalin. Arsip sumber disimpan sebelum impor dan jumlah barang diperiksa dalam transaksi.

Key lama yang diperiksa mencakup `stok_hp_v4_items`, `stok_hp_v4_logs`, `stok_hp_v4_store`, `stok_hp_v4_stock_settings`, `stok_hp_v4_theme_mode`, `stok_hp_v4_store_logo`, `stok_hp_v4_recent_q`, dan `stok_hp_v4_suggestion_restock_list`. Key pemulihan `stok_hp_v4_items_rusak*` memerlukan pemeriksaan manual jika data utama rusak. Sesi `stoky_ai_firebase_auth_v1` tidak dipindahkan.

Impor langsung bergantung pada ID, sertifikat, origin, dan penyimpanan WebView yang sama. Jika gagal, gunakan backup JSON lama. Backup lama tidak memuat seluruh key localStorage. Data nyata pengguna belum tersedia untuk verifikasi migrasi. Jangan mencopot aplikasi lama sebelum backup diuji.

## Cloudflare dan privasi

Kedua salinan Worker dipertahankan identik. POST memvalidasi token Firebase melalui layanan Identity Toolkit. Batas ukuran 20 MiB kini diperiksa dari header dan selama pembacaan stream. Kunci provider dibaca dari secret lingkungan. Konfigurasi API Firebase di klien lama bersifat publik.

GET publik mengembalikan status dasar. Diagnostik model memerlukan token Firebase yang valid. Worker kini memakai satu Durable Object SQLite untuk membatasi panggilan penyedia secara global hingga 100 per hari UTC. Panggilan ditolak ketika kuota habis atau binding tidak tersedia. Batas menghitung panggilan, bukan biaya dalam mata uang. Identitas anonim dapat dibuat ulang dan CORS tetap terbuka. Binding serta migrasi belum diterapkan ke akun produksi.

Android menyediakan pilihan AI daring untuk foto terakhir hingga 8 MB. Pengguna harus menyetujui setiap pengiriman. Konfigurasi publik Firebase diambil dari Worker, lalu token anonim disimpan hanya di memori proses. Hasil masuk ke pratinjau yang dapat diedit sebelum pembelian. Uji klien menggunakan respons tiruan. Uji ujung ke ujung dengan layanan produksi menunggu deployment yang disetujui. Rujukan meliputi [Firebase Auth REST](https://firebase.google.com/docs/reference/rest/auth), [pengelolaan API key Firebase](https://firebase.google.com/docs/projects/api-keys), dan [penyimpanan Durable Objects](https://developers.cloudflare.com/durable-objects/api/sqlite-storage-api/).

## Engineering dan desain

Dokumentasi dan SKILL.md dari `mattpocock/skills`, `jakubkrehel/skills`, dan `Jakubantalik/transitions.dev` diperiksa. Skill `codebase-design`, `tdd`, `better-interface`, `better-accessibility`, dan `transitions-polish` dipasang untuk Codex di `.agents/skills`. Prinsip yang diterapkan mencakup batas transaksi repository, pengujian aturan bisnis, label aksesibel, navigasi adaptif, dan transisi singkat. Pemindai instalasi menandai `better-interface` dengan risiko Snyk sedang. Instruksi Markdown diperiksa. Tidak ada setup global yang dijalankan.

## Verifikasi dan batas

- Build debug, APK androidTest, APK release unsigned, AAB release unsigned, dan `lintVitalRelease` dijalankan ulang dengan SDK 36 setelah seluruh perubahan UI/UX *Solar Gold / Color Studio / Glass Lab*, Smart Phone Scanner (`TERSEDIA` / `TIDAK TERSEDIA` / `BELUM TERDAFTAR`), perbaikan keamanan, dan perbaikan kontras mode gelap — **0 error**.
- `:app:lintDebug` dijalankan terpisah (menghindari race kondisi KSP/lint paralel) — **0 error, 27 warning** (13 `GradleDependency`, 5 `NewerVersionAvailable`, 4 `UseKtx`, 2 `UnusedResources`, 2 `ObsoleteSdkInt`, 1 `AndroidGradlePluginVersion`).
- **32/32 tes JVM lulus** (`0 gagal, 0 error`): `DataTest` (4), `InventoryRulesTest` (5), `LegacyImportTest` (3), `OnlineReceiptTest` (5), `PhoneMatcherTest` (3), `ReceiptAndCsvTest` (9), `ColorContrastTest` (3).
- Skema Room `4.json` berhasil diekspor (41.824 byte) bersama `1.json`–`3.json`. Migrasi `1→2`, `2→3`, dan `3→4` ditambahkan ke `DatabaseModule`.
- **15/15 tes instrumentasi lulus** di emulator `StokyNative_API35` (Android 15, API 35) setelah perbaikan `NavigationTest.searchAndChangeTheme` (`testTag`, `semantics.selected`, `performScrollTo`) dan perbaikan kontras mode gelap `StokyCard` / `Surface` / `RaisedPillNavBar`.
- Verifikasi visual langsung pada `StokyNative_API35` menangkap dan memperbaiki 2 bug UI: (1) teks hitam pada kartu gelap (`Dashboard Cerdas`, `Distribusi Kesehatan Stok`, angka `0%` donat) akibat `CardDefaults.cardColors(containerColor = c.cardSurface)` semi-transparan tanpa `contentColor = MaterialTheme.colorScheme.onSurface`, serta `Surface` semi-transparan di `SettingsScreen` dan `RaisedPillNavBar`; (2) subjudul preset `Solar Gold` (`Premium · hangat`) terpotong ikon centang di Color Studio. Kedua perbaikan telah diverifikasi ulang lewat screenshot mode terang dan mode gelap.
- Perbaikan keamanan & keandalan lokal yang belum di-commit: `android:usesCleartextTraffic="false"` di `AndroidManifest.xml`, pengerasan SAX XXE di `Spreadsheet.kt`, penegakan HTTPS dan `clearSession()` di `OnlineReceiptClient.kt`, pembersihan timeout/cache/callback di `LegacyStorageReader.kt`, aturan OCR tambahan + peringatan baris duplikat di `ReceiptParser.kt`, serta validasi `"Dibayar sebagian"` di `OperationsScreen.kt`.
- Smart Phone Scanner (`PhoneMatcher.kt` + `PhoneScannerScreen.kt` + rute `phoneScanner`): kamera CameraX / galeri / input manual, OCR ML Kit lokal dengan penghapusan file sementara di `onComplete`, pencocokan ke `sparepart-catalog.json` dan Room `Item`, status eksplisit **TERSEDIA**, **TIDAK TERSEDIA**, atau **BELUM TERDAFTAR** beserta jumlah stok aktual dan lokasi rak, tombol `+ Kasir` (aktif hanya saat stok > 0), serta tautan pencarian HTTPS opsional tanpa mengirim data stok/pribadi.
- Ukuran artefak build terakhir (belum di-commit): `app-debug.apk` 59.414.553 B, `app-debug-androidTest.apk` 1.352.101 B, `app-release-unsigned.apk` 45.703.302 B, `app-release.aab` 25.263.104 B.
- Worker Cloudflare `divine-river-db90` **sudah di-deploy** pada sesi sebelumnya yang disetujui dengan Durable Object `AI_BUDGET` (`AiDailyBudget`) dan `AI_DAILY_CALL_LIMIT = "100"` (Version ID `20f6c491-348c-4eae-92a6-b2e28759ccfd`). Endpoint `GET /` dan `GET /client-config` merespons normal, dan seluruh 16 secret (`APP_TOKEN`, `GEMINI_API_KEY1..15`) tetap utuh.
- Keempat secret signing (`STOKY_KEYSTORE_BASE64`, `STOKY_KEYSTORE_PASSWORD`, `STOKY_KEY_ALIAS`, `STOKY_KEY_PASSWORD`) tersimpan sebagai GitHub Actions Secrets di `IzkyIbn/Stoky-rust`. CI GitHub Actions tetap tidak diaktifkan/dipicu.
- Pengujian Worker JavaScript dijalankan pada batch sebelumnya: `worker-multi-key.test.js` (27/27 lulus), `worker-request-limits.test.mjs` lulus, dan `ai-budget.test.mjs` lulus. Dua salinan `app/worker.js` dan `app/www/worker/worker.js` terverifikasi identik.
- `run-tests.js` (147/147) dan `sku-utils.test.js` (31/31) lulus; `release-hardening.test.js` gagal memanggil Git Bash di dalam lingkungan sandbox (`NtCreateDirectoryObject: 0xC0000022`).
- Fitur terbaru yang telah dibangun dan diverifikasi: Kasir/POS lengkap, Inventaris dengan badge hitungan & mode Folder akordeon kategori, Dashboard dengan Donut Chart & filter periode, Operasional 2 kolom + tile `Scan HP`, Smart Phone Scanner, Laporan + Sharesheet (`FileProvider`), OCR dengan ekstraksi header & peringatan duplikat, Pengaturan dengan Color Studio (5 preset + HEX + auto-kontras WCAG 2.2 AA), Glass Lab (`Tinggi`/`Sedang`/`Solid`), ubah logo toko lokal, toggle OCR cloud, reset sesi AI daring, ambang stok, dan laporan integritas database.

## Checklist distribusi

1. Jalankan tes instrumentasi dan uji kamera, PDF, aksesibilitas, serta orientasi pada perangkat.
2. Uji migrasi dengan salinan data lama dan periksa jumlah serta nilai barang.
3. Verifikasi sertifikat signing, versionCode, dan kebijakan privasi.
4. Lakukan benchmark nota berlabel dan audit biaya layanan sebelum mengaktifkan AI daring.
5. Publikasi memerlukan persetujuan terpisah. Tidak ada rilis atau deployment yang dilakukan.
