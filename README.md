# Stoky

Aplikasi Android dan web untuk mengelola stok sparepart HP, transaksi kasir, dan impor nota. Data toko disimpan di perangkat. Fitur baca nota dengan AI memerlukan koneksi internet.

## Fitur

- Kelola barang, SKU, merek, kategori, harga, dan batas stok.
- Catat penjualan melalui kasir dan lihat riwayat aktivitas.
- Impor CSV atau baca nota dengan OCR dan AI, lalu periksa hasil sebelum menyimpan.
- Ekspor CSV serta backup dan restore data toko dalam format JSON.
- Lihat ringkasan stok, pencarian, dan saran pengadaan sparepart.

## Instalasi Android

APK rilis tersedia di [GitHub Releases](https://github.com/IzkyIbn/Stoky-rust/releases). Draft rilis hanya terlihat oleh pengguna yang memiliki akses ke repo.

Application ID saat ini adalah `com.stoky.r`. Android memasangnya terpisah dari versi lama `com.stoky.kyy`. Untuk memindahkan data, buat Backup JSON di versi lama, pasang versi baru, lalu pulihkan backup. Log aktivitas tidak termasuk dalam backup.

## Struktur proyek

| Folder | Isi |
| --- | --- |
| [app/](app/) | UI Capacitor, proyek Android, plugin native, dan Worker AI |
| [core-rs/](core-rs/) | Inti Rust yang dipakai aplikasi Android |
| [parity/](parity/) | Acuan JavaScript dan data untuk uji kesetaraan |
| [core-py/](core-py/) | Port Python yang dipertahankan sebagai acuan |
| [backend-py/](backend-py/) | Implementasi alternatif Worker dalam Python |
| [android-kotlin/](android-kotlin/) | Eksperimen UI Kotlin lama, tidak masuk build aplikasi |
| [tools/](tools/) | CLI untuk memeriksa backup, CSV, dan teks nota |
| [status/](status/) | Status proyek dan daftar temuan |

## Menjalankan aplikasi

Untuk membuka UI web, jalankan dari root repo:

```sh
python -m http.server 8765 --directory app/www
```

Buka [localhost:8765](http://localhost:8765). UI web memakai JavaScript sebagai cadangan saat bridge Rust Android tidak tersedia.

Untuk menyiapkan proyek Android, pasang Node.js 20, JDK 17, dan Android SDK, lalu jalankan:

```sh
cd app
npm ci
npx cap sync android
```

Build Android memerlukan library Rust untuk ABI target. Lihat [panduan teknis](app/docs/panduan-teknis.md) dan [workflow CI](.github/workflows/ci.yml) untuk proses build, signing, dan rilis.

## Dokumentasi

- [Panduan teknis](app/docs/panduan-teknis.md)
- [Aturan SKU dan data](app/docs/sku-dan-data.md)
- [Saran sparepart](app/docs/saran-sparepart.md)
- [Konfigurasi Worker AI](app/docs/worker-ai-keys.md)
- [Status proyek](status/STATUS.md) dan [daftar temuan](status/BUG.md)
- [Panduan kontribusi](CONTRIBUTING.md)
- [Riwayat catatan rilis](app/RELEASE-NOTES.md)
