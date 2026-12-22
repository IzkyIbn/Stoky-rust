# Menambah dan Mengatur Banyak Kunci Gemini di Worker

Panduan ini untuk Worker **v11** (`worker.js` / `www/worker/worker.js`). Tujuannya sederhana: kamu bisa memasang beberapa kunci Gemini sekaligus, dan Worker memakai kunci-kunci itu secara adil. Kalau satu kunci habis kuota atau ditolak Google, permintaan otomatis pindah ke kunci berikutnya. Foto-foto dalam satu impor juga bisa dikerjakan beberapa kunci sekaligus supaya lebih cepat.

Semua pengaturan dilakukan di dashboard Cloudflare, **bukan** di dalam kode aplikasi. Jangan pernah menaruh kunci di file repo atau di frontend.

## Cara menambah kunci (cara singkat)

1. Buka **Cloudflare Dashboard** → **Workers & Pages** → pilih Worker yang alamatnya dipasang sebagai `AI_ENDPOINT` di `www/js/01-config.js`.
2. Masuk ke **Settings** → **Variables and Secrets**.
3. Tambahkan satu per satu, jenis **Secret** (bukan teks biasa), dengan nama berurutan:

   | Nama | Nilai |
   |---|---|
   | `GEMINI_API_KEY1` | kunci pertama dari https://aistudio.google.com/ |
   | `GEMINI_API_KEY2` | kunci kedua |
   | `GEMINI_API_KEY3` | kunci ketiga |
   | ... | ... |

   Angka **menempel** tanpa garis bawah atau spasi (`GEMINI_API_KEY10`, bukan `GEMINI_API_KEY_10`, bukan `GEMINI_API_KEY 10`). Urutan pemakaian mengikuti angka: `GEMINI_API_KEY1` dulu, lalu `2`, lalu `3`, dan seterusnya.
4. Simpan, lalu tekan **Deploy** ulang pada Worker (variabel baru baru terpakai setelah deploy).
5. Buka alamat Worker di browser (GET) untuk mengecek. Balasannya menyebut `"version":"9"` dan `"keys":{"total":N,"ready":M,...}`. `total` = jumlah kunci terbaca, `ready` = kunci yang siap dipakai saat itu. Nilai kunci tidak pernah ikut dibalas.

Kunci lama `GEMINI_API_KEY` (satu kunci) tetap didukung. Kalau keduanya ada, kunci-kunci itu digabung dan tetap dipakai bergiliran.

## Bentuk penamaan lain yang juga dikenali

Worker memindai variabel dengan pola nama yang sama, jadi kamu tidak wajib memakai satu bentuk saja:

- `GEMINI_API_KEY1`, `GEMINI_API_KEY2`, ... (angka menempel, bentuk yang disarankan)
- `GEMINI_API_KEY_1`, `GEMINI_API_KEY_2`, ...
- `AI_API_KEY1`, `AI_API_KEY_1`, `AI_API_KEY2`, ...
- satu variabel berisi daftar: `GEMINI_API_KEYS`, `AI_API_KEYS`, atau `GEMINI_KEYS`, dipisah koma/baris baru/spasi, atau berupa JSON (`["k1","k2"]`)
- `GEMINI_API_KEY` atau `AI_API_KEY` tunggal (cara lama)

Kunci yang isinya sama tidak dihitung dua kali, dan nilai yang kosong atau terlalu pendek (mis. masih berupa contoh `ISI_KUNCI_DI_SINI`) diabaikan.

## Cara kerja rotasi dan pindah kunci

