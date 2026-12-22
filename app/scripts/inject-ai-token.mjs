#!/usr/bin/env node
// Menyuntikkan token Worker AI dari environment build ke www/js/01-config.js.
// Dipakai oleh .github/workflows/build-apk.yml: nilai asli hanya ada di GitHub Actions Secret
// "AI_APP_TOKEN", sedangkan repo (yang publik) tetap memuat placeholder kosong.
// Nilai token tidak pernah dicetak ke log.
//
// Pemakaian:
//   node scripts/inject-ai-token.mjs www/js/01-config.js
//   node scripts/inject-ai-token.mjs android/app/src/main/assets/public/js/01-config.js --verify
import fs from 'node:fs';

const args = process.argv.slice(2);
const verifyOnly = args.includes('--verify');
const target = args.find((a) => !a.startsWith('--')) || 'www/js/01-config.js';
const PLACEHOLDER = "const AI_APP_TOKEN = '';";
const token = (process.env.AI_APP_TOKEN_SECRET || '').trim();
const singleQuote = (value) => `'${value.replace(/\\/g, '\\\\').replace(/'/g, "\\'")}'`;

const readTarget = () => {
  if (!fs.existsSync(target)) {
    console.error(`Gagal: berkas konfigurasi tidak ditemukan: ${target}`);
    process.exit(1);
  }
  return fs.readFileSync(target, 'utf8');
};

const source = readTarget();

if (token === '') {
  if (verifyOnly && !source.includes(PLACEHOLDER)) {
    console.error(`Gagal: Secret AI_APP_TOKEN kosong, tetapi ${target} tidak memuat placeholder kosong.`);
    process.exit(1);
  }
  console.log('::warning::Secret AI_APP_TOKEN kosong di build ini');
  console.log('PERINGATAN: Secret AI_APP_TOKEN belum diisi, jadi APK dibangun tanpa token dan alamat Worker AI masih bisa dipanggil siapa pun. Isi Secret APP_TOKEN di Worker Cloudflare dan Secret AI_APP_TOKEN di GitHub dengan nilai yang sama.');
  process.exit(0);
}

const injected = `const AI_APP_TOKEN = ${singleQuote(token)};`;

if (verifyOnly) {
  if (!source.includes(injected)) {
    console.error(`Gagal: token Worker AI tidak ikut ter-bundle di ${target}. Periksa urutan langkah injeksi token sebelum "Sync Capacitor Android".`);
    process.exit(1);
  }
  console.log(`PASS: token Worker AI ter-bundle di ${target} (nilai tidak ditampilkan).`);
  process.exit(0);
}

if (!source.includes(PLACEHOLDER)) {
  console.error(`Gagal: placeholder ${PLACEHOLDER} tidak ditemukan di ${target}.`);
  process.exit(1);
}

fs.writeFileSync(target, source.replace(PLACEHOLDER, injected), 'utf8');

if (!readTarget().includes(injected)) {
  console.error(`Gagal: token Worker AI gagal disuntikkan ke ${target}.`);
  process.exit(1);
}

console.log(`PASS: token Worker AI disuntikkan ke ${target} dari GitHub Actions Secret (nilai tidak ditampilkan).`);
