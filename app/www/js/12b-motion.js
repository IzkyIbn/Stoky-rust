// Gerak tampilan: penanda tab yang meluncur dan angka Home yang menghitung naik. Tidak menyentuh data.
(() => {
  const nav = document.querySelector('.bottom-nav');
  if (!nav || typeof MutationObserver === 'undefined') return;
  const pill = document.createElement('span');
  pill.className = 'nav-pill'; pill.setAttribute('aria-hidden', 'true'); nav.appendChild(pill); nav.classList.add('has-pill');
  const place = () => {
    const tab = nav.querySelector('.m-tab.active');
    if (!tab || !tab.offsetWidth) return;
    pill.style.width = `${tab.offsetWidth}px`; pill.style.height = `${tab.offsetHeight}px`;
    pill.style.top = `${tab.offsetTop}px`; pill.style.transform = `translateX(${tab.offsetLeft}px)`;
  };
  new MutationObserver(place).observe(nav, { subtree: true, attributes: true, attributeFilter: ['class'] });
  window.addEventListener('resize', place);
  requestAnimationFrame(place);

  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  ['kpiSku', 'kpiOk', 'kpiLow'].forEach(id => {
    const el = document.getElementById(id), end = Number(el && el.textContent);
    if (!end) return;
    const start = performance.now();
    let last = el.textContent;
    const step = now => {
      if (el.textContent !== last) return; // data berubah: biarkan nilai baru
      const t = Math.max(0, Math.min(1, (now - start) / 700));
      el.textContent = last = String(Math.round(end * (1 - Math.pow(1 - t, 3))));
      if (t < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  });
})();