- Setiap permintaan mulai dari kunci sehat berikutnya dalam urutan angka, jadi beban terbagi rata (tidak selalu `GEMINI_API_KEY1` yang bekerja).
- Kunci yang kena batas kuota (HTTP 429, `RESOURCE_EXHAUSTED`, `quota exceeded`) dicoba sekali, lalu diberi cooldown **60 detik** dan permintaan pindah ke kunci berikutnya.
- Kunci yang ditolak Google (401/403, `API key not valid`, `PERMISSION_DENIED`) diberi cooldown panjang **10 menit**; jenis ini tidak dicoba berulang karena pasti gagal.
- Kunci yang kuotanya diberikan jatah ulang oleh Google hanya dicoba lagi setelah jendela kuotanya terbuka.
- Server sibuk (5xx) cukup diulang sekali pada kunci yang sama, dan model yang tidak tersedia (404) membuat Worker pindah model dulu. Keduanya **tidak** mengarantina kunci.
- Bila semua kunci sedang cooldown, Worker mencoba kunci yang paling cepat bebas dengan seluruh model yang tersedia. Kalau tetap gagal, balasannya JSON `502` yang menjelaskan: berapa kunci siap dari total, kunci mana yang cooldown, dan berapa detik lagi. Pesannya tidak pernah memuat nilai kunci.

Ringkasan keadaan bisa dilihat kapan saja dari GET pada alamat Worker:

```json
{ "version": "9", "ready": true,
  "gemini": { "configured": true,
    "keys": { "total": 3, "ready": 2,
      "cooling": [ { "label": "kunci #2", "name": "GEMINI_API_KEY2", "reason": "quota", "retryInSec": 42 } ] } } }
```

## Membagi tugas ke beberapa kunci (paralel)

Bila satu permintaan memuat beberapa foto (Worker menerima sampai 10 foto), foto-foto itu diproses bersamaan pada kunci yang berbeda:

- **Bawaan / `auto`**: sampai 4 foto sekaligus, dibatasi juga oleh jumlah kunci yang sehat.
- **`AI_PARALLEL_KEYS = 1`**: matikan paralel, satu foto dikerjakan satu per satu (paling aman untuk kuota).
- **`AI_PARALLEL_KEYS = 2` sampai `4`**: pakai angka itu sebagai batas paralel.

Hasil semua foto tetap digabung seperti biasa, dan tiap foto menyebut kunci mana yang membacanya (`photos[].key`, mis. `"kunci #2"`) sehingga mudah dicek.

Aplikasi versi ini memang mengirim **satu foto per permintaan** (supaya satu foto yang gagal tidak menggagalkan foto lain dan tidak menabrak batas ukuran/waktu Cloudflare). Jadi pada impor beberapa foto, pembagian kunci tetap terjadi antar-permintaan: dengan 3 kunci, foto 1, 2, 3 dikerjakan kunci bergiliran dan kunci yang sedang cooldown dilewati. Paralel di atas hanya dipakai bila pemanggil mengirim beberapa foto sekaligus; besar paralelnya tetap diatur `AI_PARALLEL_KEYS`.

## Variabel Worker yang berkaitan

| Nama | Wajib | Keterangan |
|---|---|---|
| `GEMINI_API_KEY1..N` | ya (minimal satu kunci apa pun bentuknya) | kunci Gemini, urut angka menempel |
| `GEMINI_API_KEY`, `GEMINI_API_KEYS`, `AI_API_KEY*` | tidak | bentuk lama/alternatif, tetap dikenali |
| `GEMINI_MODEL` | tidak | memaksa satu/beberapa nama model (dipisah koma); kosong = dipilih otomatis dari daftar model Google |
| `AI_PARALLEL_KEYS` | tidak | `auto` (bawaan), `1` (nonaktif), `2`-`4` |
| `AI_KEY_COOLDOWN_MS` | tidak | lama cooldown kunci kena limit, bawaan 60000 (60 detik) |
| `AI_KEY_INVALID_COOLDOWN_MS` | tidak | lama cooldown kunci ditolak Google, bawaan 600000 (10 menit) |
| Firebase Auth | ya untuk permintaan POST | aplikasi memperoleh Firebase ID token anonim berumur pendek; Worker memvalidasinya ke Firebase Auth. Firebase API key di klien adalah konfigurasi publik, bukan rahasia. |
| `AI` (binding), `AI_MODEL` | tidak | cadangan Workers AI (Llama 3.2 Vision) bila Gemini gagal membaca foto |

