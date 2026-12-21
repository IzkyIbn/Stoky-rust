# Stoky Native — migrasi bertahap (Kotlin + Rust + Python)

Sumber: Stoky v1.0.10 (Capacitor/JavaScript). Pendekatan: **inti logika dipindah dulu, UI belakangan**, dengan bukti
paritas terhadap kode JS asli (`parity/golden.json` dihasilkan dengan menjalankan JS asli).

| Bagian | Bahasa | Status |
|---|---|---|
| CSV, backup, kategori, status stok, parser nota OCR & AI | Python `core-py/` | **Lulus 8/8 uji paritas (105 kasus)** |
| Bagian yang sama | Rust `core-rs/` | Ditulis, **belum dikompilasi** (tidak ada rustc di sandbox) → CI |
| Jembatan JNI + model data | Rust (`jni_bridge.rs`) + Kotlin `android-kotlin/` | Ditulis, belum dikompilasi |
| Tools CLI (validasi backup/CSV, analisis nota) | Python `tools/` | Siap |
| UI (Home, Stok, Kasir, Pengaturan, OCR ML Kit) | Kotlin Compose | **Tahap 2** (belum dikerjakan) |
| Worker AI Gemini (`backend-py/`) | JS → Python | **Selesai: 11/11 uji lulus**, termasuk paritas dengan worker.js asli |

Uji: `cd core-py && python -m unittest discover -s tests -v` · `cd core-rs && cargo test --release`
