// Ground truth Worker: jalankan worker.js ASLI dengan fetch Gemini tiruan, rekam keluarannya ke golden-worker.json.
const fs = require('fs'), path = require('path');
(async () => {
  const worker = (await import(path.join(__dirname, 'legacy-js', 'worker.mjs'))).default;
  const FX = n => fs.readFileSync(path.join(__dirname, 'fixtures', n), 'utf8');
  const MODELS = { models: [{ name: 'models/gemini-3.8-flash', supportedGenerationMethods: ['generateContent'] }] };
  const jres = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { 'Content-Type': 'application/json' } });
  const real = globalThis.fetch; const IMG = 'data:image/jpeg;base64,AAAA';
  const KEY = { GEMINI_API_KEY: 'k-test', RETRY_DELAY_MS: 0 };
  const run = async (text, req) => { globalThis.fetch = async (url) => /\/models\?/.test(String(url)) ? jres(MODELS) : jres({ candidates: [{ content: { parts: [{ text }] }, finishReason: 'STOP' }] });
    try { const r = await worker.fetch(req, KEY); return { status: r.status, body: await r.json() }; } finally { globalThis.fetch = real; } };
  const post = o => new Request('https://x.test/', { method: 'POST', body: JSON.stringify(o) });
  const g = { read: [], verify: [] };
  const extra = 'ROW|1|2|5.000|10.000|LCD+TS A15 BLACK MEETOO\n```\n- ROW|2|1||8000|Kabel Flex Power X\nROW|bad\nROW|3|1|1|1|ab\nTOTAL|Rp 18.000\nQTY|3';
  for (const [name, text] of [['ai-A1.txt', FX('ai-A1.txt')], ['ai-A2.txt', FX('ai-A2.txt')], ['ai-C.txt', FX('ai-C.txt')], ['extra', extra], ['none', 'NONE']])
    g.read.push({ name, text, ...(await run(text, post({ imageData: [IMG] }))) });
  const vtext = '```\n1|YA\n2|TIDAK|A51\n3|RAGU\n4|TIDAK|-\n99|YA\nsampah\n2|YA\n```';
  g.verify.push({ text: vtext, ...(await run(vtext, post({ action: 'verify', units: [{ n: 1, text: 'A15', brands: 'Oppo' }, { n: 2, text: 'AS1' }, { n: 3, text: 'X6525' }, { n: 4, text: 'Zz' }] }))) });
  fs.writeFileSync(path.join(__dirname, 'golden-worker.json'), JSON.stringify(g, null, 1));
  console.log('golden-worker.json', g.read.map(r => r.name + ':' + r.status).join(' '), 'verify:' + g.verify[0].status);
})();
