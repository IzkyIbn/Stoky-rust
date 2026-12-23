// Kurasi sumber publik ditinjau 21 Desember 2026. Bukan feed live dan bukan data penjualan.
const SUGGESTION_RESEARCH_DATE = '21 Desember 2026';
const SUGGESTION_SOURCES = {
  samsungA15: { label: 'Samsung Indonesia · Galaxy A15', url: 'https://www.samsung.com/id/smartphones/galaxy-a/galaxy-a15-black-128gb-sm-a155fzkhxid/' },
  samsungA16: { label: 'Samsung Indonesia · Galaxy A16 4G', url: 'https://www.samsung.com/id/smartphones/galaxy-a/galaxy-a16-light-gray-256gb-sm-a165fzaixid/' },
  mobileSentrixA15: { label: 'MobileSentrix · komponen Galaxy A15 A155/A156', url: 'https://www.mobilesentrix.com/replacement-parts/samsung/galaxy-a-series/a15-5g-a156-2023' },
  mobileSentrixA16: { label: 'MobileSentrix · komponen Galaxy A16 5G A166', url: 'https://www.mobilesentrix.com/replacement-parts/samsung/galaxy-a-series/a16-5g-a166-2024' },
  tokopediaA15: { label: 'Tokopedia · listing LCD Samsung A15', url: 'https://www.tokopedia.com/find/lcd-samsung-a15' },
  tokopediaA16: { label: 'Tokopedia · listing LCD Samsung A16', url: 'https://www.tokopedia.com/find/lcd-samsung-a16-original' },
  blibli: { label: 'Blibli · katalog LCD Samsung', url: 'https://www.blibli.com/jual/part-lcd-samsung' },
  a16Compatibility: { label: 'Alibaba Electronics · panduan pihak ketiga A16 (bukan Samsung)', url: 'https://electronics.alibaba.com/question/samsung-a16-lcd-compatibility-guide-4g-vs-5g-models' },
  oppoA18: { label: 'OPPO Global · spesifikasi A18', url: 'https://www.oppo.com/en/smartphones/series-a/a18/specs/' },
  biggoA18: { label: 'BigGo Indonesia · listing LCD A18/A18K', url: 'https://biggo.id/s/lcd%20ori%20oppo%20A18' },
  hx: { label: 'HX Premium · kategori komponen', url: 'https://hxpremium.id/' },
  a1Top: { label: 'A1 Accessories · artikel kategori sparepart (tanpa data volume)', url: 'https://www.a1accessories.co.id/daftar-sparepart-hp-yang-paling-laris-di-pasaran/' },
  zevan: { label: 'Zevan Sparepart · katalog kategori komponen', url: 'https://www.zevansparepart.com/' },
  libraFlexi: { label: 'Libra Jaya · listing flexi OPPO A15/A35/A16e/A15s', url: 'https://order.librajaya.com/flexi-on-off-volume-oppo-a15-2020-a35-2021-oppo-a16e-a15s' },
  libraCatalog: { label: 'Libra Jaya · katalog sparepart dan kategori', url: 'https://order.librajaya.com/' },
  libraBatteryList: { label: 'Libra Jaya · kategori baterai (A15/A16/Redmi)', url: 'https://order.librajaya.com/group/batre/produk' },
  libraBatteryA15: { label: 'Libra Jaya · baterai A15 4G EB-BA156ABY', url: 'https://order.librajaya.com/group/batre/produk' },
  libraBatteryA16: { label: 'Libra Jaya · baterai A16 EB-BA166ABY', url: 'https://order.librajaya.com/batre-samsung-a165-vv-eb-ba166aby-galaxy-a16-4g-a26-5g-a176-a17-5g-a266' },
  ifixitA15Battery: { label: 'iFixit · EB-BA156ABY dan daftar model A15 (part aftermarket)', url: 'https://www.ifixit.com/products/samsung-galaxy-model-eb-ba156aby-battery' },
  gpcA15Battery: { label: 'GSM Parts Center · EB-BA156ABY A155F/A156B', url: 'https://www.gsmpartscenter.com/en/samsung-galaxy-a15-4g-battery-107413.html' },
  ifixitA16Battery: { label: 'iFixit · EB-BA166ABY dan daftar model A16 (part aftermarket)', url: 'https://www.ifixit.com/products/samsung-galaxy-model-eb-ba166aby-battery' },
  part2fixA16: { label: 'Part2Fix · daftar suffix ABY/ASE/ABE (klaim katalog pihak ketiga)', url: 'https://www.part2fix.com/en/shop/cellulari-ricambi-phone-parts-en/samsung-en/samsung-galaxy-a-en/samsung-galaxy-a16-4g-a165f-en/battery-eb-ba166aby-eb-ba166ase-for-samsung-galaxy-a16-5g-a166b/' },
  gpcOppoA18: { label: 'GSM Parts Center · BLPA21 untuk OPPO A18 CPH2591', url: 'https://www.gsmpartscenter.com/en/oppo-a18-battery-111801.html' },
  biggoOppoA18Battery: { label: 'BigGo Indonesia · hasil listing baterai OPPO A18 BLPA21', url: 'https://biggo.id/s/baterai%20hp%20oppo%20a18%20original' },
  lazadaOppoA18Battery: { label: 'Lazada Indonesia · listing BLPA21 / CPH2591', url: 'https://www.lazada.co.id/products/log-on-blp-a21-oppo-a18-cph2591-blpa21-power-boost-original-battery-batre-i8110534390.html' },
  libraBn59: { label: 'Libra Jaya · baterai BN59 Redmi Note 10 / klaim Poco M5s', url: 'https://order.librajaya.com/batre-xiaomi-redmi-note-10-bt-acc-bn59-poco-m5s' },
  batteryAmericaBn59: { label: 'Batteries America · BN59 Redmi Note 10 M2101K7AI/AG', url: 'https://batteriesamerica.com/products/cs-mun590sl-battery-for-xiaomi-redmi-note-10-m2101k7ai-m2101k7ag-replaces-xiaomi-bn59' },
  lazadaBn59: { label: 'Lazada Indonesia · listing BN59 Redmi Note 10', url: 'https://www.lazada.co.id/products/baterai-batre-bn59-hp-xiaomi-redmi-note-10-4g-kode-model-bn-59-battery-batrei-tanam-i6924330479.html' }
};
const SUGGESTION_ITEMS = [
  {
    id: 'lcd-samsung-a15', category: 'lcd', brand: 'Samsung', deviceName: 'Samsung Galaxy A15', seriesName: 'Galaxy A Series',
    models: [{ name: 'Galaxy A15 4G', code: 'SM-A155F (regional suffix dapat berbeda)' }, { name: 'Galaxy A15 5G', code: 'SM-A156B (regional suffix dapat berbeda)' }],
    component: 'Rakitan LCD / display', partModel: 'Kode part LCD: perlu dicocokkan ke pemasok', batteryModel: '',
    reason: 'Katalog part dan listing lokal menyebut keluarga Galaxy A15. Ada referensi teknis/model A155F dan A156B, tetapi kecocokan rakitan layar harus dipastikan per tipe panel dan konektor.',
    caution: 'Jangan menyamakan A15 dengan A16. Cek model lengkap, panel, konektor, frame, kualitas dan garansi. Listing gabungan bukan sertifikasi Samsung dan tidak membuktikan semua varian saling tukar.',
    confidence: 'Sedang', confidenceNote: 'Bukti keluarga dan model cukup jelas dari katalog/daftar part; bukan ukuran permintaan pasar.',
    sources: ['samsungA15','mobileSentrixA15','tokopediaA15','blibli'], partEvidenceSources: ['mobileSentrixA15','tokopediaA15'],
    inventoryCategories: ['lcd','display'], inventoryTerms: ['A15','SM-A155','SM-A156']
  },
  {
    id: 'lcd-samsung-a16', category: 'lcd', brand: 'Samsung', deviceName: 'Samsung Galaxy A16', seriesName: 'Galaxy A Series',
    models: [{ name: 'Galaxy A16 4G', code: 'SM-A165F (regional suffix dapat berbeda)' }, { name: 'Galaxy A16 5G', code: 'SM-A166B/E/P (varian regional)' }],
    component: 'Rakitan LCD / display', partModel: 'Kode part LCD: perlu dicocokkan ke pemasok', batteryModel: '',
    reason: 'Katalog part dan hasil listing lokal menampilkan keluarga A16. Identitas perangkat A165 (4G) dan A166 (5G) dibedakan dalam sumber model/repair.',
    caution: 'Jangan menyamakan A16 4G/5G hanya dari judul listing, dan jangan menyamakannya dengan A15/A17/A26. Pastikan model lengkap, jenis panel, frame, konektor dan revisi rakitan.',
    confidence: 'Sedang', confidenceNote: 'Keluarga model teridentifikasi; kompatibilitas panel tetap perlu konfirmasi pemasok/teknisi.',
    sources: ['samsungA16','mobileSentrixA16','tokopediaA16','a16Compatibility'], partEvidenceSources: ['mobileSentrixA16','tokopediaA16'],
    inventoryCategories: ['lcd','display'], inventoryTerms: ['A16','SM-A165','SM-A166']
  },
  {
    id: 'lcd-oppo-a18k', category: 'lcd', brand: 'OPPO', deviceName: 'OPPO A18', seriesName: 'OPPO A Series',
    models: [{ name: 'OPPO A18', code: 'CPH2591 (contoh model yang ditemukan)' }, { name: '“A18K”', code: 'hanya istilah listing, kode resmi belum terverifikasi' }],
    component: 'Rakitan LCD / display', partModel: 'Kode part LCD: perlu dicocokkan ke pemasok', batteryModel: '',
    reason: 'OPPO menerbitkan halaman spesifikasi A18; agregator menampilkan judul listing A18/A18K. Belum ditemukan sumber resmi yang menetapkan A18K identik atau kompatibel dengan A18.',
    caution: 'Keyakinan rendah. Jangan pesan berdasarkan istilah A18K saja. Periksa About Phone/label model, kode CPH, konektor, ukuran dan konfirmasi tertulis pemasok.',
    confidence: 'Rendah', confidenceNote: 'A18K hanya muncul sebagai klaim listing; tidak ada bukti kompatibilitas resmi.',
    sources: ['oppoA18','biggoA18'], partEvidenceSources: ['biggoA18'],
    inventoryCategories: ['lcd','display'], inventoryTerms: ['A18','CPH2591']
  },
  {
    id: 'battery-samsung-a15', category: 'battery', brand: 'Samsung', deviceName: 'Samsung Galaxy A15', seriesName: 'Galaxy A Series',
    models: [{ name: 'Galaxy A15 4G', code: 'SM-A155F / SM-A155F/DSN' }, { name: 'Galaxy A15 5G', code: 'SM-A156B / SM-A156B/DS' }],
    component: 'Baterai pengganti', partModel: 'EB-BA156ABY', batteryModel: 'EB-BA156ABY',
    reason: 'Kode baterai EB-BA156ABY tercantum pada katalog Libra Jaya, daftar kompatibilitas iFixit dan listing suku cadang yang menyebut A155F/A156B. Sinyal katalog lokal plus silang referensi kode/model.',
    caution: 'iFixit menyebut produknya aftermarket; listing supplier lain dapat menyebut kapasitas/kelas berbeda. Cocokkan label baterai lama, konektor, bentuk, model penuh dan kualitas part sebelum pesan.',
    confidence: 'Sedang', confidenceNote: 'Kode dan keluarga model berulang pada beberapa referensi; tidak menunjukkan tingkat penjualan atau kualitas setiap barang.',
    sources: ['samsungA15','libraBatteryList','ifixitA15Battery','gpcA15Battery'], partEvidenceSources: ['libraBatteryList','ifixitA15Battery','gpcA15Battery'],
    inventoryCategories: ['baterai','batre','battery'], inventoryTerms: ['EB-BA156ABY','SM-A155F','SM-A156B','Galaxy A15']
  },
  {
    id: 'battery-samsung-a16', category: 'battery', brand: 'Samsung', deviceName: 'Samsung Galaxy A16', seriesName: 'Galaxy A Series',
    models: [{ name: 'Galaxy A16 4G', code: 'SM-A165F / SM-A165M' }, { name: 'Galaxy A16 5G', code: 'SM-A166B / SM-A166E (varian regional)' }],
    component: 'Baterai pengganti', partModel: 'EB-BA166ABY (tercantum pada katalog yang dirujuk)', batteryModel: 'EB-BA166ABY',
    reason: 'Libra Jaya mencantumkan EB-BA166ABY untuk Galaxy A16; halaman iFixit juga menampilkan kode itu dan model A165/A166. Satu katalog pihak ketiga menuliskan suffix alternatif ABY/ASE/ABE.',
    caution: 'Ada perbedaan suffix pada sebagian katalog silang. Kartu ini hanya mencatat EB-BA166ABY yang didukung Libra Jaya dan iFixit, bukan menyatukan semua suffix. Cocokkan kode pada baterai lama dan nomor model unit; jangan anggap A17/A26 cocok otomatis.',
    confidence: 'Sedang', confidenceNote: 'Kode ABY dan keluarga A16 disilang pada sumber pemasok/repair; suffix lain menambah alasan untuk verifikasi fisik.',
    sources: ['samsungA16','libraBatteryA16','ifixitA16Battery','part2fixA16'], partEvidenceSources: ['libraBatteryA16','ifixitA16Battery','part2fixA16'],
    inventoryCategories: ['baterai','batre','battery'], inventoryTerms: ['EB-BA166ABY','SM-A165F','SM-A166B','Galaxy A16']
  },
  {
    id: 'battery-oppo-a18', category: 'battery', brand: 'OPPO', deviceName: 'OPPO A18', seriesName: 'OPPO A Series',
    models: [{ name: 'OPPO A18', code: 'CPH2591' }],
    component: 'Baterai pengganti', partModel: 'BLPA21 · referensi servis lain: 621035000051', batteryModel: 'BLPA21',
    reason: 'Katalog GSM Parts Center menghubungkan BLPA21 dan nomor layanan 621035000051 secara spesifik ke OPPO A18 CPH2591; hasil listing lokal juga menyebut kode BLPA21.',
    caution: 'Tidak memperluas rekomendasi ke A18K atau OPPO lain. Listing berbeda dalam klaim kapasitas, jadi jangan memilih berdasarkan mAh pada judul; cocokkan baterai asli, kode CPH, bentuk/konektor dan kualitas.',
    confidence: 'Sedang', confidenceNote: 'Kode part dan CPH2591 tertera jelas di beberapa listing, tetapi tidak ditemukan kode baterai resmi di laman spesifikasi OPPO.',
    sources: ['oppoA18','gpcOppoA18','biggoOppoA18Battery','lazadaOppoA18Battery'], partEvidenceSources: ['gpcOppoA18','biggoOppoA18Battery','lazadaOppoA18Battery'],
    inventoryCategories: ['baterai','batre','battery'], inventoryTerms: ['BLPA21','621035000051','CPH2591','OPPO A18']
  },
  {
    id: 'battery-xiaomi-redmi-note10', category: 'battery', brand: 'Xiaomi', deviceName: 'Xiaomi Redmi Note 10', seriesName: 'Redmi Note Series',
    models: [{ name: 'Redmi Note 10 4G', code: 'M2101K7AG / M2101K7AI (model regional)' }],
    component: 'Baterai pengganti', partModel: 'BN59 / BN-59', batteryModel: 'BN59',
    reason: 'Kandidat ini cocok dengan SKU contoh Stoky “Baterai BN59 Redmi Note 10”. Kode BN59 dan asosiasi Redmi Note 10 muncul pada katalog Libra Jaya serta listing suku cadang lain.',
    caution: 'Libra Jaya dan sebagian listing menggabungkan Note 10S/Poco M5s, namun itu klaim vendor dan tidak otomatis berlaku semua revisi. Cocokkan model M2101K7…, label BN59, konektor dan bentuk fisik.',
    confidence: 'Sedang', confidenceNote: 'Ada sinyal katalog Indonesia dan model part pengganti; nama/kemunculan tidak mengukur laju penjualan.',
    sources: ['libraBn59','batteryAmericaBn59','lazadaBn59'], partEvidenceSources: ['libraBn59','batteryAmericaBn59','lazadaBn59'],
    inventoryCategories: ['baterai','batre','battery'], inventoryTerms: ['BN59','BN-59','M2101K7AG','M2101K7AI','Redmi Note 10']
  },
  {
    id: 'flexi-oppo-a15-family', category: 'other', brand: 'OPPO', deviceName: 'OPPO A15 / A35 / A16e / A15s', seriesName: 'OPPO A Series',
    models: [{ name: 'A15 2020 / A35 2021 / A16e / A15s', code: 'grup kompatibilitas sebagaimana satu listing vendor' }],
    component: 'Flexi On/Off/Volume', partModel: 'SKU/pin perlu dicocokkan', batteryModel: '',
    reason: 'Satu listing Libra Jaya secara eksplisit mengelompokkan empat model untuk flexi On/Off/Volume; katalog pemasok juga memisahkan kategori Flexi.',
    caution: 'Klaim satu listing bukan validasi semua revisi board. Cocokkan jumlah pin, posisi tombol, bentuk kabel, panjang dan nomor part fisik.',
    confidence: 'Sedang', confidenceNote: 'Ada satu listing part yang spesifik; tidak ada data pembanding penjualan atau validasi independen lintas revisi.',
    sources: ['libraFlexi','libraCatalog','zevan'], partEvidenceSources: ['libraFlexi'],
    inventoryCategories: ['fleksibel','flexi','flex'], inventoryTerms: ['A15','A35','A16e','A15s']
  },
  {
    id: 'charging-board-model-specific', category: 'other', brand: 'Menyesuaikan unit', deviceName: 'Belum ditentukan dari sumber', seriesName: 'Gunakan model yang benar-benar masuk servis',
    models: [{ name: 'Model HP perlu diisi berdasarkan unit toko', code: 'belum ada part/model spesifik yang cukup terverifikasi' }],
    component: 'Papan cas / charging port', partModel: 'Kode sparepart: belum terverifikasi', batteryModel: '',
    reason: 'Artikel A1 Accessories menyebut charging port sebagai kategori sparepart; Libra Jaya juga memiliki kategori Charger. Ini sinyal kategori, bukan rekomendasi model tertentu.',
    caution: 'Tidak ada model baterai/HP yang direka untuk kartu ini. Jangan anggap universal. Pilih berdasarkan histori servis, lalu cocokkan layout, port, pin, mikrofon dan revisi board.',
    confidence: 'Rendah', confidenceNote: 'Dukungan hanya pada level kategori; belum ada kode SKU dan model spesifik yang tervalidasi.',
    sources: ['a1Top','libraCatalog'], partEvidenceSources: ['a1Top','libraCatalog'],
    inventoryCategories: ['papan cas','charger','charging'], inventoryTerms: []
  }
];
const suggestionRestockEntry = (item, date = new Date()) => ({
  id: item.id, title: item.deviceName ? `${item.deviceName} · ${item.component}` : item.title,
  category: item.category === 'lcd' ? 'LCD / Display' : item.category === 'battery' ? 'Baterai' : 'Sparepart lain',
  deviceName: item.deviceName || '', seriesName: item.seriesName || '', models: item.models,
  partModel: item.partModel || '', batteryModel: item.batteryModel || '', component: item.component || '', addedAt: date.toISOString()
});
