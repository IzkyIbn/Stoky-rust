# Panduan teknis Stoky

Dokumen ini memuat hal-hal teknis (build & rilis APK, signing, izin Android, Worker AI, pengujian).
Ringkasan aplikasi ada di [README](../README.md).

## Build APK release otomatis

GitHub Actions membuat APK **release bertanda tangan release** dan menerbitkannya sebagai GitHub Release biasa, bukan prerelease dan bukan APK debug. Keystore maupun password tidak disimpan di repository, arsip, atau chat. Workflow hanya memakai GitHub Actions Secrets; bila signing key tidak tersedia/lengkap, proses berhenti dengan pesan jelas dan tidak mengganti APK Release dengan APK debug.

## Siapkan signing key sekali

Di repository GitHub, buka **Settings → Secrets and variables → Actions**. Jika signing secrets yang diperlukan sudah tersedia, jalankan workflow saja. Jika belum, tambahkan empat secrets berikut dengan keystore release persisten yang akan dipakai untuk semua versi release mendatang:

- `STOKY_KEYSTORE_BASE64`: isi keystore `.jks`/`.keystore` yang dikodekan Base64.
- `STOKY_KEYSTORE_PASSWORD`: password keystore.
- `STOKY_KEY_ALIAS`: alias kunci di dalam keystore.
- `STOKY_KEY_PASSWORD`: password kunci. Jika sama dengan password keystore, secret ini boleh tidak diisi.

Jika sebelumnya menyimpan keystore Base64 sebagai `STOKY_RELEASE_KEYSTORE_BASE64`, workflow juga menerima nama itu. Masukkan semua nilai langsung ke GitHub Secrets, **jangan kirim ke chat atau commit ke repository**. Untuk pembaruan release tanpa uninstall, pertahankan keystore release yang sama di setiap run.

## Jalankan dan unduh APK

1. Push isi proyek ke branch `main`/`master`, atau buka **Actions → Build Release APK → Run workflow**.
2. Workflow menjalankan `npm test`, mengecek secrets dan keystore, membangun `assembleRelease`, lalu memverifikasi signature APK terhadap sertifikat keystore, package `com.stoky.kyy`, versi, izin, dan ikon.
3. Setelah run hijau, buka **Releases** dan unduh `StokHP-<versi>.apk` (mis. `StokHP-1.6.16.1.apk`) dari Assets pada rilis Stoky terbaru; tag rilis memakai format `v<versi>` (mis. `v1.6.16.1`). APK juga tersedia sebagai artifact Actions selama 14 hari (unduh ZIP artifact lalu ekstrak `.apk`). Body/deskripsi Release langsung memuat ringkasan singkat Bahasa Indonesia tentang perubahan yang terdeteksi dari berkas sumber sejak tag sebelumnya; bukan hanya tautan Full Changelog. Jika riwayat tidak tersedia, body memakai ringkasan fallback yang tidak mengarang fitur.

Setiap run memakai versionCode dan tag unik berformat `v<versi>`, dengan `<versi>` sama seperti versionName APK, sehingga tag, judul rilis, versi aplikasi, dan nama berkas APK selalu sejalan. GitHub Release dibuat sebagai rilis biasa (bukan prerelease) setelah verifikasi signing berhasil. Jika GitHub Secrets belum lengkap, workflow sengaja gagal sebelum build/publish; tidak ada fallback debug. GitHub Actions membutuhkan `contents: write` untuk menerbitkan Release.

## Tanda tangan dan pembaruan

APK Release harus ditandatangani dengan **keystore release yang sama** untuk pembaruan antarrilis. Jika sertifikat APK yang sudah terpasang berbeda (misalnya versi terpasang ditandatangani debug), Android mungkin menolak update; bila harus menghapus aplikasi lama lalu memasang yang baru, **uninstall menghapus seluruh data lokal**. Ekspor Backup JSON dari tab Stok terlebih dahulu, lalu impor kembali setelah instalasi. Backup memuat daftar barang, nama toko, dan ambang stok, tetapi tidak memuat log aktivitas.

Konfigurasi Release mengaktifkan R8 untuk mengoptimalkan kode Java/Kotlin dan menghapus resource yang tidak digunakan. HTML/JavaScript di dalam WebView tidak diobfuscate oleh R8; jangan menaruh API key atau data rahasia di aplikasi.

