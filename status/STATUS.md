# Status Pengerjaan

Diperbarui: 22 Desember 2026
Branch kerja: `migrasi/sinkron-v1.6.20.1` (`main` belum diubah, belum ada rilis)
Sumber acuan: Stoky v1.6.20.1
Status keseluruhan: **BELUM LULUS FINAL**

## Tahapan inti (UI menunggu inti selesai)

| Tahap | Isi | Status | Berkas |
|---|---|---|---|
| 0 | Samakan modul awal dengan v1.6.20.1, penomoran SKU, impor CSV | Selesai | `core-rs/src/{sku,import}.rs` |
| 1 | Merek, pencarian/filter, dasbor | Selesai | `core-rs/src/catalog.rs` |
| 2 | SKU lanjutan, Kesehatan Data | Selesai | `core-rs/src/health.rs` |
| 3 | Transaksi, riwayat, data lama | Selesai | `core-rs/src/tx.rs` |
| 4 | Buat backup dan ekspor CSV | Selesai | `core-rs/src/export.rs` |
| 5 | Sisa logika nota dan penajaman foto | Selesai | `core-rs/src/{enhance,verify,ocr}.rs` |
| 6 | Saran sparepart | Selesai | `core-rs/src/suggest.rs` |
| 7 | Audit paritas seluruh inti | Belum | |
| 8 | Sambungkan UI asli ke Rust, uji, rilis | Belum | |

## Hal yang perlu diketahui

- "Selesai" berarti modul ada di Rust dan hasilnya sama dengan JavaScript asli pada data uji (19/19 tes).
  Aplikasi **belum memakainya**: di APK baru penomoran SKU yang dihitung Rust.
- APK uji (folder `app/`) memakai UI asli Stoky, ID `com.stoky.kyy.uji`. Unduh dari artefak `stoky-uji-apk` di GitHub Actions.
- `android-kotlin/` (UI Compose) tidak lagi dibangun.
- `core-py/` dibekukan. Cloudflare Worker tetap JavaScript.
- Tahap 4: isi backup sama dengan JavaScript, tetapi urutan kunci JSON diurutkan abjad. Belum disambungkan ke UI/JNI.
- Tahap 5: skala gambar, JPEG, ML Kit, dan panggilan Worker tetap di sisi aplikasi; Rust hanya mengolah piksel mentah dan teks. Belum disambungkan ke UI/JNI.
- Tes inti Rust kini juga dijalankan di emulator Android (CI `android-core-test`). Belum di HP sungguhan.
- Aplikasi (JS): koreksi merek untuk OCR lokal (`fixOcrBrands`) dan animasi geser tab baru. `fixOcrBrands` belum ada di Rust (masukkan di tahap 7).
