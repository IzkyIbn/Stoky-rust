// Jalankan: node tests/run-tests.js   (butuh Node 18+, tanpa dependensi)
const fs = require('fs'), vm = require('vm'), path = require('path'), assert = require('assert');
const root = path.join(__dirname, '..'), js = f => fs.readFileSync(path.join(root, 'www/js', f), 'utf8');
const fx = n => fs.readFileSync(path.join(__dirname, 'fixtures', n), 'utf8');
let pass = 0, fail = 0;
const test = async (name, fn) => { try { await fn(); pass++; console.log('  ✓', name); } catch (e) { fail++; console.log('  ✗', name, '\n    ', e.message); } };

// ---------- 1. parser ----------
const ctx = { console }; vm.createContext(ctx);
vm.runInContext(js('01-config.js') + "\nconst rp=n=>'Rp '+(Number(n)||0).toLocaleString('id-ID');\n" + js('08-csv-import.js').split('const parseCsvRow')[0] + js('06a-receipt-parser.js') + js('06b-ai-receipt.js') +
  "\nthis.A=analyzeReceiptText;this.D=detectReceiptItems;this.sum=sumLines;this.AI=analyzeAiPhotos;this.clean=cleanAiName;this.scoreReceiptOcrCandidate=scoreReceiptOcrCandidate;this.chooseReceiptOcrCandidate=chooseReceiptOcrCandidate;this.snapReceiptName=snapReceiptName;this.alignReceiptItemsToStock=alignReceiptItemsToStock;this.stockNameKey=receiptStockNameKey;", ctx);
const photos = names => names.map((f, i) => `===== FOTO ${i + 1}: ${f} =====\n${fx(f)}`).join('\n\n');
const qtyOf = r => r.items.reduce((s, i) => s + i.qty, 0);

