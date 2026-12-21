# backend-py: Worker AI Stoky dalam Python (hanya pustaka standar)
Port `worker.js` v8: baca nota (Gemini), verifikasi tipe HP, tes koneksi (GET), token `APP_TOKEN`, CORS.
Cadangan Workers AI (Llama) tidak dibawa karena khusus Cloudflare.
Jalankan: `GEMINI_API_KEY=... python -m stoky_worker` (port 8080) atau `docker build -t stoky-worker backend-py`.
Uji: `cd backend-py && python -m unittest discover -s tests -v`
