# Stoky 1.7.1 — Package Android baru

- Android application ID berubah dari `com.stoky.kyy` menjadi `com.stoky.r`.
- Android memasang ID baru sebagai aplikasi terpisah. Ekspor Backup JSON dari aplikasi lama, copot aplikasi lama, pasang versi baru, lalu pulihkan backup.

# Stoky 1.6 — Saran Sparepart profesional

- Android package: `com.stoky.kyy`
- Launcher label: `Stoky`
- Version: `1.6`. Workflow menulis `versionCode` `100005 + nomor run` dan `versionName` `1.6.<nomor-run>.<percobaan>`; nilai di `build.gradle` hanya cadangan untuk build lokal.
- Catatan historis: build APK v1.6 awal pernah memakai debug signing. Workflow debug otomatis yang dijelaskan pada catatan versi lama telah digantikan; konfigurasi terbaru membangun Release setelah signing key release tersedia.

## Perubahan

- Merek/nama HP, seri/keluarga, model perangkat, komponen dan kode model baterai dipisahkan dalam field yang mudah dibaca.
- Baterai spesifik A15 EB-BA156ABY, A16 EB-BA166ABY, OPPO A18 BLPA21 dan Redmi Note 10 BN59; A16 menampilkan peringatan perbedaan suffix pada sebagian katalog.
- Urutan kandidat menggunakan sinyal SKU stok lokal yang cocok dan berada di bawah ambang, kemudian jumlah sumber langsung untuk kode/model. Tidak menggunakan atau merekayasa angka penjualan.
- Rekomendasi tetap perlu verifikasi model/label fisik. A18K tidak dianggap resmi atau universal.
- LCD, baterai, dan komponen lain dikelompokkan terpisah. Penyimpanan kandidat memerlukan konfirmasi dan hanya mengubah daftar pengingat lokal.
- Mengikuti tema otomatis/manual aplikasi dan layout responsif.

## Verifikasi

- `npm test`: 104 lulus, 0 gagal.
- Browser smoke test: identitas kartu/kode baterai, sinyal stok, konfirmasi simpan/hapus, tidak ada perubahan qty, tema terang/gelap, portrait/narrow/landscape, tanpa error JS atau overflow horizontal.
- Catatan historis APK debug v1.6: package `com.stoky.kyy`, label `Stoky`, version `1.6` / code `7`, signature valid. Build release dengan signing keystore tidak dijalankan dalam lingkungan edit ini karena Android SDK/keystore tidak tersedia; GitHub Actions memverifikasi APK pada build release.
- Instalasi fisik pada Xiaomi belum dilakukan.
- **Penting saat mengganti v1.5:** sertifikat debug APK v1.6 berbeda dari v1.5, jadi Android tidak dapat memasangnya sebagai pembaruan langsung. Ekspor backup JSON terlebih dahulu, uninstall versi lama, instal APK v1.6, lalu impor backup. Log aktivitas tidak ikut backup JSON (ambang global ikut sejak perbaikan backup).

Lihat `docs/saran-sparepart.md` untuk sumber, tanggal tinjau 21 Desember 2026 dan batas metodologi.

## Perbaikan Backup/Restore JSON (v1.6)

- Backup JSON di APK kini memakai Storage Access Framework (`CsvExportPlugin` menerima `mimeType` JSON). Sebelumnya memakai unduhan `<a download>` yang tidak bekerja di WebView Android, tetapi tetap mencatat "Backup JSON" ke log.
- Backup menyertakan ambang stok global (`stockSettings`) dan metadata (`schema` 2, jumlah barang); nama berkas memuat tanggal.
- Restore divalidasi dan dibersihkan, meminta konfirmasi sebelum mengganti stok, menolak berkas tanpa barang valid, mengosongkan keranjang, dan memulihkan nama toko serta ambang global.
- Label Restore JSON dapat dioperasikan dengan keyboard (Enter/Spasi).
- Tes: `npm test` 109 lulus. Uji browser (Chromium) menjalankan 24 skenario backup/restore dan 79 (desktop) / 78 (HP) pemeriksaan fungsi tombol, semuanya lulus (`tests/e2e/`).
- Belum diuji: build APK dan penyimpanan nyata di perangkat Android (tidak ada compiler Java/Android SDK di lingkungan ini).

