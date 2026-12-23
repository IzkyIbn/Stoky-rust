# Panduan kontribusi

## Alur kerja

1. Mulai dari `main` terbaru dan buat branch untuk perubahan.
2. Jaga perubahan tetap terkait dengan tujuan PR.
3. Jika mengubah JavaScript yang memiliki salinan di `parity/legacy-js/`, perbarui salinannya juga.
4. Buka PR ke `main` dan jelaskan perubahan, dampak, serta hasil pemeriksaan yang sudah dijalankan.

## Pemeriksaan

Workflow [CI](.github/workflows/ci.yml) menjalankan pemeriksaan JavaScript, Rust, Python, browser, dan Android. Perintah yang tersedia untuk pemeriksaan lokal meliputi:

```sh
cd app
npm ci
npm run test
```

```sh
cd core-rs
cargo test --release
```

Gunakan [panduan teknis](app/docs/panduan-teknis.md) untuk build Android dan signing. Simpan kunci, credential, dan keystore di penyimpanan rahasia yang sesuai.

## Dokumentasi

Perbarui [status proyek](status/STATUS.md) dan [daftar temuan](status/BUG.md) bila perubahan memengaruhi status rilis atau bug.
