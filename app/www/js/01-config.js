// Konstanta, merek, dan data contoh
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      const K_ITEMS = 'stok_hp_v4_items';
      const K_LOGS = 'stok_hp_v4_logs';
      const K_STORE = 'stok_hp_v4_store';
      const K_THEME = 'stok_hp_v4_theme';
      const K_THEME_MODE = 'stok_hp_v4_theme_mode';
      const K_STORE_LOGO = 'stok_hp_v4_store_logo';
      const K_RECENT = 'stok_hp_v4_recent_q';
      const K_STOCK_SETTINGS = 'stok_hp_v4_stock_settings';
      const STOCK_SETTINGS_DEFAULT = { low: 3, safe: 6 };

      // Alamat Worker AI dipasang tetap di sini: pengguna tidak perlu mengisi pengaturan apa pun.
      // AI_APP_TOKEN sengaja dibiarkan kosong di repo ini. Nilainya diisi otomatis saat build dari
      // GitHub Actions Secret "AI_APP_TOKEN" (lihat scripts/inject-ai-token.mjs yang dipanggil workflow Build Release APK),
      // dan harus sama dengan Secret APP_TOKEN di Worker Cloudflare agar alamat Worker tidak bisa dipakai orang lain.
      const AI_ENDPOINT = 'https://divine-river-db90.ibnusholeh152.workers.dev/analyze';
      const AI_APP_TOKEN = '';

      const CATS = ['LCD', 'Baterai', 'Fleksibel', 'Papan Cas', 'Tombol Luar', 'Aksesoris', 'Lainnya'];
      // Merek HP kompatibilitas dipisahkan dari merek/pabrikan sparepart.
      const PHONE_BRAND_ALIASES = [
        ['Oppo', /\boppo\b/i], ['Vivo', /\bvivo\b/i], ['Realme', /real\s*me|relme|relmer/i],
        ['Xiaomi', /xiaomi|redmi|\bpoco\b|pocophone/i], ['Samsung', /samsung|galaxy/i], ['Infinix', /infinix/i],
        ['iPhone', /iphone|\bapple\b/i], ['Tecno', /\btecno\b/i], ['itel', /\bitel\b/i],
        ['Huawei', /huawei|honor/i], ['Asus', /\basus\b|zenfone|rog phone/i], ['Lenovo', /lenovo|\blegion\b|legion duel/i],
        ['Motorola', /motorola|\bmoto\b|moto\s*[gexz]\s*\d/i], ['Nokia', /\bnokia\b/i], ['Sony', /sony|xperia/i], ['Google Pixel', /google pixel|pixel\s*[0-9]/i]
      ];
      const PART_BRAND_ALIASES = [
        ['Black Meetoo', /black\s*meetoo|\bmeetoo\b/i], ['ORI Super', /\bori\s*super\b/i], ['ORI 120%', /\bori\s*120\s*%/i]
      ];
      const BRANDS = PHONE_BRAND_ALIASES.map(([brand]) => brand);
      // Pencocokan merek tidak boleh peduli huruf besar/kecil. Pengguna wajar menulis "itel", "Itel", atau
      // "ITEL", dan filter merek tetap harus menemukan barangnya. Ejaan yang ditampilkan selalu mengikuti
      // daftar resmi di atas, sedangkan merek di luar daftar dibiarkan apa adanya.
      const brandKey = value => String(value == null ? '' : value).trim().toLocaleLowerCase('id-ID');
      const BRAND_LOOKUP = new Map(PHONE_BRAND_ALIASES.map(([brand]) => [brandKey(brand), brand]));
      const PART_BRAND_LOOKUP = new Map(PART_BRAND_ALIASES.map(([brand]) => [brandKey(brand), brand]));
      const canonicalBrand = (value, part) => {
        const raw = String(value == null ? '' : value).trim();
        if (!raw) return '';
        return (part ? PART_BRAND_LOOKUP : BRAND_LOOKUP).get(brandKey(raw)) || raw;
      };
      const SEED = [
        { id: '1', sku: 'LCD-101', name: 'LCD Oppo A57 / A17 / A77s', category: 'LCD', brand: 'Oppo', qty: 8, min_qty: 3, buy_price: 135000, sell_price: 220000, notes: 'OG' },
        { id: '2', sku: 'LCD-102', name: 'LCD Vivo Y03 / Y17s / Y18', category: 'LCD', brand: 'Vivo', qty: 2, min_qty: 3, buy_price: 120000, sell_price: 200000, notes: 'Incell' },
        { id: '3', sku: 'BAT-103', name: 'Baterai BN59 Redmi Note 10', category: 'Baterai', brand: 'Xiaomi', qty: 9, min_qty: 3, buy_price: 75000, sell_price: 130000, notes: 'Ori' },
        { id: '4', sku: 'FLX-104', name: 'Fleksibel Power/Volume Realme C55', category: 'Fleksibel', brand: 'Realme', qty: 6, min_qty: 3, buy_price: 16000, sell_price: 40000, notes: 'Rak F2' },
        { id: '5', sku: 'PCB-105', name: 'Papan Cas Infinix Hot 30 Type-C', category: 'Papan Cas', brand: 'Infinix', qty: 3, min_qty: 3, buy_price: 25000, sell_price: 65000, notes: 'Full IC' },
        { id: '6', sku: 'BAT-106', name: 'Baterai iPhone 11 Health 100%', category: 'Baterai', brand: 'iPhone', qty: 4, min_qty: 2, buy_price: 110000, sell_price: 195000, notes: 'IC Copotan' },
        { id: '7', sku: 'ACC-107', name: 'Tempered Glass Keramik Anti-Spy', category: 'Aksesoris', brand: '', qty: 0, min_qty: 5, buy_price: 7500, sell_price: 25000, notes: 'Matte' }
      ];