## Pencarian: harga modal + optimasi (v1.6.1)

- Kartu **Hasil Pencarian** kini menampilkan *Harga modal* dan *Harga jual* berdampingan. Saran pencarian Inventaris menampilkan "Modal Rp …". Di Kasir, modal hanya tampil pada mode **Masuk/Restock**; pada mode **Keluar/Jual** tidak ditampilkan agar tidak terlihat pelanggan.
- Pencarian di-*debounce* 110 ms: render penuh (KPI, tabel, kartu) sekali per jeda mengetik, bukan tiap huruf. Kartu hasil dibatasi 80 teratas (teks jumlah tetap menyebut total hasil).
- Berkas: salinan `android/app/src/main/assets/public` dihapus dan di-`.gitignore` (dibuat ulang oleh `cap sync`); PNG pratinjau dikompres ke palet 256 warna (~1,1 MB → ~0,4 MB).
- Tes: `npm test` 109 lulus; e2e browser `search_cost.py` 9 lulus, `backup_restore.py` 24, `all_buttons.py` 79 (desktop) / 78 (HP).

## File aplikasi tidak muncul di Galeri (v1.6.2)

- `MainActivity.hideAppFilesFromGallery()` membuat berkas `.nomedia` di folder milik aplikasi (`Android/data/com.stoky.kyy/files`, `…/files/Pictures`, dan cache eksternal) saat aplikasi dibuka. Foto nota dari kamera dan berkas sementara tidak lagi diindeks Galeri/MediaStore. Folder yang baru ditandai dipindai ulang agar entri lama yang terlanjur muncul hilang.
- Folder **Pictures publik tidak disentuh**, jadi foto pribadi pengguna tetap tampil di Galeri.
- Plugin OCR (ML Kit) memproses gambar di memori dan tidak menulis berkas; ekspor CSV/JSON memakai pemilih lokasi (SAF) sehingga bukan gambar.
- Tes: `npm test` 111 lulus (termasuk pemeriksaan sumber). `MainActivity` dikompilasi (JDK 21) dengan kelas Android tiruan dan dijalankan: `.nomedia` terbuat di 3 folder, tidak dibuat ulang pada pemanggilan kedua, foto lama tidak dihapus.
- Belum diuji: perangkat Android nyata. Galeri sebagian merek (mis. Xiaomi) bisa butuh beberapa menit atau buka-tutup Galeri sebelum entri lama hilang.

## Pipeline APK debug sementara, Kasir live, dan izin Android (sebelum signing release)

- Pada revisi historis ini, workflow menghasilkan APK debug installable tanpa GitHub Secrets/keystore, memverifikasi signature, lalu mengunggah `.apk` sebagai prerelease dan artifact. Revisi signing release terbaru di bagian akhir menggantikan jalur ini.
- Kasir menampilkan stok terkini per barang di keranjang dan memperbarui daftar/baris otomatis setelah stok berubah; perubahan lokal (tambah/kurang, transaksi, impor/restore), saat Kasir dibuka, serta pembaruan inventaris pada tab aplikasi lain tidak perlu reload manual.
- Build debug tidak memakai R8/resource shrinking dari konfigurasi release; aset HTML/JavaScript WebView juga tidak diobfuscate. Signature bukan jaminan anti-modifikasi mutlak.
- Debug key yang dibuat di runner dapat berbeda antar-run. Android mungkin menolak update; backup data lokal sebelum uninstall karena uninstall menghapus data aplikasi.
- Manifest aplikasi hanya mendeklarasikan `INTERNET`; APK hasil merge juga membawa `ACCESS_NETWORK_STATE` dan izin internal AndroidX dari dependensi. Tidak ada izin `CAMERA`/storage/media luas; foto dibuka lewat system camera/file picker, backup/ekspor lewat Storage Access Framework.
- Build lokal terverifikasi: `assembleDebug` berhasil dengan JDK 17 / Android SDK API 34; APK `com.stoky.kyy`, `1.6-debug.1.1`, signature debug valid. Package ID tetap sama dengan ZIP sumber asli.
- Validasi: `npm test` 111 lulus, 0 gagal; YAML dan seluruh blok bash workflow lolos syntax check. Uji lokal ini tidak membuat atau mengunggah GitHub Release; unggahan Release dijalankan saat workflow dipush/dijalankan di GitHub.
- Lihat `docs/panduan-teknis.md` untuk langkah menjalankan workflow, mengunduh APK dari tab Releases (atau Actions artifact), membuat Backup JSON, serta batasan signature debug dan pembaruan.


