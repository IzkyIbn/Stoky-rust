// Daftar stok, filter, pencarian, analitik, riwayat
// Dimuat berurutan oleh index.html (skrip biasa, bukan modul, agar bisa dibuka langsung dari berkas).
      const thresholdLow = it => Math.max(0, Math.floor(Number(it?.min_qty ?? stockSettings.low) || 0));
      const thresholdSafe = it => Math.max(thresholdLow(it) + 1, Math.floor(Number(it?.safe_qty ?? stockSettings.safe) || 0));
      const statusOf = it => {
        const qty = Math.max(0, Number(it?.qty) || 0);
        if (qty <= 0) return 'OUT';
        if (qty <= thresholdLow(it)) return 'LOW';
        if (qty < thresholdSafe(it)) return 'WATCH';
        return 'OK';
      };
      const statusLabel = status => ({ OUT: 'Habis', LOW: 'Menipis', WATCH: 'Belum aman', OK: 'Aman' }[status] || '—');
      const statusBadgeClass = status => status === 'OUT' ? 'out' : status === 'LOW' ? 'low' : status === 'WATCH' ? 'watch' : 'ok';
      // Satu barang boleh kompatibel dengan beberapa merek, mis. "Oppo/Realme".
      // Hasilnya di-cache per barang: tiap render memanggil fungsi ini untuk baris tabel, kartu pencarian,
      // dan filter merek, padahal isinya hanya berubah bila nama/catatan/merek barang berubah.
      // Cache memakai WeakMap supaya tidak menambah kolom ke data barang (backup & CSV tetap bersih).
      const brandCache = new WeakMap();
      const brandSignature = (it) => `${it.name || ''}\u0000${it.notes || ''}\u0000${it.phone_brand || ''}\u0000${it.brand || ''}\u0000${it.part_brand || ''}`;
      const detectBrands = (it, part) => {
        const source = `${it.name || ''} ${it.notes || ''}`;
        const detected = (part ? PART_BRAND_ALIASES : PHONE_BRAND_ALIASES).filter(([, re]) => re.test(source)).map(([brand]) => brand);
        const manualField = part ? it.part_brand : (it.phone_brand || it.brand);
        const manual = String(manualField || '').split(/[;,/|]+/).map(v => canonicalBrand(v, part)).filter(Boolean);
        const unique = new Map();
        [...manual, ...detected].forEach(v => { const key = v.toLocaleLowerCase('id-ID'); if (v && !unique.has(key)) unique.set(key, v); });
        return [...unique.values()];
      };
      const cachedBrands = (it, part) => {
        if (!it || typeof it !== 'object') return detectBrands(it || {}, part);
        const sig = brandSignature(it);
        const hit = brandCache.get(it);
        const store = hit && hit.sig === sig ? hit : { sig, phone: undefined, part: undefined };
        const key = part ? 'part' : 'phone';
        if (!store[key]) store[key] = detectBrands(it, part);
        if (store !== hit) brandCache.set(it, store);
        return store[key];
      };
      const getItemBrands = (it) => cachedBrands(it, false);
      const getPartBrands = (it) => cachedBrands(it, true);
      const getFiltered = () => {
        const q = $('qInput').value.trim().toLowerCase(), cat = $('fCat').value, br = $('fBrand').value, st = $('fStatus').value;
        // Merek dibandingkan tanpa peduli huruf besar/kecil: barang bermerek "Itel" tetap muncul saat
        // filter "itel" dipilih, jadi chip merek tidak pernah tampak kosong.
        const brKey = brandKey(br);
        // Daftar sangat besar tetap disaring JavaScript: mengirim semuanya tiap ketikan terlalu berat.
        const native = typeof rustTx === 'function' && items.length <= 3000
          ? rustTx({ action: 'filter', items, query: $('qInput').value, category: cat, brand: br, status: st, low: stockSettings.low, safe: stockSettings.safe }) : null;
        if (native) return native.map(i => items[i]);
        return items.filter(it => (cat === 'ALL' || it.category === cat) && (br === 'ALL' || getItemBrands(it).some(b => brandKey(b) === brKey)) && (st === 'ALL' || (st === 'CRITICAL' ? statusOf(it) !== 'OK' : statusOf(it) === st)) &&
          (!q || it.name.toLowerCase().includes(q) || (it.sku || '').toLowerCase().includes(q) || (it.brand || '').toLowerCase().includes(q) || (it.part_brand || '').toLowerCase().includes(q) || (it.notes || '').toLowerCase().includes(q) || getItemBrands(it).some(b => b.toLowerCase().includes(q)) || getPartBrands(it).some(b => b.toLowerCase().includes(q))));
      };

      const saveRecent = () => {
        try { localStorage.setItem(K_RECENT, JSON.stringify(recentQ)); } catch (_) {}
      };

      const pushRecent = (q) => {
        const clean = String(q || '').trim(); if (clean.length < 2) return;
        recentQ = [clean, ...recentQ.filter(x => x.toLowerCase() !== clean.toLowerCase())].slice(0, 5);
        saveRecent();
      };

      // Daftar merek untuk filter: daftar resmi ditambah merek yang benar-benar tersimpan di data pengguna,
      // supaya merek apa pun yang sudah ada tidak pernah hilang dari pilihan filter.
      const brandOptions = () => {
        const native = typeof rustTx === 'function' ? rustTx({ action: 'brand-options', items }) : null;
        if (native) return native;
        const seen = new Map(BRANDS.map(b => [brandKey(b), b]));
        items.forEach(it => getItemBrands(it).forEach(b => { const k = brandKey(b); if (b && !seen.has(k)) seen.set(k, b); }));
        return [...seen.values()];
      };

      const renderChips = () => {
        // Riwayat pencarian: setiap item bisa dipakai lagi atau dihapus sendiri.
        const recentOut = [];
        if (recentQ.length) {
          recentOut.push('<div class="recent-head"><span class="chip-lbl">Pencarian Terakhir</span><button class="recent-clear-btn" type="button" data-clear-recent>Hapus semua</button></div>');
          recentQ.forEach((q, i) => recentOut.push(
            `<span class="recent-chip"><button class="recent-query" type="button" data-qchip="${esc(q)}">${esc(q)}</button><button class="recent-remove" type="button" data-remove-recent="${i}" aria-label="Hapus pencarian ${esc(q)}" title="Hapus">&times;</button></span>`
          ));
        }
        $('chipsRow').innerHTML = recentOut.join('');
        $('chipsRow').classList.toggle('hidden', recentQ.length === 0);

        // Kategori dan merek sekarang berupa tombol yang langsung menerapkan filter.
        const activeCat = $('fCat').value;
        const activeBrand = $('fBrand').value;
        $('categoryButtons').innerHTML =
          `<button class="filter-option ${activeCat === 'ALL' ? 'active' : ''}" type="button" data-filter-cat="ALL" aria-pressed="${activeCat === 'ALL'}">Semua</button>` +
          CATS.map(c => `<button class="filter-option ${activeCat === c ? 'active' : ''}" type="button" data-filter-cat="${esc(c)}" aria-pressed="${activeCat === c}">${esc(c)}</button>`).join('');
        $('brandButtons').innerHTML =
          `<button class="filter-option ${activeBrand === 'ALL' ? 'active' : ''}" type="button" data-filter-brand="ALL" aria-pressed="${activeBrand === 'ALL'}">Semua</button>` +
          brandOptions().map(b => `<button class="filter-option ${activeBrand === b ? 'active' : ''}" type="button" data-filter-brand="${esc(b)}" aria-pressed="${activeBrand === b}">${esc(b)}</button>`).join('');
      };

      const closePopovers = () => { $('invPopover').classList.remove('open'); $('cartPopover').classList.remove('open'); invIdx = -1; cartIdx = -1; };
      const renderPopover = (popId, q, idx, mode) => {
        const pop = $(popId), term = String(q || '').trim().toLowerCase();
        if (!term) { pop.classList.remove('open'); return; }
        const matches = items.filter(it => it.name.toLowerCase().includes(term) || (it.sku || '').toLowerCase().includes(term) || (it.brand || '').toLowerCase().includes(term) || (it.part_brand || '').toLowerCase().includes(term) || getItemBrands(it).some(b => b.toLowerCase().includes(term)) || getPartBrands(it).some(b => b.toLowerCase().includes(term))).slice(0, 7);
        if (!matches.length) { pop.innerHTML = `<div class="pop-head"><span>Pencarian</span><span>0 hasil</span></div><div class="empty" style="padding:16px">Tidak ada barang cocok.</div>`; pop.classList.add('open'); return; }
        const showCost = mode !== 'CART' || cartMode === 'IN';
        pop.innerHTML = `<div class="pop-head"><span>Saran ${mode === 'CART' ? 'Kasir' : 'Inventaris'}</span><span>${matches.length} hasil &bull; Enter</span></div>` +
          matches.map((it, i) => `<button class="pop-item ${i === idx ? 'active' : ''}" type="button" data-mode="${mode}" data-id="${esc(it.id)}">
            <div class="pop-top"><div class="item-title item-name-wrap">${hl(it.name, q)}</div><span class="badge ${statusBadgeClass(statusOf(it))}">${it.qty} pcs · ${statusLabel(statusOf(it))}</span></div>
            <div class="pop-meta"><span class="pill pill-accent mono">${hl(it.sku, q)}</span><span>${esc(getItemBrands(it).join(' / ') || it.brand || '')}</span>${showCost ? `<span class="pop-cost num">Modal ${rp(it.buy_price)}</span>` : ''}<strong class="num" style="color:var(--text)">${rp(it.sell_price)}</strong></div>
          </button>`).join('');
        pop.classList.add('open');
      };

      const renderInventory = () => {
        let units = 0, ok = 0, low = 0, watch = 0, out = 0, cost = 0, sell = 0;
        for (const it of items) {
          units += it.qty; cost += it.qty * it.buy_price; sell += it.qty * it.sell_price;
          const s = statusOf(it); if (s === 'OUT') out++; else if (s === 'LOW') low++; else if (s === 'WATCH') watch++; else ok++;
        }
        const total = Math.max(1, items.length);
        $('stockThresholdHint').textContent = `Default barang baru: menipis ≤${stockSettings.low} pcs · aman ≥${stockSettings.safe} pcs. Per barang bisa berbeda.`;
        $('kpiSku').textContent = items.length;
        $('kpiUnitsSub').textContent = `${units} pcs total`;
        $('kpiOk').textContent = ok;
        $('kpiLow').textContent = low + watch + out;
        $('kpiOutSub').textContent = `${low} menipis · ${watch} belum aman · ${out} habis`;
        $('kpiAsset').textContent = rp(cost);
        $('kpiMarginSub').textContent = `Margin: ${rp(sell - cost)}`;
        $('segOk').style.width = `${(ok / total) * 100}%`;
        $('segLow').style.width = `${((low + watch) / total) * 100}%`;
        $('segOut').style.width = `${(out / total) * 100}%`;
        $('healthText').textContent = `${items.length ? Math.round((ok / total) * 100) : 0}% aman`;

        const stVal = $('fStatus').value;
        document.querySelectorAll('[data-kpi]').forEach(tile => tile.classList.toggle('active-filter', tile.dataset.kpi === stVal));
        document.querySelectorAll('[data-stock-filter]').forEach(btn => btn.classList.toggle('active', btn.dataset.stockFilter === stVal));

        const SEARCH_CARD_LIMIT = 80;   // batasi kartu yang digambar agar HP tetap lancar pada stok ribuan
        const qRaw = $('qInput').value.trim();
        $('qClearBtn').classList.toggle('hidden', qRaw.length === 0);
        const filtered = getFiltered();
        $('metaCount').textContent = `Menampilkan ${filtered.length} dari ${items.length} item`;
        $('emptyState').classList.toggle('hidden', filtered.length > 0);
        const hasSearchCriteria = Boolean(qRaw || $('fCat').value !== 'ALL' || $('fBrand').value !== 'ALL' || $('fStatus').value !== 'ALL');
        $('searchCount').textContent = hasSearchCriteria ? `${filtered.length} hasil${qRaw ? ` untuk “${qRaw}”` : ' sesuai filter'}${filtered.length > SEARCH_CARD_LIMIT ? ` · menampilkan ${SEARCH_CARD_LIMIT} teratas, persempit kata kunci` : ''}` : `${items.length} produk tersedia untuk dicari`;
        $('searchEmpty').classList.toggle('hidden', hasSearchCriteria && filtered.length > 0);
        $('searchEmpty').textContent = !hasSearchCriteria ? 'Mulai dengan mengetik nama barang, SKU, atau merek.' : (filtered.length ? '' : 'Tidak ada barang yang cocok. Coba kata kunci atau filter lain.');
        $('searchResults').innerHTML = hasSearchCriteria ? filtered.slice(0, SEARCH_CARD_LIMIT).map(it => {
          const s = statusOf(it);
          return `<article class="search-result-card"><div class="search-result-top"><div class="item-name-wrap"><h3>${hl(it.name, qRaw)}</h3><span class="search-result-sku mono">${hl(it.sku, qRaw)}</span></div><span class="badge ${statusBadgeClass(s)}">${statusLabel(s)} · ${it.qty} pcs</span></div><div class="search-result-tags"><span class="pill">${esc(it.category)}</span>${[...getItemBrands(it), ...getPartBrands(it)].map(b => `<span class="pill">${esc(b)}</span>`).join('')}</div><div class="search-result-foot"><div class="search-prices"><div><span>Harga modal</span><strong class="num">${rp(it.buy_price)}</strong></div><div><span>Harga jual</span><strong class="num">${rp(it.sell_price)}</strong></div></div><button class="btn btn-sm btn-soft" type="button" data-search-manage="${esc(it.id)}">Kelola Stok</button></div></article>`;
        }).join('') : '';
        $('tbody').innerHTML = filtered.map(it => {
          const s = statusOf(it);
          return `<tr data-row-id="${esc(it.id)}">
            <td class="td-name"><div class="item-title item-name-wrap">${hl(it.name, qRaw)}</div><div class="item-sub mono item-name-wrap">${hl(it.sku, qRaw)}${it.notes ? ' &bull; ' + esc(it.notes) : ''}</div></td>
            <td class="td-tags"><span class="pill">${esc(it.category)}</span>${[...getItemBrands(it), ...getPartBrands(it)].map(b => `<span class="pill">${esc(b)}</span>`).join('')}</td>
            <td class="td-prices text-right num"><span class="m-lbl">Modal: </span>${rp(it.buy_price)}</td>
            <td class="td-prices text-right num" style="font-weight:700;color:var(--accent)"><span class="m-lbl">Jual: </span>${rp(it.sell_price)}</td>
            <td class="td-qty text-center"><div class="stepper"><button class="step-btn" type="button" data-act="dec" data-id="${esc(it.id)}">&minus;</button><span class="step-val num">${it.qty}</span><button class="step-btn" type="button" data-act="inc" data-id="${esc(it.id)}">+</button></div></td>
            <td class="td-status text-center"><span class="badge ${statusBadgeClass(s)}">${statusLabel(s)}</span><small class="threshold-note">Aman ≥${thresholdSafe(it)} · tipis ≤${thresholdLow(it)}</small></td>
            <td class="td-act text-right"><div class="row-acts">
              <button class="ico-btn" type="button" data-act="cart" data-id="${esc(it.id)}" title="Kasir">+</button>
              <button class="ico-btn" type="button" data-act="edit" data-id="${esc(it.id)}" title="Edit"><svg class="gl" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z" /><path d="m15 5 4 4" /></svg></button>
              <button class="ico-btn del" type="button" data-act="del" data-id="${esc(it.id)}" title="Hapus"><svg class="gl" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 6h18" /><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6" /><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2" /><line x1="10" x2="10" y1="11" y2="17" /><line x1="14" x2="14" y1="11" y2="17" /></svg></button>
            </div></td>
          </tr>`;
        }).join('');
        renderChips();
      };

      const renderCart = () => {
        $('cartPick').innerHTML = '<option value="">+ Pilih barang dari daftar...</option>' + items.map(it => `<option value="${esc(it.id)}">${esc(it.sku)} — ${esc(it.name)} (${it.qty})</option>`).join('');
        $('scanClearBtn').classList.toggle('hidden', $('scanInput').value.trim().length === 0);
        const totQty = cart.reduce((a, c) => a + c.qty, 0);
        [$('railBadge'), $('mobBadge')].forEach(b => { b.textContent = totQty; b.classList.toggle('hidden', totQty === 0); });
        $('checkoutBtn').disabled = cart.length === 0;
        $('sumMode').textContent = cartMode === 'OUT' ? 'Keluar / Jual' : 'Masuk / Restock';
        let cost = 0, sell = 0;
        $('cartEmpty').classList.toggle('hidden', cart.length > 0);
        $('cartList').innerHTML = cart.map(c => {
          const it = items.find(x => x.id === c.id); if (!it) return '';
          const up = cartMode === 'OUT' ? it.sell_price : it.buy_price;
          cost += c.qty * it.buy_price; sell += c.qty * it.sell_price;
          return `<div class="cart-row">
            <div><div class="item-title item-name-wrap">${esc(it.name)}</div><div class="item-sub mono">${esc(it.sku)} &bull; ${rp(up)} / pcs</div><div class="item-sub cart-stock">Stok saat ini: <strong>${Number(it.qty) || 0}</strong> pcs</div></div>
            <div class="cart-bottom"><strong class="num" style="color:var(--accent)">Subtotal: ${rp(up * c.qty)}</strong><div class="stepper"><button class="step-btn" type="button" data-ca="dec" data-id="${esc(c.id)}">&minus;</button><span class="step-val num">${c.qty}</span><button class="step-btn" type="button" data-ca="inc" data-id="${esc(c.id)}">+</button><button class="ico-btn del" type="button" data-ca="rem" data-id="${esc(c.id)}">&times;</button></div></div>
          </div>`;
        }).join('');
        $('sumQty').textContent = `${cart.length} item (${totQty} pcs)`;
        $('sumCost').textContent = rp(cost);
        $('sumMargin').textContent = cartMode === 'OUT' ? rp(sell - cost) : '-';
        $('sumTotal').textContent = rp(cartMode === 'OUT' ? sell : cost);
      };

      const renderAnalytics = () => {
        const map = {};
        items.forEach(it => {
          if (!map[it.category]) map[it.category] = { qty: 0, asset: 0, margin: 0 };
          map[it.category].qty += it.qty;
          map[it.category].asset += it.qty * it.buy_price;
          map[it.category].margin += it.qty * (it.sell_price - it.buy_price);
        });
        const maxA = Math.max(1, ...Object.values(map).map(v => v.asset));
        $('catBars').innerHTML = CATS.map(c => {
          const d = map[c] || { qty: 0, asset: 0, margin: 0 };
          return `<div class="bar-row"><div class="bar-head"><span>${esc(c)} (${d.qty} pcs)</span><span class="num">${rp(d.asset)}</span></div><div class="bar-track"><div class="bar-fill" style="width:${Math.round(d.asset / maxA * 100)}%"></div></div><div class="bar-sub"><span>Modal tertanam</span><span class="num" style="color:var(--ok)">Margin potensial: ${rp(d.margin)}</span></div></div>`;
        }).join('');

        const critical = items.filter(it => statusOf(it) !== 'OK');
        const native = typeof rustTx === 'function' ? rustTx({ action: 'dashboard', items, low: stockSettings.low, safe: stockSettings.safe }) : null;
        const plan = native ? native.plan.map(p => ({ it: items[p.index], target: p.target, need: p.need, spend: p.spend, out: p.out })) : critical.map(it => {
          const target = thresholdSafe(it);
          const need = Math.max(0, target - Number(it.qty || 0));
          return { it, target, need, spend: need * Number(it.buy_price || 0), out: Number(it.qty || 0) <= 0 };
        }).filter(x => x.need > 0).sort((a,b) => Number(b.out)-Number(a.out) || b.need-a.need || b.spend-a.spend);
        const totalUnits = plan.reduce((sum,x)=>sum+x.need,0);
        const totalSpend = plan.reduce((sum,x)=>sum+x.spend,0);
        $('smartRestockPcs').textContent = `${totalUnits} pcs`;
        $('smartRestockCost').textContent = rp(totalSpend);
        $('smartCriticalCount').textContent = `${critical.length} item`;
        if (!items.length) {
          $('smartSignalBadge').textContent = 'MENUNGGU DATA STOK';
          $('smartHeadline').textContent = 'Tambahkan stok untuk mulai dianalisis';
          $('smartNarrative').textContent = 'Dashboard akan menghitung kesehatan stok dan kebutuhan top-up dari data barang yang kamu masukkan.';
        } else if (critical.some(it => statusOf(it) === 'OUT')) {
          const outCount = critical.filter(it => statusOf(it) === 'OUT').length;
          $('smartSignalBadge').textContent = 'PERLU TINDAKAN';
          $('smartHeadline').textContent = `${outCount} SKU habis, prioritaskan pengisian`;
          $('smartNarrative').textContent = `Rencana top-up ${totalUnits} pcs agar stok kembali mencapai batas aman membutuhkan estimasi modal ${rp(totalSpend)}.`;
        } else if (critical.length) {
          $('smartSignalBadge').textContent = 'PANTAU STOK';
          $('smartHeadline').textContent = `${critical.length} SKU belum mencapai batas aman`;
          $('smartNarrative').textContent = `Pertimbangkan top-up ${totalUnits} pcs agar kembali ke stok aman; estimasi modal ${rp(totalSpend)}.`;
        } else {
          $('smartSignalBadge').textContent = 'KONDISI TERJAGA';
          $('smartHeadline').textContent = 'Semua SKU sudah mencapai batas aman';
          $('smartNarrative').textContent = 'Belum ada kebutuhan top-up berdasarkan ambang stok minimum yang tersimpan.';
        }
        $('lowList').innerHTML = plan.length ? plan.slice(0,6).map(({it,target,need,spend,out}) => `<div class="list-row restock-row"><div style="min-width:0;flex:1"><div class="item-title item-name-wrap">${esc(it.name)}</div><div class="item-sub mono">${esc(it.sku)} · perlu +${need} pcs${out ? ' · stok habis' : ''}</div><div class="restock-cost">Estimasi modal: ${rp(spend)}</div></div><span class="badge ${out ? 'out' : 'low'}">${it.qty} / ${target} pcs</span></div>`).join('') : '<div class="empty">Tidak ada restock prioritas, semua stok berada di atas batas minimum.</div>';
        if (plan.length > 6) $('lowList').insertAdjacentHTML('beforeend', `<div class="restock-more">+ ${plan.length - 6} SKU prioritas lainnya</div>`);

        const topCategory = Object.entries(map).sort((a,b)=>b[1].asset-a[1].asset)[0];
        if (topCategory) {
          $('smartNarrative').textContent += ` Modal stok terbesar saat ini ada di kategori ${topCategory[0]} (${rp(topCategory[1].asset)}).`;
          $('catBars').setAttribute('aria-label', `Kategori dengan modal stok terbesar saat ini: ${topCategory[0]}, ${rp(topCategory[1].asset)}`);
        }
      };

      const getFilteredLogs = () => {
        const f = $('logFilter').value, q = $('logSearch').value.trim().toLowerCase();
        return logs.filter(l => (f === 'ALL' || l.kind === f) && (!q || l.text.toLowerCase().includes(q) || l.ts.toLowerCase().includes(q)));
      };
      const renderLogs = () => {
        const list = getFilteredLogs();
        $('logEmpty').classList.toggle('hidden', list.length > 0);
        $('logList').innerHTML = list.map(l => `<div class="list-row"><span class="dot ${esc(l.dot)}"></span><div style="min-width:0;flex:1"><div class="item-name-wrap" style="font-weight:600">${esc(l.text)}</div><div class="mono" style="font-size:11px;color:var(--muted)">${esc(l.ts)} &bull; ${esc(l.kind)}</div></div></div>`).join('');
      };

      const renderAll = () => { save(); renderInventory(); renderCart(); renderAnalytics(); renderLogs(); if (typeof renderSmartStockHealth === 'function') renderSmartStockHealth(); };

      // Perubahan pada tab/aplikasi lain disinkronkan otomatis, terutama saat layar Kasir sedang terbuka.
      window.addEventListener('storage', (event) => {
        if (event.newValue === null) forgetSavedData(event.key);
        if (event.key !== K_ITEMS) return;
        let updatedItems;
        try {
          updatedItems = event.newValue === null ? SEED.map(item => ({ ...item })) : JSON.parse(event.newValue);
        } catch (_) { return; }
        if (!Array.isArray(updatedItems) || updatedItems.some(item => !item || typeof item !== 'object' || item.id === undefined)) return;
        normalizeStockNumbers(updatedItems);
        items = updatedItems;
        const knownIds = new Set(items.map(item => item.id));
        cart = cart.filter(line => knownIds.has(line.id));
        renderAll();
      });
