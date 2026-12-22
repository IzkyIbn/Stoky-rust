# backend-py: Worker AI Stoky dalam Python (hanya pustaka standar)
Port `worker.js` v10: baca nota (Gemini), verifikasi tipe HP, tes koneksi (GET), token `APP_TOKEN`, CORS.
Cadangan Workers AI (Llama) tidak dibawa karena khusus Cloudflare.
Banyak kunci (`GEMINI_API_KEY1`, `2`, ...) dipakai bergiliran dengan cooldown; aturannya sama dengan `app/docs/worker-ai-keys.md`.
Jalankan: `GEMINI_API_KEY=... python -m stoky_worker` (port 8080) atau `docker build -t stoky-worker backend-py`.
Uji: `cd backend-py && python -m unittest discover -s tests -v`