## UI Home dan Pengaturan (21 Desember 2026)

- Di Home, **Impor Barang** menggantikan **Export CSV**; Export CSV tetap ada di tab Stok.
- Tombol **+ Tambah Barang** diposisikan pada header bagian Stok, tepat di samping judul inventaris; satu entry point ini lebih kontekstual daripada tombol global atau tombol duplikat.
- Halaman **Pengaturan** bergaya kartu profil menyatukan edit nama toko, edit logo, tema otomatis/terang/gelap, pintasan layar utama, dan akses log. Entry edit lama di header dihilangkan.
- Navigasi Pengaturan memakai ikon gerigi outline minimalis futuristik tanpa label visual; `aria-label`, tooltip, dan teks tersembunyi untuk pembaca layar tetap disediakan.
- Nama toko dan logo header diperbesar lagi. Logo dapat diedit hanya melalui Pengaturan dan tetap ditampilkan bulat seperti foto profil.
- `npm test`: 113 lulus, 0 gagal; tes baru mencakup lokasi aksi Home/Stok dan aksesibilitas ikon Pengaturan.


## Catatan perubahan otomatis pada GitHub Release (21 Desember 2026)

- Workflow mengambil histori penuh dan meminta GitHub membuat catatan perubahan dari commit/PR sejak Release sebelumnya.
- Halaman Release menyebut nama file APK, versi aplikasi, identitas package, serta catatan signature debug dan risiko uninstall.
- Jika API GitHub tidak tersedia atau belum ada histori Release, workflow fallback ke ringkasan commit sejak tag terbaru atau 20 commit terbaru; tanpa histori pun Release tetap memiliki catatan fallback yang jelas.
- `docs/panduan-teknis.md` menjelaskan perilaku catatan otomatis. Tidak ada credential/secrets tambahan; memakai token bawaan workflow yang sudah diperlukan untuk membuat Release.


## Runtime GitHub Actions Node.js 24 (21 Desember 2026)

- Memperbarui `actions/checkout` ke v7.0.1, `actions/setup-node` ke v7.2.0, `actions/upload-artifact` ke v7.0.0, dan `softprops/action-gh-release` ke v3.1.0. Manifest resmi masing-masing menyatakan runtime `node24`.
- Node.js 20 tetap dipakai sebagai versi Node proyek saat menjalankan `npm test`; ini bukan runtime JavaScript action dan bukan sumber warning deprecation di screenshot.
- Tetap mempertahankan APK debug, catatan perubahan otomatis pada Release, pengunggahan artifact, serta UI Pengaturan sebelumnya.


## OCR/AI mencocokkan nama ke Stok (21 Desember 2026)

- OCR dan AI sekarang menggunakan pencocokan nama ternormalisasi untuk variasi aman (kapitalisasi, spasi/tanda baca, `LCD+TS`, dan tanda hubung kode) lalu memakai nama kanonis serta ID/SKU barang Stok yang sudah ada.
- Kandidat fuzzy hanya dipakai bila mutunya sama dan satu kandidat menang jelas. Bila ada duplikat/hasil seri, pratinjau menampilkan daftar kandidat dan tombol impor tetap terkunci sampai dipilih.
- Barang beda mutu/model tidak disatukan; pencocokan pratinjau tidak mengubah stok. Opsi Gabung/Timpa/Lewati tetap menentukan aksi saat tombol Impor ditekan.
- Versi build lokal default dinaikkan ke `1.6-debug.3.1` (versionCode `100003`); workflow GitHub tetap memberi versi unik per run.
- Tes regresi mencakup tautan OCR dan AI ke ID stok, nama kanonis, ketidakubahan stok sebelum impor, serta kasus ambigu dan pencegahan penggabungan mutu/model berbeda.


