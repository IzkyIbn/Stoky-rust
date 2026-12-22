// Foto nota: OCR Tesseract, parser nota, pemeriksaan total
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      // Peringatan SKU di pratinjau impor: nomor kembar dan nomor yang akan dilanjutkan otomatis.
      const renderPreviewSkuWarning = () => {
        const box = $('previewSkuWarning'); if (!box) return;
        if (!prevItems.length) { box.classList.add('hidden'); box.innerHTML = ''; return; }
        const provided = prevItems.map(p => String(p.sku ?? '').trim()).filter(value => value && !isPreviewSku(value));
        const seen = new Set(), doubled = [];
        provided.forEach(value => { const key = skuKey(value); if (seen.has(key) && !doubled.includes(value)) doubled.push(value); seen.add(key); });
        const clash = [...new Set(provided.filter(value => skuTaken(items, value)))];
        const auto = prevItems.filter(p => { const value = String(p.sku ?? '').trim(); return !value || isPreviewSku(value) || skuTaken(items, value); }).length;
        const lines = [];
        if (auto) lines.push(`${auto} baris akan diberi nomor lanjutan otomatis mulai <b class="mono">${esc(formatSku(nextSkuNumber(items)))}</b>. Tidak ada nomor yang diulang dari nota sebelumnya.`);
        if (clash.length) lines.push(`SKU dari berkas sudah dipakai di Stok: <b class="mono">${esc(clash.join(', '))}</b> — baris ini otomatis memakai nomor berikutnya.`);
        if (doubled.length) lines.push(`SKU kembar di dalam berkas: <b class="mono">${esc(doubled.join(', '))}</b> — hanya baris pertama yang dipertahankan, sisanya digeser.`);
        box.classList.toggle('hidden', lines.length === 0);
        box.classList.toggle('warn', clash.length > 0 || doubled.length > 0);
        box.innerHTML = lines.length ? `<strong>Penomoran SKU</strong><span>${lines.join(' ')}</span>` : '';
      };
      const renderPreview = () => { $('previewBox').classList.toggle('show', prevItems.length > 0); $('commitImportBtn').disabled = prevItems.length === 0 || prevItems.some(it => it.stock_match_ambiguous); renderPreviewSkuWarning(); $('prevBody').innerHTML = prevItems.map((it, i) => `<tr class="${it.flag ? 'pv-flag' : ''}" title="${esc(it.flag || '')}"><td><input class="input" data-pi="${i}" data-f="name" value="${esc(it.name)}" />${it.stock_match_ambiguous ? `<select class="select pv-stock-select" data-pi="${i}" data-f="stock_match" aria-label="Pilih barang Stok yang cocok"><option value="">Pilih barang yang benar di Stok…</option>${(it.stock_match_candidates || []).map((candidate, ci) => `<option value="${ci}">${esc(candidate.name)}${candidate.sku ? ` · SKU ${esc(candidate.sku)}` : ` · ID ${esc(candidate.id ?? '—')}`}</option>`).join('')}</select>` : ''}${it.flag ? `<div class="pv-why">${esc(it.flag)}</div>` : ''}</td><td><select class="select" data-pi="${i}" data-f="category">${CATS.map(c => `<option ${it.category === c ? 'selected' : ''}>${c}</option>`).join('')}</select></td><td><input class="input" data-pi="${i}" data-f="phone_brand" value="${esc(it.phone_brand || it.brand || '')}" placeholder="Oppo / Realme" /></td><td><input class="input" data-pi="${i}" data-f="part_brand" value="${esc(it.part_brand || '')}" placeholder="Black Meetoo" /></td><td><input class="input num" type="number" min="0" data-pi="${i}" data-f="qty" value="${it.qty}" /></td><td><input class="input num" type="number" min="0" data-pi="${i}" data-f="min_qty" value="${it.min_qty ?? stockSettings.low}" /></td><td><input class="input num" type="number" min="1" data-pi="${i}" data-f="safe_qty" value="${it.safe_qty ?? stockSettings.safe}" /></td><td><input class="input num" type="number" min="0" data-pi="${i}" data-f="buy_price" value="${it.buy_price}" /></td><td><input class="input num" type="number" min="0" data-pi="${i}" data-f="sell_price" value="${it.sell_price}" /></td><td><button class="ico-btn del" type="button" data-pdel="${i}">&times;</button></td></tr>`).join(''); };
      $('prevBody').onchange = (e) => { const el = e.target, i = Number(el.dataset.pi), f = el.dataset.f, item = prevItems[i]; if (Number.isNaN(i) || !item) return;
        if (f === 'stock_match') { const candidate = (item.stock_match_candidates || [])[Number(el.value)]; if (!candidate) return; item.name = candidate.name; if (candidate.id != null) item.stock_match_id = candidate.id; item.stock_match_name = candidate.name; item.stock_match_ambiguous = false; delete item.stock_match_candidates; if (item.stock_match_flag) item.flag = String(item.flag || '').split('; ').filter(flag => flag && flag !== item.stock_match_flag).join('; '); delete item.stock_match_flag; renderPreview(); return; }
        item[f] = ['qty','min_qty','safe_qty','buy_price','sell_price'].includes(f) ? Math.max(0, Number(el.value) || 0) : el.value.trim();
        if (f === 'phone_brand') item.brand = el.value.trim();
        if (f === 'name') { delete item.stock_match_id; delete item.stock_match_name; delete item.stock_match_ambiguous; delete item.stock_match_candidates; if (item.stock_match_flag) item.flag = String(item.flag || '').split('; ').filter(flag => flag && flag !== item.stock_match_flag).join('; '); delete item.stock_match_flag; Object.assign(item, alignReceiptItemsToStock([item], getKnownReceiptNames())[0]); renderPreview(); }
      };
      $('prevBody').onclick = (e) => { const b = e.target.closest('button[data-pdel]'); if (!b) return; prevItems.splice(Number(b.dataset.pdel), 1); renderPreview(); };
      $('commitImportBtn').onclick = () => {
        const mode = $('conflictMode').value; let added = 0, merged = 0, skipped = 0, renumbered = 0;
        if (prevItems.some(p => p.stock_match_ambiguous)) { toast('Pilih barang Stok yang cocok untuk setiap nama ambigu'); return; }
        const finish = () => { renderAll(); closeModal('importModal'); addLog(`Impor +${added}, konflik ${merged} (${mode}), lewati ${skipped}${renumbered ? `, ${renumbered} SKU dilanjutkan otomatis` : ''}`, 'IMPORT'); toast(`Impor selesai · ${added} baru, ${merged} digabung${skipped ? `, ${skipped} dilewati` : ''}${renumbered ? `, ${renumbered} SKU lanjut otomatis` : ''}`); };
        // Di APK penggabungan dihitung inti Rust; null berarti pakai JavaScript.
        const native = rustCall('mergeImport', JSON.stringify(items), JSON.stringify(prevItems), JSON.stringify({ low: stockSettings.low, safe: stockSettings.safe, mode, idBase: Date.now() }));
        if (native) { ({ added, merged, skipped, renumbered } = native); items = native.items; finish(); return; }
        // Kebijakan SKU: nomor selalu lanjut dari SKU terakhir di Stok, tidak pernah mulai lagi dari SKU-001.
        const skuAllocator = makeSkuAllocator(items);
        prevItems.forEach((p, idx) => {
          if (!p.name) return;
          const stockById = p.stock_match_id != null ? items.find(x => String(x.id) === String(p.stock_match_id)) : null;
          const sameNames = items.filter(x => typeof receiptStockNameKey === 'function' && receiptStockNameKey(x.name) === receiptStockNameKey(p.name));
          const ex = stockById || (sameNames.length === 1 ? sameNames[0] : null);
          if (!stockById && sameNames.length > 1) { skipped++; return; }
          if (ex) {
            if (mode === 'SKIP') { skipped++; return; }
            if (mode === 'OVERWRITE') { if (p.category && p.category !== 'Lainnya') ex.category = p.category; const phone = p.phone_brand || p.brand; if (phone) ex.brand = ex.phone_brand = phone; if (p.part_brand) ex.part_brand = p.part_brand; ex.qty = Math.max(0, Number(p.qty) || 0); ex.min_qty = Number(p.min_qty ?? stockSettings.low); ex.safe_qty = Math.max(ex.min_qty + 1, Number(p.safe_qty ?? stockSettings.safe)); if (p.buy_price) ex.buy_price = Math.max(0, Number(p.buy_price) || 0); if (p.sell_price) ex.sell_price = Math.max(0, Number(p.sell_price) || 0); }
            else { ex.qty = Math.max(0, Number(ex.qty) || 0) + Math.max(0, Number(p.qty) || 0); if (p.buy_price) ex.buy_price = Math.max(0, Number(p.buy_price) || 0); if (p.sell_price) ex.sell_price = Math.max(0, Number(p.sell_price) || 0); }
            merged++;
          } else {
            const providedSku = String(p.sku ?? '').trim();
            const sku = resolveImportedSku(providedSku, skuAllocator);
            if (skuKey(sku) !== skuKey(providedSku)) renumbered += 1;
            items.unshift({ id: String(Date.now() + idx), sku, name: p.name, category: CATS.includes(p.category) ? p.category : 'Lainnya', min_qty: Math.max(0, Number(p.min_qty ?? stockSettings.low) || 0), safe_qty: Math.max(Math.max(0, Number(p.min_qty ?? stockSettings.low) || 0) + 1, Number(p.safe_qty ?? stockSettings.safe) || 0), brand: p.phone_brand || p.brand || '', phone_brand: p.phone_brand || p.brand || '', part_brand: p.part_brand || '', qty: Math.max(0, Number(p.qty) || 0), buy_price: Math.max(0, Number(p.buy_price) || 0), sell_price: Math.max(0, Number(p.sell_price) || 0), notes: 'Impor' });
            added++;
          }
        });
        finish();
      };
      const setReceiptFiles = (e) => {
        const files = Array.from(e.target.files || []).filter(file => file.type.startsWith('image/'));
        if (!files.length) return;
        selectedReceiptFiles = files;
        photoOcrTexts = []; $('photoText').value = ''; prevItems = []; renderPreview();
        $('photoLabel').textContent = files.length === 1
          ? `1 foto dipilih: ${files[0].name}`
          : `${files.length} foto dipilih: ${files.map(file => file.name).join(', ')}`;
        $('ocrStatus').textContent = `${files.length} foto siap dibaca. Tekan “Baca Nota dengan AI”: foto diperjelas otomatis, dibaca, lalu merek dan tipe HP diperiksa.`;
        // Kosongkan input setelah FileList disalin agar foto yang sama bisa dipilih lagi nanti.
        e.target.value = '';
      };
      $('photoFileInput').onchange=setReceiptFiles;
      $('photoCameraInput').onchange=setReceiptFiles;
      const loadOcrEngine = () => new Promise((resolve,reject) => {
        if(window.Tesseract) return resolve(window.Tesseract);
        const script=document.createElement('script'); script.src='https://cdn.jsdelivr.net/npm/tesseract.js@5/dist/tesseract.min.js'; script.async=true;
        script.onload=()=>window.Tesseract?resolve(window.Tesseract):reject(new Error('Mesin OCR tidak tersedia'));
        script.onerror=()=>reject(new Error('Gagal memuat OCR. Periksa koneksi internet.'));
        document.head.appendChild(script);
      });
      // Dua varian preprocessing lokal: grayscale berkontras sedang dan threshold Otsu.
      // Pemilihan varian dilakukan setelah memeriksa kecocokan item/qty/harga/Total, bukan asal memilih teks terpanjang.
      const prepareReceiptImageCandidates = file => new Promise((resolve,reject) => {
        const url=URL.createObjectURL(file); const img=new Image();
        img.onload=()=>{
          try{
            const longest=Math.max(img.naturalWidth,img.naturalHeight);
            const scale=Math.min(3,Math.max(1,2400/longest));
            const width=Math.max(1,Math.round(img.naturalWidth*scale)), height=Math.max(1,Math.round(img.naturalHeight*scale));
            const source=document.createElement('canvas'); source.width=width; source.height=height;
            const ctx=source.getContext('2d',{willReadFrequently:true});
            ctx.fillStyle='#fff'; ctx.fillRect(0,0,width,height);
            ctx.imageSmoothingEnabled=true; ctx.imageSmoothingQuality='high'; ctx.drawImage(img,0,0,width,height);
            const frame=ctx.getImageData(0,0,width,height), data=frame.data, histogram=new Uint32Array(256);
            for(let i=0;i<data.length;i+=4){
              const gray=Math.max(0,Math.min(255,Math.round((0.299*data[i]+0.587*data[i+1]+0.114*data[i+2]-128)*1.12+132)));
              data[i]=data[i+1]=data[i+2]=gray; histogram[gray]++;
            }
            let total=0; for(let i=0;i<256;i++) total+=i*histogram[i];
            let background=0, weightBackground=0, bestVariance=-1, threshold=150;
            for(let i=0;i<256;i++){
              weightBackground+=histogram[i]; if(!weightBackground) continue;
              const weightForeground=width*height-weightBackground; if(!weightForeground) break;
              background+=i*histogram[i];
              const meanBackground=background/weightBackground, meanForeground=(total-background)/weightForeground;
              const variance=weightBackground*weightForeground*(meanBackground-meanForeground)**2;
              if(variance>bestVariance){bestVariance=variance;threshold=i;}
            }
            const balanced=document.createElement('canvas'); balanced.width=width; balanced.height=height;
            balanced.getContext('2d').putImageData(frame,0,0);
            const binary=document.createElement('canvas'); binary.width=width; binary.height=height;
            for(let i=0;i<data.length;i+=4){ const v=data[i] < threshold ? 0 : 255; data[i]=data[i+1]=data[i+2]=v; }
            binary.getContext('2d').putImageData(frame,0,0);
            URL.revokeObjectURL(url); resolve([balanced,binary]);
          }catch(err){URL.revokeObjectURL(url);reject(err);}
        };
        img.onerror=()=>{URL.revokeObjectURL(url);reject(new Error('Foto nota tidak dapat diproses'));}; img.src=url;
      });
      // Parser nota dipindah ke 06a-receipt-parser.js (detectReceiptItems, analyzeReceiptText, getReceiptCheck).
      // OCR bawaan Android (Google ML Kit) lewat plugin MlOcr. Hanya ada di APK; di browser biasa bernilai null.
      const getNativeOcr = () => { try { const C=window.Capacitor; if(!C||(C.isNativePlatform&&!C.isNativePlatform())) return null; return (C.Plugins&&C.Plugins.MlOcr)||(C.registerPlugin?C.registerPlugin('MlOcr'):null); } catch(_) { return null; } };
      // Susun baris ML Kit (dengan kotak posisi) menjadi teks per baris visual: teks yang sejajar secara vertikal digabung kiri-ke-kanan.
      const linesToText = (lines) => {
        const L=(lines||[]).filter(l=>l&&String(l.text||'').trim()).map(l=>({text:String(l.text).trim(),left:l.left,cy:(l.top+l.bottom)/2,h:Math.max(1,l.bottom-l.top)})).sort((a,b)=>a.cy-b.cy);
        const rows=[];
        for(const l of L){ const r=rows.find(r=>Math.abs(r.cy-l.cy)<Math.min(r.h,l.h)*0.55); if(r){ r.items.push(l); r.cy=(r.cy*(r.items.length-1)+l.cy)/r.items.length; r.h=Math.max(r.h,l.h);} else rows.push({cy:l.cy,h:l.h,items:[l]}); }
        return normalizeOcrText(rows.sort((a,b)=>a.cy-b.cy).map(r=>r.items.sort((a,b)=>a.left-b.left).map(i=>i.text).join(' ')).join('\n'));
      };
      $('runOcrBtn').onclick=async()=>{
        const files=selectedReceiptFiles;
        if(!files.length) return toast('Pilih foto nota terlebih dahulu');
        if(receiptJobBusy) return toast('Tunggu proses baca nota yang sedang berjalan selesai');
        const btn=$('runOcrBtn'); receiptJobBusy=true; btn.disabled=true; btn.textContent='Membaca foto…';
        let worker=null;
        try{
          const native=getNativeOcr(); let label='';
          if(native){ $('ocrStatus').textContent='OCR bawaan Android (ML Kit)…'; }
          else {
            const T=await loadOcrEngine(); $('ocrStatus').textContent='Memuat mesin OCR…';
            worker=await T.createWorker('ind+eng',1,{logger:m=>{ if(m.status==='recognizing text') $('ocrStatus').textContent=`${label} · ${Math.round((m.progress||0)*100)}%`; }});
            try{ await worker.setParameters({tessedit_pageseg_mode:'6',preserve_interword_spaces:'1',user_defined_dpi:'300',tessedit_char_whitelist:'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789 /+.,:-%&()'}); }catch(_){}
          }
          const photoTexts=Array(files.length).fill(''); const failedPhotos=[]; let lastErr='';
          for(let i=0;i<files.length;i++){
            label=`Foto ${i+1}/${files.length}`; $('ocrStatus').textContent=`Membaca ${label}: ${files[i].name}`;
            try{
              const variants=await prepareReceiptImageCandidates(files[i]); const candidates=[];
              for(let vi=0;vi<variants.length;vi++){
                let rawText='',confidence=0;
                if(native){ const r=await native.recognize({image:variants[vi].toDataURL('image/jpeg',0.92).split(',')[1]}); rawText=linesToText(r&&r.lines); }
                else { const result=await worker.recognize(variants[vi]); rawText=String(result?.data?.text||''); confidence=Number(result?.data?.confidence)||0; }
                const candidate=String(rawText).replace(/[ \t]+/g,' ').replace(/\n{3,}/g,'\n\n').trim();
                if(candidate) candidates.push({text:candidate,confidence,variant:vi===0?'normal':'hitam-putih'});
              }
              const best=chooseReceiptOcrCandidate(candidates,getKnownReceiptNames());
              if(best) photoTexts[i]=best.text; else failedPhotos.push(files[i].name);
            }catch(photoError){ failedPhotos.push(files[i].name); lastErr=(photoError&&photoError.message)||String(photoError); }
          }
          photoOcrTexts = photoTexts.slice();
          const text=photoTexts.map((value,index)=>value ? `===== FOTO ${index+1}: ${files[index].name} =====\n${value}` : '').filter(Boolean).join('\n\n').trim();
          $('photoText').value=text;
          if(!text) throw new Error('Tulisan tidak terbaca dari foto yang dipilih. Coba foto lebih dekat dan terang.'+(lastErr?` (${lastErr})`:''));
          const analysis=rustCall('analyzeReceipt',text,JSON.stringify(getKnownReceiptNames()))||analyzeReceiptText(text,getKnownReceiptNames()); prevItems=analysis.items.map(item=>{ const r=fixOcrBrands(item.name); return r.fixes.length?{...item,name:r.name,flag:[item.flag,`merek dibetulkan: ${r.fixes.map(f=>`${f.from}→${f.to}`).join(', ')}`].filter(Boolean).join('; ')}:item; }).map((item,index)=>({...item,min_qty:stockSettings.low,safe_qty:stockSettings.safe,sku:`OCR-${String(index+1).padStart(3,'0')}`})); renderPreview();
          $('ocrStatus').textContent=(prevItems.length?`OCR pintar selesai ${photoTexts.filter(Boolean).length}/${files.length} foto. ${analysis.summary}. Sistem memilih varian gambar berdasarkan kecocokan struktur dan total nota; hasil tetap perlu diperiksa. Baris kuning perlu dicek.`:`Teks terbaca dari ${photoTexts.filter(Boolean).length}/${files.length} foto, tetapi pola barang belum dikenali. Periksa atau koreksi teks OCR lalu tekan Buat Pratinjau.`)+(failedPhotos.length?` Gagal membaca: ${failedPhotos.join(', ')}.`:'');
          if(prevItems.length) toast(`${prevItems.length} barang terdeteksi`);
        }catch(err){$('ocrStatus').textContent=err.message||'OCR gagal.';toast(err.message||'Gagal membaca nota');}
        finally{ try{ if(worker) await worker.terminate(); }catch(_){} btn.disabled=false;btn.textContent='✦ Baca Nota (OCR)'; receiptJobBusy=false; }
      };