Package ID tetap `com.stoky.kyy`; jika aplikasi lama memakai package lain, Android akan memasangnya sebagai aplikasi terpisah.

## Izin Android yang digunakan

Aplikasi tidak meminta dialog izin runtime kamera/storage. Tombol **Ambil Foto** memakai input file `capture` yang menyerahkan pengambilan ke aplikasi kamera Android, sedangkan pilih foto/restore/ekspor memakai pemilih dokumen Android. Android mengelola izin kamera untuk aplikasi kamera yang dibuka dan memberikan akses hanya ke foto/file yang dipilih; bila pengguna membatalkan, Stoky tidak menerima foto dan OCR tidak berjalan. Stoky tidak membuka sensor kamera langsung atau membaca seluruh galeri. Karena itu, menambahkan `CAMERA` justru tidak diperlukan dan dapat mengganggu intent kamera pada Android baru.

Manifest aplikasi secara langsung hanya meminta `INTERNET`, izin normal yang diberikan saat pemasangan (tanpa prompt runtime), untuk fitur AI daring dan memuat layanan web. APK final juga mewarisi `ACCESS_NETWORK_STATE` normal dari dependensi Google/ML Kit untuk status koneksi/telemetri, serta izin internal AndroidX untuk dynamic receiver; keduanya bukan izin kamera, media, lokasi, atau izin sensitif yang meminta persetujuan pengguna. OCR ML Kit berjalan di perangkat dengan foto yang dipilih; penyimpanan backup/CSV melalui Storage Access Framework, jadi tidak perlu izin media/penyimpanan luas. Jika nanti ditambah akses kamera langsung di dalam aplikasi atau penyimpanan ke galeri, izin runtime spesifik harus diminta tepat saat fitur itu digunakan.