## Pintasan APK melalui launcher Android (21 Desember 2026)

- Tombol Pengaturan sekarang menggunakan bridge native Capacitor `HomeShortcut` dan AndroidX `ShortcutManagerCompat`, bukan prompt instalasi browser/PWA. Launcher menerima request lalu meminta izin pengguna untuk menambahkan ikon Stoky.
- Bridge mengecek dukungan pin launcher, mengenali pintasan yang sudah ada, dan menampilkan fallback informatif bila launcher tidak mendukung atau gagal merespons. Persetujuan pengguna tidak dilewati.
- Workflow Android menyalin dan memvalidasi `ShortcutPlugin.java`; package `com.stoky.kyy` dan izin minimal tetap dipertahankan.
- Target build lokal dinaikkan ke versionCode `100004`, versionName `1.6-debug.4.1`.
- Perangkat Xiaomi 2201117TG melaporkan Android 16 / API 36 dan launcher Infinity-X (`com.android.launcher3`); build APK dapat diuji lokal, namun prompt native belum diverifikasi langsung pada perangkat.


## GitHub Release APK release dan ringkasan update langsung (21 Desember 2026)

- Workflow tidak lagi menerbitkan APK debug sebagai Release. Ia membangun `assembleRelease`, memverifikasi tanda tangan terhadap sertifikat keystore release, lalu membuat Release biasa (bukan prerelease) dengan file `StokHP-release-<run>-<attempt>.apk`.
- Kunci release dibaca dari GitHub Actions Secrets, tidak ditaruh di repo. Jika signing secrets tidak lengkap atau sertifikat tidak cocok, workflow berhenti dan tidak mengunggah APK.
- Body halaman GitHub Release sekarang berisi ringkasan perubahan sederhana dalam Bahasa Indonesia berdasarkan berkas sumber yang berubah sejak tag sebelumnya; tidak mengandalkan tautan `Full Changelog`. Jika sumber tidak cukup, digunakan fallback yang jujur.
- APK mempertahankan package `com.stoky.kyy`, menggunakan versionCode `100005` dan versionName `1.6-release.5.1` pada sumber kerja; workflow memakai versi unik per run dengan format `1.6.<nomor-run>.<percobaan>`.
- APK Release bertanda tangan release belum dapat dibangun di lingkungan ini karena keystore/secrets dan akses ke pengaturan repository GitHub tidak tersedia. Workflow harus dijalankan setelah secrets yang diperlukan tersedia.


## Perbaikan verifikasi ikon pada APK Release (21 Desember 2026)

- AAPT memaketkan adaptive icon sebagai compiled resource, sehingga workflow tidak lagi meminta `res/mipmap-anydpi-v26/ic_launcher.xml` atau foreground vector sebagai file XML asli di dalam APK.
- Pemeriksaan sekarang memastikan resource table APK benar-benar memuat launcher adaptive/round, foreground, monochrome, dan background, serta memeriksa ikon sumber kustom sebelum build.
- Signing APK, kecocokan SHA-256 sertifikat keystore, package, versionCode/versionName, dan urutan upload sesudah semua verifikasi tetap diwajibkan. Perubahan ini memperbaiki langkah validasi yang gagal pada run sebelumnya; belum membuktikan APK release baru telah diterbitkan.


## Penamaan rilis seragam (21 Desember 2026)

