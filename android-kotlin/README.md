# Android Kotlin — aplikasi native

Modul ini berisi aplikasi Android native berbasis Kotlin dan Jetpack Compose. Modul ini terpisah dari aplikasi Capacitor di `app/android` dan belum menggantikan APK produksi.

## Implementasi saat ini

- Entry point Android: `MainActivity`.
- UI Jetpack Compose dengan Material 3.
- Layar Dasbor, Stok, Kasir/Pembelian, Stock Opname batch, Servis HP, Riwayat, dan Pengaturan.
- Kategori produk tidak lagi dibatasi daftar pilihan statis: pengguna dapat mengetik kategori baru saat menambah/mengedit barang; filter kategori dibangun dari kategori yang benar-benar digunakan produk.
- Pemindaian faktur dengan CameraX dan OCR ML Kit on-device; parser Rust mengekstrak baris, mencocokkan ke stok, menandai kandidat ambigu, dan menampilkan preview untuk koreksi jumlah/harga serta konfirmasi sebelum masuk ke keranjang pembelian.
- ViewModel untuk state dan operasi inventaris.
- Penyimpanan Room/SQLite dengan tabel barang, pengaturan toko, log, ledger stok, pemasok, pembelian, rincian pembelian, penjualan, rincian struk, dan tiket servis.
- Impor satu kali dari `filesDir/stoky.json` ke Room saat database baru dibuat.
- File JSON lama tidak dihapus atau diubah setelah impor. Jika file lama rusak, aplikasi mengunci penulisan agar tidak menimpa data; pengguna dapat memulihkan dari backup JSON.
- Penulisan snapshot Room dan ledger pergerakan stok dilakukan dalam satu transaksi SQLite.
- Recovery journal mencatat operasi sebagai PREPARED sebelum commit, lalu COMMITTED dalam transaksi yang sama dengan perubahan data; kegagalan dicatat FAILED dan operasi PREPARED yang tersisa saat startup ditandai INTERRUPTED. Ini mencegah pemutaran ulang transaksi yang sudah commit.
- Jurnal pemulihan disimpan lokal sebagai diagnostik dan tidak ikut dalam format backup bisnis; backup native versi 3 membawa stok, pemasok, pembelian, ledger, tiket servis, penjualan, dan rincian struk.
- Ledger `stock_movements` menyimpan delta, stok sebelum/sesudah, snapshot SKU/nama, tipe, harga satuan, waktu, catatan, dan referensi transaksi; perubahan kuantitas pada simpan barang, kasir/restock, impor, restore, dan penghapusan terdeteksi dari perbandingan snapshot.
- Migrasi Room eksplisit versi 1 ke 2 menambahkan ledger, versi 2 ke 3 menambahkan pemasok dan pembelian, versi 3 ke 4 menambahkan tiket servis, versi 4 ke 5 menambahkan recovery journal, dan versi 5 ke 6 menambahkan transaksi penjualan beserta rincian struk tanpa destructive migration.
- Pembelian/restock multi-item menyimpan perubahan stok, ledger, pemasok, faktur, total, dan rincian barang dalam satu transaksi SQLite. Penjualan menyimpan nomor struk unik, snapshot pelanggan dan item, subtotal/total, metode pembayaran, nominal dibayar, kembalian, stok, ledger, dan recovery journal secara atomik. Data pembelian menyimpan snapshot SKU/nama/harga saat penerimaan; nomor faktur duplikat pada pemasok yang sama ditolak di UI dan divalidasi ulang di dalam transaksi Room.
- Backup native mempertahankan struktur backup Stoky lama dan menambahkan ekstensi opsional versi 3 untuk pemasok, pembelian, detail, ledger, tiket servis, penjualan, dan rincian struk; ekstensi versi 1–2 serta backup lama tetap dapat dibaca. Restore backup native memvalidasi referensi, total, serta kuantitas ledger sebelum mengganti data dalam satu transaksi; backup lama tanpa ekstensi tetap dapat dipulihkan dan tidak menghapus histori pembelian native yang sudah ada.
- Model barang dan format backup JSON tetap kompatibel dengan format Stoky lama.
- Jembatan Kotlin→Rust (`StokyCore.kt`) untuk status stok, SKU, CSV, backup, dan analisis nota.
- CameraX 1.3.4 dan ML Kit Text Recognition 16.0.1 dibundel agar OCR Latin berjalan di perangkat. Foto sementara di cache dihapus setelah proses OCR; hasil tetap memerlukan pemeriksaan manual.

