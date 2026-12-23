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

## APK uji (folder `app/`)

UI asli Stoky v1.6.20.1 (Capacitor) dengan inti Rust dipasang di `window.StokyRust`. Saat ini baru penomoran SKU yang dihitung Rust; modul lain dipindah bertahap. Folder `android-kotlin/` (UI Compose) tidak lagi dibangun. APK: artefak `stoky-uji-apk`, ID `com.stoky.kyy.uji`.

## Migrasi inti (UI menunggu inti selesai)

- [x] Tahap 1: merek, pencarian/filter, dasbor (`core-rs/src/catalog.rs`)
- [x] Tahap 2: SKU lanjutan dan Kesehatan Data (`core-rs/src/health.rs`)
- [x] Tahap 3: transaksi, riwayat, data lama (`core-rs/src/tx.rs`)
- [x] Tahap 4: backup dan ekspor CSV (`core-rs/src/export.rs`)
- [x] Tahap 5: sisa logika nota dan penajaman foto (`core-rs/src/{enhance,verify,ocr}.rs`)
- [x] Tahap 6: saran sparepart (`core-rs/src/suggest.rs`)
- [ ] Tahap 7: audit paritas
- [ ] Tahap 8: UI

`core-py` dibekukan; Worker tetap JavaScript.
