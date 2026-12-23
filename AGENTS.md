# STOKY — Project Memory & Active Mission

Diperbarui: 2026-12-24

## Arahan aktif pemilik proyek (`tugas.txt` lengkap)
Arahan aktif mengacu pada versi lengkap `c:\Users\ibnus\Downloads\Programs\tugas.txt`:

1. **Full Authority (eksekusi otonom)**:
   - Ambil keputusan teknis rutin secara mandiri, perbaiki akar masalah langsung, dan laporkan hasil akhir berbasis bukti.
   - Jangan melakukan commit, push, merge, release, atau deployment produksi baru tanpa persetujuan eksplisit pemilik.
   - GitHub Actions CI proyek `Stoky-rust` tetap nonaktif. Jangan mengaktifkan atau memicu workflow.

2. **Full Bug Hunting**:
   - Audit & perbaiki frontend, backend, database, API, login/auth, security, performance, memory leak, build, dependencies, UI, routing, dan responsivitas.

3. **Futuristic UI/UX**:
   - Modern, minimalis, futuristik, premium, responsif HP/tablet/desktop, konsisten warna/tipografi/spacing/ikon, animasi halus (`StokyMotion`), navigasi sederhana.
   - Referensi visual: `IzkyIbn/Stoky` `v1.7.50.1` (*Solar Gold*, *Color Studio*, *Glass Lab*, Donut Chart kesehatan stok, raised center `Home` navbar, folder kategori + count badges, logo toko lokal).
   - Standar aksesibilitas WCAG 2.2 AA (`ColorContrast.kt`, semantic `selected`, touch target >= 44dp).

4. **Fitur Khusus Teknisi HP**:
   - Manajemen stok komponen HP (kategori, SKU, harga, supplier, lokasi penyimpanan, kompatibilitas model/kode/varian).
   - Stok masuk, keluar, opname, retur karantina, dan riwayat transaksi atomik (Room v4).
   - Peringatan stok menipis & kosong (WorkManager).
   - Pencarian berdasarkan merek & model HP + katalog saran sparepart & riwayat servis.

5. **Smart Phone Scanner**:
   - Scan bagian belakang HP dengan kamera (CameraX) atau pilih foto galeri.
   - Kenali merek & kemungkinan model melalui OCR lokal (ML Kit Text Recognition).
   - Verifikasi terhadap katalog perangkat lokal (`sparepart-catalog.json`) + tautan pencarian HTTPS opsional (tanpa mengirim data stok/pribadi).
   - Tampilkan informasi HP & komponen relevan.
   - Cocokkan otomatis dengan database stok STOKY (termasuk `+ Kasir`).
   - Tampilkan status eksplisit **TERSEDIA**, **TIDAK TERSEDIA**, atau **BELUM TERDAFTAR** beserta jumlah stok aktual.
   - Sediakan alternatif pencarian manual jika scan gagal.

6. **Research, Skills & Plugins**:
   - Gunakan skill & plugin yang relevan secara jujur (jangan mengarang hasil plugin/skill yang belum terhubung atau tidak ada).
   - Catat status `PASS`, `FAIL`, `BLOCKED`, `NOT_RUN` pada `STATE.md` dan laporan akhir.

7. **Final Quality Gate**:
   - Perbarui seluruh laporan dan `STATE.md`.
   - Tidak ada klaim tanpa bukti.

## Catatan berkas referensi misi
- `MASTER.md`, `QUALITY_STANDARDS.md`, dan `STATE.md` belum tersedia di repositori sebelum misi ini; `STATE.md` dibuat sebagai ringkasan status kualitas & bukti verifikasi.

## Status teknis terkini
- Aplikasi utama: **Android Native** di `android-kotlin/` (Kotlin 2.2.21, Jetpack Compose Material 3, Room 2.8.4 v4, Hilt 2.57.2, DataStore, WorkManager, CameraX 1.4.2, ML Kit 16.0.1).
- Worker Cloudflare `divine-river-db90` sudah terdeploy dengan Durable Object `AI_BUDGET` (100 panggilan/hari UTC) dan 16 secret utuh.
- Secret signing release (`STOKY_KEYSTORE_*`) berada di GitHub Actions Secrets `IzkyIbn/Stoky-rust`.
- Catatan keamanan: `usesCleartextTraffic="false"`, XXE SAX features disabled di `Spreadsheet.kt`, HTTPS-only + `clearSession()` di `OnlineReceiptClient.kt`, cleanup handler/cache di `LegacyStorageReader.kt`, `allowBackup="false"`.
