// Panel "Kesehatan Data" di Dashboard: SKU kembar, baris kembar, dan perbaikan satu tombol.
// Dimuat terakhir oleh index.html setelah 11-suggestions.js. Tidak pernah mengubah stok tanpa konfirmasi.
      const smartHealthEscape = value => esc(value == null ? '' : String(value));
      const smartHealthChip = text => `<span class="smart-health-chip">${smartHealthEscape(text)}</span>`;
      const renderSmartStockHealth = () => {
        const box = $('smartStockHealth'); if (!box) return;
        const summary = skuHealthSummary(items);
        if (!items.length) { box.classList.add('hidden'); box.innerHTML = ''; return; }
        box.classList.remove('hidden');
        const blocks = [];
        if (summary.missing) {
          blocks.push(`<div class="smart-health-block warn">
            <div class="smart-health-copy"><strong>${summary.missing} barang tanpa kode SKU</strong>
              <span>Barang tanpa kode sulit dicari dan tidak bisa dilabeli. Isi otomatis dari nomor lanjutan (${smartHealthEscape(formatSku(summary.nextSku))}).</span></div>
            <button class="btn btn-sm btn-soft" type="button" data-smart-act="fill-sku">Isi SKU Otomatis</button></div>`);
        }
        if (summary.duplicates.length) {
          const detail = summary.duplicates.slice(0, 3).map(d => `${smartHealthEscape(d.sku)} ×${d.count}`).join(', ');
          blocks.push(`<div class="smart-health-block warn">
            <div class="smart-health-copy"><strong>${summary.duplicates.length} kode SKU kembar</strong>
              <span>${summary.duplicateRows} baris memakai kode yang sama (${detail}${summary.duplicates.length > 3 ? ', …' : ''}). Nomor kembar membuat label, barcode, dan pencarian menunjuk barang yang salah.</span></div>
            <button class="btn btn-sm btn-soft" type="button" data-smart-act="fix-sku">Rapikan SKU</button></div>`);
        }
        if (summary.mergeCandidates.length) {
          const rows = summary.mergeCandidates.slice(0, 3).map(candidate => `<div class="smart-health-row">
              <div><strong>${smartHealthEscape(candidate.name)}</strong>
                <span>${candidate.count} baris · ${candidate.qty} pcs · modal ${candidate.modals.map(m => rp(m)).join(' + ')}${candidate.skus.length ? ` · SKU ${candidate.skus.map(smartHealthEscape).join(', ')}` : ''}</span></div>
              <button class="btn btn-sm btn-soft" type="button" data-smart-merge="${smartHealthEscape(candidate.key)}">Gabungkan</button></div>`).join('');
          blocks.push(`<div class="smart-health-block info">
            <div class="smart-health-copy"><strong>${summary.mergeCandidates.length} barang punya baris kembar</strong>
              <span>Nama dan model sama. Gabungkan supaya stok, modal, dan margin dihitung sekali saja.</span></div>
            <button class="btn btn-sm btn-primary" type="button" data-smart-act="merge-all">Gabungkan Semua</button></div>
            <div class="smart-health-rows">${rows}${summary.mergeCandidates.length > 3 ? `<div class="smart-health-more">+${summary.mergeCandidates.length - 3} kandidat lain</div>` : ''}</div>`);
        }
        if (!summary.duplicates.length && !summary.missing && !summary.mergeRows) {
          blocks.push(`<div class="smart-health-block ok"><div class="smart-health-copy"><strong>Data stok rapi</strong>
            <span>${summary.total} SKU unik${summary.sequential ? ', bernomor urut tanpa kembar' : ''}. Nomor berikutnya untuk impor baru: ${smartHealthEscape(formatSku(summary.nextSku))}.</span></div></div>`);
        }
        blocks.push(`<div class="smart-health-foot">
          <span>Nomor SKU berikutnya otomatis: <b class="mono">${smartHealthEscape(formatSku(summary.nextSku))}</b> · impor nota/CSV tidak pernah mengulang nomor lama.</span>
          <button class="btn btn-sm btn-soft" type="button" data-smart-act="clean-csv">Ekspor CSV Bersih</button></div>`);
        box.innerHTML = `<div class="smart-health-head"><span class="eyebrow">KESEHATAN DATA</span>${summary.problems ? `<span class="smart-health-badge">${summary.problems} masalah</span>` : '<span class="smart-health-badge ok">bersih</span>'}</div>${blocks.join('')}`;
      };
      const smartHealthLog = (text, kind) => { if (typeof addLog === 'function') addLog(text, kind || 'EDIT'); };
      // Isi SKU barang yang masih kosong dengan nomor lanjutan; nomor yang sudah ada tidak disentuh.
      const smartHealthFillSku = () => {
        const missing = itemsWithoutSku(items);
        if (!missing.length) { toast('Semua barang sudah punya kode SKU'); renderSmartStockHealth(); return; }
        const start = formatSku(nextSkuNumber(items));
        openConfirm('Isi SKU otomatis?',
          `${missing.length} barang tanpa kode diberi nomor lanjutan mulai ${start}. Nomor SKU yang sudah dipakai tidak diubah dan tetap unik. Lanjutkan?`,
          () => {
            const allocator = makeSkuAllocator(items);
            missing.forEach(item => { item.sku = allocator.next(); });
            renderAll();
            smartHealthLog(`Isi SKU otomatis: ${missing.length} barang diberi nomor lanjutan dari ${start}`, 'EDIT');
            toast(`SKU diisi otomatis · ${missing.length} barang`);
          });
      };
      const smartHealthFixSku = () => openConfirm('Rapikan nomor SKU?',
        `Semua ${items.length} SKU diurutkan ulang menjadi ${formatSku(1)} sampai ${formatSku(items.length)} tanpa kembar. Stok, modal, dan nama barang tidak berubah. Lanjutkan?`,
        () => {
          const result = repairSkuSequence(items);
          items = result.items;
          renderAll();
          smartHealthLog(`Rapikan SKU: ${result.changed} nomor diubah, urut ${formatSku(1)}–${formatSku(items.length)}`, 'EDIT');
          toast(`SKU dirapikan · ${result.changed} nomor berubah`);
        });
      const smartHealthMergeGroup = key => {
        const group = findMergeCandidates(items).find(candidate => candidate.key === key);
        if (!group) { toast('Baris kembar sudah tidak ada'); renderSmartStockHealth(); return; }
        const preview = mergeStockRows(group.rows);
        openConfirm('Gabungkan baris kembar?',
          `"${group.name}" ${group.count} baris digabung jadi satu: stok ${preview.qty} pcs, modal rata-rata berbobot ${rp(preview.buy_price)} (dari ${group.modals.map(m => rp(m)).join(' + ')}). SKU terkecil yang dipertahankan: ${preview.sku}. Lanjutkan?`,
          () => {
            const removed = new Set(group.rows.slice(1));
            items = items.map(item => (removed.has(item) ? null : (item === group.rows[0] ? preview : item))).filter(Boolean);
            cart = cart.filter(entry => items.some(item => item.id === entry.id));
            renderAll();
            smartHealthLog(`Gabung ${group.count} baris ${preview.name} → ${preview.qty} pcs @ ${rp(preview.buy_price)}`);
            toast(`${group.name} digabung jadi satu baris`);
          });
      };
      const smartHealthMergeAll = () => {
        const result = consolidateStockRows(items);
        if (!result.merged.length) { toast('Tidak ada baris kembar'); renderSmartStockHealth(); return; }
        const detail = result.merged.map(entry => `${entry.name} (${entry.rows} baris → ${entry.qty} pcs @ ${rp(entry.buy_price)})`).join('; ');
        openConfirm('Gabungkan semua baris kembar?',
          `${result.merged.length} barang digabung menjadi satu baris masing-masing: ${detail}. Modal menjadi rata-rata berbobot stok dan SKU terkecil dipertahankan. Lanjutkan?`,
          () => {
            items = result.items;
            cart = cart.filter(entry => items.some(item => item.id === entry.id));
            renderAll();
            smartHealthLog(`Gabung ${result.merged.length} barang kembar (${result.removedIds.length} baris dihapus)`);
            toast(`${result.merged.length} barang digabung`);
          });
      };
      const smartHealthCleanCsv = async () => {
        const summary = skuHealthSummary(items);
        const run = async () => {
          try {
            const { csv, rows, items: cleaned } = buildCleanStockCsv(items);
            const result = await saveCsvFile('stok-hp-bersih.csv', '\uFEFF' + csv);
            if (result && result.saved === false) { toast('Penyimpanan CSV dibatalkan'); return; }
            smartHealthLog(`Ekspor CSV bersih (${rows} baris, format template-stokhp.csv v1)`, 'BACKUP');
            toast(`CSV bersih siap: ${rows} baris, SKU ${formatSku(1)}–${formatSku(cleaned.length)}`);
          } catch (err) { console.error(err); toast('CSV bersih gagal disimpan. Coba lagi.'); }
        };
        if (!summary.duplicates.length && !summary.mergeRows) { await run(); return; }
        openConfirm('Ekspor CSV bersih?',
          `File CSV akan berisi ${summary.total - summary.mergeRows + summary.mergeCandidates.length} baris: baris kembar digabung dan SKU diurutkan ulang tanpa kembar. Data di aplikasi tidak berubah, hanya file CSV-nya. Lanjutkan?`,
          () => { run(); });
      };
      const smartStockHealth = $('smartStockHealth');
      if (smartStockHealth) {
        smartStockHealth.addEventListener('click', event => {
          const groupButton = event.target.closest('[data-smart-merge]');
          if (groupButton) { smartHealthMergeGroup(groupButton.dataset.smartMerge); return; }
          const button = event.target.closest('[data-smart-act]');
          if (!button) return;
          if (button.dataset.smartAct === 'fix-sku') smartHealthFixSku();
          else if (button.dataset.smartAct === 'fill-sku') smartHealthFillSku();
          else if (button.dataset.smartAct === 'merge-all') smartHealthMergeAll();
          else if (button.dataset.smartAct === 'clean-csv') smartHealthCleanCsv();
        });
      }
      renderSmartStockHealth();
