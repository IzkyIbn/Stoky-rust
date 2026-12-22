# Saran Sparepart Stoky: model HP, baterai, dan logika ranking

Ditinjau pada **21 Desember 2026**. Rekomendasi ini adalah kurasi sumber publik + sinyal stok lokal, bukan feed live, bukan perkiraan penjualan, dan bukan instruksi pembelian otomatis.

## Informasi yang ditampilkan per kartu

- Merek dan nama HP, nama seri/keluarga, nama varian, serta kode model perangkat ditaruh pada field yang berbeda.
- Kartu baterai menampilkan **kode model baterai** yang dirujuk (misalnya EB-BA156ABY), dibedakan dari kode model HP. Kode alternatif dicatat hanya bila sumber spesifik mendukungnya.
- Alasan, keyakinan sumber, jumlah referensi langsung untuk kode/model, catatan stok lokal, sumber bertanggal, serta peringatan kompatibilitas tampil di kartu.
- Bila kode/model belum tervalidasi, aplikasi mengatakan perlu verifikasi atau belum ditentukan, bukan mengarang kode.

## Urutan / ranking

1. Kandidat yang cocok dengan kategori dan nama/kode SKU di stok toko, dan jumlahnya **di bawah atau tepat pada ambang minimum**, diprioritaskan lebih dulu. Contoh pembacaan hanya berdasarkan data lokal; aplikasi tidak membaca transaksi sebagai tren penjualan.
2. Setelah itu, kandidat dengan lebih banyak sumber yang secara langsung menyebut kode part/model berada lebih dulu. Perhitungan ini mengurutkan kelengkapan bukti katalog saja, bukan banyaknya penjualan.
3. Keyakinan “Sedang/Rendah” menyatakan kejernihan sumber dan konsistensi identitas perangkat, bukan kemungkinan barang laku atau jaminan barang cocok.
4. Kecocokan inventaris adalah heuristik nama/kategori/kode, bukan pemeriksaan otomatis label fisik. Cek manual tetap wajib. Rekomendasi tidak mengubah qty, SKU, harga atau inventaris. Simpan kandidat memerlukan konfirmasi dan hanya menambah pengingat lokal.

## Kode baterai yang ditampilkan

| Merek / HP | Seri | Model perangkat yang dicantumkan | Model baterai | Tingkat bukti & catatan |
|---|---|---|---|---|
| Samsung Galaxy A15 | Galaxy A Series | A15 4G SM-A155F; A15 5G SM-A156B | **EB-BA156ABY** | Katalog lokal Libra Jaya, iFixit, GSM Parts Center menyebut kode/keluarga tersebut. Produk iFixit adalah aftermarket. Cocokkan model penuh, konektor, kualitas dan label part lama. |
| Samsung Galaxy A16 | Galaxy A Series | A16 4G SM-A165F/M; A16 5G SM-A166B/E (regional) | **EB-BA166ABY** | Libra Jaya dan iFixit menyebut kode ABY dan A165/A166. Sumber katalog lain menyebut suffix ABY/ASE/ABE, jadi aplikasi tidak menyatukannya. Pastikan suffix di label baterai/part regional, jangan mengekstrapolasi otomatis ke A17/A26. |
| OPPO A18 | OPPO A Series | CPH2591 | **BLPA21**; referensi layanan vendor: 621035000051 | GSM Parts Center secara spesifik menghubungkan kode/nomor itu ke A18 CPH2591, listing lokal menyebut BLPA21. Tidak diperluas ke A18K. Kapasitas pada listing berbeda-beda, karena itu aplikasi tidak memakai mAh untuk identifikasi. |
| Xiaomi Redmi Note 10 | Redmi Note Series | Note 10 4G; contoh kode regional M2101K7AG/AI | **BN59 / BN-59** | Cocok dengan SKU contoh toko “Baterai BN59 Redmi Note 10”. Libra Jaya menyebut BN59 untuk Note 10 (juga memasarkan klaim Poco M5s). Cek varian M2101K7…, label BN59 dan konektor. |

Katalog dan judul marketplace bisa berubah. Kode model perangkat HP bukan kode baterai. Label fisik baterai yang dilepas dan katalog pemasok untuk region/varian unit adalah pemeriksaan terakhir.

## Kartu non-baterai

