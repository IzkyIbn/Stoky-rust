# Status proyek

## Versi saat ini

- PR [#36](https://github.com/IzkyIbn/Stoky-rust/pull/36) dan [#37](https://github.com/IzkyIbn/Stoky-rust/pull/37) sudah tergabung ke `main`.
- Tag `rilis-1.7.1` menghasilkan draft [Stoky 1.7.1](https://github.com/IzkyIbn/Stoky-rust/releases/tag/untagged-93283a96b22e61b96db7) dengan application ID `com.stoky.r`.
- [CI rilis](https://github.com/IzkyIbn/Stoky-rust/actions/runs/51236287052) lulus, termasuk build bertanda tangan dan smoke test emulator Android 34.
- Draft 1.7.0 menggunakan ID lama `com.stoky.kyy`. Gunakan draft 1.7.1 untuk ID baru.

## Cakupan dan batasan

- Pemilik menerima emulator Android 34 sebagai cakupan pengujian final. Perangkat fisik dan backup toko asli belum diuji.
- OCR dan AI diuji dengan nota contoh. Pemeriksaan merek dan tipe dapat gagal saat kuota Gemini habis. UI meminta pengguna memeriksa hasil.
- Perpindahan ke ID baru memerlukan Backup JSON dan restore. Log aktivitas tidak ikut dalam backup.
- Pembatasan permintaan AI berlaku per UID dan per instance Worker. Identitas anonim dapat dibuat ulang.

## Pekerjaan lanjutan

Lihat [daftar temuan](BUG.md) dan [issue rilis](https://github.com/IzkyIbn/Stoky-rust/issues/30). Draft 1.7.1 belum dipublikasikan.

[Riwayat status Desember 2026](history/STATUS-2026-12.md) menyimpan catatan tahap migrasi sebelumnya.