(async () => {
  console.log('CSV template, parser, dan nama file');
  const csvCtx = { console }; vm.createContext(csvCtx);
  vm.runInContext(js('csv-utils.js') + "\nthis.CSV={parseCsvRows,detectCsvDelimiter,serializeCsv,sanitizeCsvFilename,buildStockCsvTemplate};", csvCtx);
  const CSV = csvCtx.CSV;
  await test('template header-only berisi semua kolom impor yang dikenali dan baris kosong diabaikan', () => {
    const template = CSV.buildStockCsvTemplate(), parsed = JSON.parse(JSON.stringify(CSV.parseCsvRows(template, ',')));
    assert.deepEqual(parsed, [['SKU','Nama','Kategori','Merek HP','Merek Part','Stok','Menipis ≤','Aman ≥','Modal','Jual']]);
    assert.equal(CSV.detectCsvDelimiter(template), ',');
  });
  await test('CSV quoted fields round-trip: delimiter, tanda kutip, baris baru, CRLF, dan BOM', () => {
    const source = [['SKU','Nama','Kategori'], ['P-1','LCD, \"Premium\"\nModel','LCD']];
    const csv = '\uFEFF' + CSV.serializeCsv(source, ';');
    const parsed = JSON.parse(JSON.stringify(CSV.parseCsvRows(csv, ';')));
    assert.deepEqual(parsed, [['SKU','Nama','Kategori'], ['P-1','LCD, "Premium"\nModel','LCD']]);
    assert.equal(CSV.detectCsvDelimiter(csv), ';');
  });
  await test('delimiter autodetect menangani koma di dalam field yang diapit kutip', () => {
    const text = 'SKU;Nama;Stok\r\nA1;"LCD, Oppo A57";2';
    assert.equal(CSV.detectCsvDelimiter(text), ';');
    assert.deepEqual(JSON.parse(JSON.stringify(CSV.parseCsvRows(text, ';')))[1], ['A1','LCD, Oppo A57','2']);
  });
  await test('CSV dengan quote tak tertutup ditolak, bukan diam-diam dipotong', () => {
    assert.throws(() => CSV.parseCsvRows('SKU,Nama\n1,"LCD Oppo', ','), /kutip belum ditutup/);
  });
  await test('nama file dibersihkan, .csv tidak ganda, karakter kontrol/path dibuang, nama Windows reserved aman', () => {
    assert.equal(CSV.sanitizeCsvFilename(' Agustus / Toko: 1.csv '), 'Agustus-Toko-1.csv');
    assert.equal(CSV.sanitizeCsvFilename('laporan'), 'laporan.csv');
    assert.equal(CSV.sanitizeCsvFilename('CON'), 'stok-CON.csv');
    assert.equal(CSV.sanitizeCsvFilename('.../\\:*?"<>|'), '');
  });

  console.log('Saran sparepart: identitas model, kode baterai, ranking stok');
  await test('LCD, baterai dan komponen lain terpisah; HP/seri/model/kode part tertata', () => {
    const data = fs.readFileSync(path.join(root, 'www/js/10-suggestions-data.js'), 'utf8');
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const ctx = { console }; vm.createContext(ctx); vm.runInContext(data + '\nthis.out={items:SUGGESTION_ITEMS,sources:SUGGESTION_SOURCES,date:SUGGESTION_RESEARCH_DATE};', ctx);
    const recs = JSON.parse(JSON.stringify(ctx.out.items));
    assert.equal(recs.filter(x => x.category === 'lcd').length, 3);
    assert.equal(recs.filter(x => x.category === 'battery').length, 4);
    assert.equal(recs.filter(x => x.category === 'other').length, 2);
    for (const rec of recs) {
      assert.ok(rec.deviceName); assert.ok(rec.seriesName); assert.ok(Array.isArray(rec.models) && rec.models.length);
      assert.ok(rec.component); assert.ok(rec.sources.length); assert.ok(rec.partEvidenceSources.length);
    }
    const batteryCodes = Object.fromEntries(recs.filter(x=>x.category==='battery').map(x=>[x.id,x.batteryModel]));
    assert.equal(batteryCodes['battery-samsung-a15'], 'EB-BA156ABY');
    assert.equal(batteryCodes['battery-samsung-a16'], 'EB-BA166ABY');
    assert.equal(batteryCodes['battery-oppo-a18'], 'BLPA21');
    assert.equal(batteryCodes['battery-xiaomi-redmi-note10'], 'BN59');
    const a18 = recs.find(x => x.id === 'lcd-oppo-a18k');
    assert.equal(a18.confidence, 'Rendah'); assert.match(a18.caution, /tidak.*kompatibel|Jangan pesan/i);
    assert.match(recs.find(x=>x.id==='battery-samsung-a16').caution, /suffix/i);
    assert.match(html, /suggestionCardsLCD/); assert.match(html, /suggestionCardsBattery/); assert.match(html, /suggestionCardsOther/);
    assert.match(data, /bukan data penjualan/i); assert.match(fs.readFileSync(path.join(root, 'www/js/11-suggestions.js'), 'utf8'), /Model baterai/);
    assert.match(data, /https:\/\/www\.ifixit\.com/); assert.match(data, /https:\/\/order\.librajaya\.com/);
  });
  await test('ranking mengangkat SKU yang cocok di bawah ambang, bukan menganggapnya penjualan', () => {
    const nodes=new Map(); const node=id=>{if(!nodes.has(id))nodes.set(id,{id,innerHTML:'',textContent:'',handlers:{},addEventListener(type,fn){this.handlers[type]=fn;}});return nodes.get(id);};
    const fakeDoc={getElementById:node,querySelector:()=>null,querySelectorAll:()=>[],addEventListener:()=>{}};
    const ctx = { console, document:fakeDoc, $:node, localStorage:{getItem:()=>null,setItem:()=>{}}, esc:x=>String(x), toast:()=>{}, openConfirm:()=>{}, items:[{sku:'BAT-103',name:'Baterai BN59 Redmi Note 10',category:'Baterai',qty:2,min_qty:3}], stockSettings:{low:3} };
    vm.createContext(ctx); vm.runInContext(js('10-suggestions-data.js')+'\n'+js('11-suggestions.js')+'\nthis.rank={signal:suggestionInventorySignal(SUGGESTION_ITEMS.find(x=>x.id===\'battery-xiaomi-redmi-note10\')),evidence:suggestionEvidenceCount(SUGGESTION_ITEMS.find(x=>x.id===\'battery-xiaomi-redmi-note10\'))};',ctx);
    const result=JSON.parse(JSON.stringify(ctx.rank));
    assert.equal(result.signal.rank,1); assert.match(result.signal.label,/di bawah\/tepat ambang/); assert.equal(result.signal.matches[0].qty,2); assert.ok(result.evidence>=2);
    ctx.items[0].qty=9; vm.runInContext('this.signalAfter=suggestionInventorySignal(SUGGESTION_ITEMS.find(x=>x.id===\'battery-xiaomi-redmi-note10\'))',ctx);
    assert.equal(ctx.signalAfter.rank,0); assert.match(ctx.signalAfter.label,/di atas ambang/);
  });
  await test('simpan baterai butuh konfirmasi, menyimpan identitas model, dan tidak mengubah stok', () => {
    const nodes = new Map();
    const node = id => { if (!nodes.has(id)) nodes.set(id, { id, innerHTML:'', textContent:'', handlers:{}, addEventListener(type, fn){this.handlers[type]=fn;} }); return nodes.get(id); };
    const bag = new Map(); let confirmation = null;
    const fakeDoc = { getElementById: node, querySelector:()=>null, querySelectorAll: () => [], addEventListener:()=>{} };
    const ctx = { console, document:fakeDoc, window:{}, $:node, localStorage:{getItem:k=>bag.get(k)??null,setItem:(k,v)=>bag.set(k,String(v))},
      esc:x=>String(x), openConfirm:(title,msg,fn)=>{confirmation={title,msg,fn};}, toast:()=>{}, items:[{id:'stock-1',qty:7}], stockSettings:{low:3},
      closePopovers:()=>{} };
    vm.createContext(ctx);
    vm.runInContext(js('10-suggestions-data.js') + '\n' + js('11-suggestions.js'), ctx);
    const click = node('suggestionCardsBattery').handlers.click;
    click({target:{closest:sel=>sel==='[data-save-suggestion]'?{dataset:{saveSuggestion:'battery-samsung-a15'},disabled:false}:null}});
    assert.ok(confirmation); assert.equal(bag.size, 0, 'belum menyimpan sebelum konfirmasi');
    assert.match(confirmation.msg, /tidak menambah SKU dan tidak mengubah jumlah stok/);
    confirmation.fn();
    const list = JSON.parse(bag.get('stok_hp_v4_suggestion_restock_list'));
    assert.equal(list.length, 1); assert.equal(list[0].id, 'battery-samsung-a15');
    assert.equal(list[0].deviceName, 'Samsung Galaxy A15'); assert.equal(list[0].batteryModel, 'EB-BA156ABY');
    assert.equal(list[0].models[0].code, 'SM-A155F / SM-A155F/DSN');
    assert.equal(ctx.items[0].qty, 7); assert.equal(ctx.items.length, 1);
  });
  console.log('Android APK build workflow');
  await test('Actions memakai rilis resmi yang runtime-nya Node 24, tanpa mengubah Node proyek', () => {
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    assert.match(workflow, /uses: actions\/checkout@v7\.0\.1/);
    assert.match(workflow, /uses: actions\/setup-node@v7\.2\.0[\s\S]*?node-version: 20/);
    assert.match(workflow, /uses: actions\/upload-artifact@v7\.0\.0/);
    assert.match(workflow, /uses: softprops\/action-gh-release@v3\.1\.0/);
    assert.doesNotMatch(workflow, /actions\/(?:checkout|setup-node|upload-artifact)@v4\b|softprops\/action-gh-release@v2\b/);
    assert.match(workflow, /uses: actions\/setup-java@v5/);
  });
  await test('GitHub Release menampilkan catatan perubahan otomatis, versi APK, dan fallback histori', () => {
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    const notes = fs.readFileSync(path.join(root, 'scripts/generate-release-notes.sh'), 'utf8');
    const panduan = fs.readFileSync(path.join(root, 'docs/panduan-teknis.md'), 'utf8');
    assert.match(workflow, /fetch-depth: 0/);
    assert.match(workflow, /Tulis ringkasan update sederhana langsung di body Release/);
    assert.match(workflow, /body_path: release-notes\.md/);
    assert.match(notes, /git describe --tags --abbrev=0/);
    assert.match(notes, /git diff --name-only/);
    assert.match(notes, /\$\{VERSION_NAME\}/);
    assert.match(notes, /\$\{APK_FILE\}/);
    assert.match(notes, /launcher Android/);
    assert.doesNotMatch(notes, /Full Changelog|releases\/generate-notes/);
    assert.match(panduan, /ringkasan singkat Bahasa Indonesia.*berkas sumber.*tag sebelumnya/i);
  });
  await test('workflow menyalin semua Java native, termasuk CsvExportPlugin, ke package MainActivity', () => {
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    const main = fs.readFileSync(path.join(root, 'android-native/MainActivity.java'), 'utf8');
    const plugin = fs.readFileSync(path.join(root, 'android-native/CsvExportPlugin.java'), 'utf8');
    assert.match(main, /package com\.stoky\.kyy;/);
    assert.match(main, /registerPlugin\(CsvExportPlugin\.class\)/);
    assert.match(plugin, /package com\.stoky\.kyy;/);
    assert.match(plugin, /import androidx\.activity\.result\.ActivityResult;/);
    assert.doesNotMatch(plugin, /import com\.getcapacitor\.ActivityResult;/);
    assert.match(plugin, /@CapacitorPlugin\(name = "CsvExport"\)/);
    assert.match(workflow, /for src in android-native\/\*\.java/);
    assert.match(workflow, /cp "\$src" "\$TARGET_DIR\/"/);
    assert.match(workflow, /CsvExportPlugin\.java/);
  });
  await test('identitas Android Stoky konsisten: label Stoky dan package com.stoky.r', () => {
    const config = JSON.parse(fs.readFileSync(path.join(root, 'capacitor.config.json'), 'utf8'));
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const gradle = fs.readFileSync(path.join(root, 'android/app/build.gradle'), 'utf8');
    const strings = fs.readFileSync(path.join(root, 'android/app/src/main/res/values/strings.xml'), 'utf8');
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    assert.equal(config.appName, 'Stoky'); assert.equal(config.appId, 'com.stoky.r');
    assert.match(html, /<title>Stoky — Manajemen Stok HP/);
    assert.match(html, /id="storeNameDisplay" class="brand-name">Toko Sparepart/);
    assert.match(gradle, /namespace "com\.stoky\.kyy"/); assert.match(gradle, /applicationId "com\.stoky\.r"/);
    assert.match(strings, /<string name="app_name">Stoky<\/string>/);
    assert.match(strings, /<string name="package_name">com\.stoky\.r<\/string>/);
    assert.match(strings, /<string name="custom_url_scheme">com\.stoky\.r<\/string>/);
    for (const java of ['MainActivity.java','MlOcrPlugin.java','CsvExportPlugin.java']) {
      assert.match(fs.readFileSync(path.join(root, 'android-native', java), 'utf8'), /package com\.stoky\.kyy;/);
    }
    assert.match(workflow, /application-label:'Stoky'/);
    assert.match(workflow, /package: name='com\.stoky\.r'/);
    assert.match(workflow, /Validasi identitas aplikasi Stoky/);
  });
  await test('aksi Restore JSON rapi pada layar sempit dan landscape tetap dapat discroll', () => {
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const css = fs.readFileSync(path.join(root, 'www/css/styles.css'), 'utf8');
    assert.match(html, /class="link-btn restore-json-action"[^>]*><span>Restore JSON<\/span><input id="restoreJsonInput"/);
    assert.match(css, /\.meta-links \.link-btn\{[^}]*white-space:nowrap/s);
    assert.match(css, /@media\(max-width:640px\)\{[^}]*\.meta-links\{display:grid;grid-template-columns:repeat\(2,minmax\(0,1fr\)\)/s);
    assert.ok(css.includes('@media(max-height:600px) and (orientation:landscape)'));
    assert.ok(css.includes('.backdrop{align-items:flex-start;justify-content:center;overflow-y:auto'));
    assert.ok(css.includes('.modal-body{min-height:0;padding-block:8px;gap:8px;overscroll-behavior:contain'));
    assert.match(css, /@media\(max-height:420px\) and \(orientation:landscape\)/);
  });
  await test('tema otomatis mengikuti sistem, pilihan manual eksplisit, dan plugin status bar native terdaftar', () => {
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const css = fs.readFileSync(path.join(root, 'www/css/styles.css'), 'utf8');
    const theme = fs.readFileSync(path.join(root, 'www/js/05-export-settings.js'), 'utf8');
    const config = fs.readFileSync(path.join(root, 'www/js/01-config.js'), 'utf8');
    const main = fs.readFileSync(path.join(root, 'android-native/MainActivity.java'), 'utf8');
    const plugin = fs.readFileSync(path.join(root, 'android-native/AppThemePlugin.java'), 'utf8');
    assert.match(html, /<html lang="id" data-theme="system">/);
    assert.match(html, /id="themeSystemBtn"[^>]*>[^]*Otomatis/); assert.match(html, /id="themeLightBtn"[^>]*>[^]*Terang/); assert.match(html, /id="themeDarkBtn"[^>]*>[^]*Gelap/);
    assert.match(css, /@media \(prefers-color-scheme: dark\) \{\s*html\[data-theme="system"\]/); assert.match(html, /id="viewSettings"/); assert.match(css, /\.theme-options \.theme-option/); assert.match(css, /--accent-contrast:/); assert.match(css, /--danger-contrast:/);
    assert.match(theme, /matchMedia\('\(prefers-color-scheme: dark\)'\)/); assert.match(theme, /addEventListener\('change', handleSystemThemeChange\)/); assert.match(theme, /localStorage\.removeItem\(K_THEME\)/);
    assert.match(config, /K_THEME_MODE = 'stok_hp_v4_theme_mode'/);
    assert.match(main, /registerPlugin\(AppThemePlugin\.class\)/); assert.match(main, /onConfigurationChanged\(Configuration newConfig\)/);
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8'); assert.match(workflow, /test -f \"\$TARGET_DIR\/AppThemePlugin\.java\"/);
    assert.match(plugin, /@CapacitorPlugin\(name = "AppTheme"\)/); assert.match(plugin, /SYSTEM_UI_FLAG_LIGHT_STATUS_BAR/); assert.match(plugin, /setNavigationBarColor/);
  });
  await test('workflow memvalidasi plugin yang didaftarkan, menyertakan ikon native, dan ML Kit', () => {
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    assert.match(workflow, /MainActivity mendaftarkan CsvExportPlugin/);
    assert.match(workflow, /android-native\/res\/\./);
    assert.match(workflow, /com\.google\.mlkit:text-recognition:16\.0\.1/);
    assert.match(workflow, /npx cap sync android/);
  });
  await test('foreground API 24+ mengganti maskot Android bawaan Capacitor dengan logo Toko Sparepart', () => {
    const res = path.join(root, 'android-native/res');
    const base = fs.readFileSync(path.join(res, 'drawable/ic_launcher_foreground.xml'), 'utf8');
    const qualified = fs.readFileSync(path.join(res, 'drawable-v24/ic_launcher_foreground.xml'), 'utf8');
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    assert.match(qualified, /M43,27 L65,27/); assert.doesNotMatch(qualified, /M66\.94,46\.02|M32,64C32/);
    assert.equal(qualified, base);
    assert.match(workflow, /Pastikan foreground ikon kustom menang atas ikon default Capacitor/);
    assert.match(workflow, /cp "\$SOURCE" "\$TARGET"/);
    assert.match(workflow, /res\/drawable-v24\/ic_launcher_foreground\.xml/);
    assert.match(workflow, /sumber foreground bukan ikon Toko Sparepart/);
    assert.match(workflow, /sumber foreground masih memakai maskot Android default/);
    assert.doesNotMatch(workflow, /dump xmltree \"\$APK\" res\/drawable-v24\/ic_launcher_foreground\.xml/);
  });
  await test('APK launcher assets include adaptive, round, monochrome, legacy and explicit verification', () => {
    const res = path.join(root, 'android-native/res');
    const adaptive = fs.readFileSync(path.join(res, 'mipmap-anydpi-v26/ic_launcher.xml'), 'utf8');
    const round = fs.readFileSync(path.join(res, 'mipmap-anydpi-v26/ic_launcher_round.xml'), 'utf8');
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    const config = JSON.parse(fs.readFileSync(path.join(root, 'capacitor.config.json'), 'utf8'));
    assert.match(adaptive, /@drawable\/ic_launcher_foreground/); assert.match(adaptive, /@drawable\/ic_launcher_monochrome/);
    assert.match(round, /@drawable\/ic_launcher_monochrome/);
    for (const density of ['mdpi','hdpi','xhdpi','xxhdpi','xxxhdpi']) assert.ok(fs.existsSync(path.join(res, `mipmap-${density}/ic_launcher.png`)), `ikon ${density} hilang`);
    assert.equal(config.appName, 'Stoky');
    assert.equal(config.appId, 'com.stoky.r');
    assert.match(workflow, /Verifikasi signature release, package, versi, izin, dan ikon APK/);
    assert.match(workflow, /android:roundIcon=/);
    assert.match(workflow, /bash scripts\/verify-apk-icon-resources\.sh/);
    assert.doesNotMatch(workflow, /dump xmltree \"\$APK\" res\/mipmap-anydpi-v26\/ic_launcher\.xml/);
    assert.match(workflow, /ic_launcher_foreground\.xml/);
  });
  await test('Home berada di posisi tengah navigasi mobile dan efek tab hormati reduced motion', () => {
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const nav = html.match(/<nav class="bottom-nav"[\s\S]*?<\/nav>/)?.[0] || '';
    const views = [...nav.matchAll(/data-view="([^"]+)"/g)].map(m => m[1]);
    const css = fs.readFileSync(path.join(root, 'www/css/styles.css'), 'utf8');
    const core = fs.readFileSync(path.join(root, 'www/js/02-core.js'), 'utf8');
    assert.equal(views.length, 5); assert.equal(views[2], 'viewDashboard');
    assert.match(css, /\.m-tab:active\{transform:scale\(\.92\)\}/);
    assert.match(css, /@media\(prefers-reduced-motion:reduce\)/);
    assert.match(core, /aria-current/);
  });
  await test('dashboard tidak menggandakan log, sedangkan tab audit log dan navigasinya tetap ada', () => {
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const dashboard = html.split('id="viewSearch"')[0];
    const inventory = fs.readFileSync(path.join(root, 'www/js/03-inventory.js'), 'utf8');
    assert.doesNotMatch(dashboard, /Aktivitas Terbaru|anMovements|goLogsBtn/);
    assert.match(html, /id="viewLogs"/); assert.match(html, /data-view="viewLogs"/);
    assert.match(html, /id="logList"/); assert.match(inventory, /const renderLogs =/);
    assert.doesNotMatch(inventory, /anMovements/);
  });
  await test('Home punya aksi Impor Barang, Stok tetap punya Export CSV dan satu aksi Tambah Barang kontekstual', () => {
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const home = html.slice(html.indexOf('id="viewDashboard"'), html.indexOf('id="viewSuggestions"'));
    const stock = html.slice(html.indexOf('id="viewStock"'), html.indexOf('id="viewCart"'));
    assert.match(home, /id="openImportBtn"[^>]*>Impor Barang/);
    assert.doesNotMatch(home, /Export CSV/); assert.match(stock, /id="openExportBtn"[^>]*>Export CSV/);
    assert.equal((html.match(/id="openAddBtn"/g) || []).length, 1);
    assert.match(stock, /section-intro[^]*id="openAddBtn"/);
    assert.doesNotMatch(html, /id="editStoreBtn"|id="brandLogoBtn"|id="themeBtn"/);
  });
  await test('pratinjau OCR/AI mewajibkan pilihan saat nama stok ambigu dan menggabungkan lewat ID stok', () => {
    const source = fs.readFileSync(path.join(root, 'www/js/06-receipt-ocr.js'), 'utf8');
    assert.match(source, /prevItems\.some\(it => it\.stock_match_ambiguous\)/);
    assert.match(source, /data-f=\"stock_match\"/); assert.match(source, /Pilih barang yang benar di Stok/);
    assert.match(source, /items\.find\(x => String\(x\.id\) === String\(p\.stock_match_id\)\)/);
    assert.match(source, /alignReceiptItemsToStock\(\[item\], getKnownReceiptNames\(\)\)/);
    const ai = fs.readFileSync(path.join(root, 'www/js/07-ai.js'), 'utf8');
    assert.match(ai, /prevItems=alignReceiptItemsToStock\(v\.items,getKnownReceiptNames\(\)\)/);
    const ocr = fs.readFileSync(path.join(root, 'www/js/06-receipt-ocr.js'), 'utf8');
    assert.match(ocr, /analyzeReceiptText\(text,getKnownReceiptNames\(\)\)/);
  });
  await test('Pengaturan berisi profil dan tema; entry gerigi minimalis hanya ikon dengan nama aksesibel', () => {
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const settings = html.slice(html.indexOf('id="viewSettings"'), html.indexOf('</main>'));
    const css = fs.readFileSync(path.join(root, 'www/css/styles.css'), 'utf8');
    assert.match(settings, /Profil Toko/); assert.match(settings, /id="settingsEditStoreBtn"/); assert.match(settings, /id="settingsEditLogoBtn"/);
    assert.match(settings, /id="themeSystemBtn"/); assert.match(settings, /id="themeLightBtn"/); assert.match(settings, /id="themeDarkBtn"/);
    const gear = html.match(/<button class="m-tab settings-tab"[^>]*>([^]*?)<\/button>/);
    assert.ok(gear); assert.match(gear[0], /aria-label="Pengaturan"/); assert.match(gear[0], /title="Pengaturan"/);
    assert.match(gear[1], /settings-gear-icon/); assert.match(gear[1], /class="sr-only">Pengaturan<\/span>/); assert.doesNotMatch(gear[1], /<span>(?!<\/span>)/);
    assert.match(html, /class="rail-btn settings-gear-btn"[^>]*aria-label="Pengaturan"[^>]*title="Pengaturan"/);
    assert.match(css, /\.settings-gear-icon/); assert.match(css, /\.settings-tab\.active/); assert.match(css, /\.profile-settings/);
  });

  console.log('Parser nota');
  await test('nota 1 (format daftar): 15 baris, qty 19, total Rp 1.404.000', () => {
    const r = ctx.A(photos(['f1.txt']), []); assert.equal(r.items.length, 15); assert.equal(qtyOf(r), 19); assert.equal(ctx.sum(r.items), 1404000);
    const flex = r.items.filter(i => /^FLEX/.test(i.name)); assert.equal(flex.length, 2); flex.forEach(i => { assert.equal(i.qty, 3); assert.equal(i.buy_price, 4000); });
  });
  await test('nota 2 (tabel, 2 foto): 16 baris, qty 17, total Rp 1.940.000', () => { const r = ctx.A(photos(['f2.txt', 'f3.txt']), []); assert.equal(r.items.length, 16); assert.equal(qtyOf(r), 17); assert.equal(ctx.sum(r.items), 1940000); });
  await test('nota 3 (tabel, 2 foto): 16 baris, qty 17, total Rp 1.923.000', () => { const r = ctx.A(photos(['f4.txt', 'f5.txt']), []); assert.equal(r.items.length, 16); assert.equal(qtyOf(r), 17); assert.equal(ctx.sum(r.items), 1923000); });
  await test('OCR pintar memilih varian yang total nota dan parse itemnya cocok', () => {
    const good = fx('f1.txt');
    const bad = good.replace('Rp 1.404.000', 'Rp 1.904.000');
    const chosen = ctx.chooseReceiptOcrCandidate([{ text: bad, confidence: 99 }, { text: good, confidence: 40 }], []);
    assert.ok(chosen); assert.equal(chosen.text, good.trim()); assert.match(chosen.analysis.summary, /total cocok/);
    assert.ok(ctx.scoreReceiptOcrCandidate(good, [], 40).score > ctx.scoreReceiptOcrCandidate(bad, [], 99).score);
    assert.equal(ctx.chooseReceiptOcrCandidate([], []), null);
  });
  await test('OCR pintar tidak mengklaim keyakinan sebagai akurasi dan membatasi confidence mesin', () => {
    const a = ctx.scoreReceiptOcrCandidate('teks nota', [], 500);
    assert.equal(a.confidence, 100); assert.equal(a.analysis.items.length, 0);
    assert.equal(ctx.scoreReceiptOcrCandidate('', [], -10).confidence, 0);
  });

  await test('lima foto sekaligus: tiap nota diperiksa sendiri dan semuanya cocok', () => {
    const r = ctx.A(photos(['f1.txt', 'f2.txt', 'f3.txt', 'f4.txt', 'f5.txt']), []);
    assert.equal(r.items.length, 47); assert.ok(!/total nota .*selisih/.test(r.summary), r.summary); assert.equal((r.summary.match(/total cocok/g) || []).length, 3);
  });
  await test('nama tidak terpotong: mutu & kode pemasok ikut (…ORI SUPER/42949)', () => {
    const r = ctx.A(photos(['f2.txt', 'f3.txt']), []); assert.ok(/ORI SUPER\/42949$/.test(r.items[0].name), r.items[0].name);
    const r3 = ctx.A(photos(['f4.txt', 'f5.txt']), []); assert.ok(/ORI SUPER\/42349$/.test(r3.items[0].name), r3.items[0].name);
  });
  await test('koreksi aman: SG->5G, CSS->C55, YO2T->Y02T', () => {
    const r = ctx.A(photos(['f2.txt', 'f3.txt']), []); assert.ok(!/\bSG\b/.test(r.items[0].name)); assert.ok(/\/C55\//.test(r.items[0].name), r.items[0].name);
    const r3 = ctx.A(photos(['f4.txt', 'f5.txt']), []); assert.ok(/Y02T BLACK ORI/.test(r3.items[4].name), r3.items[4].name);
  });
  await test('produk beda mutu (ORI SUPER vs MEETOO) tidak pernah disamakan', () => {
    const known = ['LCD+TS VIVO Y02/Y02A/Y02T BLACK ORI SUPER/31596'];
    const r = ctx.A('LCD + TS VIVO Y02/Y02A/Y02T BLACK MEETOO 1 Rp 105.000 Rp 105.000', known);
    assert.ok(/MEETOO$/.test(r.items[0].name) && !r.items[0].flag, r.items[0].name);
  });
  await test('nama disesuaikan dengan stok bila mutu sama dan sangat mirip', () => {
    const known = ctx.A(photos(['f4.txt', 'f5.txt']), []).items.map(i => i.name);
    const r = ctx.A(photos(['f2.txt', 'f3.txt']), known); const n = r.items.filter(i => /disesuaikan/.test(i.flag)).length; assert.ok(n >= 8, 'disesuaikan: ' + n);
    assert.equal(ctx.sum(r.items), 1940000);
  });
  await test('OCR menautkan variasi aman ke SKU stok dan mempertahankan nama kanonis', () => {
    const stock = { id: 'stock-ocr-1', sku: 'LCD-15', name: 'lcd ts Oppo A15 Black Meetoo', qty: 8 };
    const r = ctx.A('LCD + TS OPPO A15 BLACK MEETOO 1 Rp 108.000 Rp 108.000', [stock]);
    assert.equal(r.items[0].name, stock.name); assert.equal(r.items[0].stock_match_id, stock.id);
    assert.equal(r.items[0].stock_match_name, stock.name); assert.match(r.items[0].flag, /disesuaikan dengan stok/);
    assert.equal(stock.qty, 8, 'pencocokan pratinjau tidak mengubah stok sebelum impor');
  });
  await test('AI menautkan nama hasil baca ke entri stok tanpa membuat nama/SKU baru', () => {
    const stock = { id: 'stock-ai-1', sku: 'BAT-59', name: 'Baterai BN-59 Redmi Note 10', qty: 3 };
    const r = ctx.AI([{ items: [{ name: 'baterai bn59 redmi note 10', qty: 2, buy_price: 12000 }], printedTotal: 0 }], [stock]);
    assert.equal(r.items.length, 1); assert.equal(r.items[0].name, stock.name); assert.equal(r.items[0].stock_match_id, stock.id);
    assert.equal(r.items[0].qty, 2); assert.equal(stock.qty, 3);
  });
  await test('nama Stok duplikat/ambigu tidak digabung otomatis, ditandai dan membawa pilihan kandidat', () => {
    const known = [
      { id: 'dup-1', sku: 'A', name: 'LCD+TS OPPO A15 BLACK MEETOO' },
      { id: 'dup-2', sku: 'B', name: 'LCD TS Oppo A15 Black Meetoo' }
    ];
    const raw = 'LCD + TS OPPO A15 BLACK MEETOO 1 Rp 108.000 Rp 108.000';
    for (const result of [ctx.A(raw, known), ctx.AI([{ items: [{ name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 108000 }], printedTotal: 0 }], known)]) {
      assert.equal(result.items[0].stock_match_ambiguous, true); assert.equal(result.items[0].stock_match_id, undefined);
      assert.equal(result.items[0].stock_match_candidates.length, 2); assert.match(result.items[0].flag, /pilih barang yang benar/);
      assert.match(result.summary, /beberapa barang di Stok/);
    }
  });
  await test('pencocokan kanonis tidak menyatukan mutu atau model berbeda', () => {
    const known = [{ id: 'stock-1', name: 'LCD+TS OPPO A15 BLACK ORI SUPER' }];
    const r = ctx.A('LCD + TS OPPO A15 BLACK MEETOO 1 Rp 108.000 Rp 108.000', known);
    assert.equal(r.items[0].stock_match_id, undefined); assert.equal(r.items[0].name.endsWith('MEETOO'), true);
    assert.equal(ctx.stockNameKey('LCD+TS SM-A155F BLACK ORI SUPER'), ctx.stockNameKey('lcd ts sm a155f black ori super'));
  });
  await test('nota yang sama terpilih dua kali ditandai ganda', () => {
    const r = ctx.A(photos(['f4.txt', 'f5.txt', 'f4.txt', 'f5.txt']), []); assert.ok(/sama dengan baris lain/.test(r.summary), r.summary);
  });
  await test('total tidak cocok dilaporkan, bukan disembunyikan', () => {
    const bad = fx('f4.txt').replace('Rp 120.000 Rp 120.000', 'Rp 125.000 Rp 125.000') + '\n' + fx('f5.txt');
    const r = ctx.A(bad, []); assert.ok(/PERIKSA: total nota/.test(r.summary), r.summary);
  });
  await test('angka rupiah dengan digit terakhir rusak ("108.00)") dipulihkan', () => {
    const r = ctx.A('LCD+TS OPPO A15/A16 BLACK MEETOO 1 Rp 108.00) Rp 108.00)', []); assert.equal(r.items[0].buy_price, 108000);
  });

  // ---------- 2. worker ----------
  console.log('Worker AI');
  const src = fs.readFileSync(path.join(root, 'www/worker/worker.js'), 'utf8');
  const tmp = path.join(require('os').tmpdir(), 'stokhp-worker.mjs'); fs.writeFileSync(tmp, src);
  const worker = require('./helpers/with-budget.js')((await import('file://' + tmp)).default);
  const IMG = 'data:image/jpeg;base64,AAAA';
  const realFetch = globalThis.fetch;
  const firebaseLookup = url => /identitytoolkit\.googleapis\.com\/v1\/accounts:lookup/.test(String(url));
  const testFetch = async (url, init = {}) => firebaseLookup(url) ? new Response(JSON.stringify({ users: [{ localId: 'uid-test' }] }), { status: 200 }) : realFetch(url, init);
  globalThis.fetch = testFetch;
  const post = (env, body, token = 'test-token') => worker.fetch(new Request('https://x.test/analyze', { method: 'POST', headers: token ? { Authorization: `Bearer ${token}` } : {}, body: typeof body === 'string' ? body : JSON.stringify(body) }), env);
  const cand = { name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 108000, verified: false };
  await test('GET = tes koneksi, JSON valid', async () => { const r = await worker.fetch(new Request('https://x.test/'), { AI: {} }); const j = await r.json(); assert.equal(j.ok, true); assert.equal(j.aiBinding, true); });
  await test('isi permintaan rusak -> JSON 400 (bukan teks/HTML)', async () => { const r = await post({ AI: {} }, '{bukan json'); assert.equal(r.status, 400); assert.equal((await r.json()).ok, false); });
  await test('tanpa binding AI -> JSON 500 dengan petunjuk', async () => { const r = await post({}, { imageData: [IMG] }); assert.equal(r.status, 500); assert.match((await r.json()).error, /binding/i); });
  await test('model membalas sampah -> kandidat OCR dipakai, tetap JSON valid', async () => {
    const r = await post({ AI: { run: async () => ({ response: '{"items": [ {"name": "rusak' }) } }, { imageData: [IMG], imageCandidates: [[cand]] });
    const j = await r.json(); assert.equal(r.status, 200); assert.equal(j.items.length, 1); assert.equal(j.items[0].buy_price, 108000); assert.ok(j.warnings.length);
  });
  await test('model melempar error -> tidak menggagalkan semua, kandidat OCR dipakai', async () => {
    const r = await post({ AI: { run: async () => { throw new Error('AiError: boom'); } } }, { imageData: [IMG], imageCandidates: [[cand]] });
    const j = await r.json(); assert.equal(j.ok, true); assert.equal(j.items.length, 1); assert.match(j.warnings.join(' '), /boom/);
  });
  await test('lisensi Llama belum disetujui (5016) -> Worker menyetujui sendiri lalu mengulang', async () => {
    const calls = []; let agreed = false;
    const AI = { run: async (m, input) => { calls.push(input.prompt || 'run'); if (input.prompt === 'agree') { agreed = true; return {}; } if (!agreed) throw new Error('5016: Prior to using this model, you must agree'); return { response: '1|1|110000' }; } };
    const r = await post({ AI }, { imageData: [IMG], imageCandidates: [[cand]] }); const j = await r.json();
    assert.deepEqual(calls.slice(0, 3), ['run', 'agree', 'run']); assert.equal(j.items[0].buy_price, 110000);
  });
  await test('error tak terduga -> tetap JSON 500', async () => { const r = await worker.fetch(new Request('https://x.test/', { method: 'POST', headers: { Authorization: 'Bearer test-token' }, body: '{}' }), { get AI() { throw new Error('meledak'); } }); assert.equal(r.status, 500); const j = await r.json(); assert.equal(j.ok, false); assert.match(j.error, /meledak/); });

  // ---------- 2b. Worker v7: Gemini (fetch Google ditiru; pembacaan nyata tidak bisa diuji di sini, lihat README) ----------
  console.log('Worker Gemini');
  const GEN = /\/models\/([^:/?]+):generateContent/;
  const MODELS = { models: [
    { name: 'models/gemini-embedding-001', supportedGenerationMethods: ['embedContent'] },
    { name: 'models/gemini-nano-banana-3', supportedGenerationMethods: ['generateContent'] },
    { name: 'models/gemini-4-hydrogen', supportedGenerationMethods: ['generateContent'] },
    { name: 'models/gemini-3.5-flash-lite', supportedGenerationMethods: ['generateContent'] },
    { name: 'models/gemini-3.9-flash-preview', supportedGenerationMethods: ['generateContent'] },
    { name: 'models/gemini-3.8-flash', supportedGenerationMethods: ['generateContent'] }] };
  const jres = (obj, status = 200) => new Response(JSON.stringify(obj), { status, headers: { 'Content-Type': 'application/json' } });
  const gemText = (text, extra = {}) => ({ candidates: [{ content: { parts: [{ text }] }, finishReason: 'STOP', ...extra }] });
  // handler(model, body, n) -> Response | undefined (undefined = balasan sukses dari teks default)
  const withGemini = async (handler, fn) => {
    const calls = []; globalThis.fetch = async (url, init = {}) => {
      url = String(url); const hdr = init.headers || {};
      if (firebaseLookup(url)) return jres({ users: [{ localId: 'uid-test' }] });
      if (/\/models\?/.test(url)) { calls.push({ list: true, url, hdr }); return jres(MODELS); }
      const m = GEN.exec(url); const body = JSON.parse(init.body); calls.push({ model: m[1], body, hdr, url });
      return handler(m[1], body, calls.filter(c => c.model).length);
    };
    try { return await fn(calls); } finally { globalThis.fetch = testFetch; }
  };
  const KEY = { GEMINI_API_KEY: 'k-test', RETRY_DELAY_MS: 0 };
  const postImg = (env, extra = {}) => post(env, { imageData: [IMG], ...extra });
  const fxt = n => fs.readFileSync(path.join(__dirname, 'fixtures', n), 'utf8');
  const viaWorker = async (names) => { const photos = []; for (const n of names) { const j = await withGemini(() => jres(gemText(fxt(n))), async () => (await postImg(KEY)).json()); photos.push(j.photos[0]); } return photos; };

  await test('GET: kunci diuji lewat daftar model; urutan Flash > Flash-Lite > lainnya, model gambar/embedding dibuang', async () => {
    await withGemini(() => null, async (calls) => {
      const j = await (await worker.fetch(new Request('https://x.test/', { headers: { Authorization: 'Bearer test-token' } }), KEY)).json();
      assert.equal(j.ready, true); assert.equal(j.gemini.configured, true); assert.equal(j.gemini.error, undefined);
      assert.deepEqual(j.gemini.models, ['gemini-3.8-flash', 'gemini-3.9-flash-preview', 'gemini-3.5-flash-lite', 'gemini-4-hydrogen']);
      assert.equal(calls[0].hdr['x-goog-api-key'], 'k-test');
    });
  });
  await test('POST: bentuk permintaan ke Gemini (kunci di header, gambar sebelum teks, suhu 0, resolusi tinggi) dan hasil terparse', async () => {
    await withGemini(() => jres(gemText(fxt('ai-C.txt'))), async (calls) => {
      const j = await (await postImg(KEY)).json(); const g = calls.find(c => c.model);
      assert.equal(g.model, 'gemini-3.8-flash'); assert.equal(g.hdr['x-goog-api-key'], 'k-test'); assert.match(g.url, /^https:\/\/generativelanguage\.googleapis\.com\/v1beta\//);
      const parts = g.body.contents[0].parts; assert.equal(parts[0].inline_data.mime_type, 'image/jpeg'); assert.equal(parts[0].inline_data.data, 'AAAA'); assert.ok(parts[1].text.includes('ROW|'));
      assert.equal(g.body.generationConfig.temperature, 0); assert.equal(g.body.generationConfig.mediaResolution, 'MEDIA_RESOLUTION_HIGH');
      const ph = j.photos[0]; assert.equal(ph.source, 'gemini'); assert.equal(ph.items.length, 15); assert.equal(ph.printedTotal, 1404000); assert.equal(ph.printedQty, 19);
      const flex = ph.items[13]; assert.equal(flex.qty, 3); assert.equal(flex.line_total, 12000); assert.equal(flex.buy_price, 4000); assert.equal(flex.price_kind, 'line');
    });
  });
  await test('nama lebih panjang dari batas lama 400 huruf (Worker v6 memotongnya) kini utuh', async () => {
    const [p] = await viaWorker(['ai-A2.txt']); const long = p.items.find(i => /BENCO V91/.test(i.name));
    const expect = fxt('ai-A2.txt').split('\n').find(l => /BENCO V91/.test(l)).replace(/\r$/, '').split('|').slice(5).join('|');
    assert.ok(expect.length > 400, 'panjang fixture ' + expect.length); assert.equal(long.name, expect);
  });
  await test('model tidak ada (404) -> otomatis memakai model berikutnya', async () => {
    await withGemini((model) => model === 'gemini-3.8-flash' ? jres({ error: { code: 404, message: 'model not found' } }, 404) : jres(gemText(fxt('ai-C.txt'))), async (calls) => {
      const j = await (await postImg(KEY)).json(); assert.equal(j.ok, true); assert.equal(j.photos[0].model, 'gemini-3.9-flash-preview'); assert.equal(calls.filter(c => c.model).length, 2);
    });
  });
  await test('kunci salah (400 API key not valid) -> berhenti segera, pesan jelas, tidak mencoba model lain', async () => {
    await withGemini(() => jres({ error: { code: 400, message: 'API key not valid. Please pass a valid API key.', status: 'INVALID_ARGUMENT' } }, 400), async (calls) => {
      const r = await postImg(KEY); const j = await r.json(); assert.equal(r.status, 502); assert.equal(j.ok, false); assert.match(j.error, /Kunci Gemini/); assert.equal(calls.filter(c => c.model).length, 1);
    });
  });
  await test('kuota habis (429) di semua model, tanpa cadangan -> JSON 502 yang menjelaskan; dengan Workers AI -> beralih ke cadangan', async () => {
    await withGemini(() => jres({ error: { code: 429, message: 'quota exceeded' } }, 429), async (calls) => {
      const r = await postImg(KEY); const j = await r.json(); assert.equal(r.status, 502); assert.match(j.error, /Kuota gratis/); assert.equal(calls.filter(c => c.model).length, 4);
      const AI = { run: async () => ({ response: '1|1|110000' }) };
      const r2 = await postImg({ ...KEY, AI }, { imageCandidates: [[cand]] }); const j2 = await r2.json();
      assert.equal(j2.ok, true); assert.equal(j2.photos[0].source, 'workers-ai'); assert.match(j2.warnings.join(' '), /cadangan Workers AI/); assert.equal(j2.items[0].buy_price, 110000);
    });
  });
  await test('model menolak mediaResolution (400) -> diulang tanpa parameter itu', async () => {
    await withGemini((m, body) => body.generationConfig.mediaResolution ? jres({ error: { code: 400, message: 'Unknown name "mediaResolution"' } }, 400) : jres(gemText(fxt('ai-C.txt'))), async (calls) => {
      const j = await (await postImg(KEY)).json(); assert.equal(j.ok, true); const g = calls.filter(c => c.model); assert.equal(g.length, 2); assert.equal(g[1].body.generationConfig.mediaResolution, undefined); assert.equal(g[1].model, g[0].model);
    });
  });
  await test('server sibuk (503) sekali -> diulang pada model yang sama', async () => {
    await withGemini((m, b, n) => n === 1 ? jres({ error: { code: 503, message: 'overloaded' } }, 503) : jres(gemText(fxt('ai-C.txt'))), async (calls) => {
      const j = await (await postImg(KEY)).json(); assert.equal(j.ok, true); const g = calls.filter(c => c.model); assert.equal(g.length, 2); assert.equal(g[0].model, g[1].model);
    });
  });
  await test('baris rusak/terpotong dibuang dan dilaporkan; blok "thought" dan pagar markdown diabaikan', async () => {
    const text = '```\nROW|1|1|105000|105000|LCD+TS VIVO Y02/Y02A/Y02T BLACK ORI SUPER/31596\nROW|2|1|105000|\nROW|3|1|0|105000|LCD\n- ROW|4|1|0|99000|BATERAI OPPO RENO 4F/BLP 779\nTOTAL|Rp 309.000\n```';
    await withGemini(() => jres({ candidates: [{ content: { parts: [{ text: 'saya berpikir...', thought: true }, { text }] }, finishReason: 'MAX_TOKENS' }] }), async () => {
      const j = await (await postImg(KEY)).json(); assert.equal(j.photos[0].items.length, 2); assert.equal(j.photos[0].printedTotal, 309000);
      assert.match(j.warnings.join(' '), /2 baris balasan AI rusak/); assert.match(j.warnings.join(' '), /terpotong/);
    });
  });
  await test('balasan bukan format (prosa) -> mencoba model lain, lalu gagal dengan JSON 502 (bukan menebak)', async () => {
    await withGemini(() => jres(gemText('Maaf, saya tidak bisa membaca gambar ini.')), async (calls) => {
      const r = await postImg(KEY); const j = await r.json(); assert.equal(r.status, 502); assert.match(j.error, /format yang tidak dikenali/); assert.equal(calls.filter(c => c.model).length, 4);
    });
  });
  await test('foto tanpa barang ("NONE") = sukses dengan 0 baris, bukan error', async () => {
    await withGemini(() => jres(gemText('NONE')), async () => { const j = await (await postImg(KEY)).json(); assert.equal(j.ok, true); assert.equal(j.totalItems, 0); });
  });
  await test('Firebase ID token wajib untuk permintaan AI', async () => {
    await withGemini(() => jres(gemText(fxt('ai-C.txt'))), async () => {
      const r1 = await post(KEY, { imageData: [IMG] }, ''); assert.equal(r1.status, 401); assert.equal((await r1.json()).ok, false);
      const good = await postImg(KEY); assert.equal((await good.json()).ok, true);
    });
  });
  await test('tanpa kunci Gemini dan tanpa binding AI -> petunjuk menyebut GEMINI_API_KEY', async () => { const r = await post({}, { imageData: [IMG] }); assert.match((await r.json()).error, /GEMINI_API_KEY/); });

  // ---------- 2c. analisis hasil AI (Worker -> modul klien) ----------
  // ---------- 2c. Worker v8: verifikasi tipe HP (Gemini + Google Search; fetch Google ditiru) ----------
  console.log('Worker verifikasi tipe HP (v8)');
  const U = [{ n: 1, brands: 'Oppo, Realme', text: 'A60' }, { n: 2, brands: 'Vivo', text: 'Y2O' }, { n: 3, brands: 'Infinix', text: 'X6525' }];
  const postVerify = (env, units = U, extra = {}) => post(env, { action: 'verify', units, ...extra });
  const vText = '1|YA\n2|TIDAK|Y20\n3|RAGU';
  await test('verify: permintaan ke Gemini memasang Google Search, memuat daftar "nomor|merek|tipe", hasil terparse dan grounded dilaporkan', async () => {
    await withGemini(() => jres(gemText(vText, { groundingMetadata: { webSearchQueries: ['oppo a60'] } })), async (calls) => {
      const r = await postVerify(KEY); const j = await r.json(); const g = calls.find(c => c.model);
      assert.equal(r.status, 200); assert.equal(j.ok, true); assert.equal(j.version, '11'); assert.equal(j.grounded, true); assert.equal(j.model, 'gemini-3.8-flash');
      assert.deepEqual(g.body.tools, [{ googleSearch: {} }]); assert.equal(g.body.generationConfig.temperature, 1); assert.equal(g.body.contents[0].parts.length, 1);
      const prompt = g.body.contents[0].parts[0].text; assert.ok(prompt.includes('1|Oppo, Realme|A60') && prompt.includes('2|Vivo|Y2O'), prompt);
      assert.deepEqual(j.results, [{ n: 1, verdict: 'ok', fix: '' }, { n: 2, verdict: 'no', fix: 'Y20' }, { n: 3, verdict: 'unsure', fix: '' }]);
    });
  });
  await test('verify: tanpa metadata pencarian -> grounded=false (tidak mengaku sudah mencari)', async () => {
    await withGemini(() => jres(gemText(vText)), async () => { const j = await (await postVerify(KEY)).json(); assert.equal(j.ok, true); assert.equal(j.grounded, false); });
  });
  await test('verify: alat pencarian ditolak (400) -> diulang tanpa alat, tetap berhasil, grounded=false', async () => {
    await withGemini((m, body) => body.tools ? jres({ error: { code: 400, message: 'google_search not supported' } }, 400) : jres(gemText(vText)), async (calls) => {
      const j = await (await postVerify(KEY)).json(); const g = calls.filter(c => c.model);
      assert.equal(j.ok, true); assert.equal(j.grounded, false); assert.equal(g.length, 2); assert.ok(g[0].body.tools); assert.equal(g[1].body.tools, undefined); assert.equal(g[1].body.generationConfig.temperature, 0);
    });
  });
  await test('verify: kuota pencarian habis (429) -> diulang tanpa alat pada model yang sama', async () => {
    await withGemini((m, body) => body.tools ? jres({ error: { code: 429, message: 'quota' } }, 429) : jres(gemText(vText)), async (calls) => {
      const j = await (await postVerify(KEY)).json(); assert.equal(j.ok, true); assert.equal(j.grounded, false); assert.equal(new Set(calls.filter(c => c.model).map(c => c.model)).size, 1);
    });
  });
  await test('verify: baris sampah dan nomor di luar daftar dibuang; dua jawaban bertentangan untuk satu nomor menjadi "ragu", bukan ditebak', async () => {
    await withGemini(() => jres(gemText('```\n1|YA\nsemoga membantu!\n9|YA\n2|TIDAK|-\n1|TIDAK|A61\n```')), async () => {
      const j = await (await postVerify(KEY)).json(); assert.equal(j.ok, true); assert.equal(j.dropped, 3);
      assert.deepEqual(j.results.map(x => [x.n, x.verdict, x.fix]).sort(), [[1, 'unsure', ''], [2, 'no', '']].sort());
    });
  });
  await test('verify: balasan bukan format -> mencoba model lain lalu JSON 502 (bukan menebak)', async () => {
    await withGemini(() => jres(gemText('Semua tipe itu ada kok.')), async (calls) => {
      const r = await postVerify(KEY); const j = await r.json(); assert.equal(r.status, 502); assert.equal(j.ok, false); assert.match(j.error, /format/); assert.ok(calls.filter(c => c.model).length >= 2);
    });
  });
  await test('verify: kunci Gemini salah -> berhenti segera dengan pesan jelas', async () => {
    await withGemini(() => jres({ error: { code: 400, message: 'API key not valid. Please pass a valid API key.', status: 'INVALID_ARGUMENT' } }, 400), async (calls) => {
      const r = await postVerify(KEY); const j = await r.json(); assert.equal(r.status, 502); assert.match(j.error, /GEMINI_API_KEY/); assert.equal(calls.filter(c => c.model).length, 1);
    });
  });
  await test('verify: masukan tidak valid -> JSON 400; tanpa kunci Gemini -> JSON 503', async () => {
    let r = await postVerify(KEY, []); assert.equal(r.status, 400); assert.equal((await r.json()).ok, false);
    r = await postVerify(KEY, Array.from({ length: 81 }, (_, i) => ({ n: i + 1, brands: 'Oppo', text: 'A' + (i + 10) }))); assert.equal(r.status, 400);
    r = await postVerify(KEY, [{ n: 1, text: '' }, { n: 'x', text: 'A60' }, null]); assert.equal(r.status, 400);
    r = await postVerify({ AI: {} }); assert.equal(r.status, 503); assert.match((await r.json()).error, /GEMINI_API_KEY/);
  });
  await test('verify: karakter "|" dan baris baru pada teks tipe dibersihkan agar tidak merusak format; teks dipotong 40 huruf', async () => {
    await withGemini(() => jres(gemText('1|YA')), async (calls) => {
      await postVerify(KEY, [{ n: 1, brands: 'Oppo|\nX', text: 'A60|\n' + 'Z'.repeat(80) }]); const p = calls.find(c => c.model).body.contents[0].parts[0].text;
      const line = p.split('DAFTAR:\n')[1]; assert.ok(!/\n./.test(line), line); assert.equal(line.split('|').length, 3); assert.ok(line.split('|')[2].length <= 40);
    });
  });
  await test('GET menyebut fitur verify; pembacaan foto (v7) tidak terganggu', async () => {
    await withGemini(() => null, async () => { const j = await (await worker.fetch(new Request('https://x.test/analyze', { headers: { Authorization: 'Bearer test-token' } }), KEY)).json(); assert.equal(j.version, '11'); assert.deepEqual(j.features, ['read', 'verify']); });
    await withGemini(() => jres(gemText(fxt('ai-C.txt'))), async (calls) => { const j = await (await postImg(KEY)).json(); assert.equal(j.photos[0].items.length, 15); assert.equal(calls.filter(c => c.model).length, 1); assert.equal(calls.find(c => c.model).body.tools, undefined); });
  });

  console.log('Analisis hasil AI');
  const lastLine = r => r.summary;
  await test('nota 2 (tabel, 2 foto): 16 baris, qty 17, total Rp 1.940.000 cocok; "LCD + TS" dan "LCD TS" diseragamkan', async () => {
    const r = ctx.AI(await viaWorker(['ai-A1.txt', 'ai-A2.txt']), []);
    assert.equal(r.items.length, 16); assert.equal(qtyOf(r), 17); assert.equal(ctx.sum(r.items), 1940000); assert.match(lastLine(r), /total cocok Rp 1\.940\.000 ✓/);
    assert.ok(r.items.every(i => /^LCD\+TS /.test(i.name)), 'awalan tidak seragam'); assert.ok(r.items[0].name.endsWith('/42949')); assert.ok(r.items[9].name.startsWith('LCD+TS INFINIX X6525'));
    assert.equal(r.items.filter(i => /terpotong/.test(i.flag)).length, 0); assert.equal(r.items[12].qty, 2); assert.equal(r.items[12].buy_price, 103000);
  });
  await test('nota 1 (format daftar, hanya subtotal): 15 baris, qty 19, total Rp 1.404.000, periksa tiap baris', async () => {
    const r = ctx.AI(await viaWorker(['ai-C.txt']), []);
    assert.equal(r.items.length, 15); assert.equal(qtyOf(r), 19); assert.equal(ctx.sum(r.items), 1404000); assert.match(r.summary, /total cocok Rp 1\.404\.000 ✓/); assert.match(r.summary, /total kuantitas sesuai; periksa tiap baris/);
    const flex = r.items.filter(i => /^FLEX/.test(i.name)); assert.equal(flex.length, 2); flex.forEach(i => { assert.equal(i.qty, 3); assert.equal(i.buy_price, 4000); assert.equal(i.line_total, 12000); });
  });
  await test('nota 3 (tabel, foto 1 tanpa Total, foto 2 dengan Total): total Rp 1.923.000 dihitung per nota', async () => {
    const [a1, a2] = await viaWorker(['ai-A1.txt', 'ai-A2.txt']);
    const rows = [...a1.items, ...a2.items].map(x => ({ ...x })); rows[2] = { ...rows[2], name: 'LCD TS REALME C53/C51S/NOTE 50/N53 BLACK MEETOO', buy_price: 106000, line_total: 106000 }; rows[0].name = rows[0].name.replace('42949', '42349');
    const r = ctx.AI([{ items: rows.slice(0, 7), printedTotal: 0 }, { items: rows.slice(7), printedTotal: 1923000, printedQty: 0 }], []);
    assert.equal(r.items.length, 16); assert.equal(ctx.sum(r.items), 1923000); assert.match(r.summary, /total cocok Rp 1\.923\.000 ✓/);
  });
  await test('tiga nota sekaligus (5 foto): tiap nota diperiksa sendiri dan semuanya cocok', async () => {
    const ph = await viaWorker(['ai-A1.txt', 'ai-A2.txt', 'ai-C.txt']); const r = ctx.AI(ph, []);
    assert.equal(r.items.length, 31); assert.equal((r.summary.match(/total cocok/g) || []).length, 2); assert.ok(!/PERIKSA: total/.test(r.summary), r.summary);
  });
  await test('total tidak cocok dilaporkan (selisih), bukan disembunyikan', async () => {
    const ph = await viaWorker(['ai-C.txt']); ph[0].items[0] = { ...ph[0].items[0], line_total: 125000, buy_price: 125000 };
    const r = ctx.AI(ph, []); assert.match(r.summary, /PERIKSA: total nota Rp 1\.404\.000, hasil baca Rp 1\.409\.000, selisih Rp 5\.000/);
  });
  await test('nama yang tampak terpotong (tanpa mutu di akhir) ditandai kuning', () => {
    const r = ctx.AI([{ printedTotal: 108000, items: [{ name: 'LCD+TS OPPO UNIV A15/A15S/A16K/A16E/A35 2021/REALME C11/C12', qty: 1, buy_price: 108000, line_total: 108000, price_kind: 'table' }] }], []);
    assert.match(r.items[0].flag, /terpotong/);
  });
  await test('nota yang sama terpilih dua kali ditandai ganda', async () => {
    const ph = await viaWorker(['ai-A1.txt', 'ai-A2.txt']); const r = ctx.AI([...ph, ...ph.map(p => ({ ...p }))], []); assert.match(r.summary, /sama dengan baris lain/);
  });
  await test('hasil Worker lama (tanpa photos/price_kind) tetap bisa dianalisis', () => {
    const r = ctx.AI([{ items: [{ name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 108000 }] }], []); assert.equal(r.items.length, 1); assert.equal(r.items[0].buy_price, 108000);
  });
  await test('cleanAiName: buang nomor urut, "x1", "Rp ...", spasi ganda; mutu & kode pemasok utuh', () => {
    assert.equal(ctx.clean('12. LCD + TS  VIVO Y02/Y02A BLACK ORI SUPER/31596 x1 Rp 105.000'), 'LCD+TS VIVO Y02/Y02A BLACK ORI SUPER/31596');
    assert.equal(ctx.clean('LCD TS REALME C53 BLACK MEETOO'), 'LCD+TS REALME C53 BLACK MEETOO'); assert.equal(ctx.clean(null), '');
  });

  // ---------- 2d. penajaman foto (06c, fungsi murni; pembungkus kanvas hanya jalan di peramban) ----------
  console.log('Penajaman foto');
  const ie = { console, Float32Array, Uint32Array, Uint8Array, Uint8ClampedArray, Math }; vm.createContext(ie);
  vm.runInContext(js('06c-image-enhance.js').split('// ---------- pembungkus peramban')[0] + '\nthis.E={edgeSharpness,classifyBlur,stretchContrast,unsharpMask,enhanceRgba,enhanceScale,boxBlur,lumOf};', ie);
  const E = ie.E, IW = 300, IH = 160;
  const textImg = (fg, bg) => { const d = new Uint8ClampedArray(IW * IH * 4); for (let y = 0; y < IH; y++) for (let x = 0; x < IW; x++) { const v = ((x >> 1) + (y >> 3)) % 3 === 0 && y % 8 < 5 ? fg : bg, p = (y * IW + x) * 4; d[p] = d[p + 1] = d[p + 2] = v; d[p + 3] = 255; } return d; };
  const blurImg = (d, r) => { const l = E.boxBlur(E.lumOf(d, IW, IH), IW, IH, r, 2), o = new Uint8ClampedArray(d); for (let i = 0; i < l.length; i++) o[i * 4] = o[i * 4 + 1] = o[i * 4 + 2] = l[i]; return o; };
  await test('ketajaman: teks tajam > kabur ringan > kabur sedang; kelas tajam / agak lembut / buram', () => {
    const s0 = E.edgeSharpness(textImg(0, 255), IW, IH), s1 = E.edgeSharpness(blurImg(textImg(0, 255), 1), IW, IH), s2 = E.edgeSharpness(blurImg(textImg(0, 255), 2), IW, IH);
    assert.ok(s0 > s1 && s1 > s2, [s0, s1, s2].join(' > ')); assert.equal(E.classifyBlur(s0), 'sharp'); assert.equal(E.classifyBlur(s1), 'soft'); assert.equal(E.classifyBlur(s2), 'blurry');
  });
  await test('penajaman menaikkan ketajaman tepi foto buram, nilai tetap 0..255, alfa utuh, warna tidak bergeser', () => {
    const w = IW, h = IH, b = blurImg(textImg(0, 255), 2), before = E.edgeSharpness(b, w, h), c = new Uint8ClampedArray(b);
    const info = E.enhanceRgba(c, w, h, 'blurry', 3); const after = E.edgeSharpness(c, w, h);
    assert.ok(after > before * 1.5, `${before} -> ${after}`); assert.equal(info.level, 'blurry');
    for (let p = 0; p < c.length; p += 4) { assert.equal(c[p + 3], 255); assert.ok(c[p] === c[p + 1] && c[p + 1] === c[p + 2], 'abu-abu harus tetap abu-abu'); }
    const col = new Uint8ClampedArray([200, 50, 50, 255, 190, 60, 60, 255, 40, 40, 200, 255, 30, 30, 190, 255]); E.unsharpMask(col, 4, 1, 2, 1, 0); assert.ok(col.every(v => v >= 0 && v <= 255));
  });
  await test('kontras rendah diregangkan penuh; kontras sudah penuh dan gambar rata dilewati tanpa galat', () => {
    const low = textImg(110, 160); assert.equal(E.stretchContrast(low, IW, IH), true); const lum = [...E.lumOf(low, IW, IH)]; assert.ok(Math.min(...lum) <= 2 && Math.max(...lum) >= 253);
    assert.equal(E.stretchContrast(textImg(0, 255), IW, IH), false);
    const flat = new Uint8ClampedArray(IW * IH * 4).fill(200); assert.equal(E.stretchContrast(flat, IW, IH), false); assert.equal(E.edgeSharpness(flat, IW, IH), 0); E.enhanceRgba(flat, IW, IH, 'soft', 2); assert.equal(flat[0], 200);
  });
  await test('skala: foto kecil diperbesar ke ~1800 px (maks 4x), foto sangat besar diperkecil ke 2200 px, lainnya tetap', () => {
    assert.equal(E.enhanceScale(500), 3.6); assert.equal(E.enhanceScale(300), 4); assert.equal(E.enhanceScale(1600), 1); assert.ok(Math.abs(E.enhanceScale(3000) - 2200 / 3000) < 1e-9); assert.equal(E.enhanceScale(0), 1); assert.equal(E.enhanceScale(NaN), 1);
  });
  await test('masukan buruk (null, 1x1, kelas tak dikenal) tidak melempar galat', () => {
    assert.equal(E.edgeSharpness(null, 10, 10), 0); assert.equal(E.edgeSharpness(new Uint8ClampedArray(4), 1, 1), 0); assert.equal(E.edgeSharpness(new Uint8ClampedArray(8), 10, 10), 0);
    const c = textImg(0, 255); assert.equal(E.enhanceRgba(c, IW, IH, 'aneh', 0).level, 'soft');
  });

  // ---------- 2e. verifikasi merek & tipe HP (06d) ----------
  console.log('Verifikasi merek & tipe HP');
  vm.runInContext(js('06d-model-verify.js') + '\nthis.V={fixBrandTypos,extractModelUnits,buildVerifyUnits,applyModelVerdicts,acceptableFix,unitKey,editDistance,scanNameParts,describeVerifyStats};', ctx);
  const V = ctx.V;
  const realNames = ['ai-A1.txt', 'ai-A2.txt', 'ai-C.txt'].flatMap(n => fxt(n).split(/\r?\n/).filter(l => /^ROW\|/.test(l)).map(l => l.split('|').slice(5).join('|')));
  await test('fixtures: ada nama nyata untuk diuji (sanity)', () => { assert.ok(realNames.length >= 30, String(realNames.length)); });
  await test('editDistance: 0 / 1 / lebih', () => { assert.equal(V.editDistance('Y20', 'Y20'), 0); assert.equal(V.editDistance('Y2O', 'Y20'), 1); assert.equal(V.editDistance('AS1', 'A51'), 1); assert.equal(V.editDistance('A3I', 'A5PRO'), 4); assert.equal(V.editDistance('', 'AB'), 2); });
  await test('merek salah-eja yang jelas dibetulkan (OPPQ, VLVO, REALMF, 1NFINIX); kata seri dan merek benar tidak disentuh', () => {
    assert.equal(V.fixBrandTypos('LCD+TS OPPQ A60/C55 BLACK MEETOO').name, 'LCD+TS OPPO A60/C55 BLACK MEETOO');
    assert.equal(V.fixBrandTypos('LCD+TS VLVO Y35/Y21').name, 'LCD+TS VIVO Y35/Y21'); assert.equal(V.fixBrandTypos('LCD+TS OPPO A60/REALMF C11/C12').name, 'LCD+TS OPPO A60/REALME C11/C12');
    assert.equal(V.fixBrandTypos('LCD TS 1NFINIX HOT 12').name, 'LCD TS INFINIX HOT 12');
    ['LCD+TS SPARK 20C/HOT 12 PRO', 'LCD+TS ITEM 5/NOTE 10', 'LCD+TS OPPO A60/VIVO Y35', 'LCD+TS SAM A02S/A04E', 'LCD+TS OPPQ'].forEach(n => assert.equal(V.fixBrandTypos(n).name, n, n));
    assert.deepEqual(V.fixBrandTypos('LCD+TS OPPQ A60').fixes, [{ from: 'OPPQ', to: 'OPPO' }]);
  });
  await test('nama nyata dari fixture: tidak ada merek yang salah "dibetulkan"; nama dapat disusun ulang persis dari bagian-bagiannya', () => {
    realNames.forEach(n => {
      assert.deepEqual(V.fixBrandTypos(n).fixes, [], n); const sc = V.scanNameParts(n); assert.equal(sc.parts.join('/'), n);
      sc.units.forEach(u => assert.equal(u.prefix + u.text + u.suffix, sc.parts[u.k], `${n} :: bagian ${u.k}`));
    });
  });
  await test('unit tipe: kode pemasok, "5G", angka sendirian, dan kode baterai dilewati; "A3 PRO" dan kode pabrik dipertahankan', () => {
    const u = V.extractModelUnits('LCD+TS OPPO A60/C55/REALME 12 5GT/5G/12/A3 PRO/X6525 BLACK MEETOO/42949').map(x => x.text);
    assert.deepEqual(u, ['A60', 'C55', '12 5GT', 'A3 PRO', 'X6525']);
    assert.deepEqual(V.extractModelUnits('BATERAI OPPO RENO 4F/A92S/BLP 779 ORI 120% TSC/BT-62').map(x => x.text), ['RENO 4F', 'A92S']);
    assert.deepEqual(V.extractModelUnits('FLEXIBLE ON OFF OPPO A93 4G/F17 PRO/RENO 4F').map(x => x.text), ['A93 4G', 'F17 PRO', 'RENO 4F']);
  });
  await test('daftar verifikasi: tanpa duplikat, nomor 1..n, merek = semua merek yang tampil di nama (bukan tebakan per tipe), batas jumlah', () => {
    const { list } = V.buildVerifyUnits(['LCD+TS OPPO A60/REALME C55 BLACK MEETOO', 'LCD+TS VIVO Y35/A60 BLACK ORI SUPER']);
    assert.deepEqual(list.map(x => [x.n, x.text]), [[1, 'A60'], [2, 'C55'], [3, 'Y35']]); assert.equal(list[0].brands, 'Oppo, Realme, Vivo'); assert.equal(list[2].brands, 'Vivo');
    assert.equal(V.buildVerifyUnits(['LCD+TS OPPO A1/A2/A3/A4/A5/A6'], 3).list.length, 3); assert.deepEqual(V.buildVerifyUnits(null).list, []);
  });
  const mkV = (map) => { const o = {}; Object.entries(map).forEach(([k, v]) => { o[V.unitKey(k)] = typeof v === 'string' ? { verdict: v, fix: '' } : v; }); return o; };
  await test('hasil verifikasi: "ada" tidak mengubah apa pun; tipe tak ditemukan ditandai kuning dengan nama tipenya; "ragu" tidak ditandai', () => {
    const name = 'LCD+TS VIVO Y35/Y21/QQ99/Y33S BLACK UNIVERSAL ORI SUPER/42550';
    const r = V.applyModelVerdicts([{ name, flag: '' }], mkV({ Y35: 'ok', Y21: 'ok', QQ99: { verdict: 'no', fix: '-' }, Y33S: 'unsure' }));
    const it = r.items[0]; assert.equal(it.name, name); assert.match(it.flag, /tipe HP tidak ditemukan: QQ99/); assert.ok(!/Y33S/.test(it.flag));
    assert.deepEqual([r.stats.checked, r.stats.ok, r.stats.unknown, r.stats.unsure, r.stats.fixed], [4, 2, 1, 1, 0]); assert.equal(it.model_check.unknown[0].text, 'QQ99');
  });
  await test('koreksi otomatis hanya bila usulan beda <= 1 karakter; mutu, kode pemasok, dan tipe lain tetap persis', () => {
    const name = 'LCD+TS VIVO Y35/Y2O/AS1 BLACK UNIVERSAL ORI SUPER/42550';
    const r = V.applyModelVerdicts([{ name, flag: 'bawaan' }], mkV({ Y35: 'ok', Y2O: { verdict: 'no', fix: 'Vivo Y20' }, AS1: { verdict: 'no', fix: 'Galaxy S25 Ultra' } }));
    const it = r.items[0]; assert.equal(it.name, 'LCD+TS VIVO Y35/Y20/AS1 BLACK UNIVERSAL ORI SUPER/42550'); assert.deepEqual(it.model_check.fixed, [{ from: 'Y2O', to: 'Y20' }]);
    assert.match(it.flag, /^bawaan; tipe dikoreksi AI setelah dicek: Y2O→Y20; tipe HP tidak ditemukan: AS1 \(mungkin Galaxy S25 Ultra\)/); assert.equal(r.stats.fixed, 1); assert.equal(r.stats.unknown, 1);
  });
  await test('acceptableFix: merek di depan dibuang, huruf besar mengikuti nama, usulan kosong/"-"/tanpa angka/sama ditolak', () => {
    assert.equal(V.acceptableFix('Y2O', 'Vivo Y20'), 'Y20'); assert.equal(V.acceptableFix('AS1', 'a51'), 'A51'); assert.equal(V.acceptableFix('Y2o', 'Y20'), 'Y20');
    assert.equal(V.acceptableFix('A3I', 'A5 PRO'), ''); assert.equal(V.acceptableFix('Y20', 'Y20'), ''); assert.equal(V.acceptableFix('Y2O', '-'), ''); assert.equal(V.acceptableFix('Y2O', ''), ''); assert.equal(V.acceptableFix('Y2O', 'Y2O PRO MAX'), '');
  });
  await test('tanpa jawaban sama sekali: nama tidak berubah (selain merek salah-eja yang jelas) dan tidak ada tanda palsu', () => {
    const items = realNames.slice(0, 20).map(name => ({ name, flag: '' })); const r = V.applyModelVerdicts(items, {});
    r.items.forEach((it, i) => { assert.equal(it.name, items[i].name); assert.equal(it.flag, ''); }); assert.equal(r.stats.checked, 0); assert.ok(r.stats.noAnswer > 20);
    assert.equal(V.applyModelVerdicts(null, {}).items.length, 0);
    assert.equal(V.applyModelVerdicts([{ name: 'LCD+TS OPPQ A60' }], null).items[0].name, 'LCD+TS OPPO A60');
  });
  await test('semua tipe nama nyata dijawab "ada" -> tidak satu pun nama atau tanda berubah', () => {
    const { list } = V.buildVerifyUnits(realNames); const all = {}; list.forEach(u => all[u.key] = { verdict: 'ok', fix: '' });
    const r = V.applyModelVerdicts(realNames.map(name => ({ name, flag: '' })), all); r.items.forEach((it, i) => { assert.equal(it.name, realNames[i]); assert.equal(it.flag, ''); });
    assert.equal(r.stats.checked, r.stats.ok); assert.ok(list.length > 100, 'jumlah tipe unik: ' + list.length);
  });
  await test('ringkasan status: menyebut jumlah diperiksa/ada/dikoreksi/tidak ditemukan dan jujur bila tanpa pencarian web', () => {
    assert.match(V.describeVerifyStats({ checked: 10, ok: 7, fixed: 1, unknown: 1, unsure: 1, brandFixed: 1 }, true), /10 tipe HP diperiksa, 7 terkonfirmasi ada, 1 dikoreksi otomatis, 1 merek dibetulkan, 1 tidak ditemukan \(baris kuning\), 1 belum pasti/);
    assert.match(V.describeVerifyStats({ checked: 1, ok: 1 }, false), /tanpa pencarian web/);
  });

  // ---------- 3. aplikasi dimuat utuh (semua skrip, urutan index.html, id elemen diperiksa) ----------
  console.log('Pemuatan aplikasi');
  await test('semua skrip termuat tanpa error & setiap $("id") ada di index.html', () => {
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    const ids = new Set([...html.matchAll(/\bid="([^"]+)"/g)].map(m => m[1])); const missing = new Set();
    const el = () => new Proxy(function () {}, { get: (t, k) => k === Symbol.toPrimitive ? () => '' : k === 'classList' ? { add() {}, remove() {}, toggle() {}, contains: () => false } : k === 'style' || k === 'dataset' ? {} : k === 'files' ? [] : k === 'value' || k === 'textContent' || k === 'innerHTML' ? '' : el(), set: () => true, apply: () => el() });
    const doc = { getElementById: id => { if (!ids.has(id)) { missing.add(id); return null; } return el(); }, querySelectorAll: () => [], querySelector: () => el(), createElement: () => el(), addEventListener() {}, body: el(), head: el(), documentElement: el() };
    const store = {}; const g = { console, document: doc, window: {}, addEventListener() {}, localStorage: { getItem: k => store[k] ?? null, setItem: (k, v) => store[k] = String(v), removeItem: k => delete store[k] }, navigator: {}, matchMedia: () => ({ matches: false, addEventListener() {} }), setTimeout, clearTimeout, URL, Image: function () {}, FileReader: function () {}, requestAnimationFrame: f => f(), prompt: () => null, confirm: () => false, alert() {}, fetch: async () => ({}), location: { hash: '' } };
    g.window = g; vm.createContext(g);
    const order = [...html.matchAll(/<script src="(js\/[^"]+)"/g)].map(m => m[1]); assert.ok(order.includes('js/06a-receipt-parser.js') && order.includes('js/06b-ai-receipt.js'));
    const mergedSrc = order.map(f => fs.readFileSync(path.join(root, 'www', f), 'utf8'));
    mergedSrc.forEach((code, i) => { try { vm.runInContext(code, g, { filename: order[i] }); } catch (e) { throw new Error(`${order[i]}: ${e.message}`); } });
    assert.deepEqual([...missing], [], 'id tidak ada di index.html: ' + [...missing].join(', '));
  });

  // ---------- 4. alur tombol AI di aplikasi (DOM, kanvas, dan fetch ke Worker ditiru; perilaku nyata Gemini/kamera tidak bisa diuji di sini) ----------
  console.log('Alur tombol AI');
  const USER_URL = 'https://divine-river-db90.ibnusholeh152.workers.dev/analyze';
  const htmlApp = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
  const idsApp = new Set([...htmlApp.matchAll(/\bid="([^"]+)"/g)].map(m => m[1])), orderApp = [...htmlApp.matchAll(/<script src="(js\/[^"]+)"/g)].map(m => m[1]);
  const buildApp = (seedStore = {}) => {
    const els = {}, store = { ...seedStore }, htmlAttrs = {}, listeners = {};
    const media = { matches: false, listeners: [], addEventListener(name, fn) { if (name === 'change') this.listeners.push(fn); } };
    const htmlRoot = { setAttribute(name, value) { htmlAttrs[name] = String(value); }, getAttribute(name) { return htmlAttrs[name] ?? null; } };
    const any = () => new Proxy(function () {}, { get: (t, k) => k === Symbol.toPrimitive ? () => '' : k === 'classList' ? { add() {}, remove() {}, toggle() {}, contains: () => false } : k === 'style' || k === 'dataset' ? {} : k === 'files' ? [] : k === 'value' || k === 'textContent' || k === 'innerHTML' ? '' : any(), set: () => true, apply: () => any() });
    const mkEl = id => { const classes = new Set(); const classList = { add: (...v) => v.forEach(x => classes.add(x)), remove: (...v) => v.forEach(x => classes.delete(x)), contains: v => classes.has(v), toggle: (v, force) => { const add = force === undefined ? !classes.has(v) : !!force; if (add) classes.add(v); else classes.delete(v); return add; } }; return new Proxy({ id, classList, attrs: {}, textContent: '', innerHTML: '', value: '', disabled: false, onclick: null, onchange: null, click() { return this.onclick && this.onclick(); }, setAttribute(k,v) { this.attrs[k] = String(v); }, removeAttribute(k) { delete this.attrs[k]; }, getAttribute(k) { return this.attrs[k] ?? null; } }, { get: (t, k) => k in t ? t[k] : any(), set: (t, k, v) => { t[k] = v; return true; } }); };
    const pattern = (w, h) => { const d = new Uint8ClampedArray(w * h * 4); for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const v = ((x >> 1) + (y >> 3)) % 3 === 0 && y % 8 < 5 ? 20 : 240, p = (y * w + x) * 4; d[p] = d[p + 1] = d[p + 2] = v; d[p + 3] = 255; } return d; };
    const canvas = () => { const c = { width: 0, height: 0, _put: false, getContext: () => ({ fillRect() {}, drawImage() {}, getImageData: (x, y, w, h) => ({ data: pattern(w, h), width: w, height: h }), putImageData() { c._put = true; } }), toDataURL: () => c._put ? 'data:image/jpeg;base64,ENHANCED' : 'data:image/jpeg;base64,PLAIN' }; return c; };
    const doc = { getElementById: id => idsApp.has(id) ? (els[id] || (els[id] = mkEl(id))) : null, querySelectorAll: () => [], querySelector: () => any(), createElement: tag => tag === 'canvas' ? canvas() : any(), addEventListener() {}, body: any(), head: any(), documentElement: htmlRoot };
    const g = { console, document: doc, window: {}, addEventListener(type, fn) { (listeners[type] ||= []).push(fn); }, localStorage: { getItem: k => store[k] ?? null, setItem: (k, v) => store[k] = String(v), removeItem: k => delete store[k] }, navigator: {}, matchMedia: () => media, setTimeout, clearTimeout,
      URL: { createObjectURL: () => 'blob:x', revokeObjectURL() {} }, requestAnimationFrame: f => f(), prompt: () => { throw new Error('prompt() tidak boleh dipanggil'); }, confirm: () => false, alert() {}, fetch: async () => { throw new TypeError('Failed to fetch'); }, location: { hash: '' } };
    g.Image = class { set src(v) { setTimeout(() => this.onload && this.onload(), 0); } get naturalWidth() { return 500; } get naturalHeight() { return 300; } };
    g.FileReader = class { readAsDataURL() { setTimeout(() => { this.result = 'data:image/jpeg;base64,PLAINSRC'; this.onload && this.onload(); }, 0); } };
    g.window = g; vm.createContext(g);
    orderApp.forEach(f => vm.runInContext(fs.readFileSync(path.join(root, 'www', f), 'utf8'), g, { filename: f }));
    return { g, els, store, media, htmlAttrs, listeners };
  };
  await test('tema migrasi dari pilihan lama ke sistem, pilihan manual disimpan dan Otomatis menghapus override', () => {
    const app = buildApp({ stok_hp_v4_theme: 'dark' });
    assert.equal(app.store.stok_hp_v4_theme, undefined);
    assert.equal(app.store.stok_hp_v4_theme_mode, undefined);
    assert.equal(app.htmlAttrs['data-theme'], 'system'); assert.equal(app.htmlAttrs['data-theme-effective'], 'light');
    app.media.matches = true; app.media.listeners.forEach(fn => fn({ matches: true })); assert.equal(app.htmlAttrs['data-theme-effective'], 'dark');
    app.els.themeDarkBtn.click(); assert.equal(app.store.stok_hp_v4_theme_mode, 'dark');
    app.media.matches = false; app.media.listeners.forEach(fn => fn({ matches: false })); assert.equal(app.htmlAttrs['data-theme-effective'], 'dark');
    app.els.themeSystemBtn.click(); assert.equal(app.store.stok_hp_v4_theme_mode, undefined); assert.equal(app.htmlAttrs['data-theme'], 'system');
    assert.equal(app.htmlAttrs['data-theme-effective'], 'light'); app.media.matches = true; app.media.listeners.forEach(fn => fn({ matches: true })); assert.equal(app.htmlAttrs['data-theme-effective'], 'dark');
    assert.equal(app.els.themeDarkBtn.getAttribute('aria-checked'), 'false');
    assert.equal(app.els.themeSystemBtn.getAttribute('aria-checked'), 'true');
  });
  await test('Kasir menampilkan stok terbaru otomatis setelah inventaris berubah', () => {
    const app = buildApp();
    vm.runInContext("items=[{id:'p1',sku:'SKU-1',name:'Barang Contoh',category:'Aksesoris',qty:5,buy_price:10,sell_price:20}];cart=[{id:'p1',qty:1}];renderAll()", app.g);
    assert.match(app.els.cartPick.innerHTML, /Barang Contoh \(5\)/);
    assert.match(app.els.cartList.innerHTML, /Stok saat ini: <strong>5<\/strong> pcs/);

    vm.runInContext("items[0].qty=2;renderAll()", app.g);
    assert.match(app.els.cartPick.innerHTML, /Barang Contoh \(2\)/);
    assert.match(app.els.cartList.innerHTML, /Stok saat ini: <strong>2<\/strong> pcs/);

    // Perubahan dari tab lain memperbarui state, daftar barang, dan stok pada Kasir tanpa reload.
    const incoming = [{id:'p1',sku:'SKU-1',name:'Barang Contoh',category:'Aksesoris',qty:7,buy_price:10,sell_price:20},{id:'p2',sku:'SKU-2',name:'Barang Baru',category:'Aksesoris',qty:3,buy_price:15,sell_price:30}];
    assert.ok(app.listeners.storage?.length, 'listener storage terpasang');
    app.listeners.storage.forEach(fn => fn({key:'stok_hp_v4_items',newValue:JSON.stringify(incoming)}));
    assert.match(app.els.cartPick.innerHTML, /Barang Contoh \(7\)/);
    assert.match(app.els.cartPick.innerHTML, /Barang Baru \(3\)/);
    assert.match(app.els.cartList.innerHTML, /Stok saat ini: <strong>7<\/strong> pcs/);

    vm.runInContext("items[0].qty=1", app.g);
    vm.runInContext("switchView('viewCart')", app.g);
    assert.match(app.els.cartList.innerHTML, /Stok saat ini: <strong>1<\/strong> pcs/);
  });
  await test('logo toko dapat dibuka, dikembalikan ke bawaan dan tersimpan secara lokal', () => {
    const app = buildApp({ stok_hp_v4_store_logo: 'data:image/png;base64,QUJD' });
    const logoCode = fs.readFileSync(path.join(root, 'www/js/05-export-settings.js'), 'utf8');
    const logoCss = fs.readFileSync(path.join(root, 'www/css/styles.css'), 'utf8');
    const logoHtml = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    assert.match(logoCode, /file\.size > 5 \* 1024 \* 1024/); assert.match(logoCode, /width \* height > 16777216/); assert.match(logoCode, /canvas\.width = 512; canvas\.height = 512/);
    assert.match(logoCss, /\.brand-mark\{[^}]*width:60px;height:60px[^}]*border-radius:50%/);
    assert.match(logoCss, /\.brand-photo\{[^}]*border-radius:50%/);
    assert.match(logoCss, /\.logo-preview-frame\{width:120px;height:120px[^}]*border-radius:50%/);
    assert.match(logoHtml, /ditampilkan bulat seperti foto profil/);
    assert.match(logoHtml, /id="settingsEditLogoBtn"/); assert.doesNotMatch(logoHtml, /id="brandLogoBtn"/);
    app.els.settingsEditLogoBtn.click(); assert.ok(app.els.storeLogoModal.classList.contains('open'));
    app.els.resetStoreLogoBtn.click(); app.els.saveStoreLogoBtn.click();
    assert.equal(app.store.stok_hp_v4_store_logo, undefined);
    assert.equal(app.els.storeLogoModal.classList.contains('open'), false);
  });
  const resp = (obj, status = 200) => ({ ok: status < 400, status, text: async () => JSON.stringify(obj), json: async () => obj });
  const aiRow = (name, qty, unit) => ({ no: 1, name, qty, buy_price: unit, line_total: unit * qty, price_kind: 'table', verified: true });
  const readOk = items => ({ ok: true, photos: [{ index: 0, model: 'gemini-test', printedTotal: items.reduce((s, r) => s + r.line_total, 0), printedQty: items.reduce((s, r) => s + r.qty, 0), items }], warnings: [] });
  const startAi = (app, fetchImpl) => { vm.runInContext("selectedReceiptFiles=[{name:'nota.jpg',size:2000,type:'image/jpeg'}];photoOcrTexts=[];prevItems=[]", app.g); app.g.fetch = async (url, init) => String(url).includes('accounts:signUp') ? resp({ idToken: 'id-test', refreshToken: 'refresh-test', expiresIn: '3600' }) : fetchImpl(url, init); return app.els.runAiBtn.click(); };
  const stateOf = app => ({ status: app.els.ocrStatus.textContent, items: vm.runInContext('prevItems', app.g), btn: app.els.runAiBtn });
  const NAME1 = 'LCD+TS OPPQ A60/C55/Y2O BLACK MEETOO/42949';
  const verifyAnswer = (units, fn) => ({ ok: true, grounded: true, results: units.map(u => fn(u)) });

  console.log('Ambang stok aman/menipis');
  await test('klasifikasi stok memakai batas per barang: habis, menipis, belum aman, aman', () => {
    const app = buildApp();
    vm.runInContext("stockSettings={low:2,safe:5};items=[0,1,2,3,4,5].map((qty,i)=>({id:String(i),qty,min_qty:2,safe_qty:5}))", app.g);
    assert.deepEqual(JSON.parse(vm.runInContext("JSON.stringify(items.map(statusOf))", app.g)), ['OUT','LOW','LOW','WATCH','WATCH','OK']);
    vm.runInContext("items[3].min_qty=3;items[3].safe_qty=7", app.g);
    assert.equal(vm.runInContext("statusOf(items[3])", app.g), 'LOW');
    assert.equal(vm.runInContext("thresholdSafe(items[3])", app.g), 7);
  });
  await test('default ambang tersimpan, aman wajib lebih tinggi, dan opsi bulk memperbarui barang lama', () => {
    const app = buildApp();
    vm.runInContext("stockSettings={low:3,safe:6};items=[{id:'a',qty:4,min_qty:3,safe_qty:6}]", app.g);
    const lowInput=app.g.document.getElementById('defaultLowInput'), safeInput=app.g.document.getElementById('defaultSafeInput'), applyAll=app.g.document.getElementById('applyThresholdsAll');
    lowInput.value = '4'; safeInput.value = '4'; applyAll.checked = true;
    app.els.thresholdForm.onsubmit({ preventDefault() {} });
    assert.deepEqual(JSON.parse(vm.runInContext("JSON.stringify(stockSettings)", app.g)), {low:3,safe:6});
    lowInput.value = '4'; safeInput.value = '7';
    app.els.thresholdForm.onsubmit({ preventDefault() {} });
    assert.deepEqual(JSON.parse(vm.runInContext("JSON.stringify(stockSettings)", app.g)), {low:4,safe:7});
    assert.deepEqual(JSON.parse(vm.runInContext("JSON.stringify([items[0].min_qty,items[0].safe_qty])", app.g)), [4,7]);
    assert.equal(app.store.stok_hp_v4_stock_settings, '{"low":4,"safe":7}');
  });
  await test('ambang per barang tersedia, threshold CSV ikut diekspor dan diterima saat impor', () => {
    assert.match(htmlApp, /id="cMinQty"/); assert.match(htmlApp, /id="cSafeQty"/); assert.match(htmlApp, /id="stockThresholdBtn"/);
    assert.match(js('05-export-settings.js'), /min_qty: low, safe_qty: safe/);
    assert.match(js('08-csv-import.js'), /safe_qty: safe/);
    assert.match(js('05-export-settings.js'), /Menipis ≤/); assert.match(js('05-export-settings.js'), /Aman ≥/);
    assert.match(js('03-inventory.js'), /statusOf\(it\) !== 'OK'/);
  });

  await test('pengaturan AI dihapus: tanpa tombol/prompt, alamat Worker tetap https, sisa pengaturan lama dibersihkan', () => {
    assert.ok(!/aiConfigBtn|aiTestBtn|aiConfigStatus|Pengaturan AI/.test(htmlApp)); assert.ok(!/\bprompt\s*\(/.test(js('07-ai.js'))); assert.ok(!/stokhp_ai_worker_(url|token)'\)\s*\|\|/.test(js('07-ai.js')));
    const app = buildApp({ stokhp_ai_worker_url: 'https://lama.example', stokhp_ai_worker_token: 'x' });
    assert.equal(vm.runInContext('AI_ENDPOINT', app.g), USER_URL); assert.ok(/^https:\/\//.test(USER_URL)); assert.equal(app.store.stokhp_ai_worker_url, undefined); assert.equal(app.store.stokhp_ai_worker_token, undefined);
    assert.ok(orderApp.indexOf('js/06c-image-enhance.js') > -1 && orderApp.indexOf('js/06d-model-verify.js') > -1 && orderApp.indexOf('js/06d-model-verify.js') < orderApp.indexOf('js/07-ai.js'));
  });
  await test('satu tombol: foto diperjelas -> dikirim ke alamat tetap -> dibaca -> tipe diperiksa -> merek dibetulkan, tipe salah dikoreksi, status menjelaskan', async () => {
    const app = buildApp(), calls = [];
    await startAi(app, async (url, init) => {
      const body = JSON.parse(init.body); calls.push({ url, init, body });
      return body.action === 'verify' ? resp(verifyAnswer(body.units, u => u.text === 'Y2O' ? { n: u.n, verdict: 'no', fix: 'Vivo Y20' } : { n: u.n, verdict: 'ok', fix: '' })) : resp(readOk([aiRow(NAME1, 1, 100000)]));
    });
    const s = stateOf(app);
    assert.equal(calls.length, 2); assert.equal(calls[0].url, USER_URL); assert.equal(calls[1].url, USER_URL); assert.ok(calls[0].init.headers.Authorization.startsWith('Bearer '));
    assert.equal(calls[0].body.imageData[0], 'data:image/jpeg;base64,ENHANCED');                         // foto yang dikirim adalah hasil penajaman
    assert.equal(calls[1].body.action, 'verify'); assert.deepEqual(calls[1].body.units.map(u => [u.n, u.text]), [[1, 'A60'], [2, 'C55'], [3, 'Y2O']]);
    assert.equal(s.items.length, 1); assert.equal(s.items[0].name, 'LCD+TS OPPO A60/C55/Y20 BLACK MEETOO/42949'); assert.match(s.items[0].flag, /merek dibetulkan: OPPQ→OPPO/); assert.match(s.items[0].flag, /Y2O→Y20/);
    assert.match(s.status, /3 tipe HP diperiksa, 2 terkonfirmasi ada, 1 dikoreksi otomatis, 1 merek dibetulkan/); assert.match(s.status, /AI selesai membaca 1 foto \(gemini-test\)/);
    assert.equal(s.btn.disabled, false); assert.equal(s.btn.textContent, vm.runInContext('AI_BTN_LABEL', app.g));
  });
  await test('Worker lama (v7) tanpa fitur verify: hasil baca tetap muncul, status menyuruh memperbarui Worker, merek jelas salah tetap dibetulkan', async () => {
    const app = buildApp();
    await startAi(app, async (url, init) => { const b = JSON.parse(init.body); return b.action === 'verify' ? resp({ ok: false, error: 'Jumlah foto harus 1 sampai 10.' }, 400) : resp(readOk([aiRow(NAME1, 1, 100000)])); });
    const s = stateOf(app); assert.equal(s.items.length, 1); assert.equal(s.items[0].name, 'LCD+TS OPPO A60/C55/Y2O BLACK MEETOO/42949'); assert.match(s.status, /versi 11/); assert.ok(!/tipe HP diperiksa/.test(s.status)); assert.equal(s.btn.disabled, false);
  });
  await test('verifikasi gagal (Worker 502) tidak menghapus hasil baca; foto yang sama tidak dikirim ulang', async () => {
    const app = buildApp(); let reads = 0;
    await startAi(app, async (url, init) => { const b = JSON.parse(init.body); if (b.action === 'verify') return resp({ ok: false, error: 'Kuota gratis Gemini sedang habis' }, 502); reads++; return resp(readOk([aiRow(NAME1, 1, 100000)])); });
    const s = stateOf(app); assert.equal(reads, 1); assert.equal(s.items.length, 1); assert.match(s.status, /Pemeriksaan merek\/tipe gagal: Kuota gratis Gemini/);
  });
  await test('internet putus: pesan jelas lalu OCR di perangkat dijalankan otomatis sebagai cadangan', async () => {
    const app = buildApp(); let ocr = 0; app.els.runOcrBtn.onclick = () => { ocr++; };
    await startAi(app, async () => { throw new TypeError('Failed to fetch'); }); assert.match(stateOf(app).status, /OCR di perangkat/); await new Promise(r => setTimeout(r, 450)); assert.equal(ocr, 1); assert.equal(app.els.runAiBtn.disabled, false);
  });
  await test('galat Worker biasa (bukan jaringan) tidak memicu OCR otomatis dan pesannya tampil', async () => {
    const app = buildApp(); let ocr = 0; app.els.runOcrBtn.onclick = () => { ocr++; };
    await startAi(app, async () => resp({ ok: false, error: 'Kunci Gemini (GEMINI_API_KEY) ditolak Google.' }, 502)); await new Promise(r => setTimeout(r, 350)); assert.equal(ocr, 0); assert.match(stateOf(app).status, /GEMINI_API_KEY/);
  });
  await test('hasil kosong dari foto yang dipertajam -> diulang sekali dengan foto asli', async () => {
    const app = buildApp(), sent = [];
    await startAi(app, async (url, init) => { const b = JSON.parse(init.body); if (b.action === 'verify') return resp(verifyAnswer(b.units, u => ({ n: u.n, verdict: 'ok', fix: '' }))); sent.push(b.imageData[0]); return sent.length === 1 ? resp({ ok: true, photos: [{ index: 0, items: [], printedTotal: 0, printedQty: 0 }], warnings: [] }) : resp(readOk([aiRow('LCD+TS OPPO A60/C55 BLACK MEETOO/42949', 1, 100000)])); });
    const s = stateOf(app); assert.deepEqual(sent, ['data:image/jpeg;base64,ENHANCED', 'data:image/jpeg;base64,PLAIN']); assert.equal(s.items.length, 1); assert.match(s.status, /hasil penajaman kosong, dipakai foto asli/);
  });
  await test('klik ganda cepat: hanya satu analisis berjalan', async () => {
    const app = buildApp(); let reads = 0; vm.runInContext("selectedReceiptFiles=[{name:'nota.jpg',size:2000,type:'image/jpeg'}];photoOcrTexts=[];prevItems=[]", app.g);
    app.g.fetch = async (url, init) => { const b = JSON.parse(init.body); if (b.action === 'verify') return resp(verifyAnswer(b.units, u => ({ n: u.n, verdict: 'ok', fix: '' }))); reads++; return resp(readOk([aiRow('LCD+TS OPPO A60 BLACK MEETOO/42949', 1, 100000)])); };
    await Promise.all([app.els.runAiBtn.click(), app.els.runAiBtn.click(), app.els.runAiBtn.click()]); assert.equal(reads, 1);
  });
  await test('tanpa foto dipilih: ditolak dengan toast, tidak memanggil Worker', async () => {
    const app = buildApp(); let n = 0; vm.runInContext('selectedReceiptFiles=[]', app.g); app.g.fetch = async () => { n++; throw new Error('tidak boleh'); }; await app.els.runAiBtn.click(); assert.equal(n, 0); assert.equal(app.els.runAiBtn.disabled, false);
  });
  await test('banyak tipe: dipecah per 60 per permintaan (nomor mulai 1 tiap paket); paket gagal tidak membatalkan paket lain', async () => {
    const app = buildApp(), reqs = []; const names = Array.from({ length: 130 }, (_, i) => `LCD+TS OPPO Q${100 + i} BLACK MEETOO`);
    app.g.fetch = async (url, init) => { if (String(url).includes('accounts:signUp')) return resp({ idToken: 'id-test', refreshToken: 'refresh-test', expiresIn: '3600' }); const b = JSON.parse(init.body); reqs.push(b.units); return reqs.length === 2 ? resp({ ok: false, error: 'sibuk' }, 502) : resp(verifyAnswer(b.units, u => ({ n: u.n, verdict: 'ok', fix: '' }))); };
    const fnVerify = vm.runInContext('verifyReceiptModels', app.g), v = await fnVerify(names.map(name => ({ name, flag: '' })));
    assert.deepEqual(reqs.map(u => u.length), [60, 60, 10]); assert.ok(reqs.every(u => u[0].n === 1)); assert.equal(v.stats.checked, 70); assert.equal(v.stats.noAnswer, 60); assert.match(v.note, /Pemeriksaan merek\/tipe gagal: sibuk/); assert.equal(v.okChunks, 2);
  });
  await test('lebih dari batas 300 tipe: hanya 300 pertama diperiksa dan status jujur soal itu', async () => {
    const app = buildApp(), reqs = []; const names = Array.from({ length: 320 }, (_, i) => `LCD+TS OPPO Q${100 + i} BLACK MEETOO`);
    app.g.fetch = async (url, init) => { if (String(url).includes('accounts:signUp')) return resp({ idToken: 'id-test', refreshToken: 'refresh-test', expiresIn: '3600' }); const b = JSON.parse(init.body); reqs.push(b.units.length); return resp(verifyAnswer(b.units, u => ({ n: u.n, verdict: 'ok', fix: '' }))); };
    const v = await vm.runInContext('verifyReceiptModels', app.g)(names.map(name => ({ name, flag: '' }))); assert.equal(reqs.reduce((a, b) => a + b, 0), 300); assert.match(v.note, /Hanya 300 tipe pertama/);
  });
  await test('APK bridge: export memakai nama pilihan dan template memakai Storage Access Framework', async () => {
    const app = buildApp(), saved = [];
    app.g.Capacitor = { isNativePlatform: () => true, Plugins: { CsvExport: { save: async options => { saved.push(options); return { saved: true }; } } } };
    vm.runInContext(`items=[{id:'x1',sku:'SKU-1',name:'LCD Oppo A57',category:'LCD',phone_brand:'Oppo',part_brand:'ORI',qty:2,buy_price:10000,sell_price:20000,min_qty:1}]; storeName='Toko Demo'`, app.g);
    app.els.openExportBtn.onclick();
    app.els.expFilename.value = 'Stok / Cabang: Barat'; app.els.expFilename.oninput();
    await app.els.downloadCsvBtn.onclick();
    assert.equal(saved[0].filename, 'Stok-Cabang-Barat.csv');
    assert.match(saved[0].content, /\"Nama\"/);
    await app.els.tplBtn.onclick();
    assert.equal(saved[1].filename, 'template-stokhp.csv');
    assert.deepEqual(JSON.parse(JSON.stringify(CSV.parseCsvRows(saved[1].content, ','))), [['SKU','Nama','Kategori','Merek HP','Merek Part','Stok','Menipis ≤','Aman ≥','Modal','Jual']]);
  });

  console.log('Backup & restore JSON');
  const bctx = { console }; vm.createContext(bctx);
  vm.runInContext(js('backup-utils.js') + "\nthis.B={buildBackupPayload,parseBackupText,backupFilename,normalizeBackupItem};", bctx);
  const B = bctx.B, plain = o => JSON.parse(JSON.stringify(o)), DEF = { low: 3, safe: 6 };
  const sample = [{ id: '1', sku: 'LCD-1', name: 'LCD Oppo A57', category: 'LCD', phone_brand: 'Oppo', part_brand: 'ORI Super', brand: 'Oppo', qty: 8, min_qty: 2, safe_qty: 9, buy_price: 135000, sell_price: 220000, notes: 'OG' }];
  await test('backup -> restore round-trip: semua field barang, nama toko, dan ambang global kembali utuh', () => {
    const payload = plain(B.buildBackupPayload('Toko Maju', sample, { low: 4, safe: 10 }, new Date('2026-12-21T03:00:00Z')));
    assert.equal(payload.meta.itemCount, 1); assert.equal(payload.meta.schema, 2);
    const r = B.parseBackupText(JSON.stringify(payload), DEF);
    assert.deepEqual(plain(r.items), sample); assert.equal(r.storeName, 'Toko Maju'); assert.deepEqual(plain(r.stockSettings), { low: 4, safe: 10 }); assert.equal(r.skipped, 0);
  });
  await test('restore menerima format lama (meta+items tanpa stockSettings) dan array polos', () => {
    assert.equal(B.parseBackupText(JSON.stringify({ meta: { storeName: 'Lama', version: '4.0' }, items: sample }), DEF).stockSettings, null);
    assert.equal(B.parseBackupText(JSON.stringify(sample), DEF).items.length, 1);
  });
  await test('restore membersihkan data kotor: qty negatif/teks, id dobel/kosong, ambang tak valid, baris tanpa nama dilewati', () => {
    const dirty = [{ id: 'a', name: ' X ', qty: '5', buy_price: '1000', sell_price: -5 }, { id: 'a', name: 'Y', qty: -3, min_qty: 'abc', safe_qty: 1 }, { name: 'Z', qty: 2.9 }, { id: 'q', qty: 1 }, null, 7];
    const r = B.parseBackupText(JSON.stringify({ items: dirty }), DEF);
    assert.equal(r.items.length, 3); assert.equal(r.skipped, 3);
    assert.equal(new Set(r.items.map(i => i.id)).size, 3);
    assert.equal(r.items[0].name, 'X'); assert.equal(r.items[0].qty, 5); assert.equal(r.items[0].buy_price, 1000); assert.equal(r.items[0].sell_price, 0);
    assert.equal(r.items[1].qty, 0); assert.equal(r.items[1].min_qty, 3); assert.equal(r.items[1].safe_qty, 6);
    assert.equal(r.items[2].qty, 2); assert.ok(r.items[2].sku.startsWith('SKU-'));
  });
  await test('restore menolak file rusak/kosong tanpa menghapus apa pun (melempar error berpesan jelas)', () => {
    for (const bad of ['', 'bukan json', '{"a":1}', '{"items":[]}', '{"items":[{"qty":1},null]}', '"teks"'])
      assert.throws(() => B.parseBackupText(bad, DEF), e => !!e && typeof e.message === "string" && e.message.length > 5, bad);
  });
  await test('nama file backup aman dan berisi tanggal', () => {
    assert.equal(B.backupFilename('Toko / Maju: Jaya!', new Date(2026, 11, 5)), 'backup-toko-maju-jaya-2026-12-05.json');
    assert.equal(B.backupFilename('', new Date(2026, 0, 2)), 'backup-toko-2026-01-02.json');
  });

  console.log('Android');
  await test('tombol pintasan hanya memanggil bridge Android native, tanpa alur browser/PWA', () => {
    const source = js('05-export-settings.js');
    const html = fs.readFileSync(path.join(root, 'www/index.html'), 'utf8');
    assert.match(source, /C\.registerPlugin\('HomeShortcut'\)/);
    assert.match(source, /bridge\.requestPinShortcut\(\)/);
    assert.match(source, /result\.supported && result\.requested/);
    assert.match(source, /result\.alreadyPinned/);
    assert.match(source, /Launcher Android perangkat ini tidak menerima permintaan pin pintasan/);
    assert.doesNotMatch(source, /beforeinstallprompt|Add to Home screen|menu browser|content:\/\//i);
    assert.match(html, /Launcher akan meminta konfirmasi/);
  });
  await test('native HomeShortcut meminta konfirmasi launcher dengan ShortcutManagerCompat dan mengecek dukungan', () => {
    const j = fs.readFileSync(path.join(root, 'android-native/ShortcutPlugin.java'), 'utf8');
    const activity = fs.readFileSync(path.join(root, 'android-native/MainActivity.java'), 'utf8');
    const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
    assert.match(j, /@CapacitorPlugin\(name = "HomeShortcut"\)/);
    assert.match(j, /ShortcutManagerCompat\.isRequestPinShortcutSupported\(activity\)/);
    assert.match(j, /ShortcutManagerCompat\.requestPinShortcut\(activity, shortcut, null\)/);
    assert.match(j, /R\.mipmap\.ic_launcher/);
    assert.match(j, /alreadyPinned/);
    assert.match(j, /call\.resolve\(result\)/);
    assert.match(activity, /registerPlugin\(ShortcutPlugin\.class\)/);
    assert.equal(j, fs.readFileSync(path.join(root, 'android/app/src/main/java/com/stoky/kyy/ShortcutPlugin.java'), 'utf8'));
    assert.equal(activity, fs.readFileSync(path.join(root, 'android/app/src/main/java/com/stoky/kyy/MainActivity.java'), 'utf8'));
    assert.match(workflow, /ShortcutPlugin\.java/);
    assert.match(workflow, /registerPlugin\(ShortcutPlugin\.class\)/);
  });
  await test('MainActivity menandai folder milik aplikasi dengan .nomedia dan tidak menyentuh Pictures publik', () => {
    const j = fs.readFileSync(path.join(root, 'android-native/MainActivity.java'), 'utf8');
    assert.ok(/\.nomedia/.test(j) && /getExternalFilesDir\(Environment\.DIRECTORY_PICTURES\)/.test(j) && /hideAppFilesFromGallery\(\);/.test(j));
    assert.ok(!/getExternalStoragePublicDirectory/.test(j), 'tidak boleh menyentuh folder publik');
    assert.equal(j, fs.readFileSync(path.join(root, 'android/app/src/main/java/com/stoky/kyy/MainActivity.java'), 'utf8'), 'dua salinan MainActivity harus sama');
    assert.equal((j.match(/{/g) || []).length, (j.match(/}/g) || []).length, 'kurung kurawal seimbang');
  });


  // ---------- 9. bug hunt fase 2: regresi tiap perbaikan ----------
  console.log('Regresi bug hunt fase 2');
  const vmIn = (app, code) => vm.runInContext(code, app.g);
  const bugStock = (id, extra) => Object.assign({ id, sku: 'SKU-001', name: 'LCD Oppo A15', category: 'LCD', phone_brand: 'Oppo', brand: 'Oppo', part_brand: '', qty: 1, min_qty: 2, safe_qty: 6, buy_price: 10000, sell_price: 20000, notes: '' }, extra || {});

  await test('BUG-02: impor CSV membatasi stok & harga negatif ke 0, baris wajar tetap utuh', () => {
    const csv = 'SKU,Nama,Kategori,Merek HP,Stok,Modal,Jual\nCSV-1,LCD Oppo A15,LCD,Oppo,-5,-1000,-2000\nCSV-2,LCD Oppo A16,LCD,Oppo,3,1000,2000\n';
    const app = buildApp();
    app.g.FileReader = class { readAsText() { this.result = csv; if (this.onload) this.onload(); } };
    app.els.csvInput.onchange({ target: { files: [{ name: 'stok.csv', size: csv.length, type: 'text/csv' }], value: '' } });
    assert.deepEqual(JSON.parse(vmIn(app, 'JSON.stringify(prevItems.map(p => [p.name, p.qty, p.buy_price, p.sell_price]))')),
      [['LCD Oppo A15', 0, 0, 0], ['LCD Oppo A16', 3, 1000, 2000]]);
  });
  await test('BUG-02: menyimpan hasil baca nota tidak pernah menulis stok/harga negatif ke Stok', () => {
    const app = buildApp();
    vmIn(app, "prevItems=[{sku:'OCR-001',name:'LCD Oppo A15',category:'LCD',brand:'Oppo',phone_brand:'Oppo',part_brand:'',qty:-3,min_qty:2,safe_qty:6,buy_price:-1000,sell_price:-2000}]; importMode='NEW'");
    app.els.commitImportBtn.onclick();
    const rec = JSON.parse(vmIn(app, 'JSON.stringify(items.filter(it => it.name === "LCD Oppo A15").map(it => [it.qty, it.buy_price, it.sell_price]))'));
    assert.deepEqual(rec, [[0, 0, 0]]);
  });
  await test('BUG-03: riwayat rusak (bukan larik) tidak menggagalkan pembukaan aplikasi', () => {
    const app = buildApp({ stok_hp_v4_logs: '{}', stok_hp_v4_recent_q: '{"0":"lcd"}' });
    assert.deepEqual(JSON.parse(vmIn(app, 'JSON.stringify(logs)')), []);
    assert.deepEqual(JSON.parse(vmIn(app, 'JSON.stringify(recentQ)')), []);
    vmIn(app, "recentQ=['lcd']; renderChips(); addLog('uji','EDIT')");
    assert.equal(JSON.parse(vmIn(app, 'JSON.stringify(logs)')).length, 1);
    assert.match(app.els.chipsRow.innerHTML, /lcd/);
  });
  await test('BUG-04: OCR tidak dapat berjalan bersamaan dengan pembacaan AI', async () => {
    const app = buildApp(); let recognize = 0;
    app.g.Capacitor = { isNativePlatform: () => true, Plugins: { MlOcr: { recognize: async () => { recognize++; return { lines: [{ text: 'LCD OPPO A15 1 100000', top: 0, bottom: 12, left: 0 }] }; } } } };
    vmIn(app, "selectedReceiptFiles=[{name:'nota.jpg',size:2000,type:'image/jpeg'}];photoOcrTexts=[];prevItems=[]");
    const calls = []; let release;
    app.g.fetch = (url, init) => { const b = JSON.parse(init.body); calls.push(b); if (calls.length === 1) return new Promise(resolve => { release = resolve; }); return Promise.resolve(resp(verifyAnswer(b.units, u => ({ n: u.n, verdict: 'ok', fix: '' })))); };
    const ai = app.els.runAiBtn.click();
    await new Promise(r => setTimeout(r, 30));
    assert.equal(calls.length, 1, 'AI sudah mengirim foto ke Worker dan menunggu jawaban');
    assert.equal(vmIn(app, 'receiptJobBusy'), true, 'proses nota ditandai sedang berjalan');
    const statusBefore = app.els.ocrStatus.textContent;
    await app.els.runOcrBtn.click();
    await new Promise(r => setTimeout(r, 5));
    assert.equal(recognize, 0, 'OCR tidak boleh mulai saat AI masih bekerja');
    assert.equal(app.els.runOcrBtn.disabled, false, 'klik yang ditolak tidak mengunci tombol OCR');
    assert.equal(app.els.ocrStatus.textContent, statusBefore, 'status tidak ditimpa proses kedua');
    release(resp(readOk([aiRow(NAME1, 1, 100000)])));
    await ai;
    assert.equal(vmIn(app, 'receiptJobBusy'), false, 'kunci dilepas setelah AI selesai');
    assert.equal(app.els.runAiBtn.disabled, false);
  });
  await test('BUG-05: pesan 401 Worker menunjuk cara yang masih ada, bukan menu yang sudah dihapus', async () => {
    const r = await post({ AI: {} }, { imageData: [IMG] }, '');
    assert.equal(r.status, 401);
    const j = await r.json();
    assert.match(j.error, /Sesi autentikasi AI/);
  });
  await test('BUG-06: stok lama bertipe teks ("5") dihitung sebagai angka, bukan dirangkai', () => {
    const seed = JSON.stringify([bugStock('a', { qty: '5' }), bugStock('b', { sku: 'SKU-002', name: 'LCD Oppo A16', qty: '3' })]);
    const app = buildApp({ stok_hp_v4_items: seed });
    assert.equal(app.els.kpiUnitsSub.textContent, '8 pcs total');
    assert.deepEqual(JSON.parse(vmIn(app, 'JSON.stringify(items.map(it => typeof it.qty))')), ['number', 'number']);
    app.listeners.storage.forEach(fn => fn({ key: 'stok_hp_v4_items', newValue: seed }));
    assert.equal(app.els.kpiUnitsSub.textContent, '8 pcs total', 'data dari tab lain juga dinormalkan');
  });
  await test('BUG-07: pencarian menemukan merek part, bukan hanya merek HP', () => {
    const app = buildApp({ stok_hp_v4_items: JSON.stringify([bugStock('a', { part_brand: 'Black Meetoo' }), bugStock('b', { sku: 'SKU-002', name: 'LCD Oppo A16', part_brand: 'ORI Super' })]) });
    vmIn(app, "['qInput','fCat','fBrand','fStatus'].forEach(id => { $(id).value = id === 'qInput' ? '' : 'ALL'; })");
    app.els.qInput.value = 'meetoo';
    assert.deepEqual(JSON.parse(vmIn(app, 'JSON.stringify(getFiltered().map(it => it.id))')), ['a']);
    app.els.qInput.value = 'ori super';
    assert.deepEqual(JSON.parse(vmIn(app, 'JSON.stringify(getFiltered().map(it => it.id))')), ['b']);
  });
  await test('BUG-10: merek pada form barang dirapikan seperti nama, catatan, dan SKU', () => {
    const app = buildApp();
    vmIn(app, "['cId','cSku','cName','cCat','cPhoneBrand','cBrand','cQty','cMinQty','cSafeQty','cBuy','cSell','cNotes'].forEach(id => $(id))");
    app.els.cName.value = ' LCD Oppo A57 '; app.els.cCat.value = 'LCD'; app.els.cPhoneBrand.value = ' Oppo '; app.els.cBrand.value = ' Black Meetoo ';
    app.els.cQty.value = '2'; app.els.cMinQty.value = '2'; app.els.cSafeQty.value = '6'; app.els.cBuy.value = '10000'; app.els.cSell.value = '20000'; app.els.cNotes.value = ' catatan ';
    app.els.crudForm.onsubmit({ preventDefault() {} });
    const rec = JSON.parse(vmIn(app, 'JSON.stringify(items[0])'));
    assert.equal(rec.name, 'LCD Oppo A57'); assert.equal(rec.notes, 'catatan');
    assert.equal(rec.phone_brand, 'Oppo'); assert.equal(rec.brand, 'Oppo'); assert.equal(rec.part_brand, 'Black Meetoo');
  });
  await test('BUG-11: pilihan pemisah kolom punya efek yang terlihat pada keterangan berkas', () => {
    const app = buildApp();
    app.els.expDelim.value = ';'; app.els.expDelim.onchange();
    assert.match(app.els.expFilenameHint.textContent, /Pemisah kolom: titik koma \(;\)/);
    app.els.expDelim.value = ','; app.els.expDelim.onchange();
    assert.match(app.els.expFilenameHint.textContent, /Pemisah kolom: koma \(,\)/);
  });
  await test('BUG-12: field berkutip yang diawali spasi tetap dibaca sebagai satu kolom', () => {
    const rows = JSON.parse(JSON.stringify(CSV.parseCsvRows('SKU;Nama;Kategori\r\nA1; "LCD, Oppo A57";LCD', ';')));
    assert.deepEqual(rows[1], ['A1', 'LCD, Oppo A57', 'LCD']);
    assert.equal(CSV.detectCsvDelimiter('SKU;Nama\r\nA1; "LCD, Oppo A57"'), ';');
  });
  await test('kebersihan repo: worker.js akar dan www/worker/worker.js tidak boleh berbeda isi', () => {
    assert.equal(fs.readFileSync(path.join(root, 'worker.js'), 'utf8'), fs.readFileSync(path.join(root, 'www/worker/worker.js'), 'utf8'));
  });

  // ---------- 10. pengoptimalan: cache render & hemat penulisan localStorage ----------
  console.log('Pengoptimalan render');
  const countWrites = (app) => {
    const counts = {};
    const original = app.g.localStorage.setItem;
    app.g.localStorage.setItem = (k, v) => { counts[k] = (counts[k] || 0) + 1; return original(k, v); };
    return counts;
  };
  await test('OPT-01: render berulang tanpa perubahan data tidak menulis ulang penyimpanan', () => {
    const app = buildApp({ stok_hp_v4_items: JSON.stringify([bugStock('a'), bugStock('b', { sku: 'SKU-002' })]) });
    vmIn(app, 'renderAll()');
    const counts = countWrites(app);
    vmIn(app, 'for (let i = 0; i < 20; i++) renderAll()');
    assert.equal(counts.stok_hp_v4_items || 0, 0, 'items tidak ditulis ulang saat tidak berubah');
    assert.equal(counts.stok_hp_v4_store || 0, 0, 'nama toko tidak ditulis ulang saat tidak berubah');
  });
  await test('OPT-01: perubahan data nyata tetap tersimpan, dan penyimpanan yang dibersihkan ditulis ulang', () => {
    const app = buildApp({ stok_hp_v4_items: JSON.stringify([bugStock('a')]) });
    vmIn(app, 'renderAll()');
    const counts = countWrites(app);
    vmIn(app, 'items.push({ id: "b", sku: "SKU-002", name: "LCD Vivo Y35", category: "LCD", qty: 2, buy_price: 1000, sell_price: 2000 }); renderAll()');
    assert.ok((counts.stok_hp_v4_items || 0) >= 1, 'perubahan data ditulis ke penyimpanan');
    assert.ok(JSON.parse(app.store.stok_hp_v4_items).some(it => it.id === 'b'), 'barang baru benar-benar tersimpan');
    // Data dihapus dari luar (tab lain): cache wajib dianggap basi supaya penulisan berikutnya nyata.
    const after = countWrites(app);
    app.listeners.storage.forEach(fn => fn({ key: 'stok_hp_v4_items', newValue: null }));
    vmIn(app, 'renderAll()');
    assert.ok((after.stok_hp_v4_items || 0) >= 1, 'penyimpanan ditulis ulang setelah data luar terhapus');
    assert.ok(JSON.parse(app.store.stok_hp_v4_items).length > 0, 'penyimpanan tidak dibiarkan kosong');
  });
  await test('OPT-02: cache merek mengikuti nama/catatan barang dan tidak menambah kolom ke data', () => {
    const app = buildApp({ stok_hp_v4_items: JSON.stringify([bugStock('a', { name: 'LCD Oppo A15 BLACK MEETOO', part_brand: '' })]) });
    const brands = () => JSON.parse(vmIn(app, 'JSON.stringify([getItemBrands(items[0]), getPartBrands(items[0])])'));
    assert.deepEqual(brands(), [['Oppo'], ['Black Meetoo']]);
    assert.deepEqual(brands(), [['Oppo'], ['Black Meetoo']], 'panggilan kedua memakai hasil yang sama');
    vmIn(app, "items[0].name = 'LCD Vivo Y35 ORI SUPER'");
    assert.deepEqual(brands(), [['Oppo', 'Vivo'], ['ORI Super']], 'cache ikut berubah setelah nama barang diubah');
    vmIn(app, "items[0].part_brand = 'Black Meetoo'");
    assert.deepEqual(brands(), [['Oppo', 'Vivo'], ['Black Meetoo', 'ORI Super']], 'merek manual digabung tanpa duplikat');
    assert.deepEqual(Object.keys(JSON.parse(app.store.stok_hp_v4_items)[0]).sort(), Object.keys(bugStock('a')).sort(), 'tidak ada kolom tambahan di data barang');
  });
  await test('OPT-03: sorotan pencarian tetap aman untuk kata kunci berkarakter khusus', () => {
    const app = buildApp();
    const mark = (text, q) => vmIn(app, `hl(${JSON.stringify(text)}, ${JSON.stringify(q)})`);
    assert.equal(mark('LCD Oppo A57', 'oppo'), 'LCD <mark class="hl">Oppo</mark> A57');
    assert.equal(mark('Harga (ori) 120%', '(ori)'), 'Harga <mark class="hl">(ori)</mark> 120%');
    assert.equal(mark('LCD+TS 5G', 'lcd+ts'), '<mark class="hl">LCD+TS</mark> 5G');
    assert.equal(mark('LCD <b>Oppo</b>', 'oppo'), 'LCD &lt;b&gt;<mark class="hl">Oppo</mark>&lt;/b&gt;');
    assert.equal(mark('LCD Oppo', '   '), 'LCD Oppo');
  });

  // ---------- 10. bug lapangan v1.6.19: pencarian merek, kode kembar di kasir, pengenalan merek, dan baris dobel antar foto ----------
  console.log('Bug lapangan: pencarian, kasir, merek, dan baris dobel');

  const appItems = rows => `items=${JSON.stringify(rows)};cart=[];['qInput','fCat','fBrand','fStatus'].forEach(id => { $(id).value = id === 'qInput' ? '' : 'ALL'; });renderAll();`;
  const faceRow = (id, sku, name, extra) => Object.assign({ id, sku, name, category: 'LCD', phone_brand: '', brand: '', part_brand: '', qty: 3, min_qty: 2, safe_qty: 6, buy_price: 1000, sell_price: 2000, notes: '' }, extra || {});

  await test('pencarian "samsung" menemukan barang yang mereknya dikenali dari nama, bukan hanya dari kolom merek', () => {
    const app = buildApp();
    vmIn(app, appItems([
      faceRow('k1', 'SKU-001', 'LCD+TS Galaxy A54 5G BLACK MEETOO', { part_brand: 'Black Meetoo' }),
      faceRow('k2', 'SKU-002', 'Fleksibel Vivo Y91', { category: 'Fleksibel', phone_brand: 'Vivo', brand: 'Vivo' })
    ]));
    vmIn(app, "$('qInput').value='samsung';renderInventory();");
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getFiltered().map(it=>it.id))")), ['k1'], 'kata "samsung" harus menemukan Galaxy');
    assert.match(app.els.searchCount.textContent, /1 hasil/);
    assert.match(app.els.searchResults.innerHTML, /Galaxy A54/);
    vmIn(app, "$('qInput').value='';$('fBrand').value='Samsung';renderInventory();");
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getFiltered().map(it=>it.id))")), ['k1'], 'filter merek dan pencarian harus sepakat');
    vmIn(app, "$('fBrand').value='ALL';$('qInput').value='black meetoo';renderInventory();");
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getFiltered().map(it=>it.id))")), ['k1'], 'merek part juga bisa dicari');
  });

  await test('kasir: memindai kode SKU kembar tidak lagi diam-diam mengambil barang pertama', () => {
    const app = buildApp();
    vmIn(app, appItems([
      faceRow('d1', 'SKU-001', 'LCD Oppo A57', { phone_brand: 'Oppo', brand: 'Oppo', qty: 5 }),
      faceRow('d2', 'SKU-001', 'LCD Oppo A74', { phone_brand: 'Oppo', brand: 'Oppo', qty: 2 }),
      faceRow('d3', 'SKU-002', 'Baterai BN59 Redmi Note 10', { category: 'Baterai', phone_brand: 'Xiaomi', brand: 'Xiaomi' })
    ]));
    vmIn(app, "$('scanInput').value='sku-001';");
    app.els.scanAddBtn.click();
    assert.equal(JSON.parse(vmIn(app, 'JSON.stringify(cart)')).length, 0, 'barang kembar tidak boleh langsung masuk keranjang');
    assert.match(app.els.toast.textContent, /2 barang memakai kode sku-001/);
    assert.match(app.els.cartPopover.innerHTML, /data-mode="CART"/, 'daftar pilihan eksplisit ditampilkan');
    assert.match(app.els.cartPopover.innerHTML, /LCD Oppo A57/);
    assert.match(app.els.cartPopover.innerHTML, /LCD Oppo A74/);
    vmIn(app, "$('scanInput').value='SKU-002';");
    app.els.scanAddBtn.click();
    assert.deepEqual(JSON.parse(vmIn(app, 'JSON.stringify(cart.map(c=>c.id))')), ['d3'], 'kode unik tetap langsung masuk');
  });

  await test('pengenalan merek: Legion Duel -> Lenovo, Moto One Fusion & Moto Z3 -> Motorola', () => {
    const app = buildApp();
    const brands = name => JSON.parse(vmIn(app, `JSON.stringify(detectBrands({name:${JSON.stringify(name)},notes:''}, false))`));
    assert.deepEqual(brands('LCD+TS LEGION DUEL 2 DUAL 5G BLACK MEETOO'), ['Lenovo']);
    assert.deepEqual(brands('Baterai MOTO ONE FUSION PLUS ORI SUPER'), ['Motorola']);
    assert.deepEqual(brands('LCD MOTO Z3 PLAY BLACK MEETOO'), ['Motorola']);
    assert.equal(JSON.parse(vmIn(app, 'BRANDS.length')), 16, 'jumlah merek utama tetap 16');
  });

  await test('pengenalan merek tidak salah tebak karena potongan kata: Pocong bukan Xiaomi, Pineapple bukan iPhone', () => {
    const app = buildApp();
    const brands = name => JSON.parse(vmIn(app, `JSON.stringify(detectBrands({name:${JSON.stringify(name)},notes:''}, false))`));
    assert.deepEqual(brands('LCD+TS POCONG RASA ORIGINAL'), [], '"Pocong" tidak boleh dianggap POCO/Xiaomi');
    assert.deepEqual(brands('Baterai PINEAPPLE 12 PRO MAX'), [], '"Pineapple" tidak boleh dianggap Apple/iPhone');
    assert.deepEqual(brands('LCD+TS POCO F5 BLACK MEETOO'), ['Xiaomi'], 'POCO tetap Xiaomi');
    assert.deepEqual(brands('Baterai IPHONE 11 HEALTH 100%'), ['iPhone'], 'iPhone tetap iPhone');
  });

  await test('baris dobel dari foto yang bertumpuk dibuang otomatis sehingga total tidak dobel (Rp 1.953.000, bukan Rp 1.963.000)', () => {
    const a = { name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 1000000, line_total: 1000000, price_kind: 'table' };
    const b = { name: 'BATERAI BN59 REDMI NOTE 10 ORI', qty: 1, buy_price: 943000, line_total: 943000, price_kind: 'table' };
    const c = { name: 'LCD+TS REDMI 10 BLUE MEETOO', qty: 1, buy_price: 10000, line_total: 10000, price_kind: 'table' };
    const r = ctx.AI([{ items: [a, b, c], printedTotal: 0, printedQty: 0 }, { items: [{ ...c }], printedTotal: 1953000, printedQty: 0 }], []);
    assert.equal(r.items.length, 3, 'baris kembar antar foto dibuang');
    assert.equal(ctx.sum(r.items), 1953000, 'total tidak dobel');
    assert.match(r.summary, /total cocok Rp 1\.953\.000 ✓/);
    assert.match(r.summary, /baris dobel dari foto yang bertumpuk dibuang otomatis/);
  });

  await test('baris sama pada dua nota yang berbeda TIDAK dibuang (dedupe hanya antar foto bertumpuk)', () => {
    const row = () => ({ name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 100000, line_total: 100000, price_kind: 'table' });
    const r = ctx.AI([{ items: [row()], printedTotal: 100000, printedQty: 1 }, { items: [row()], printedTotal: 100000, printedQty: 1 }], []);
    assert.equal(r.items.length, 2, 'nota terpisah tidak boleh kehilangan barisnya');
    assert.match(r.summary, /total cocok/g);
  });

  await test('pengaman dedupe: bila jumlah item tercetak justru cocok dengan bacaan mentah, baris tidak dibuang', () => {
    const x = { name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 100000, line_total: 100000, price_kind: 'table' };
    const y = { name: 'FLEX VIVO Y91 BLACK MEETOO', qty: 1, buy_price: 4000, line_total: 4000, price_kind: 'table' };
    const r = ctx.AI([{ items: [x, y], printedTotal: 0, printedQty: 0 }, { items: [{ ...y }], printedTotal: 104000, printedQty: 3 }], []);
    assert.equal(r.items.length, 3, 'baris dikembalikan karena jumlah item nota cocok dengan bacaan mentah');
    assert.match(r.summary, /baris kembar antar foto tidak dibuang karena jumlahnya sudah cocok dengan nota/);
  });

  await test('Worker: dua foto bertumpuk -> baris dobel dibuang di Worker dan peringatannya diteruskan', async () => {
    const t1 = ['ROW|1|1|1000000|1000000|LCD+TS OPPO A15 BLACK MEETOO', 'ROW|2|1|943000|943000|BATERAI BN59 REDMI NOTE 10 ORI', 'ROW|3|1|10000|10000|LCD+TS REDMI 10 BLUE MEETOO'].join('\n');
    const t2 = ['ROW|1|1|10000|10000|LCD+TS REDMI 10 BLUE MEETOO', 'TOTAL|1953000'].join('\n');
    await withGemini((m, body, n) => jres(gemText(n === 1 ? t1 : t2)), async () => {
      const j = await (await post(KEY, { imageData: [IMG, 'data:image/jpeg;base64,BBBB'] })).json();
      assert.equal(j.ok, true);
      assert.equal(j.photos.length, 2);
      assert.equal(j.totalItems, 3, 'baris dobel dibuang di Worker');
      assert.match(j.warnings.join(' '), /1 baris dobel dari foto yang bertumpuk dibuang otomatis/);
      const r = ctx.AI(j.photos, []);
      assert.equal(ctx.sum(r.items), 1953000);
    });
  });

  // ---------- 11. regresi v1.6.20: merek "itel" hilang dari filter dan chip merek dari data ----------
  console.log('Regresi v1.6.20: merek tidak peduli huruf besar/kecil');

  await test('filter merek "itel" menemukan barang yang kolom mereknya ditulis "Itel"/"ITEL", bukan hanya huruf kecil', () => {
    const app = buildApp();
    vmIn(app, appItems([
      faceRow('b1', 'SKU-001', 'LCD A60 OG', { brand: 'Itel' }),
      faceRow('b2', 'SKU-002', 'Baterai Vision 1', { brand: 'itel' }),
      faceRow('b3', 'SKU-003', 'Keypad it2163', { brand: 'ITEL' }),
      faceRow('b4', 'SKU-004', 'LCD Samsung A12', { phone_brand: 'Samsung', brand: 'SAMSUNG' })
    ]));
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getItemBrands(items[0]))")), ['itel'], 'ejaan merek diseragamkan saat dibaca');
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getItemBrands(items[3]))")), ['Samsung']);
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify([brandKey(' ITEL '), canonicalBrand('Itel'), canonicalBrand('Advance'), canonicalBrand('')])")),
      ['itel', 'itel', 'Advance', ''], 'hanya merek yang dikenal yang diseragamkan; merek lain dibiarkan');
    vmIn(app, "$('fBrand').value='itel';renderInventory();");
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getFiltered().map(it=>it.id))")), ['b1', 'b2', 'b3'], 'ketiga barang itel muncul walau ejaannya beda-beda');
    assert.match(app.els.metaCount.textContent, /Menampilkan 3 dari 4 item/);
    vmIn(app, "$('fBrand').value='Itel';renderInventory();");
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getFiltered().map(it=>it.id))")), ['b1', 'b2', 'b3'], 'pilihan lama yang ejaannya beda tetap bekerja');
    vmIn(app, "$('fBrand').value='Samsung';$('qInput').value='samsung';renderInventory();");
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(getFiltered().map(it=>it.id))")), ['b4'], 'pencarian dan filter merek sepakat');
    assert.match(app.els.searchCount.textContent, /1 hasil/);
  });

  await test('daftar chip merek memuat merek yang ada di data tanpa duplikat ejaan, dan tidak kehilangan 16 merek utama', () => {
    const app = buildApp();
    vmIn(app, appItems([
      faceRow('c1', 'SKU-001', 'LCD A60 OG', { brand: 'Itel' }),
      faceRow('c2', 'SKU-002', 'Casing Joy 2', { brand: 'Advance' })
    ]));
    const chips = app.els.brandButtons.innerHTML;
    assert.equal((chips.match(/data-filter-brand="itel"/g) || []).length, 1, 'itel muncul sekali saja walau ejaannya beda');
    assert.ok(!/data-filter-brand="Itel"/.test(chips), 'ejaan ganda tidak ikut jadi chip');
    assert.ok(/data-filter-brand="Advance"/.test(chips), 'merek di luar daftar utama tetap bisa difilter');
    assert.equal(JSON.parse(vmIn(app, 'BRANDS.length')), 16, '16 merek utama tidak berubah');
    assert.deepEqual(JSON.parse(vmIn(app, "JSON.stringify(brandOptions().slice(0, 3))")), ['Oppo', 'Vivo', 'Realme'], 'urutan daftar resmi tetap di depan');
  });

  console.log(`\n${pass} lulus, ${fail} gagal`); process.exit(fail ? 1 : 0);
})();