- **LCD Samsung Galaxy A15/A16**: nama model 4G/5G terpisah dan diberikan peringatan panel/konektor/frame. Kartu LCD tidak menunjukkan “universal”; istilah listing gabungan bukan bukti semua varian saling tukar.
- **LCD OPPO A18 / “A18K”**: keyakinan rendah untuk kata A18K, karena yang ditemukan adalah istilah listing, belum bukti resmi identitas/kompatibilitas. Kode A18 CPH2591 ditampilkan terpisah.
- **Flexi OPPO A15/A35/A16e/A15s**: hanya klaim satu listing Libra Jaya; cocokkan bentuk dan pin, bukan asumsi semua revisi cocok.
- **Papan cas**: disajikan sebagai kategori saja, model dan SKU belum tervalidasi. Kartu menyatakan itu secara eksplisit.

## Sumber publik

- Samsung Indonesia, Galaxy A15: https://www.samsung.com/id/smartphones/galaxy-a/galaxy-a15-black-128gb-sm-a155fzkhxid/
- Samsung Indonesia, Galaxy A16 4G: https://www.samsung.com/id/smartphones/galaxy-a/galaxy-a16-light-gray-256gb-sm-a165fzaixid/
- iFixit, EB-BA156ABY, daftar model SM-A155/SM-A156 (aftermarket): https://www.ifixit.com/products/samsung-galaxy-model-eb-ba156aby-battery
- GSM Parts Center, EB-BA156ABY A155F/A156B: https://www.gsmpartscenter.com/en/samsung-galaxy-a15-4g-battery-107413.html
- Libra Jaya, baterai A15 dan kelompok baterai: https://order.librajaya.com/group/batre/produk
- iFixit, EB-BA166ABY, daftar model A16 4G/5G (aftermarket): https://www.ifixit.com/products/samsung-galaxy-model-eb-ba166aby-battery
- Libra Jaya, EB-BA166ABY: https://order.librajaya.com/batre-samsung-a165-vv-eb-ba166aby-galaxy-a16-4g-a26-5g-a176-a17-5g-a266
- Part2Fix, suffix part yang bervariasi pada katalog silang: https://www.part2fix.com/en/shop/cellulari-ricambi-phone-parts-en/samsung-en/samsung-galaxy-a-en/samsung-galaxy-a16-4g-a165f-en/battery-eb-ba166aby-eb-ba166ase-for-samsung-galaxy-a16-5g-a166b/
- OPPO Global, spesifikasi A18 (identitas HP, bukan kode baterai): https://www.oppo.com/en/smartphones/series-a/a18/specs/
- GSM Parts Center, A18 CPH2591 / BLPA21 / 621035000051: https://www.gsmpartscenter.com/en/oppo-a18-battery-111801.html
- BigGo Indonesia, listing baterai A18 BLPA21: https://biggo.id/s/baterai%20hp%20oppo%20a18%20original
- Lazada Indonesia, listing BLPA21/CPH2591: https://www.lazada.co.id/products/log-on-blp-a21-oppo-a18-cph2591-blpa21-power-boost-original-battery-batre-i8110534390.html
- Libra Jaya, baterai Xiaomi BN59/Redmi Note 10: https://order.librajaya.com/batre-xiaomi-redmi-note-10-bt-acc-bn59-poco-m5s
- Batteries America, BN59 / Redmi Note 10 M2101K7AI/AG: https://batteriesamerica.com/products/cs-mun590sl-battery-for-xiaomi-redmi-note-10-m2101k7ai-m2101k7ag-replaces-xiaomi-bn59
- Lazada Indonesia, listing BN59/Redmi Note 10: https://www.lazada.co.id/products/baterai-batre-bn59-hp-xiaomi-redmi-note-10-4g-kode-model-bn-59-battery-batrei-tanam-i6924330479.html
- Sumber LCD/distributor lama tetap dicantumkan pada setiap kartu dan di panel sumber di aplikasi: Samsung Indonesia, MobileSentrix, Tokopedia, Blibli, OPPO, BigGo, HX, Zevan, A1 Accessories dan Libra Jaya.

## Batasan data

Pencarian sumber publik tidak menghasilkan dataset penjualan Indonesia yang transparan dan sebanding per SKU. Karena itu tidak ada angka “paling laris”, angka pangsa pasar, atau klaim jumlah pemakaian yang dibuat. “Sinyal katalog” berarti produk/kode tercantum, bukan bukti kecepatan jual, frekuensi kerusakan, atau universalitas.
