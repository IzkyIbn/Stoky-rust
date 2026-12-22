// Baca nota dengan AI lewat Cloudflare Worker (Gemini). Alamat Worker tetap (AI_ENDPOINT di 01-config.js): tanpa pengaturan manual.
// Alur satu tombol: (1) foto diperjelas otomatis (06c), (2) AI membaca nama/qty/harga, (3) merek & tipe HP diperiksa apakah benar-benar ada (06d),
// (4) pratinjau dengan baris kuning untuk yang masih meragukan. Bila internet/Worker tidak terjangkau, OCR di perangkat dijalankan otomatis.
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      const AI_BTN_LABEL = '✧ Baca Nota dengan AI';
      const VERIFY_CHUNK = 60, VERIFY_MAX_CHUNKS = 5;
      class AiNetworkError extends Error {}
      // Sisa pengaturan lama (URL/token yang pernah diketik) dibersihkan agar tidak membingungkan.
      try { localStorage.removeItem('stokhp_ai_worker_url'); localStorage.removeItem('stokhp_ai_worker_token'); } catch (_) {}
      const AUTH_SESSION_KEY = 'stoky_ai_firebase_auth_v1';
      const firebaseAuthJson = async (url, init) => {
        let response;
        try { response = await fetch(url, init); }
        catch (_) { throw new AiNetworkError('Tidak dapat menyiapkan autentikasi layanan AI. Periksa koneksi internet.'); }
        let result;
        try { result = await response.json(); }
        catch (_) { throw new Error('Layanan autentikasi AI tidak mengirim JSON yang valid.'); }
        if (!response.ok) throw new Error(result?.error?.message || result?.error || `Autentikasi AI gagal (HTTP ${response.status})`);
        return result;
      };
      const getAiIdToken = async () => {
        const now = Date.now(); let session = null;
        try { session = JSON.parse(localStorage.getItem(AUTH_SESSION_KEY) || 'null'); } catch (_) {}
        if (session?.idToken && Number(session.expiresAt) > now + 60000) return session.idToken;
        let auth;
        if (session?.refreshToken) {
          const body = new URLSearchParams({ grant_type: 'refresh_token', refresh_token: session.refreshToken });
          try {
            auth = await firebaseAuthJson(`https://securetoken.googleapis.com/v1/token?key=${encodeURIComponent(FIREBASE_AUTH_API_KEY)}`, {
              method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body
            });
          } catch (e) {
            if (!/INVALID_REFRESH_TOKEN|TOKEN_EXPIRED|USER_NOT_FOUND|USER_DISABLED/i.test(String(e.message || e))) throw e;
            session = null;
          }
        }
        if (!auth) {
          auth = await firebaseAuthJson(`https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=${encodeURIComponent(FIREBASE_AUTH_API_KEY)}`, {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ returnSecureToken: true })
          });
        }
        const expiresIn = Number(auth.expiresIn || auth.expires_in || 3600);
        const next = { idToken: auth.idToken || auth.id_token, refreshToken: auth.refreshToken || auth.refresh_token, expiresAt: now + expiresIn * 1000 };
        if (!next.idToken || !next.refreshToken) throw new Error('Layanan autentikasi AI tidak memberi token yang lengkap.');
        try { localStorage.setItem(AUTH_SESSION_KEY, JSON.stringify(next)); } catch (_) {}
        return next.idToken;
      };
      const aiHeaders = async (json) => {
        const h = { Authorization: `Bearer ${await getAiIdToken()}` };
        if (json) h['Content-Type'] = 'application/json';
        return h;
      };
      const fileAsDataUrl = file => new Promise((resolve,reject)=>{const r=new FileReader();r.onload=()=>resolve(String(r.result||''));r.onerror=()=>reject(new Error('Gagal membaca foto'));r.readAsDataURL(file);});
      // Cadangan bila penajaman gagal: perbesar/perkecil saja seperti versi sebelumnya (maks 2200 px; format selain PNG/JPEG/WEBP diubah ke JPEG).
      const prepareForAi = async file => {
        const src = await fileAsDataUrl(file); const okType = /^data:image\/(png|jpeg|jpg|webp);base64,/i.test(src);
        return await new Promise((res, rej) => {
          const img = new Image();
          img.onload = () => {
            try {
              const longest = Math.max(img.naturalWidth, img.naturalHeight); if (!longest) return okType ? res(src) : rej(new Error('Foto nota tidak dapat diproses'));
              const scale = longest < 1500 ? 1800 / longest : longest > 2200 ? 2200 / longest : 1;
              if (scale === 1 && okType && file.size < 1500 * 1024) return res(src);
              const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(img.naturalWidth * scale)); c.height = Math.max(1, Math.round(img.naturalHeight * scale));
              const ctx = c.getContext('2d'); ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, c.width, c.height); ctx.imageSmoothingEnabled = true; ctx.imageSmoothingQuality = 'high'; ctx.drawImage(img, 0, 0, c.width, c.height);
              res(c.toDataURL('image/jpeg', 0.92));
            } catch (err) { okType ? res(src) : rej(err); }
          };
          img.onerror = () => okType ? res(src) : rej(new Error('Foto nota tidak dapat diproses'));
          img.src = src;
        });
      };
      const LEVEL_LABEL = { sharp: 'tajam', soft: 'agak lembut', blurry: 'buram' };
      // Baca respons Worker dengan aman: selalu menghasilkan objek, atau melempar pesan yang bisa ditindaklanjuti.
      const readWorkerJson = async (response) => {
        const raw = await response.text();
        try { return JSON.parse(raw); }
        catch (_) {
          const snippet = raw.replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 140);
          throw new Error(`Layanan AI tidak membalas JSON (HTTP ${response.status}). Isi balasan: “${snippet || 'kosong'}”`);
        }
      };
      const callWorker = async (init) => {
        let response;
        try { response = await fetch(AI_ENDPOINT, init); }
        catch (_) { throw new AiNetworkError('Tidak dapat menghubungi layanan AI. Periksa koneksi internet.'); }
        const payload = await readWorkerJson(response);
        if (!response.ok || payload.ok === false) throw new Error(payload.error || `AI gagal (HTTP ${response.status})`);
        return payload;
      };
      // Periksa merek & tipe HP: potong jadi paket <= VERIFY_CHUNK tipe, satu permintaan per paket. Kegagalan paket TIDAK menggagalkan hasil baca;
      // tipe yang tidak terjawab hanya tidak diberi tanda. Mengembalikan { items, stats, grounded, note }.
      const verifyReceiptModels = async (readItems, onProgress) => {
        const { list } = buildVerifyUnits(readItems.map(it => it.name), VERIFY_CHUNK * VERIFY_MAX_CHUNKS);
        const verdictByKey = {}; const notes = []; let grounded = null, okChunks = 0;
        const chunks = []; for (let i = 0; i < list.length; i += VERIFY_CHUNK) chunks.push(list.slice(i, i + VERIFY_CHUNK));
        for (let c = 0; c < chunks.length; c++) {
          if (onProgress) onProgress(`Memeriksa merek & tipe HP (${c + 1}/${chunks.length})…`);
          const units = chunks[c].map((u, i) => ({ n: i + 1, brands: u.brands, text: u.text }));
          try {
            const p = await callWorker({ method: 'POST', headers: await aiHeaders(true), body: JSON.stringify({ action: 'verify', units }) });
            (p.results || []).forEach(r => { const u = chunks[c][Number(r.n) - 1]; if (u && ['ok', 'no', 'unsure'].includes(r.verdict)) verdictByKey[u.key] = { verdict: r.verdict, fix: String(r.fix || '') }; });
            if (p.grounded === false) grounded = false; else if (grounded === null) grounded = !!p.grounded;
            (p.warnings || []).forEach(w => notes.push(String(w))); okChunks++;
          } catch (e) { notes.push(/Jumlah foto harus|tidak valid/i.test(e.message || '') ? 'Pemeriksaan merek/tipe belum aktif di Worker (perbarui worker.js ke versi 11).' : `Pemeriksaan merek/tipe gagal: ${e.message}`); if (e instanceof AiNetworkError) break; }
        }
        if (list.length < new Set(readItems.flatMap(it => extractModelUnits(it.name).map(u => unitKey(u.text)))).size) notes.push(`Hanya ${list.length} tipe pertama yang diperiksa.`);
        const res = applyModelVerdicts(readItems, verdictByKey);
        return { items: res.items, stats: res.stats, grounded, note: [...new Set(notes)].join(' '), okChunks, requested: list.length };
      };
      $('runAiBtn').onclick=async()=>{
        const files=selectedReceiptFiles;
        if(!files.length)return toast('Pilih atau foto nota terlebih dahulu');
        if(files.length>10)return toast('Maksimal 10 foto untuk sekali analisis AI');
        const btn=$('runAiBtn'); if(btn.disabled||receiptJobBusy) return toast('Tunggu proses baca nota yang sedang berjalan selesai'); receiptJobBusy=true; btn.disabled=true; btn.textContent='AI bekerja…';
        const setStatus=t=>{$('ocrStatus').textContent=t;};
        let fallbackToOcr=false;
        try{
          const prepared=[]; const enhNotes=[];
          for(let i=0;i<files.length;i++){
            setStatus(`Memperjelas foto ${i+1}/${files.length}: ${files[i].name}`);
            try{ const e=await enhanceForAi(files[i]); prepared.push({data:e.dataUrl,enhanced:true,level:e.level}); enhNotes.push(LEVEL_LABEL[e.level]||e.level); }
            catch(_){ prepared.push({data:await prepareForAi(files[i]),enhanced:false,level:''}); enhNotes.push('tanpa penajaman'); }
          }
          // Satu foto per permintaan: menghindari batas ukuran/waktu Cloudflare, menjaga batas permintaan per menit paket gratis,
          // dan foto yang gagal tidak menggagalkan foto lain. Teks OCR (bila pernah dijalankan) hanya dipakai cadangan Worker.
          const photos=[]; const warnings=[]; let lastErr=null, okCount=0;
          for(let i=0;i<prepared.length;i++){
            setStatus(`AI membaca foto ${i+1}/${prepared.length} (${enhNotes[i]})…`);
            const ocrText=String(photoOcrTexts[i]||'').trim();
            const cands=ocrText?detectReceiptItems(ocrText).map(({name,category,phone_brand,part_brand,qty,buy_price,verified})=>({name,category,phone_brand,part_brand,qty,buy_price,verified})):[];
            const send=async img=>callWorker({method:'POST',headers:await aiHeaders(true),body:JSON.stringify({imageData:[img],imageOcrTexts:[ocrText],imageCandidates:[cands]})});
            try{
              let p=await send(prepared[i].data);
              let one=Array.isArray(p.photos)&&p.photos[0]?p.photos[0]:{printedTotal:0,printedQty:0,items:Array.isArray(p.items)?p.items:[]};
              if(!one.items.length&&prepared[i].enhanced){            // jangan sampai penajaman justru merugikan: ulangi sekali dengan foto biasa
                try{ const plain=await prepareForAi(files[i]); const p2=await send(plain); const o2=Array.isArray(p2.photos)&&p2.photos[0]?p2.photos[0]:null; if(o2&&o2.items.length){ p=p2; one=o2; warnings.push(`Foto ${i+1}: hasil penajaman kosong, dipakai foto asli.`); } }catch(_){}
              }
              photos.push({...one,index:i}); (p.warnings||[]).forEach(w=>warnings.push(String(w).replace(/^Foto 1/,`Foto ${i+1}`))); okCount++;
            }catch(e){ lastErr=e; photos.push({index:i,printedTotal:0,printedQty:0,items:[]}); warnings.push(`Foto ${i+1} gagal: ${e.message}`); }
          }
          if(!okCount){ if(lastErr instanceof AiNetworkError){ fallbackToOcr=true; throw lastErr; } throw lastErr||new Error('Analisis AI gagal.'); }
          const known=getKnownReceiptNames();
          const analysis=(typeof rustCall==='function'&&rustCall('analyzeAi',JSON.stringify(photos),JSON.stringify(known)))||analyzeAiPhotos(photos,known);
          if(!analysis.items.length) throw new Error('AI belum menemukan baris barang. Coba foto yang lebih dekat dan terang.');
          const v=await verifyReceiptModels(analysis.items,setStatus);
          prevItems=alignReceiptItemsToStock(v.items,getKnownReceiptNames()); renderPreview();
          const models=[...new Set(photos.map(x=>x.model).filter(Boolean))].join(', ');
          const check=v.requested?(v.okChunks?`Pemeriksaan merek & tipe HP: ${describeVerifyStats(v.stats,v.grounded)}.`:''):'';
          setStatus(`AI selesai membaca ${prepared.length} foto${models?` (${models})`:''}: ${analysis.summary}. ${check} ${v.note} ${warnings.join(' ')} Baris bergaris kuning perlu dicek dengan foto sebelum disimpan.`.replace(/\s+/g,' ').trim());
          toast(`${prevItems.length} barang dibaca dari ${prepared.length} foto`);
        }catch(err){
          setStatus(err.message||'Analisis AI gagal.'); toast(err.message||'Analisis AI gagal');
          if(fallbackToOcr){ setStatus('Layanan AI tidak terjangkau. Menjalankan OCR di perangkat sebagai cadangan…'); setTimeout(()=>{ const o=$('runOcrBtn'); if(o&&!o.disabled) o.click(); },200); }
        }
        finally{btn.disabled=false;btn.textContent=AI_BTN_LABEL;receiptJobBusy=false;}
      };
      $('processPhotoBtn').onclick=()=>{
        if(receiptJobBusy) return toast('Tunggu proses baca nota yang sedang berjalan selesai');
        const raw=$('photoText').value.trim(); if(!raw) return toast('Pilih foto nota dan jalankan OCR terlebih dahulu');
        const analysis=analyzeReceiptText(raw,getKnownReceiptNames()); let parsed=analysis.items;
        if(!parsed.length) parsed=raw.split(/\r?\n/).map(x=>x.trim()).filter(x=>x.length>2).map((line,i)=>{const p=line.split('|').map(x=>x.trim());return p.length>=2?{sku:p[0]||`OCR-${i+1}`,name:p[1],category:detectCsvCategory('',p[1]),brand:'',phone_brand:'',part_brand:'',qty:Number(p[2])||1,buy_price:Number(p[3])||0,sell_price:Number(p[4])||0}:{sku:`OCR-${String(i+1).padStart(3,'0')}`,name:line,category:detectCsvCategory('',line),brand:'',phone_brand:'',part_brand:'',qty:1,buy_price:0,sell_price:0};});
        prevItems=alignReceiptItemsToStock(parsed,getKnownReceiptNames()); renderPreview(); $('ocrStatus').textContent=prevItems.length?`Pratinjau: ${analysis.items.length===prevItems.length&&analysis.items.length?analysis.summary:getReceiptCheck(raw, prevItems)}.`:'Belum ada barang yang dikenali. Periksa teks OCR.'; toast(`${prevItems.length} item siap diperiksa`);
      };