Rujukan: [Android, Minimalkan permintaan izin](https://developer.android.com/privacy-and-security/minimize-permission-requests) dan [Capacitor Camera, izin Android](https://capacitorjs.com/docs/apis/camera#android).

## Home, Log, OCR lokal, dan ikon launcher

Home berisi ringkasan stok dan tombol **Impor Barang** yang menggantikan Export CSV; Export CSV tetap tersedia di tab Stok. Riwayat aktivitas lengkap tidak diduplikasi di Home: di desktop buka dari sidebar, sedangkan di ponsel tersedia lewat kartu Aktivitas pada **Pengaturan**. Navigasi bawah ponsel menampilkan Home, Pencarian, Stok, Kasir, dan tombol Pengaturan berupa ikon gerigi saja. Ikon gerigi bergaya garis minimalis futuristik, tetap memiliki label pembaca layar dan tooltip.

Mode **Baca Nota (OCR)** memproses foto di perangkat. Ia mencoba dua versi gambar (grayscale/kontras dan hitam-putih Otsu), membandingkan jumlah barang, harga, subtotal, qty, serta Total nota, lalu memilih parse dengan skor struktur tertinggi. Hasil tetap dapat diedit dan baris yang belum terverifikasi/bermasalah tetap perlu dicek sebelum disimpan. Skor bukan jaminan akurasi. APK menggunakan Google ML Kit bawaan; browser memuat mesin Tesseract dari CDN, tetapi gambar tidak dikirim ke layanan OCR. Tombol **Baca Nota dengan AI** adalah fitur terpisah, mengirim foto ke Worker/Gemini dan membutuhkan internet.

Ikon launcher berwarna, round, monochrome Android 13+ serta PNG fallback semua disertakan. Perhatian: Capacitor membuat `drawable-v24/ic_launcher_foreground.xml` bawaan yang berisi maskot Android, dan Android 7+ memilih versi ber-kualifikasi itu, bukan vector ikon biasa. Paket ini sekarang menimpanya dengan ikon launcher kustom setelah `cap sync`. Workflow memvalidasi foreground sumber kustom, lalu mengecek resource table APK untuk memastikan launcher adaptive/round, foreground, monochrome, dan background benar-benar terpaket tanpa mengandalkan path XML sumber yang tidak ada sebagai file terpisah di APK. Ikon launcher Android adalah aset terpisah dari logo toko yang bisa diubah dari header aplikasi; keduanya tidak otomatis disinkronkan. Manifest menunjuk ikon adaptive/round dan label launcher **Stoky**.

## OCR di APK
APK memakai Google ML Kit (plugin Java di `android-native/`), model OCR ikut terpasang sehingga tidak perlu internet.
Di browser biasa aplikasi tetap memakai Tesseract.js. Status OCR menampilkan "OCR bawaan Android (ML Kit)" bila aktif.

## Membaca nota: satu tombol, tanpa pengaturan
Tekan **✧ Baca Nota dengan AI**. Alamat Worker AI sudah dipasang tetap di `www/js/01-config.js` (`AI_ENDPOINT`), jadi tidak ada lagi menu "Pengaturan AI", URL, atau token yang perlu diisi. Alurnya:
1. **Memperjelas foto otomatis** (`06c-image-enhance.js`): ketajaman tepi diukur; foto kecil/buram diperbesar, kontrasnya diregangkan, lalu ditajamkan (unsharp mask) dengan kekuatan sesuai tingkat buram (tajam / agak lembut / buram). Hanya operasi deterministik: foto **tidak** digambar ulang oleh AI generatif, karena itu bisa mengarang huruf yang tidak ada di nota. Bila hasil baca dari foto yang dipertajam kosong, foto asli dicoba sekali lagi.
2. **AI membaca nota** (Gemini lewat Worker): nama, qty, harga; angka diperiksa terhadap "Total" yang tercetak.
3. **Memeriksa merek & tipe HP** (`06d-model-verify.js` + aksi `verify` di Worker v9): setiap tipe (A60, Y35, Spark Go 2024, ...) ditanyakan ke Gemini dengan Google Search: benar-benar ada atau tidak. Hasilnya:
   - **ada**: tidak ada perubahan.
   - **tidak ada + usulan hampir sama** (beda paling banyak 1 karakter, mis. `Y2O` -> `Y20`): dikoreksi otomatis dan dicatat di alasan baris.
   - **tidak ada + usulan jauh / tanpa usulan**: tidak diubah, baris **kuning** dengan alasan tertulis di bawah nama ("tipe HP tidak ditemukan: ...").
   - **ragu** (kode pabrik/tipe langka): tidak ditandai, supaya tidak memenuhi layar dengan peringatan palsu.
   - Salah-eja **merek** yang jelas (`OPPQ`, `VLVO`, `REALMF`) dibetulkan lokal, tanpa AI.
4. **Pratinjau**: baris kuning = perlu dicek dengan foto; tombol Impor seperti biasa.

Cadangan: bila internet/Worker tidak terjangkau, OCR di perangkat (ML Kit di APK, Tesseract di browser) dijalankan otomatis. Tombol OCR manual dan "Buat Pratinjau" tetap ada.

Pemeriksaan yang sama berlaku untuk semua jalur:
- Dua model nota dikenali: tabel "Daftar Item" dan daftar "1. nama x1 Rp harga". Pada model daftar, angka Rp adalah **subtotal baris** (x3 Rp 12.000 = 3 pcs, @ Rp 4.000).
- Setiap nota diperiksa sendiri terhadap "Total" dan "Total Kuantitas" yang tercetak. Bila tidak cocok, status menampilkan **PERIKSA** beserta selisihnya. Satu nota yang terbagi di beberapa foto dijumlahkan sampai foto yang memuat Total.
- OCR dan AI mencocokkan nama hasil baca ke barang Stok: variasi aman pada kapitalisasi, spasi, tanda baca, `LCD+TS`, dan format kode dinormalisasi; nama kanonis dan ID/SKU stok yang ada dipakai agar tidak membuat barang duplikat. Mutu/model yang berbeda tidak disatukan. Jika ada lebih dari satu kandidat, impor ditahan sampai kamu memilih barang yang benar di pratinjau. Jumlah stok tidak berubah sebelum kamu menekan Impor; setelah itu perilaku gabung/timpa/lewati mengikuti pilihan Konflik Nama Sama.

### Batasan yang perlu diketahui
- Penajaman **tidak bisa memulihkan detail yang memang tidak ada** (screenshot ~500 px dengan teks ~6 px tetap bisa salah baca). Karena itu ada langkah 3: tipe yang tidak ada di dunia nyata ketahuan, tetapi tipe yang salah-baca menjadi tipe lain yang **kebetulan juga ada** (mis. `A51` terbaca `A52`) tidak bisa ketahuan oleh pemeriksaan ini. Angka dijaga oleh pemeriksaan Total; **nama tetap perlu dicocokkan dengan foto** pada baris kuning.
- "Ada" berarti Gemini menemukan tipe itu (dengan pencarian bila tersedia). Tipe yang sangat baru/langka bisa dijawab "tidak ditemukan" padahal ada; itu hanya menandai kuning (kecuali usulan beda 1 karakter), tidak pernah menghapus baris.
- Bila alat Google Search ditolak atau kuotanya habis, pemeriksaan berjalan dengan pengetahuan model saja dan status menyebut "tanpa pencarian web".
- Satu analisis memeriksa maksimal 300 tipe unik (5 permintaan x 60).

## AI online (Cloudflare Worker v9 + Gemini)
Paket ini menyertakan Worker **v9** di `worker.js` dan `www/worker/worker.js`; keduanya identik. Versi ini mendukung banyak kunci Gemini sekaligus (rotasi + pindah kunci otomatis + opsi paralel); panduan memasang kuncinya ada di [`docs/worker-ai-keys.md`](worker-ai-keys.md). Untuk mengaktifkan pembacaan nota dan verifikasi merek/tipe HP:
1. Di Cloudflare Dashboard, buka Worker yang alamatnya dikonfigurasi sebagai `AI_ENDPOINT` di `www/js/01-config.js`, lalu ganti kodenya dengan salah satu salinan `worker.js` dari paket ini dan pilih **Deploy**.
2. Pastikan kunci Gemini tersedia di Worker sebagai Secret. Cara yang disarankan: `GEMINI_API_KEY1`, `GEMINI_API_KEY2`, ... (angka menempel, dipakai urut dan bergiliran; kunci yang limit otomatis dilewati). Secret tunggal lama `GEMINI_API_KEY` tetap didukung. Binding `AI` bersifat opsional sebagai cadangan. Setelah deploy, tes alamat Worker di browser; respons GET harus menyebut `"version":"9"`, fitur `read` serta `verify`, dan `gemini.keys.total` sesuai jumlah kunci yang terpasang.
3. `APP_TOKEN` opsional, tetapi sangat disarankan karena alamat Worker bisa dipanggil siapa pun dan akan memakai kuota Gemini milikmu. Bila diisi, aplikasi mengirim nilai yang sama lewat header `X-App-Token`. Cara aman memasangnya: simpan nilainya sebagai Secret Worker `APP_TOKEN` di Cloudflare, lalu simpan nilai yang sama sebagai GitHub Actions Secret `AI_APP_TOKEN`. Workflow **Build Release APK** menyuntikkannya ke `www/js/01-config.js` saat build lewat `scripts/inject-ai-token.mjs`, sehingga repo tetap hanya memuat placeholder kosong. Bila Secret `AI_APP_TOKEN` belum diisi, build tetap hijau tetapi menampilkan peringatan bahwa Worker terbuka untuk umum.

Pengaturan opsional Worker: `GEMINI_MODEL` (memaksa model tertentu; kosongkan agar dipilih otomatis), `AI_MODEL` (model Llama cadangan).
Kunci gratis: https://aistudio.google.com/ (Get API key). Pada paket gratis Google, isi permintaan boleh dipakai Google untuk memperbaiki produknya; jangan kirim nota yang rahasia.

Catatan teknis:
- Nama model Gemini sering berganti. Worker mengambil daftar model dari Google, memilih Flash (lalu Flash-Lite), dan otomatis lanjut ke model berikutnya bila satu model tidak ada atau kuotanya habis.
- Pembacaan foto: satu foto per permintaan. Pemeriksaan tipe: `POST {action:"verify", units:[{n, brands, text}]}`, maksimal 80 tipe per permintaan; balasan `{ok, grounded, results:[{n, verdict:"ok"|"no"|"unsure", fix}]}`.
- Rotasi kunci: permintaan selalu mulai dari kunci sehat berikutnya, sehingga beberapa impor tidak menumpuk di satu kunci. Kunci yang kena batas kuota (429) atau ditolak Google (401/403) diberi cooldown sementara (bawaan 60 detik / 10 menit, bisa diatur lewat `AI_KEY_COOLDOWN_MS` dan `AI_KEY_INVALID_COOLDOWN_MS`) lalu dilewati; kunci sehat berikutnya dipakai otomatis. Bila semua kunci habis, Worker membalas JSON 502 yang menyebut berapa kunci siap dari total, kunci mana yang cooldown, dan berapa detik lagi (tanpa menampilkan nilai kunci).
- Bagi tugas: bila satu permintaan memuat beberapa foto, foto-foto itu dibagi ke beberapa kunci sekaligus (`AI_PARALLEL_KEYS`, bawaan `auto` = maksimal 4 dan dibatasi jumlah kunci sehat; `1` mematikan paralel).
- Cadangan: bila kunci Gemini tidak diisi atau Gemini gagal membaca foto, Worker memakai Workers AI (Llama 3.2 Vision) **jika** binding `AI` dipasang. Llama hanya mengoreksi angka dari hasil OCR, bukan membaca nama, sehingga barisnya ditandai kuning. Pemeriksaan tipe butuh Gemini.
- Worker selalu membalas JSON valid, termasuk saat error. Baris balasan AI yang rusak dibuang dan dilaporkan, tidak pernah ditebak.

## Pengujian
`npm test` menjalankan 137 uji regresi aplikasi, 26 uji aturan SKU, dan 21 uji Worker multi-kunci, lalu memeriksa konfigurasi workflow APK release, ringkasan body Release, signing wajib, dan izin Android. Uji regresi mencakup: parser OCR terhadap 5 foto contoh; Worker dengan Llama tiruan; Worker dengan Gemini tiruan (bentuk permintaan, model 404, kunci salah, kuota habis, server sibuk, baris rusak, token); **Worker multi-kunci** (pemindaian nama Secret `GEMINI_API_KEY1..N` beserta bentuk alternatif, rotasi urut angka, failover per jenis error, cooldown lalu pemakaian ulang (termasuk saran `Retry-After` dari Google dalam bentuk detik maupun tanggal, dan pembacaan bidang error yang berpengaman), batas paralel, dan nilai kunci tidak bocor ke balasan); **aksi verify** (Google Search terpasang, alat ditolak/kuota -> diulang tanpa alat, balasan sampah/bertentangan, masukan tidak valid); analisis hasil AI; **penajaman foto** (ketajaman, kontras, skala, masukan buruk); **verifikasi merek/tipe** (termasuk 31 nama nyata dari fixture agar tidak ada salah-koreksi); **alur tombol AI** dengan DOM, kanvas, dan fetch tiruan (alamat tetap, foto hasil penajaman yang terkirim, Worker lama v7, cadangan OCR saat offline, klik ganda, pemecahan paket 60 tipe); pencocokan nama OCR/AI ke ID stok serta kasus ambigu; dan pemuatan seluruh skrip aplikasi.
Fixture `tests/fixtures/ai-*.txt` adalah balasan AI yang **disimulasikan** dari pembacaan foto contoh, dan Gemini/Google Search ditiru; uji ini membuktikan alur dan logika, bukan akurasi model Gemini yang sebenarnya, kualitas penajaman pada foto kamera nyata, atau jawaban pencarian nyata. Akurasi nyata hanya bisa dinilai dengan mencoba foto Anda sendiri setelah Worker v9 terpasang.

## Pengaturan, tema otomatis, dan logo toko

Halaman **Pengaturan** memakai tata letak kartu profil modern. Dari sana, ubah nama toko dan logo (tidak ada tombol edit duplikat di header), lihat log aktivitas, atau minta launcher Android menambahkan pintasan Stoky ke layar utama. Tombol pintasan bekerja dari APK terpasang melalui API native Android; launcher menampilkan konfirmasi jika mendukung pin pintasan. Tidak perlu membuka browser. Tema awal **Otomatis** mengikuti mode terang/gelap perangkat dan langsung berubah saat pengaturan sistem berubah. Di kartu Tema aplikasi, pilih **Otomatis**, **Terang**, atau **Gelap**; hanya pilihan manual yang disimpan. Preferensi tema lama dari versi sebelumnya dibersihkan saat pembaruan agar tidak mengunci tampilan ke mode lama. Warna status bar dan navigation bar pada APK Android juga diselaraskan dengan tema aktif.

Dari Pengaturan, pilih **Ubah logo** untuk membuka editor. Pilih PNG/JPG/WebP hingga 5 MB; file divalidasi, dipotong persegi dari tengah, ditampilkan bulat seperti foto profil, dikecilkan menjadi 512×512, lalu dipratinjau dalam bingkai bulat sebelum disimpan lokal. Tombol **Kembalikan logo bawaan** menghapus logo kustom setelah disimpan. Logo ini khusus untuk header aplikasi dan tidak mengubah ikon launcher Android. Penyimpanan logo ada di perangkat/browser itu saja, tidak ikut backup JSON.

## Redesign UI (Nexus Stock)

Antarmuka memakai layout responsif untuk HP/desktop dan landscape, tema **Otomatis** (mengikuti pengaturan terang/gelap sistem dan merespons perubahan langsung) dengan opsi manual **Terang**/**Gelap**, navigasi bawah di layar kecil, dan sidebar di layar lebar. Pada tab Stok, aksi Export CSV, Backup JSON, Restore JSON, Label/Barcode, Reset, dan Kosongkan memakai tombol konsisten; pada layar sempit tombol tersusun dalam dua kolom dan teks tidak terbelah. Perubahan ini hanya merapikan tampilan Restore JSON, tidak mengubah proses pemulihan berkas. Navigasi menyediakan **Home/Dashboard**, **Pencarian**, **Stok**, **Kasir**, dan **Pengaturan**; akses Log tetap tersedia dari sidebar desktop atau kartu Aktivitas di Pengaturan pada ponsel. Tombol **+ Tambah Barang** ditempatkan di samping judul Stok, karena aksinya paling relevan saat pengguna sedang mengelola inventaris dan tidak perlu menjadi kontrol global yang berulang. Analitik ditempatkan di Dashboard: kesehatan stok, prioritas restock, estimasi modal agar stok melewati batas minimum, modal/margin per kategori, dan ringkasan stok tanpa log duplikat. Semua hitungan memakai stok, ambang per barang, harga modal/jual, dan log yang tersimpan; aplikasi tidak mengarang tren permintaan atau ramalan penjualan. Pencarian/filter, pengelolaan stok, kasir/restock, audit log, ekspor/impor CSV/JSON, label, dan impor nota tetap memakai penyimpanan lokal serta alur yang ada. Nama toko dan logo header diperbesar lagi; logo tampil lebih besar di samping nama toko; nama dan logo hanya bisa diedit dari Pengaturan. Di sana pilih PNG/JPG/WebP (maksimal 5 MB), lihat pratinjau, dan simpan logo lokal; gambar di-crop persegi 512×512 dari tengah lalu ditampilkan bulat dan sedikit lebih besar seperti foto profil. Logo dapat dikembalikan ke bawaan dan tidak mengubah favicon maupun ikon launcher Android. Kasir menampilkan stok terkini pada setiap barang di keranjang; daftar kasir otomatis disegarkan saat stok diubah, barang ditambah/dihapus, transaksi, impor/restore, saat tab Kasir dibuka, maupun saat data inventaris berubah di tab aplikasi lain, tanpa reload manual. Fitur CSV memakai template dengan header import yang selaras, parser yang mendukung koma/titik koma, tanda kutip dan baris baru, serta nama file export yang dapat ditentukan dan disanitasi. Di APK Android, ekspor CSV/template membuka pemilih lokasi Android dan menulis UTF-8 tanpa izin penyimpanan luas. Build APK release dijalankan lewat GitHub Actions sesuai langkah di atas; gunakan keystore release yang sama untuk pembaruan agar tidak perlu uninstall.

### Worker yang disertakan

Worker v9 dari proyek disimpan di `www/worker/worker.js`, dan salinan `worker.js` di folder utama disediakan agar file Worker yang dikirim bersama proyek mudah ditemukan dan langsung disalin ke Cloudflare. Keduanya harus identik; bila memperbarui salah satunya, salin versi terbaru ke lokasi lainnya sebelum membuat arsip rilis. Worker membaca kunci Gemini dari Secret Worker: satu kunci `GEMINI_API_KEY`, atau banyak kunci `GEMINI_API_KEY1`, `GEMINI_API_KEY2`, ... (angka menempel) yang dipakai bergiliran dengan pindah kunci otomatis saat satu kunci limit. Binding Workers AI hanya untuk fallback opsional. Jangan menaruh API key di kode frontend. Langkah lengkap ada di [`docs/worker-ai-keys.md`](worker-ai-keys.md).

Tes regresi: `npm test`.


## Ambang stok aman dan menipis

Di tab **Stok**, tekan **Atur ambang** untuk mengubah default barang baru. Centang **Terapkan juga ke semua barang** bila ingin memperbarui seluruh barang yang sudah tersimpan; tanpa centang, ambang tiap barang lama tidak berubah. Saat tambah/edit barang, batas dapat disetel per barang. Status: **Habis** = 0, **Menipis** = sampai batas menipis (inklusif), **Belum aman** = di antara batas menipis dan batas aman, **Aman** = sudah mencapai batas aman (inklusif). Nilai harus bilangan bulat non-negatif dan batas aman wajib lebih tinggi. Pengaturan dan ambang per barang disimpan lokal, ikut backup JSON dan kolom CSV ekspor/impor.

## CSV dan ikon APK

- Tombol **Unduh Template CSV** menghasilkan kolom SKU, nama, kategori, merek, stok, ambang menipis, ambang aman, modal, dan harga jual; baris data kosong aman diabaikan. Isi baris di bawah header, simpan sebagai CSV UTF-8, lalu impor melalui tab CSV/TXT.
- Ekspor CSV: isi **Nama File** (akhiran `.csv` ditambahkan otomatis), pilih pemisah/preset, lalu unduh. Nama ilegal/path separator dibersihkan.
- Di web, berkas diunduh lewat browser. Di APK Capacitor, pemilih dokumen Android dipakai supaya nama file dan lokasi simpan dapat dipilih. Kode plugin ada di `android-native/CsvExportPlugin.java`, dan ikon adaptif di `android-native/res/`.
- Perubahan ini memperbarui sumber dan workflow APK; APK baru perlu dibangun lewat GitHub Actions.

### Jika build gagal dengan `cannot find symbol CsvExportPlugin`

`MainActivity.java` mendaftarkan plugin ekspor CSV, jadi `CsvExportPlugin.java` harus ikut disalin ke folder Java Android dengan package `com.stoky.kyy`. Workflow pada paket ini menyalin seluruh `.java` di `android-native/`, memvalidasi bahwa setiap plugin yang diregistrasi tersedia, lalu menyalin ikon Android. Perbarui berkas proyek/workflow dari paket ini dan push; jangan hanya mengganti `MainActivity.java`. Jika sumber plugin masih tidak ada, workflow sekarang berhenti lebih awal dengan pesan yang menyebut berkas yang kurang, bukan menampilkan error Java yang membingungkan.

Jika error menyebut `cannot find symbol ActivityResult` di `CsvExportPlugin.java`, pastikan berkas itu menggunakan `import androidx.activity.result.ActivityResult;` (API callback Capacitor 6), bukan `com.getcapacitor.ActivityResult`. Pakai `android-native/CsvExportPlugin.java` dari paket revisi terbaru, commit/push, lalu jalankan workflow lagi.

## Saran Sparepart (fitur baru)

Fitur Saran Sparepart memisahkan LCD/Display dari sparepart lain, menampilkan alasan, tingkat keyakinan kualitatif, tautan sumber, tanggal riset (21 Desember 2026), dan peringatan kompatibilitas. Ini shortlist dari katalog publik, bukan ranking penjualan nasional. “A18K” diperlakukan sebagai istilah listing yang belum tervalidasi, bukan kompatibilitas universal. Simpan kandidat restock memerlukan konfirmasi dan hanya membuat daftar pengingat lokal, tidak mengubah stok/SKU. Rincian sumber dan logika ada di `saran-sparepart.md`.


## Saran Sparepart v1.6: identitas HP dan model baterai

Kartu rekomendasi kini memisahkan merek/nama HP, seri, kode model perangkat, komponen, dan kode model baterai. Ada empat kartu baterai dengan kode referensi EB-BA156ABY (Galaxy A15), EB-BA166ABY (Galaxy A16), BLPA21 (OPPO A18), dan BN59 (Redmi Note 10); kode serta batas kompatibilitas ditampilkan bersama sumber dan catatan pemeriksaan fisik. LCD, baterai, dan komponen lain memiliki kelompok terpisah.

Urutan memanfaatkan SKU kategori/model yang cocok dan di bawah ambang stok lokal, lalu jumlah sumber yang langsung menyebut kode/model. Ini bukan prediksi penjualan. Kandidat restock tetap memerlukan konfirmasi dan tidak mengubah stok. Lihat `saran-sparepart.md` untuk sumber, batas bukti, dan metode ranking.


**Catatan update APK release:** jika sertifikat signing tidak sama dengan APK terpasang, Android dapat menolak pembaruan. Ekspor Backup JSON sebelum uninstall karena uninstall menghapus data lokal; setelah memasang APK baru, impor kembali backup. Gunakan keystore release yang sama untuk menghindari kondisi ini.

## Backup & Restore JSON
- **Backup JSON** (tab Stok): di APK membuka pemilih lokasi Android (Storage Access Framework) dan menyimpan `backup-<nama-toko>-<tanggal>.json`; di browser berkas diunduh biasa. Pesan sukses dan catatan log hanya muncul bila berkas benar-benar tersimpan; membatalkan pemilih lokasi tidak mencatat apa pun.
- **Restore JSON**: berkas dibaca dan divalidasi dulu (nama wajib ada, jumlah/harga dibersihkan, ID ganda diperbaiki, ambang tidak valid diganti default), lalu aplikasi menampilkan konfirmasi berisi jumlah barang saat ini dan jumlah barang dalam backup. **Stok baru menggantikan stok lama hanya setelah Anda menekan Lanjutkan.** Berkas rusak, kosong, atau tanpa barang yang valid ditolak dengan pesan jelas dan stok tidak berubah. Keranjang Kasir dikosongkan setelah restore karena isinya merujuk barang lama. Log aktivitas tidak diganti.
- Format lama (`{meta, items}` atau array polos) tetap dapat dipulihkan.


## Pintasan layar utama native Android (21 Desember 2026)

- Tombol **Tambah ke layar utama** pada APK memanggil bridge Capacitor `HomeShortcut`, yang memakai `ShortcutManagerCompat` untuk meminta launcher Android menambahkan ikon Stoky. Ini pintasan aplikasi native, bukan pemasangan PWA/browser.
- Android menyerahkan permintaan kepada launcher default, yang meminta persetujuan pengguna. Aplikasi tidak bisa menambahkan ikon tanpa persetujuan. Jika launcher menolak/tidak mendukung pin, aplikasi memberi pesan yang jelas; jika pintasan sudah ada, aplikasi memberi tahu.
- Pada Xiaomi 2201117TG yang terhubung saat revisi, perangkat melaporkan Android 16 / API 36 dan launcher default **Infinity-X Launcher** (`com.android.launcher3`). API pin shortcut tersedia di Android modern, tetapi dialog launcher dan penambahan pintasan belum bisa diuji langsung di perangkat ini; kompatibilitas aktual diperiksa saat tombol ditekan.
- Tidak ada izin Android baru yang ditambahkan; manifest app tetap hanya meminta `INTERNET`.
- Versi sumber APK: `1.6-release.5.1` (versionCode `100005`). APK Release final baru dapat diterbitkan setelah GitHub Actions memvalidasi signing key release.

## Kebijakan SKU & Data Bersih

- **Nomor SKU lanjut, tidak reset.** Impor nota/CSV dan tambah barang selalu memakai nomor lanjutan dari SKU
  tertinggi yang ada (stok terakhir `SKU-045` → nota baru `SKU-046`, `SKU-047`, ...). Kode sementara hasil OCR/AI
  (`OCR-`, `AI-`, `NOTA-`, `CSV-`, `FOTO-`) selalu diganti nomor seri saat disimpan, dan SKU dari berkas yang
  sudah terpakai dialihkan otomatis lalu dilaporkan.
- **Peringatan SKU kembar.** Pratinjau impor menampilkan penomoran yang akan dipakai, dan panel **Kesehatan Data**
  di Dashboard menunjukkan jumlah SKU kembar serta barang tanpa SKU lengkap dengan tombol perbaikan
  (`Rapikan SKU`, `Isi SKU Otomatis`).
- **Saran penggabungan baris kembar.** Barang dengan nama + model sama (mis. `Fleksibel Vivo Y91`, `Fleksibel
  Redmi 10`) dideteksi dan bisa digabung: stok dijumlahkan, modal/jual jadi rata-rata berbobot stok, ambang
  paling konservatif, SKU terkecil dipertahankan. Modal `0` dianggap belum tercatat sehingga tidak menurunkan
  modal barang yang sudah ada.
- **CSV bersih.** Tombol **Ekspor CSV Bersih** pada panel Kesehatan Data menulis `stok-hp-bersih.csv` sesuai
  format `template-stokhp.csv` v1. Di komputer, jalankan
  `node scripts/rapikan-stok-csv.mjs stok-masuk.csv stok-hp-bersih.csv` (atau `npm run rapikan-csv -- …`).
- Rincian teknis dan aturan perhitungan ada di `sku-dan-data.md`; logika SKU di `www/js/sku-utils.js` diuji
  oleh `tests/sku-utils.test.js`.