- Tag, judul rilis, versionName, dan nama berkas APK kini memakai versi yang sama: tag `v<versi>` (mis. `v1.6.16.1`), judul rilis `Stoky <versi>`, dan berkas `StokHP-<versi>.apk`. Pola lama `release-<run-id>-<percobaan>` dan `debug-build-*` tidak dipakai lagi, sehingga halaman Releases tidak lagi menumpuk tag acak.
- Artifact Actions memakai nama yang sama dengan berkas APK (`StokHP-1.6.<nomor-run>.<percobaan>`).


## Autentikasi Worker AI

- Aplikasi membuat sesi Firebase Anonymous Auth dan mengirim ID token berumur pendek ke Worker. Worker memvalidasi token melalui Firebase Auth sebelum menerima permintaan AI.
- Konfigurasi Firebase Web API key dibundel di APK dan bersifat publik; akses Worker bergantung pada validasi token, bukan kerahasiaan API key.
- Batas 60 permintaan per UID per jam berada di memori tiap Worker instance. Karena akun anonim dapat dibuat ulang, konfigurasi ini bukan batas biaya yang tahan penyalahgunaan; aktifkan rate limiting Cloudflare sebelum pemakaian publik besar.

## Perbaikan SKU, pencarian merek, baris dobel nota, dan geser antar tab (22 Desember 2026)

- **SKU tidak lagi kembar.** Penyebabnya `formatSku()` dobel di jalur simpan barang (`www/js/05-export-settings.js`) sehingga nomor yang dihasilkan selalu `SKU-001`. Sekarang dialog Tambah/Edit memakai `nextSkuFrom(others)`: nomor bebas berikutnya (tertinggi + 1, atau celah kosong bila ada), jadi kode kembar baru tidak lahir lagi. Barang lama yang sudah kembar tetap bisa dibuka dan diedit.
- **Kasir tidak lagi salah ambil barang.** Memindai kode yang dipakai lebih dari satu barang tidak langsung mengambil baris pertama. Kasir menolak sementara, menampilkan pilihan barang yang memakai kode itu, dan mencatat peringatan; kode unik tetap langsung masuk keranjang.
- **Saran nomor pada `Rapikan SKU` tidak buntu.** Saran nomor pengganti memakai nomor bebas, bukan nomor yang masih terpakai.
- **Pencarian merek konsisten.** Akar masalah `"samsung"` mengembalikan 0 hasil padahal chip merek menampilkan 1 barang adalah `formatSku` dobel yang sama pada jalur ekspor/pencarian. Penyaring hasil kini memeriksa nama, SKU, merek HP, merek part, catatan, dan merek yang terdeteksi dari nama, sehingga kotak pencarian, chip, dan daftar hasil selalu sepakat.
- **Pengenalan merek diperluas dan diamankan.** Varian baru dikenali: `Legion Duel` (Lenovo/Legion), `Moto One Fusion` dan `Moto Z3` (Motorola). Pencocokan kini memakai batas kata, jadi `Pocong` tidak lagi terbaca Xiaomi dan `Pineapple` tidak lagi terbaca iPhone. 16 merek utama tidak berubah.
- **Baris dobel dari foto nota yang bertumpuk dibuang.** Bila satu nota difoto dua kali (tumpang tindih), baris yang sama tidak lagi dihitung dua kali — contoh kasus Rp 1.963.000 menjadi Rp 1.953.000 sesuai nota. Pembuangan hanya berlaku untuk baris yang benar-benar sama dan bersebelahan; baris berbeda yang mirip tetap dipertahankan, dan bila jumlah bacaan mentah sudah cocok dengan jumlah item di nota, pembuangan dibatalkan dan pengguna diminta memeriksa foto.
- **Harga jalur cadangan Workers AI/Llama diperbaiki.** Angka yang sebenarnya jumlah baris nota (mis. `12.000` untuk `2 x 6.000`) kini dikenali dan dipakai sebagai harga satuan; harga yang tidak terbaca dibiarkan `0` dan ditandai perlu dicek, bukan dikarang; harga dari AI yang jauh berbeda dari hasil OCR tidak menimpa harga yang sudah lolos cek hitung.
- **Fitur geser antar tab (swipe).** Pindah tab dengan menggeser jari, tetikus, atau trackpad dua jari. Berlaku di HP layar kecil sampai desktop, ambang geser 17% lebar layar (dijepit 56-140 px), gerakan vertikal dibiarkan sebagai scroll, isian/tombol/tabel lebar/modal dikecualikan, indikator tab (rail dan navigasi bawah) ikut sinkron lewat `switchView`, dan `prefers-reduced-motion` dihormati (tanpa animasi). Animasi slidenya 260 ms dengan tarikan terbatas 28 px, jadi konten tidak pernah jauh dari tempatnya.
- **Tes.** `npm test` hijau seluruhnya, 0 gagal: 220 tes berhitung (dari 189) — 145 tes aplikasi, 31 SKU, 26 Worker multi-kunci, dan 18 tes baru `tests/swipe-tabs.test.js` — ditambah rangkaian pemeriksaan release dan izin Android yang sudah ada. Tes baru menjalankan jalur error/edge-case: nomor SKU unik, penolakan kode kembar di kasir, pencarian merek, dedupe baris nota dari foto bertumpuk, harga cadangan Workers AI, dan aturan geser tab pada DOM tiruan.

