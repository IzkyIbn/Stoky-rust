# Aplikasi Stoky

Folder ini memuat UI web, proyek Android Capacitor, plugin native, dan Cloudflare Worker untuk fitur AI.

## Menyiapkan aplikasi

Dari folder `app/`, gunakan Node.js 20 dan jalankan:

```sh
npm ci
npm run test
npx cap sync android
```

Build Android juga memerlukan JDK 17, Android SDK, dan library Rust untuk ABI target. [Workflow CI](../.github/workflows/ci.yml) membangun library tersebut dan menjalankan pengujian emulator. Signing release menggunakan GitHub Actions Secrets.

## Dokumentasi

- [Panduan teknis](docs/panduan-teknis.md)
- [Aturan SKU dan data](docs/sku-dan-data.md)
- [Saran sparepart](docs/saran-sparepart.md)
- [Konfigurasi Worker AI](docs/worker-ai-keys.md)
- [Catatan rilis](RELEASE-NOTES.md)
- [Repo utama](../README.md)