## Build dan pengujian

Memerlukan JDK 17, Android SDK/NDK, Rust stable dengan target Android, dan Gradle 8.7. Inti Rust harus dibangun lebih dulu agar `libstoky_core.so` tersedia untuk semua ABI yang didukung:

```sh
cargo install cargo-ndk --locked
cd core-rs
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../android-kotlin/app/src/main/jniLibs build --release --features android
cd ..
gradle -p android-kotlin :app:testDebugUnitTest --no-daemon
gradle -p android-kotlin :app:connectedDebugAndroidTest --no-daemon
gradle -p android-kotlin :app:assembleDebug --no-daemon
```

Unit test memeriksa logika stok dan backup JSON. Instrumentation test memeriksa impor JSON lama ke Room, retensi file asli, rollback snapshot, file lama rusak, ledger stok, transaksi pembelian/pemasok atomik, transaksi penjualan dan rincian struk, idempotensi replay penjualan, tiket servis, backup/restore termasuk roundtrip penjualan, pemulihan journal terputus, dan migrasi SQL versi 1 sampai 6.

Workflow validasi Android masih tersimpan di repositori, tetapi GitHub Actions saat ini dinonaktifkan oleh pemilik proyek. Jangan mengaktifkan atau memicu workflow tanpa instruksi eksplisit. Build dan test revisi terbaru belum diverifikasi; jalankan perintah manual di atas pada lingkungan Android yang tersedia sebelum menyatakan validasi lulus.

APK debug menggunakan application ID `com.stoky.kyy.uji` agar tidak menimpa aplikasi yang terpasang. Konfigurasi release modul ini menggunakan `com.stoky.kyy`; aplikasi Capacitor yang saat ini didokumentasikan sebagai rilis memakai `com.stoky.r`. Jangan mengubah application ID atau mengganti jalur rilis sebelum strategi migrasi data dan identitas aplikasi disetujui serta diuji.

## Batasan yang masih terbuka

- Ledger stok native sudah direkam secara transaksional dan ditampilkan pada layar Riwayat; histori lama sebelum ledger tidak dapat direkonstruksi.
- Direktori pemasok sederhana, pembelian multi-item, dan tiket servis HP tersedia. Kategori dapat ditambahkan lewat form produk, tetapi entitas kategori mandiri dengan edit/arsip dan subkategori belum tersedia; retur pembelian, hutang/jatuh tempo, pajak/ongkir/biaya tambahan, penerimaan parsial, serta edit/hapus transaksi pembelian belum tersedia.
- Instrumentation test Room mencakup emulator API 34 melalui konfigurasi build, tetapi belum dijalankan pada revisi terbaru karena GitHub Actions dinonaktifkan. Hasil build, unit test, dan instrumentation test revisi ini belum terverifikasi.
- Modul native belum menjadi jalur build APK produksi utama.
- OCR faktur native mengekstrak baris produk dan mencoba mencocokkan stok melalui parser Rust. Pengguna dapat memilih kandidat yang ambigu dan mengoreksi qty/harga sebelum konfirmasi; deteksi otomatis pemasok, tanggal, pajak, ongkir, total invoice, dan pembuatan produk baru belum tersedia.
- Integrasi UI, OCR kamera, backup/restore, dan seluruh fitur produksi harus diverifikasi terhadap aplikasi Capacitor sebelum migrasi.
- Skema Room saat ini versi 6; setiap perubahan skema berikutnya harus menyertakan migrasi eksplisit. Jangan memakai destructive migration.

Jangan menghapus modul atau data lama selama proses modernisasi sebelum jalur migrasi dan pemulihan berhasil diverifikasi.
