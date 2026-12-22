// Saran transparan dan dinamis dari data lokal. Tidak pernah mengubah kuantitas stok.
const K_SUGGESTION_LIST = 'stok_hp_v4_suggestion_restock_list';
const suggestionEscape = value => esc(value == null ? '' : String(value));
const suggestionLoadList = () => {
  try {
    const parsed = JSON.parse(localStorage.getItem(K_SUGGESTION_LIST) || '[]');
    return Array.isArray(parsed) ? parsed.filter(x => x && typeof x.id === 'string') : [];
  } catch (_) { return []; }
};
const suggestionSourceLinks = keys => (keys || []).map(key => {
  const source = SUGGESTION_SOURCES[key];
  if (!source) return '';
  return `<a class="suggest-source-link" href="${suggestionEscape(source.url)}" target="_blank" rel="noopener noreferrer">${suggestionEscape(source.label)} ↗</a>`;
}).join('');
const suggestionConfidenceClass = item => /rendah/i.test(item.confidence || '') ? 'low' : /tinggi/i.test(item.confidence || '') ? 'high' : 'mid';
// Di APK sinyal stok dan prioritas dihitung inti Rust selama satu kali render; null = pakai JavaScript.
let suggestionNative = null;
const suggestionCategoryMatch = (inventory, item) => {
  const category = String(inventory?.category || '').toLowerCase();
  const name = String(inventory?.name || '').toLowerCase();
  const itemCats = item.inventoryCategories || [];
  return itemCats.some(word => category.includes(word) || name.includes(word));
};
const suggestionBoundaryMatch = (text, term) => {
  const safe = String(term).trim().replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  if (!safe) return false;
  try { return new RegExp(`(^|[^a-z0-9])${safe}(?=$|[^a-z0-9])`, 'i').test(text); } catch (_) { return false; }
};
const suggestionInventoryMatches = item => {
  if (!Array.isArray(items) || !(item.inventoryTerms || []).length) return [];
  return items.filter(stock => {
    if (!stock || !suggestionCategoryMatch(stock, item)) return false;
    const text = [stock.sku, stock.name, stock.category, stock.brand, stock.notes].filter(Boolean).join(' ');
    return item.inventoryTerms.some(term => suggestionBoundaryMatch(text, term));
  });
};
const suggestionThreshold = stock => {
  const fallback = typeof stockSettings === 'object' && stockSettings && Number.isFinite(Number(stockSettings.low)) ? Number(stockSettings.low) : 3;
  const raw = Number(stock.min_qty);
  return Number.isFinite(raw) && raw >= 0 ? raw : fallback;
};
const suggestionInventorySignal = item => {
  const fromRust = suggestionNative && suggestionNative.get(item.id);
  if (fromRust) return { ...fromRust.signal, matches: fromRust.signal.matches.map(row => ({ ...row, stock: items[row.index] })) };
  const matches = suggestionInventoryMatches(item);
  if (!matches.length) return { matches: [], rank: 0, label: 'Belum ada SKU kategori/model yang cocok terdeteksi di stok' };
  const rows = matches.map(stock => {
    const qty = Number(stock.qty);
    const safeQty = Number.isFinite(qty) ? qty : null;
    const threshold = suggestionThreshold(stock);
    return { stock, qty: safeQty, threshold, low: safeQty !== null && safeQty <= threshold };
  });
  const low = rows.some(row => row.low);
  const high = rows.some(row => row.qty !== null && row.qty > row.threshold);
  const label = low ? 'Ada SKU cocok di bawah/tepat ambang stok' : high ? 'SKU cocok terdeteksi, stok di atas ambang' : 'SKU cocok terdeteksi; jumlah belum terbaca';
  return { matches: rows, rank: low ? 1 : 0, label };
};
const suggestionEvidenceCount = item => (item.partEvidenceSources || []).filter(key => !!SUGGESTION_SOURCES[key]).length;
const suggestionPriority = item => {
  const fromRust = suggestionNative && suggestionNative.get(item.id);
  if (fromRust) return fromRust.priority;
  const stock = suggestionInventorySignal(item);
  const confidence = /rendah/i.test(item.confidence || '') ? 0 : /tinggi/i.test(item.confidence || '') ? 2 : 1;
  return stock.rank * 10000 + suggestionEvidenceCount(item) * 100 + confidence;
};
const suggestionCard = item => {
  const signal = suggestionInventorySignal(item);
  const models = (item.models || []).map(model => `<div class="suggest-model-row"><span>${suggestionEscape(model.name)}</span><code>${suggestionEscape(model.code)}</code></div>`).join('');
  const evidenceCount = suggestionEvidenceCount(item);
  const stockRows = signal.matches.map(({ stock, qty, threshold }) => `<span class="suggest-stock-row"><b>${suggestionEscape(stock.name || stock.sku || 'SKU toko')}</b><span>${qty == null ? 'qty tidak terbaca' : `${qty} unit`} · ambang ${threshold}</span></span>`).join('');
  const partRow = item.category === 'battery' ? `<div class="suggest-identity-field suggest-battery-code"><span>Model baterai</span><strong>${suggestionEscape(item.batteryModel || 'Perlu verifikasi')}</strong></div>` : '';
  return `<article class="suggest-card" data-suggestion-id="${suggestionEscape(item.id)}">
    <div class="suggest-card-top"><span class="suggest-kind ${item.category === 'lcd' ? 'lcd' : item.category === 'battery' ? 'battery' : 'other'}">${item.category === 'lcd' ? 'LCD / DISPLAY' : item.category === 'battery' ? 'BATERAI' : 'KOMPONEN LAIN'}</span><span class="suggest-confidence ${suggestionConfidenceClass(item)}">Bukti: ${suggestionEscape(item.confidence)}</span></div>
    <div class="suggest-priority" data-priority="${signal.rank ? 'stock-low' : 'catalog'}"><span class="suggest-priority-dot" aria-hidden="true"></span><span>${suggestionEscape(signal.label)}</span></div>
    <div class="suggest-identity">
      <div class="suggest-identity-field"><span>Merek / nama HP</span><strong>${suggestionEscape(item.deviceName || item.brand || 'Belum ditentukan')}</strong></div>
      <div class="suggest-identity-field"><span>Seri</span><strong>${suggestionEscape(item.seriesName || 'Perlu verifikasi')}</strong></div>
      <div class="suggest-identity-field suggest-model-field"><span>Model unit</span><div class="suggest-model-list">${models || '<div class="suggest-model-row"><span>Perlu diisi</span><code>belum terverifikasi</code></div>'}</div></div>
      ${partRow}
      <div class="suggest-identity-field"><span>Komponen saran</span><strong>${suggestionEscape(item.component || 'Perlu ditentukan')}</strong><small>${suggestionEscape(item.partModel || '')}</small></div>
    </div>
    <div class="suggest-rationale"><strong>Alasan &amp; relevansi</strong><p>${suggestionEscape(item.reason)}</p></div>
    <div class="suggest-local-signal"><strong>Sinyal stok toko</strong>${stockRows || `<p>${suggestionEscape(signal.label)}. Sinyal ini hanya membaca SKU/ambang lokal, bukan riwayat penjualan.</p>`}</div>
    <div class="suggest-warning"><strong>Peringatan kompatibilitas</strong><p>${suggestionEscape(item.caution)}</p></div>
    <p class="suggest-confidence-note">${suggestionEscape(item.confidenceNote)}</p>
    <div class="suggest-sources"><span>${evidenceCount} referensi langsung untuk kode/model · sumber diperiksa ${suggestionEscape(SUGGESTION_RESEARCH_DATE)}</span>${suggestionSourceLinks(item.sources)}</div>
    <button class="btn btn-sm btn-primary suggest-save-btn" type="button" data-save-suggestion="${suggestionEscape(item.id)}">Simpan kandidat restock</button>
  </article>`;
};
const suggestionRenderSaved = () => {
  const list = suggestionLoadList();
  $('suggestSavedCount').textContent = `${list.length} item`;
  $('suggestionSavedList').innerHTML = list.length ? list.map(entry => {
    const modelList = Array.isArray(entry.models) ? entry.models.map(m => `${m.name || ''} ${m.code || ''}`.trim()).join(' · ') : String(entry.models || '');
    const battery = entry.batteryModel ? ` · Baterai ${entry.batteryModel}` : '';
    const title = entry.deviceName ? `${entry.deviceName} · ${entry.component || entry.category}` : entry.title;
    return `<div class="suggest-saved-row"><div><strong>${suggestionEscape(title)}</strong><span>${suggestionEscape(entry.category)} · ${suggestionEscape(entry.seriesName || '')} · ${suggestionEscape(modelList)}${suggestionEscape(battery)} · disimpan ${suggestionEscape(new Date(entry.addedAt).toLocaleDateString('id-ID'))}</span></div><button class="btn btn-sm" type="button" data-remove-suggestion="${suggestionEscape(entry.id)}" aria-label="Hapus ${suggestionEscape(title)} dari daftar">Hapus dari daftar</button></div>`;
  }).join('') : '<div class="suggest-saved-empty">Belum ada kandidat. Pilih “Simpan kandidat restock” lalu konfirmasi untuk menambah pengingat.</div>';
  const saved = new Set(list.map(x => x.id));
  document.querySelectorAll('[data-save-suggestion]').forEach(button => {
    const already = saved.has(button.dataset.saveSuggestion);
    button.disabled = already;
    button.textContent = already ? 'Sudah di daftar' : 'Simpan kandidat restock';
    button.setAttribute('aria-label', already ? 'Kandidat sudah tersimpan' : `Simpan ${button.closest('.suggest-card')?.querySelector('.suggest-identity-field strong')?.textContent || 'kandidat'} ke daftar restock`);
  });
};
const suggestionRankNative = () => {
  const low = Number(stockSettings.low);
  if (typeof rustCall !== 'function' || !Number.isInteger(low) || low < 0 || !Array.isArray(items)) return null;
  const ranked = rustCall('suggestions', JSON.stringify(SUGGESTION_ITEMS), JSON.stringify(SUGGESTION_SOURCES), JSON.stringify(items), low);
  return ranked ? new Map(ranked.map(row => [row.id, row])) : null;
};
const suggestionRender = () => {
  suggestionNative = suggestionRankNative();
  const groups = { lcd: $('suggestionCardsLCD'), battery: $('suggestionCardsBattery'), other: $('suggestionCardsOther') };
  Object.entries(groups).forEach(([category, container]) => {
    if (!container) return;
    const candidates = SUGGESTION_ITEMS.filter(item => item.category === category).slice().sort((a, b) => suggestionPriority(b) - suggestionPriority(a));
    container.innerHTML = candidates.map(suggestionCard).join('');
    const count = document.querySelector(`[data-suggestion-count="${category}"]`);
    if (count) count.textContent = `${candidates.length} kandidat`;
  });
  suggestionNative = null;
  $('suggestionSources').innerHTML = `<p>Ditinjau ${suggestionEscape(SUGGESTION_RESEARCH_DATE)}. Jumlah sumber hanya menunjukkan referensi kode/model, bukan angka penjualan. Sumber resmi dipisahkan dari katalog/marketplace pihak ketiga.</p>${Object.values(SUGGESTION_SOURCES).map(source => `<a class="suggest-source-link" href="${suggestionEscape(source.url)}" target="_blank" rel="noopener noreferrer">${suggestionEscape(source.label)} ↗</a>`).join('')}`;
  suggestionRenderSaved();
};
const suggestionSaveConfirmed = id => {
  const item = SUGGESTION_ITEMS.find(x => x.id === id);
  if (!item) return;
  const list = suggestionLoadList();
  if (list.some(x => x.id === item.id)) { toast('Kandidat ini sudah ada di daftar restock.'); return; }
  const title = `${item.deviceName || item.brand} · ${item.component || 'Sparepart'}`;
  openConfirm('Simpan kandidat restock?', `Simpan “${title}” ke daftar pengingat? Ini hanya menyimpan kandidat lokal, tidak menambah SKU dan tidak mengubah jumlah stok.`, () => {
    const current = suggestionLoadList();
    if (current.some(x => x.id === item.id)) return;
    current.unshift((typeof rustCall === 'function' && rustCall('restockEntry', JSON.stringify(item), new Date().toISOString())) || suggestionRestockEntry(item));
    try { localStorage.setItem(K_SUGGESTION_LIST, JSON.stringify(current)); }
    catch (_) { toast('Penyimpanan penuh. Kandidat belum tersimpan.'); return; }
    suggestionRenderSaved();
    toast('Kandidat disimpan. Jumlah stok tidak berubah.');
  });
};
const suggestionRemoveConfirmed = id => {
  const entry = suggestionLoadList().find(x => x.id === id);
  if (!entry) return;
  openConfirm('Hapus dari daftar kandidat?', `Hapus “${entry.title}” dari daftar pengingat? Jumlah stok tidak berubah.`, () => {
    try { localStorage.setItem(K_SUGGESTION_LIST, JSON.stringify(suggestionLoadList().filter(x => x.id !== id))); }
    catch (_) { toast('Tidak dapat memperbarui daftar.'); return; }
    suggestionRenderSaved();
    toast('Kandidat dihapus dari daftar.');
  });
};
$('suggestionCardsLCD').addEventListener('click', event => {
  const button = event.target.closest('[data-save-suggestion]');
  if (button && !button.disabled) suggestionSaveConfirmed(button.dataset.saveSuggestion);
});
$('suggestionCardsBattery').addEventListener('click', event => {
  const button = event.target.closest('[data-save-suggestion]');
  if (button && !button.disabled) suggestionSaveConfirmed(button.dataset.saveSuggestion);
});
$('suggestionCardsOther').addEventListener('click', event => {
  const button = event.target.closest('[data-save-suggestion]');
  if (button && !button.disabled) suggestionSaveConfirmed(button.dataset.saveSuggestion);
});
$('suggestionSavedList').addEventListener('click', event => {
  const button = event.target.closest('[data-remove-suggestion]');
  if (button) suggestionRemoveConfirmed(button.dataset.removeSuggestion);
});
document.addEventListener('click', event => {
  if (event.target.closest('[data-view="viewSuggestions"]')) setTimeout(suggestionRender, 0);
});
suggestionRender();
