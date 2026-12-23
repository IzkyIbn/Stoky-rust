// Penangkap error global: pesan jelas untuk pengguna + catatan di perangkat (30 terakhir, kunci "stokhp_error_log").
// Data stok tidak disentuh oleh penangkap ini.
(() => {
  const KEY = 'stokhp_error_log';
  const show = (msg) => {
    let b = document.getElementById('errBanner');
    if (!b) { b = document.createElement('div'); b.id = 'errBanner'; b.setAttribute('role', 'alert');
      b.style.cssText = 'position:fixed;left:8px;right:8px;bottom:8px;z-index:99999;background:#7f1d1d;color:#fff;padding:10px 12px;border-radius:10px;font:13px/1.4 system-ui,sans-serif;box-shadow:0 6px 24px rgba(0,0,0,.3)';
      document.body.appendChild(b); }
    b.textContent = 'Terjadi kesalahan: ' + msg + ' — data stok tidak terhapus. Muat ulang halaman bila tampilan tidak normal.';
    clearTimeout(b._t); b._t = setTimeout(() => b.remove(), 12000);
  };
  const log = (m, src, line) => { try { const a = JSON.parse(localStorage.getItem(KEY) || '[]'); a.push({ t: new Date().toISOString(), m: String(m).slice(0, 300), src: String(src || '').split('/').pop(), line }); localStorage.setItem(KEY, JSON.stringify(a.slice(-30))); } catch (_) {} };
  window.addEventListener('error', (e) => {
    const t = e.target;
    if (t && t !== window && (t.src || t.href)) { const f = String(t.src || t.href).split('/').pop(); log('Gagal memuat berkas ' + f, f); show('berkas ' + f + ' gagal dimuat. Pastikan folder js/ dan css/ ikut tersalin.'); return; }
    log(e.message, e.filename, e.lineno); show(e.message + (e.filename ? ' [' + e.filename.split('/').pop() + ':' + e.lineno + ']' : ''));
  }, true);
  window.addEventListener('unhandledrejection', (e) => { const m = (e.reason && e.reason.message) || String(e.reason); log(m, 'promise'); show(m); });
})();
