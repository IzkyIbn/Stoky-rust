# Stoky Native — migrasi bertahap (Kotlin + Rust + Python)

Sumber: Stoky v1.6.20.1 (Capacitor/JavaScript). Pendekatan: **inti logika dipindah dulu, UI belakangan**, dengan bukti
paritas terhadap kode JS asli (`parity/golden.json` dihasilkan dengan menjalankan JS asli).

| Bagian | Bahasa | Status |
|---|---|---|
| CSV, backup, kategori, status stok, parser nota OCR & AI | Python `core-py/` | **Lulus 9/9 uji paritas** (disamakan dengan v1.6.20.1) |
| Bagian yang sama | Rust `core-rs/` | **Lulus 9/9 uji paritas** |
| Jembatan JNI + model data | Rust (`jni_bridge.rs`) + Kotlin `android-kotlin/` | Ditulis, belum dikompilasi |
| Tools CLI (validasi backup/CSV, analisis nota) | Python `tools/` | Siap |
| UI (Home, Stok, Kasir, Pengaturan, OCR ML Kit) | Kotlin Compose | **Tahap 2 berjalan:** Dasbor, Stok, Kasir, Riwayat, backup/restore, impor CSV. OCR/AI belum |
| Worker AI Gemini (`backend-py/`) | JS → Python | **Selesai: 11/11 uji lulus**, termasuk paritas dengan worker.js v1.0.10; **belum** disamakan dengan v1.6.20.1 (multi API key) |

Uji: `cd core-py && python -m unittest discover -s tests -v` · `cd core-rs && cargo test --release`

## Belum dipindahkan dari v1.6.20.1

Gabung baris kembar dan panel Kesehatan Data, filter merek, pembaruan Worker (multi API key), perbaikan gambar nota, verifikasi model HP, saran barang, smart stock, serta UI OCR/AI.

## APK uji

Unduh artefak `stoky-uji-apk` dari GitHub Actions. ID aplikasinya `com.stoky.kyy.uji`, jadi terpisah dari Stoky lama. Butuh Android 8.0+. Kunci debug berbeda tiap build: sebelum memasang build baru, backup JSON lalu copot yang lama.

## Perilaku lama yang ikut terbawa

Impor CSV dengan header tetapi tanpa kolom SKU memakai kolom pertama sebagai SKU (sama dengan aplikasi JavaScript). Sementara ini, sertakan kolom SKU (boleh dikosongkan) atau pakai template CSV.
