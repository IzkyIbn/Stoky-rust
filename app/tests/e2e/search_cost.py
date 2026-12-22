# Uji browser: harga modal tampil di kartu hasil pencarian & saran; debounce; batas kartu.
import sys
from playwright.sync_api import sync_playwright
URL='http://127.0.0.1:8765/index.html'; errs=[]; fails=0
def ok(name,cond,info=''):
    global fails; fails+=0 if cond else 1; print(('PASS' if cond else 'FAIL'),name,'' if cond else info)
with sync_playwright() as pw:
    b=pw.chromium.launch(); p=b.new_context(viewport={'width':1280,'height':900}).new_page()
    p.on('pageerror',lambda e:errs.append(str(e))); p.on('dialog',lambda d:d.accept())
    p.goto(URL); p.wait_for_load_state('load'); p.evaluate("switchView('viewSearch')")
    it=p.evaluate("items[0]"); key=it['name'].split()[0]
    p.fill('#qInput',key); p.wait_for_selector('#searchResults .search-result-card')
    card=p.inner_text('#searchResults .search-result-card')
    fmt=lambda n: p.evaluate("n=>rp(n)",n)
    ok('kartu hasil memuat label Harga modal',('Harga modal' in card) and ('Harga jual' in card),card)
    ok('nilai modal & jual benar pada kartu',fmt(it['buy_price']) in card and fmt(it['sell_price']) in card,card)
    pop=p.inner_text('#invPopover'); ok('saran inventaris menampilkan Modal',('Modal '+fmt(it['buy_price'])) in pop,pop)
    # kasir: mode OUT tidak membocorkan modal, mode IN menampilkan
    p.evaluate("switchView('viewCart')"); p.fill('#scanInput',key)
    pop=p.inner_text('#cartPopover'); ok('saran kasir mode Keluar tanpa modal','Modal' not in pop,pop)
    p.evaluate("cartMode='IN'"); p.fill('#scanInput',key+' ')
    pop=p.inner_text('#cartPopover'); ok('saran kasir mode Masuk menampilkan modal','Modal' in pop,pop)
    p.evaluate("cartMode='OUT'")
    # batas kartu: 300 barang -> hanya 80 kartu digambar, teks jumlah benar
    p.evaluate("switchView('viewSearch'); for(let i=0;i<300;i++) items.push({...items[0],id:'x'+i,sku:'ZZ-'+i,name:'LCD ZZTEST '+i}); renderAll()")
    p.fill('#qInput','ZZTEST'); p.wait_for_timeout(300)
    ok('maksimal 80 kartu digambar',p.evaluate("document.querySelectorAll('#searchResults .search-result-card').length")==80)
    ok('teks hitung menyebut 300 hasil & batas',('300 hasil' in p.inner_text('#searchCount')) and ('80 teratas' in p.inner_text('#searchCount')),p.inner_text('#searchCount'))
    # debounce: 6 ketikan cepat -> renderInventory dipanggil jauh lebih sedikit dari 6x
    p.fill('#qInput',''); p.wait_for_timeout(250)
    p.evaluate("window.__n=0; new MutationObserver(m=>window.__n+=m.length).observe(document.getElementById('metaCount'),{childList:true})")
    p.type('#qInput','ZZTEST 1',delay=5); p.wait_for_timeout(350)
    n=p.evaluate("window.__n"); ok('debounce: render <=2x untuk 8 ketikan cepat (tanpa debounce = 8x)',1<=n<=2,n)
    ok('tanpa error JS',not errs,errs)
    b.close()
sys.exit(1 if fails else 0)