## Regresi v1.6.19.1 dibereskan: merek "itel" dan geser tab di HP (22 Desember 2026)

Dua temuan dari pemakaian APK `v1.6.19.1` di HP Android (Xiaomi 2201117TG) sudah diperbaiki dan diuji ulang di lapisan web terpaket dengan ukuran layar HP.

- **Merek "itel" tidak muncul walau barangnya ada.** Chip merek membandingkan ejaan resmi (`itel`) dengan ejaan apa adanya di data (`Itel`), jadi barang yang kolom mereknya ditulis dengan huruf besar di awal hilang dari hasil. Pembandingan merek kini tidak peduli huruf besar/kecil, dan ejaan merek yang dikenal diseragamkan saat dibaca. Bukti: pada data uji 6 barang, chip `itel` yang tadinya menampilkan 2 barang kini menampilkan 3 (termasuk "LCD Itel A60 / A70"), dan chip `Samsung` kini menemukan barang yang kolomnya ditulis `samsung` (0 → 1).
- **Daftar chip merek mengikuti isi data.** Merek yang dipakai di barang tetapi di luar 16 merek utama sekarang punya chip sendiri (contoh: `Advance`), dan ejaan yang berbeda tidak lagi menjadi chip ganda.
- **Geser antar tab tidak jalan di HP.** Browser Android membatalkan gestur (`pointercancel`) karena kawasan utama tidak "memesan" sumbu mendatar; di desktop hal itu tidak terlihat. Sekarang `touch-action: pan-y pinch-zoom` dipasang di `main` dan setiap panel tab (di CSS, dengan cadangan di skrip geser), gestur yang dibatalkan dipulihkan memakai gerakan terakhir yang sempat tercatat, dan tombol/kartu boleh menjadi titik awal geser karena di HP hampir seluruh layar tertutup kartu. Klik yang menyusul setelah geser mendatar dibatalkan supaya tombol di bawah jari tidak ikut tertekan. Scroll vertikal, tabel lebar, baris chip mendatar, dan dialog tetap aman.
- **Bukti uji di HP (viewport 393x851, sentuh nyata).** Geser kiri dari atas kartu/tombol berpindah tab, geser kanan kembali, baris chip merek tetap bisa digeser mendatar (0 → 343 px) tanpa pindah tab, geser atas-bawah tetap menggulir halaman (scrollY > 0) tanpa pindah tab, ketukan pada kartu tetap menyaring data, dan di ujung daftar tab tidak memutar.
- **Tes regresi otomatis.** 4 tes baru di `tests/swipe-tabs.test.js` (sumbu mendatar, pemulihan `pointercancel`, geser dari tombol + pembatalan klik, ketukan biasa) dan 2 tes merek di `tests/run-tests.js`. Keenam tes itu gagal pada `v1.6.19.1` dan lulus setelah perbaikan. `npm test` seluruhnya 226 lulus, 0 gagal.
