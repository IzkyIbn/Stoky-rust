"""Deterministic UI monkey test for the Stoky browser app.

Run from the app directory while a static server is listening on port 8765:
    python3 -m http.server 8765 --directory www
    python3 tests/e2e/monkey.py 320
"""
import random
import re
import sys
from playwright.sync_api import sync_playwright

URL = "http://127.0.0.1:8765/index.html"
WIDTH = int(sys.argv[1]) if len(sys.argv) > 1 else 390
HEIGHT = 844
SEED = 26032026 + WIDTH
FAILURES = []
PAGE_ERRORS = []
DIALOGS = []


def check(name, condition, detail=""):
    status = "PASS" if condition else "FAIL"
    print(status, name, "" if condition else detail)
    if not condition:
        FAILURES.append((name, detail))


def visible(locator):
    try:
        return locator.is_visible()
    except Exception:
        return False


with sync_playwright() as pw:
    browser = pw.chromium.launch()
    context = browser.new_context(
        viewport={"width": WIDTH, "height": HEIGHT},
        device_scale_factor=1,
        is_mobile=WIDTH <= 412,
        has_touch=WIDTH <= 412,
    )
    page = context.new_page()
    page.on("pageerror", lambda error: PAGE_ERRORS.append(str(error)))
    page.on("dialog", lambda dialog: (DIALOGS.append(dialog.message), dialog.accept()))
    page.goto(URL, wait_until="load")
    page.wait_for_timeout(150)

    # Verify both search controls at the narrow target viewport.
    page.evaluate("switchView('viewSearch')")
    search = page.locator("#qInput")
    check("kolom pencarian stok terlihat", visible(search))
    check("placeholder pencarian tersedia", bool(search.get_attribute("placeholder")))
    check("kolom pencarian cukup lebar", search.evaluate("(e) => e.clientWidth >= 72"), search.evaluate("(e) => e.clientWidth"))

    page.evaluate("switchView('viewCart')")
    scan = page.locator("#scanInput")
    check("kolom pencarian kasir terlihat", visible(scan))
    check("placeholder kasir tersedia", bool(scan.get_attribute("placeholder")))
    check("kolom kasir cukup lebar", scan.evaluate("(e) => e.clientWidth >= 72"), scan.evaluate("(e) => e.clientWidth"))

    overflow = page.evaluate("document.documentElement.scrollWidth - window.innerWidth")
    check("tidak ada overflow horizontal", overflow <= 1, overflow)

    # Exercise non-destructive visible controls in a repeatable random order.
    rng = random.Random(SEED)
    actions = 0
    blocked = re.compile(
        r"hapus|delete|reset|restore|simpan|save|jual|checkout|import|impor|"
        r"export|ekspor|download|backup|cetak|print|baca nota|ocr|pilih gambar|pilih foto|remove",
        re.I,
    )
    for step in range(70):
        if step % 3 == 0:
            candidates = page.evaluate("""() => {
              const visible = e => {
                const s = getComputedStyle(e), r = e.getBoundingClientRect();
                return s.display !== 'none' && s.visibility !== 'hidden' && r.width > 0 && r.height > 0;
              };
              return [...document.querySelectorAll('button')]
                .filter(e => visible(e) && !e.disabled && e.type !== 'submit'
                  && !e.closest('.modal, .backdrop')
                  && !e.matches('[data-act=del], [data-ca=remove]'))
                .map((e, i) => {
                  e.dataset.monkeyTarget = String(i);
                  return {i, text: (e.innerText || e.getAttribute('aria-label') || '').trim(),
                    id: e.id || '', view: (e.closest('.view') || {}).id || ''};
                });
            }""")
            candidates = [c for c in candidates if not blocked.search(c["text"] + " " + c["id"])]
            if candidates:
                target = rng.choice(candidates)
                locator = page.locator(f'button[data-monkey-target="{target["i"]}"]')
                try:
                    locator.click(timeout=1200)
                    actions += 1
                except Exception:
                    pass
        elif step % 3 == 1:
            fields = page.locator('input[type="search"], input[type="text"], textarea')
            available = [i for i in range(fields.count()) if visible(fields.nth(i))]
            if available:
                field = fields.nth(rng.choice(available))
                try:
                    field.fill(rng.choice(["LCD", "SKU", "uji acak", ""]))
                    actions += 1
                except Exception:
                    pass
        else:
            selects = page.locator("select:visible")
            if selects.count():
                select = selects.nth(rng.randrange(selects.count()))
                try:
                    options = select.locator("option").evaluate_all(
                        "(items) => items.map(o => o.value).filter(v => v !== '')"
                    )
                    if options:
                        select.select_option(rng.choice(options), timeout=1200)
                        actions += 1
                except Exception:
                    pass

        # Recover from transient menus/modals so the next random action can continue.
        try:
            page.keyboard.press("Escape")
            page.evaluate("""() => {
              document.querySelectorAll('.popover.open').forEach(e => e.classList.remove('open'));
              document.querySelectorAll('.backdrop.open').forEach(e => e.classList.remove('open'));
            }""")
        except Exception:
            pass
        page.wait_for_timeout(20)

    active = page.evaluate("!!document.querySelector('.view.active')")
    overflow = page.evaluate("document.documentElement.scrollWidth - window.innerWidth")
    check("uji acak menjalankan interaksi", actions >= 12, actions)
    check("aplikasi tetap memiliki tab aktif", active)
    check("tidak ada overflow setelah interaksi", overflow <= 1, overflow)
    check("tidak ada uncaught JavaScript error", not PAGE_ERRORS, PAGE_ERRORS[:5])
    print(f"Ringkasan: width={WIDTH}, seed={SEED}, interaksi={actions}, dialog={len(DIALOGS)}, gagal={len(FAILURES)}")
    browser.close()

sys.exit(1 if FAILURES else 0)
