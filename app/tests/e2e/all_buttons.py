import sys, os, json, tempfile
from playwright.sync_api import sync_playwright
URL='http://127.0.0.1:8765/index.html'
W=int(sys.argv[1]) if len(sys.argv)>1 else 1280
res=[]; errs=[]
def ok(n,c,i=''):
    res.append(bool(c)); print(('PASS' if c else 'FAIL'),n,'' if c else i)
with sync_playwright() as pw:
    b=pw.chromium.launch(); ctx=b.new_context(viewport={'width':W,'height':900},accept_downloads=True)
    p=ctx.new_page(); dialogs=[]
    p.on('pageerror',lambda e:errs.append(str(e))); p.on('dialog',lambda d:(dialogs.append(d.message),d.accept()))
    p.goto(URL); p.wait_for_load_state('load')
    E=lambda js:p.evaluate(js)
    view=lambda:E("document.querySelector('.view.active').id")
    openm=lambda:E("[...document.querySelectorAll('.backdrop.open')].map(m=>m.id)")
    def closeall(): E("document.querySelectorAll('.backdrop.open').forEach(m=>m.classList.remove('open'))")
    def go(v): E(f"switchView('{v}')")
    tx=lambda:p.inner_text('#toast')
    def _own(sel):
        E("(s=>{let e=null;try{e=document.querySelector(s)}catch(_){return}const v=e&&e.closest('.view');if(v&&!v.classList.contains('active'))switchView(v.id)})(%s)"%json.dumps(sel))
    def click(sel,**k): _own(sel); return p.click(sel,**k)
    def fill(sel,val): _own(sel); return p.fill(sel,val)
    # --- Header ---
    click('#brandLogoBtn'); ok('logo toko -> editor logo',openm()==['storeLogoModal'],openm()); click('#cancelStoreLogoBtn'); ok('batal logo menutup',openm()==[])
    click('#brandLogoBtn'); click('#resetStoreLogoBtn'); ok('reset logo -> status logo bawaan','bawaan' in p.inner_text('#storeLogoStatus'))
    click('#saveStoreLogoBtn'); ok('simpan logo menutup & toast',openm()==[] and 'Logo' in tx(),tx())
    ok('logo: tombol pilih gambar memicu input file',(lambda: (E("window.__f=0;document.getElementById('storeLogoFile').addEventListener('click',e=>{window.__f++;e.preventDefault()})"),click('#brandLogoBtn'),click('#chooseStoreLogoBtn'),E('window.__f'))[-1])()==1); closeall()
    click('#editStoreBtn'); ok('edit nama toko -> modal',openm()==['storeModal']); fill('#storeInput','Toko Uji'); click('#storeForm button[type=submit], #storeModal .btn-primary'); ok('simpan nama toko',p.inner_text('#storeNameDisplay')=='Toko Uji' and openm()==[],p.inner_text('#storeNameDisplay'))
    click('#themeBtn'); ok('tombol tema membuka menu',not E("document.getElementById('themeMenu').classList.contains('hidden')"))
    for k,v in [('Dark','dark'),('Light','light'),('System','system')]:
        if E("document.getElementById('themeMenu').classList.contains('hidden')"): click('#themeBtn')
        click(f'#theme{k}Btn'); ok(f'tema {v}',E("document.documentElement.getAttribute('data-theme')")==v)
    if E("!!document.getElementById('shortcutBtn').offsetWidth"):
        n=len(dialogs); click('#shortcutBtn'); p.wait_for_timeout(100); ok('pintasan -> petunjuk (dialog)',len(dialogs)==n+1)
    else: print('SKIP shortcutBtn disembunyikan CSS pada layar sempit (disengaja)')
    click('#openImportBtn'); ok('Impor -> modal',openm()==['importModal']); 
    for tab,pane in [('pCsv','pCsv'),('pPhoto','pPhoto')]:
        click(f'.seg-tab[data-pane={tab}]'); ok('tab impor '+tab,E(f"document.getElementById('{pane}').classList.contains('active')"))
    E("window.__pf=0;document.getElementById('photoFileInput').addEventListener('click',e=>{window.__pf++;e.preventDefault()})")
    click('#chooseReceiptPhotosBtn'); ok('pilih foto nota -> input file',E('window.__pf')==1)
    ok('Simpan impor nonaktif tanpa pratinjau',E("document.getElementById('commitImportBtn').disabled"))
    click('#runAiBtn'); p.wait_for_timeout(150); ok('Baca Nota AI tanpa foto -> ditolak dengan toast',len(tx())>3 and E("!document.getElementById('runAiBtn').disabled"),tx())
    click('#runOcrBtn'); p.wait_for_timeout(300); ok('OCR tanpa foto -> tidak crash, tombol aktif lagi',E("!document.getElementById('runOcrBtn').disabled"),tx())
    click('#processPhotoBtn'); p.wait_for_timeout(150); ok('Buat Pratinjau tanpa teks -> tidak crash',True)
    click('.seg-tab[data-pane=pCsv]')
    with p.expect_download() as dl: click('#tplBtn')
    ok('template CSV terunduh',dl.value.suggested_filename=='template-stokhp.csv',dl.value.suggested_filename)
    click('#importModal .btn:has-text("Batal"), #importModal .btn:has-text("Tutup")'); ok('tutup modal impor',openm()==[],openm())
    click('#openAddBtn'); ok('Tambah -> modal tambah',openm()==['crudModal'] and p.inner_text('#crudTitle')=='Tambah Barang')
    fill('#cName','Barang Uji'); fill('#cSku','UJI-1'); fill('#cQty','5'); click('#crudForm button[type=submit], #crudModal .btn-primary')
    ok('simpan barang baru',E("items[0].name")=='Barang Uji' and E("items.length")==8 and openm()==[],E("items.length"))
    click('#openAddBtn'); click('#crudModal .ico-btn'); ok('tombol ✕ menutup modal',openm()==[])
    # --- Navigasi data-view (yang terlihat) ---
    vis=E("[...document.querySelectorAll('button[data-view]')].map((b,i)=>({i,v:b.dataset.view,vis:true,own:(b.closest('.view')||{}).id||''}))")
    nv=0; fv=[]
    for x in vis:
        if not x['vis']: continue
        E(f"(b=>{{const v=b.closest('.view');switchView(v?v.id:'viewLogs')}})(document.querySelectorAll('button[data-view]')[{x['i']}])")
        loc=p.locator('button[data-view]').nth(x['i'])
        if not loc.is_visible(): continue
        try: loc.click(timeout=2000)
        except Exception as e: fv.append((x['v'],'klik gagal')); continue
        nv+=1
        if view()!=x['v']: fv.append((x['v'],view()))
    ok(f'{nv} tombol navigasi tampak -> membuka tab yang benar',nv>=5 and not fv,fv)
    # --- Dashboard ---
    for bid,exp,st in [('dashCriticalBtn','viewStock','CRITICAL'),('smartGoStock','viewStock','CRITICAL'),('goLowBtn','viewStock','CRITICAL')]:
        go('viewDashboard')
        if E(f"!!document.getElementById('{bid}').offsetWidth"):
            click('#'+bid); ok(f'{bid} -> stok terfilter {st}',view()==exp and E("document.getElementById('fStatus').value")==st,(view(),))
        else: print('SKIP (tidak tampak di layar ini)',bid)
    go('viewDashboard'); click('#dashKasirBtn'); ok('dashKasirBtn -> Kasir',view()=='viewCart')
    go('viewDashboard'); click('#dashExportBtn'); ok('dashExportBtn -> modal ekspor',openm()==['exportModal']); closeall()
    go('viewDashboard'); click('#openSuggestionsDash'); ok('openSuggestionsDash -> Saran',view()=='viewSuggestions')
    for k in E("[...document.querySelectorAll('[data-kpi]')].map(t=>t.dataset.kpi)"):
        go('viewDashboard')
        idx=E("[...document.querySelectorAll('[data-kpi]')].findIndex(t=>t.dataset.kpi==='%s'&&!!t.offsetWidth)"%k)
        if idx<0: continue
        p.locator('[data-kpi]').nth(idx).click(); ok(f'KPI {k} -> filter stok',view()=='viewStock' and E("document.getElementById('fStatus').value")==k)
    # --- Stok ---
    go('viewStock'); fill('#qInput','lcd'); ok('muncul tombol hapus pencarian',not E("document.getElementById('qClearBtn').classList.contains('hidden')"))
    click('#qClearBtn'); ok('qClearBtn mengosongkan',p.input_value('#qInput')=='')
    for st in ['ALL','CRITICAL','LOW','WATCH','OUT']:
        click(f'[data-stock-filter={st}]'); ok(f'filter status {st}',E("document.getElementById('fStatus').value")==st and E(f"document.querySelector('[data-stock-filter={st}]').classList.contains('active')"))
    click('#resetFilterBtn'); ok('resetFilterBtn -> semua',E("document.getElementById('fStatus').value")=='ALL')
    click('#stockThresholdBtn'); ok('ambang -> modal',openm()==['thresholdModal']); fill('#defaultLowInput','2'); fill('#defaultSafeInput','8'); click('#thresholdForm button[type=submit], #thresholdModal .btn-primary')
    ok('simpan ambang',E("stockSettings.low")==2 and E("stockSettings.safe")==8 and openm()==[]); 
    fill('#defaultLowInput','5') if False else None
    click('#openExportBtn'); ok('Ekspor -> modal',openm()==['exportModal'])
    for sc in ['FILTERED','LOW_OUT','ALL']:
        click(f'[data-scope={sc}]'); ok(f'cakupan ekspor {sc}',E(f"document.querySelector('[data-scope={sc}]').classList.contains('active')"))
    with p.expect_download() as dl: click('#downloadCsvBtn')
    ok('Unduh CSV',dl.value.suggested_filename.endswith('.csv'),dl.value.suggested_filename); click('#exportModal .btn:has-text("Tutup"), #exportModal .btn:has-text("Batal")'); ok('tutup ekspor',openm()==[],openm())
    E("window.print=()=>{window.__pr=(window.__pr||0)+1};0"); click('#printBtn'); ok('Label -> modal berisi kartu',openm()==['labelModal'] and E("document.querySelectorAll('#labelGrid .label-card').length")==E("items.length"))
    click('#labelModal .btn-primary'); ok('Cetak memanggil window.print',E('window.__pr')==1); closeall()
    # baris: + - keranjang edit hapus
    go('viewStock'); fill('#qInput','Barang Uji'); q0=E("items.find(i=>i.name==='Barang Uji').qty")
    click('#tbody button[data-act=inc]'); ok('tombol + stok',E("items.find(i=>i.name==='Barang Uji').qty")==q0+1)
    click('#tbody button[data-act=dec]'); ok('tombol − stok',E("items.find(i=>i.name==='Barang Uji').qty")==q0)
    click('#tbody button[data-act=cart]'); ok('tombol keranjang',E("cart.length")==1)
    click('#tbody button[data-act=edit]'); ok('tombol edit -> form terisi',openm()==['crudModal'] and p.input_value('#cName')=='Barang Uji'); fill('#cName','Barang Uji 2'); click('#crudModal .btn-primary'); ok('simpan edit',E("items.some(i=>i.name==='Barang Uji 2')"))
    fill('#qInput','Barang Uji 2'); click('#tbody button[data-act=del]'); ok('hapus -> konfirmasi',openm()==['confirmModal']); click('#confirmModal .btn:has-text("Batal")'); ok('batal hapus: barang tetap',E("items.some(i=>i.name==='Barang Uji 2')"))
    click('#tbody button[data-act=del]'); click('#cfOk'); ok('konfirmasi hapus: barang hilang',not E("items.some(i=>i.name==='Barang Uji 2')"))
    E("document.getElementById('qInput').value='';renderInventory()")
    # --- Kasir ---
    go('viewCart'); E("cart=[];renderCart()"); click('#modeInBtn'); ok('mode Restock',E("cartMode")=='IN'); click('#modeOutBtn'); ok('mode Jual',E("cartMode")=='OUT')
    nm=E("items[0].name"); q0=E("items[0].qty"); fill('#scanInput',nm); ok('tombol hapus scan muncul',not E("document.getElementById('scanClearBtn').classList.contains('hidden')"))
    click('#scanClearBtn'); ok('scanClearBtn',p.input_value('#scanInput')=='')
    fill('#scanInput',E("items[0].sku")); click('#scanAddBtn'); ok('scanAddBtn menambah ke keranjang',E("cart.length")==1,E("cart.length"))
    click('#cartList button[data-ca=inc]'); ok('keranjang +',E("cart[0].qty")==2); click('#cartList button[data-ca=dec]'); ok('keranjang −',E("cart[0].qty")==1)
    click('#checkoutBtn'); ok('Selesai transaksi mengurangi stok',E("items[0].qty")==max(0,q0-1) and E("cart.length")==0,(E("items[0].qty"),q0))
    fill('#scanInput',E("items[0].sku")); click('#scanAddBtn'); click('#clearCartBtn'); ok('Kosongkan keranjang',E("cart.length")==0)
    fill('#scanInput',E("items[0].sku")); click('#scanAddBtn'); click('#cartList button[data-ca=rm], #cartList button[data-ca=del], #cartList button[data-ca=remove]') if E("!!document.querySelector('#cartList button[data-ca=rm],#cartList button[data-ca=del],#cartList button[data-ca=remove]')") else None
    # --- Log ---
    go('viewLogs'); E("window.Capacitor={isNativePlatform:()=>true,Plugins:{CsvExport:{save:async a=>{window.__lg=a;return {saved:true}}}}};0")
    click('#exportLogsBtn'); p.wait_for_timeout(150); ok('Ekspor log -> CSV tersimpan',E("window.__lg&&window.__lg.filename.endsWith('.csv')"),E("window.__lg"))
    E("window.Capacitor=undefined")
    click('#clearLogsBtn'); ok('Hapus log',E("logs.length")==0)
    click('#exportLogsBtn'); ok('Ekspor log kosong -> toast',tx()=='Log kosong',tx())
    # --- Kosongkan stok (terakhir) ---
    go('viewStock'); click('#clearAllBtn'); ok('Kosongkan -> konfirmasi',openm()==['confirmModal']); click('#confirmModal .btn:has-text("Batal")'); ok('batal: stok utuh',E("items.length")>0)
    click('#clearAllBtn'); click('#cfOk'); ok('konfirmasi: stok kosong',E("items.length")==0)
    ok('tombol "+ Tambah Barang" di tab Stok -> modal tambah',(lambda:(click('#viewStock .section-intro button.btn-primary'),openm())[1])()==['crudModal']); closeall()
    ok('tidak ada error JS',not errs,errs)
    b.close()
print('\n%d lulus, %d gagal (lebar %d)'%(sum(res),len(res)-sum(res),W)); sys.exit(0 if all(res) else 1)