Lama cooldown mengikuti nilai bawaan di atas (atau nilai `AI_KEY_COOLDOWN_MS` / `AI_KEY_INVALID_COOLDOWN_MS` bila diisi). Bila Google menyebut sendiri waktu tunggu lewat header `Retry-After` (bentuk detik maupun tanggal HTTP) dan nilainya lebih lama, saran Google itu yang dipakai. Saran Google tidak pernah mempersingkat cooldown di bawah nilai bawaan, dan semua nilai dipotong maksimal 15 menit agar satu kunci tidak "tertidur" terlalu lama.

## Kalau ada masalah

**`"keys":{"total":0}` padahal kunci sudah ditambahkan.** Cek urutan: nama, angka menempel, dan jenis variabel **Secret**. Setelah mengubah variabel, Worker harus di-deploy ulang. Perhatikan juga bahwa Worker hanya membaca variabel dari environment Worker yang di-deploy dari kode ini.

**Respons `502` `"Kunci Gemini: 0 dari N siap"`.** Semua kunci sedang cooldown (biasanya kuota harian paket gratis sudah dipakai atau kuota belum jatah ulang). Tunggu sampai jendela kuota terbuka, atau tambah kunci lain dengan nama berikutnya, mis. `GEMINI_API_KEY4`. Penyebab kunci terakhir ditolak tetap disebut di pesan (label kunci dan lama cooldown), tanpa menampilkan nilainya.

**Satu kunci ditolak terus.** Hapus/ganti variabelnya dengan kunci baru dari AI Studio. Worker tidak akan memakai kunci yang ditolak selama masa cooldown panjang.

**Ingin membatasi paralel.** Set `AI_PARALLEL_KEYS` ke `1` bila ingin paling hemat kuota, atau `2`/`3` sebagai jalan tengah.

**Editor Worker di dashboard menandai satu baris kode error.** Revisi Worker sebelumnya menempelkan bidang `retryAfterMs` pada objek error *setelah* objek itu dibuat, sehingga pemeriksa tipe di editor menandai baris tersebut (bidang itu tidak pernah dideklarasikan). Kode terbaru menulis seluruh bidang error (`kind`, `status`, `retryAfterMs`) di `constructor` dan membaca `Retry-After` lewat satu fungsi berpengaman, jadi editor tidak lagi menandai apa pun. Bila tanda itu muncul, berarti kode di editor masih versi lama: salin ulang `worker.js` dari `main` lalu deploy ulang.

## Batasan yang perlu diketahui

- Uji otomatis (`tests/worker-multi-key.test.js`, ikut berjalan di `npm test`) memakai balasan Google tiruan. Uji ini membuktikan alur rotasi, cooldown, dan paralel, bukan kualitas jawaban Gemini yang sebenarnya.
- Catatan daftar cooldown disimpan di memori instance Worker (bukan di database bersama). Jadi kalau Cloudflare menjalankan beberapa instance sekaligus, satu instance bisa belum tahu bahwa kunci lain sudah kena limit; permintaan di instance itu akan mencoba kuncinya sekali, lalu ikut mengarantina kuncinya sendiri. Hasil akhirnya tetap sama: tidak ada permintaan yang terus memakai kunci yang sudah habis.
- Pembatas 60 permintaan per UID/jam juga disimpan di memori instance. Karena akun anonim dapat dibuat ulang, ini mengurangi pemakaian berulang dari sesi yang sama, tetapi bukan pembatas biaya yang tahan Sybil; pasang rate limiting Cloudflare tambahan sebelum beban publik besar.
- Kuota gratis Google dihitung per kunci **dan** per model; jumlah permintaan yang bisa ditangani tetap dibatasi oleh kunci yang kamu pasang.
- Isi permintaan pada paket gratis Google boleh dipakai Google untuk memperbaiki produknya. Jangan kirim nota yang rahasia. POST memerlukan Firebase Anonymous Auth ID token; batas per UID yang ada bersifat best effort dan bukan pembatas biaya tahan akun anonim baru.
