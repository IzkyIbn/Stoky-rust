Uji browser opsional (Python + Playwright, Chromium). Bukan bagian dari `npm test`.

    pip install playwright && playwright install chromium
    cd www && python3 -m http.server 8765 &
    python3 tests/e2e/backup_restore.py
    python3 tests/e2e/all_buttons.py 1280   # desktop
    python3 tests/e2e/all_buttons.py 390    # lebar HP
- `python3 tests/e2e/search_cost.py`  # harga modal di pencarian, debounce, batas kartu

    python3 tests/e2e/monkey.py 320  # UI acak + layout HP sangat sempit
    python3 tests/e2e/monkey.py 360
    python3 tests/e2e/monkey.py 390
    python3 tests/e2e/monkey.py 412
