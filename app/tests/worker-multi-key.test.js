// Jalankan: node tests/worker-multi-key.test.js   (butuh Node 18+, tanpa dependensi)
// Uji Worker v11: banyak kunci Gemini sekaligus, rotasi, failover per jenis error, cooldown, dan pembagian tugas paralel.
// Panggilan ke Google ditiru, jadi yang dibuktikan di sini adalah alur pemakaian kunci, bukan jawaban Gemini yang asli.
const fs = require('fs'), os = require('os'), path = require('path'), assert = require('assert');
let pass = 0, fail = 0;
const test = async (name, fn) => { try { await fn(); pass++; console.log('  ✓', name); } catch (e) { fail++; console.log('  ✗', name, '\n    ', e.message); } };

const root = path.join(__dirname, '..');
const src = fs.readFileSync(path.join(root, 'www/worker/worker.js'), 'utf8');
const tmp = path.join(os.tmpdir(), 'stokhp-worker-multikey.mjs'); fs.writeFileSync(tmp, src);
let worker;                                                   // diimpor di dalam blok async di bawah (worker.js adalah modul ES)

const IMG = 'data:image/jpeg;base64,AAAA';
const IMG_B = 'data:image/jpeg;base64,BBBB';
const POST = (env, body) => worker.fetch(new Request('https://x.test/analyze', { method: 'POST', headers: { Authorization: 'Bearer multi-test-token' }, body: JSON.stringify(body) }), env);
const GET = env => worker.fetch(new Request('https://x.test/', { headers: { Authorization: 'Bearer multi-test-token' } }), env);
const MODELS = { models: [
  { name: 'models/gemini-embedding-001', supportedGenerationMethods: ['embedContent'] },
  { name: 'models/gemini-nano-banana-3', supportedGenerationMethods: ['generateContent'] },
  { name: 'models/gemini-4-hydrogen', supportedGenerationMethods: ['generateContent'] },
  { name: 'models/gemini-3.5-flash-lite', supportedGenerationMethods: ['generateContent'] },
  { name: 'models/gemini-3.9-flash-preview', supportedGenerationMethods: ['generateContent'] },
  { name: 'models/gemini-3.8-flash', supportedGenerationMethods: ['generateContent'] }] };
const ONE_MODEL = [{ name: 'models/gemini-3.8-flash', supportedGenerationMethods: ['generateContent'] }];
const jres = (obj, status = 200) => new Response(JSON.stringify(obj), { status, headers: { 'Content-Type': 'application/json' } });
const gemText = text => ({ candidates: [{ content: { parts: [{ text }] }, finishReason: 'STOP' }] });
const FIX = fs.readFileSync(path.join(__dirname, 'fixtures', 'ai-C.txt'), 'utf8');
const FILL = 'Lb3kQ9zW7sXp2Mn4Vt6Ae8';                        // pengisi agar panjang kunci mirip kunci asli
const kv = n => `AIzaSyTESTKEY${String(n).padStart(4, '0')}${FILL}`;
const LAB = {}, NAM = {};                                     // nilai kunci -> label & nama secret yang dipakai Worker di ringkasannya
const quota = () => jres({ error: { code: 429, message: 'quota exceeded' } }, 429);
const jresH = (obj, status, headers) => new Response(JSON.stringify(obj), { status, headers: { 'Content-Type': 'application/json', ...headers } });
const quotaH = retry => jresH({ error: { code: 429, message: 'quota exceeded' } }, 429, { 'retry-after': retry });   // 429 sekaligus dengan saran Retry-After

// env berisi n secret bernama GEMINI_API_KEY1..n; seed membuat nilai kunci unik per uji supaya cooldown antar uji tidak saling ganggu.
const envKeys = (n, seed) => { const e = {}; for (let i = 1; i <= n; i++) { const v = kv(seed * 10 + i); e[`GEMINI_API_KEY${i}`] = v; LAB[v] = `kunci #${i}`; NAM[v] = `GEMINI_API_KEY${i}`; } return e; };

// fetch tiruan: mencatat kunci yang dipakai, mengukur panggilan bersamaan, dan menandai kunci pertama satu permintaan
// (state.firstKey) sehingga uji tidak bergantung pada kunci mana yang mendapat giliran rotasi lebih dulu.
function withGoogle(opts, fn) {
  const real = globalThis.fetch;
  const state = { calls: [], inflight: 0, maxInflight: 0, firstKey: null, reset() { this.calls.length = 0; this.maxInflight = 0; this.firstKey = null; } };
  globalThis.fetch = async (url, init = {}) => {
    url = String(url); const key = (init.headers || {})['x-goog-api-key'];
    if (/identitytoolkit\.googleapis\.com\/v1\/accounts:lookup/.test(url)) return jres({ users: [{ localId: 'uid-multi-test' }] });
    if (/\/models\?/.test(url)) { state.calls.push({ list: true, key }); return jres(opts.models || MODELS); }
    const m = /\/models\/([^:/?]+):generateContent/.exec(url), body = JSON.parse(init.body);
    if (!state.firstKey) state.firstKey = key;
    state.calls.push({ key, model: m[1], body, data: body.contents?.[0]?.parts?.[0]?.inline_data?.data, search: (body.tools || []).length > 0 });
    state.inflight++; state.maxInflight = Math.max(state.maxInflight, state.inflight);
    try {
      const out = opts.answer ? opts.answer(key, m[1], body, state) : undefined;   // undefined = balasan sukses memakai fixture nota
      if (out) return out;
      if (opts.delay) await new Promise(r => setTimeout(r, opts.delay));
      return jres(gemText(opts.text === undefined ? FIX : opts.text));
    } finally { state.inflight--; }
  };
  return (async () => { try { return await fn(state); } finally { globalThis.fetch = real; } })();
}
const genCalls = state => state.calls.filter(c => !c.list);
const keysOf = (state, i) => genCalls(state)[i] && genCalls(state)[i].key;
const callsFor = (state, key) => genCalls(state).filter(c => c.key === key);
const labelOf = key => LAB[key];
const noSecret = text => !text.includes(FILL);

(async () => {
  worker = require('./helpers/with-budget.js')((await import('file://' + tmp)).default);
  console.log('Worker multi-kunci: rotasi & failover');

  await test('GET: kunci dipindai dari GEMINI_API_KEY1..4 (angka menempel), placeholder kosong diabaikan, nilai kunci tidak dibalas', async () => {
    const env = envKeys(4, 1); env.GEMINI_API_KEY5 = ''; env.GEMINI_MODEL = '';
    await withGoogle({}, async () => {
      const r = await GET(env), j = await r.json(), text = JSON.stringify(j);
      assert.equal(r.status, 200); assert.equal(j.version, '11'); assert.equal(j.gemini.configured, true); assert.equal(j.ready, true);
      assert.equal(j.gemini.keys.total, 4); assert.equal(j.gemini.keys.ready, 4); assert.deepEqual(j.gemini.keys.cooling, []);
      assert.deepEqual(j.gemini.models, ['gemini-3.8-flash', 'gemini-3.9-flash-preview', 'gemini-3.5-flash-lite', 'gemini-4-hydrogen']);
      assert.ok(noSecret(text), 'balasan GET tidak boleh memuat nilai kunci: ' + text);
    });
  });

  await test('urut pemakaian: permintaan pertama memakai kunci #1, permintaan berikutnya bergiliran mulai kunci #2', async () => {
    const env = envKeys(3, 2); env.RETRY_DELAY_MS = 0;
    await withGoogle({}, async state => {
      const j = await (await POST(env, { imageData: [IMG] })).json();
      assert.equal(j.ok, true); assert.equal(keysOf(state, 0), env.GEMINI_API_KEY1); assert.equal(j.photos[0].key, 'kunci #1');
      assert.equal(j.keys.total, 3); assert.equal(j.keys.ready, 3); assert.equal(j.photos[0].items.length, 15);
    });
    await withGoogle({}, async state => {
      const j = await (await POST(env, { imageData: [IMG] })).json();
      assert.equal(j.ok, true); assert.equal(keysOf(state, 0), env.GEMINI_API_KEY2); assert.equal(j.photos[0].key, 'kunci #2');
    });
  });

  await test('kuota kunci pertama habis (429) -> sekali dicoba lalu pindah kunci, foto tetap terbaca, kunci dikarantina', async () => {
    const env = envKeys(3, 3); env.RETRY_DELAY_MS = 0;
    const first = await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? quota() : undefined }, async state => {
      const r1 = await POST(env, { imageData: [IMG] }); const j1 = await r1.json();
      assert.equal(r1.status, 200); assert.equal(j1.items.length, 15); assert.equal(j1.photos[0].model, 'gemini-3.8-flash');
      assert.equal(genCalls(state).length, 2, 'kunci pertama sekali dicoba lalu pindah: ' + JSON.stringify(genCalls(state).map(c => c.key)));
      assert.equal(callsFor(state, state.firstKey).length, 1); assert.notEqual(keysOf(state, 1), state.firstKey);
      assert.match(j1.warnings.join(' '), new RegExp(labelOf(state.firstKey) + ' kena batas kuota; cooldown \\d+ detik'));
      return state.firstKey;
    });
    const s = await withGoogle({}, async () => (await GET(env)).json());
    assert.equal(s.gemini.keys.ready, 2);
    assert.deepEqual(s.gemini.keys.cooling.map(k => [k.label, k.name, k.reason]), [[LAB[first], NAM[first], 'quota']]);
    assert.ok(s.gemini.keys.cooling[0].retryInSec > 0 && s.gemini.keys.cooling[0].retryInSec <= 60);
    await withGoogle({}, async state => {
      const r2 = await POST(env, { imageData: [IMG] });
      assert.equal(r2.status, 200);
      assert.equal(genCalls(state).some(c => c.key === first), false, 'kunci yang cooldown tidak dipakai lagi');
      assert.equal(genCalls(state).length, 1);
    });
  });

  await test('kunci ditolak Google (403) -> ditinggalkan dengan cooldown panjang, permintaan lanjut dengan kunci lain', async () => {
    const env = envKeys(2, 4); env.RETRY_DELAY_MS = 0;
    const blocked = await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? jres({ error: { code: 403, message: 'PERMISSION_DENIED: API key not valid' } }, 403) : undefined }, async state => {
      const r = await POST(env, { imageData: [IMG] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.items.length, 15);
      assert.equal(genCalls(state).length, 2); assert.notEqual(keysOf(state, 1), state.firstKey);
      assert.match(j.warnings.join(' '), new RegExp(labelOf(state.firstKey) + ' ditolak Google; cooldown'));
      return state.firstKey;
    });
    const s = await withGoogle({}, async () => (await GET(env)).json());
    const cool = s.gemini.keys.cooling[0];
    assert.ok(cool && cool.reason === 'key' && cool.retryInSec > 300, 'kunci salah diberi cooldown panjang: ' + JSON.stringify(s.gemini.keys.cooling));
    assert.equal(cool.name, NAM[blocked]); assert.equal(cool.label, LAB[blocked]);
    assert.equal(s.gemini.keys.ready, 1);
    await withGoogle({}, async state => {
      const r2 = await POST(env, { imageData: [IMG] });
      assert.equal(r2.status, 200);
      assert.equal(genCalls(state).some(c => c.key === blocked), false, 'kunci yang salah tidak dipakai lagi');
      assert.equal(genCalls(state).length, 1);
    });
  });

  await test('failover per jenis error: 503 diulang sekali pada kunci yang sama, 404 pindah model lalu pindah kunci', async () => {
    const env = envKeys(3, 5); env.RETRY_DELAY_MS = 0;
    await withGoogle({ models: { models: ONE_MODEL }, answer: (key, model, body, state) => {
      if (key === state.firstKey) return jres({ error: { code: 503, message: 'overloaded' } }, 503);                        // gangguan sesaat: dicoba ulang
      const distinct = [...new Set(genCalls(state).map(c => c.key))];
      if (distinct.indexOf(key) === 1 && callsFor(state, key).length === 1) return jres({ error: { code: 404, message: 'model not found' } }, 404);
      return undefined;
    } }, async state => {
      const r = await POST(env, { imageData: [IMG] }); const j = await r.json(); const a = state.firstKey;
      assert.equal(r.status, 200); assert.equal(j.items.length, 15);
      assert.equal(callsFor(state, a).length, 2, '503 dicoba ulang pada kunci yang sama');
      assert.equal(genCalls(state).length, 4, JSON.stringify(genCalls(state).map(c => [c.key, c.model])));
      assert.equal(new Set(genCalls(state).map(c => c.key)).size, 3, 'permasalahan kunci berbeda ditangani berbeda');
      const s = await (await GET(env)).json();
      assert.deepEqual(s.gemini.keys.cooling, [], 'gangguan sesaat (5xx) dan model hilang tidak mengarantina kunci');
      assert.equal(s.gemini.keys.ready, 3);
    });
  });

  await test('cooldown habis -> kunci yang pernah limit dipakai lagi', async () => {
    const env = envKeys(2, 6); env.RETRY_DELAY_MS = 0; env.AI_KEY_COOLDOWN_MS = 20;
    const pair = await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? quota() : undefined }, async state => {
      const r1 = await POST(env, { imageData: [IMG] }); assert.equal(r1.status, 200);
      assert.equal(genCalls(state).length, 2);
      return { cooled: state.firstKey, healthy: keysOf(state, 1) };
    });
    await new Promise(r => setTimeout(r, 80));
    await withGoogle({ answer: key => key === pair.healthy ? quota() : undefined }, async state => {
      const r2 = await POST(env, { imageData: [IMG] }); const j2 = await r2.json();
      assert.equal(r2.status, 200); assert.equal(j2.items.length, 15);
      assert.equal(genCalls(state).some(c => c.key === pair.cooled), true, 'kunci kembali sehat setelah cooldown habis: ' + JSON.stringify(genCalls(state).map(c => c.key)));
    });
    await new Promise(r => setTimeout(r, 40));
    await withGoogle({}, async () => { const s = await (await GET(env)).json(); assert.equal(s.gemini.keys.ready, 2); });
  });

  await test('semua kunci habis -> 502 yang menjelaskan keadaan, kunci terdekat tetap dicoba sekali, tanpa membocorkan nilai', async () => {
    const env = envKeys(2, 7); env.RETRY_DELAY_MS = 0;   // kunci pertama habis karena kuota
    await withGoogle({ answer: () => quota() }, async state => {
      const r1 = await POST(env, { imageData: [IMG] }); const j1 = await r1.json();
      assert.equal(r1.status, 502); assert.equal(j1.ok, false); assert.match(j1.error, /Kuota gratis Gemini/);
      assert.equal(genCalls(state).length, 2, 'kedua kunci dicoba lalu menyerah');
      const s = await (await GET(env)).json();
      assert.equal(s.gemini.configured, true); assert.equal(s.gemini.keys.ready, 0); assert.equal(s.gemini.keys.cooling.length, 2);
      state.reset();
      const r2 = await POST(env, { imageData: [IMG] }); const j2 = await r2.json();
      assert.equal(r2.status, 502); assert.equal(genCalls(state).length, 4, 'kunci terdekat dicoba dengan seluruh model (kuota gratis dihitung per model), lalu menyerah');
      assert.match(j2.error, /Kunci Gemini: 0 dari 2 siap/);
      assert.match(j2.warnings.join(' '), /semua kunci \(2\) sedang cooldown/);
      assert.ok(noSecret(JSON.stringify(j2)), 'pesan error tidak boleh memuat nilai kunci');
    });
  });


  await test('kuota Gemini: kunci berikutnya mengulang urutan model dari awal, lalu fallback ke model berikutnya', async () => {
    const env = envKeys(2, 51); env.RETRY_DELAY_MS = 0;
    await withGoogle({ answer: (key, model, body, state) => {
      if (key === state.firstKey) return quota();
      if (callsFor(state, key).length === 1) return jres({ error: { code: 404, message: 'model not found' } }, 404);
      return undefined;
    } }, async state => {
      const r = await POST(env, { imageData: [IMG] }); const j = await r.json();
      const calls = genCalls(state);
      assert.equal(r.status, 200); assert.equal(j.photos[0].model, 'gemini-3.9-flash-preview');
      assert.deepEqual(calls.map(c => [c.key, c.model]), [
        [state.firstKey, 'gemini-3.8-flash'],
        [keysOf(state, 1), 'gemini-3.8-flash'],
        [keysOf(state, 1), 'gemini-3.9-flash-preview']
      ]);
      assert.equal(j.photos[0].key, labelOf(keysOf(state, 1)));
      assert.ok(noSecret(JSON.stringify(j)), 'balasan tidak boleh membocorkan nilai API key');
    });
  });

  console.log('Worker multi-kunci: bagi tugas (paralel)');

  await test('4 foto diproses bersamaan pada 4 kunci berbeda, hasil digabung', async () => {
    const env = envKeys(4, 8); env.AI_PARALLEL_KEYS = 'auto'; env.RETRY_DELAY_MS = 0;
    await withGoogle({ delay: 15 }, async state => {
      const r = await POST(env, { imageData: [IMG, IMG, IMG, IMG] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.totalImages, 4); assert.equal(j.items.length, 60);
      assert.equal(state.maxInflight, 4, 'empat kunci dipakai sekaligus');
      assert.equal(genCalls(state).length, 4);
      assert.equal(new Set(j.photos.map(p => p.key)).size, 4, 'tiap foto memakai kunci berbeda: ' + JSON.stringify(j.photos.map(p => p.key)));
      assert.equal(j.keys.total, 4); assert.equal(j.keys.ready, 4);
    });
  });

  await test('paralel otomatis dibatasi jumlah kunci sehat: 6 foto dengan 2 kunci tidak lebih dari 2 sekaligus', async () => {
    const env = envKeys(2, 9); env.RETRY_DELAY_MS = 0;
    await withGoogle({ delay: 15 }, async state => {
      const r = await POST(env, { imageData: [IMG, IMG, IMG, IMG, IMG, IMG] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.items.length, 90);
      assert.equal(state.maxInflight, 2, 'batas mengikuti jumlah kunci sehat');
      assert.equal(genCalls(state).length, 6);
      assert.equal(new Set(genCalls(state).map(c => c.key)).size, 2);
    });
  });

  await test('AI_PARALLEL_KEYS=1 mematikan paralel; angka besar tetap dibatasi 4', async () => {
    const env1 = envKeys(4, 10); env1.AI_PARALLEL_KEYS = '1'; env1.RETRY_DELAY_MS = 0;
    await withGoogle({ delay: 15 }, async state => {
      const r = await POST(env1, { imageData: [IMG, IMG, IMG] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.items.length, 45);
      assert.equal(state.maxInflight, 1, 'satu foto pada satu waktu');
      assert.equal(genCalls(state).length, 3);
    });
    const env2 = envKeys(3, 11); env2.AI_PARALLEL_KEYS = '9'; env2.RETRY_DELAY_MS = 0;
    await withGoogle({ delay: 15 }, async state => {
      const r = await POST(env2, { imageData: [IMG, IMG, IMG, IMG, IMG, IMG, IMG, IMG] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.items.length, 120);
      assert.equal(state.maxInflight, 3, 'dibatasi 3 (jumlah kunci sehat)');
      assert.equal(genCalls(state).length, 8);
    });
  });

  await test('satu foto gagal tidak menggagalkan foto lain, pesannya menyebut alasan per foto', async () => {
    const env = envKeys(2, 12); env.RETRY_DELAY_MS = 0;
    await withGoogle({ delay: 5, answer: (key, model, body) => body.contents?.[0]?.parts?.[0]?.inline_data?.data === 'BBBB' ? quota() : undefined }, async state => {
      const r = await POST(env, { imageData: [IMG, IMG_B] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.totalImages, 2);
      assert.equal(j.photos[0].source, 'gemini'); assert.equal(j.photos[0].items.length, 15);
      assert.equal(j.photos[1].source, 'none'); assert.equal(j.photos[1].items.length, 0);
      assert.match(j.warnings.join(' '), /Foto 2: Kuota gratis Gemini/);
      assert.equal(callsFor(state, env.GEMINI_API_KEY1).length + callsFor(state, env.GEMINI_API_KEY2).length, 3,
        'foto 2 dicoba pada kedua kunci, lalu keduanya cooldown: ' + JSON.stringify(genCalls(state).map(c => c.key)));
    });
  });

  console.log('Worker multi-kunci: verify, bentuk alternatif, dan kerahasiaan kunci');

  await test('verify ikut memakai rotasi: kunci pertama limit -> hasil verifikasi datang dari kunci berikutnya', async () => {
    const env = envKeys(3, 13); env.RETRY_DELAY_MS = 0;
    await withGoogle({ text: '1|RAGU', answer: (key, model, body, state) => key === state.firstKey ? quota() : undefined }, async state => {
      const r = await POST(env, { action: 'verify', units: [{ n: 1, brands: 'OPPO', text: 'A15' }] }); const j = await r.json();
      const calls = genCalls(state);
      assert.equal(r.status, 200); assert.equal(j.ok, true); assert.equal(j.version, '11'); assert.equal(j.grounded, false);
      assert.deepEqual(j.results, [{ n: 1, verdict: 'unsure', fix: '' }]);
      assert.equal(j.keys.total, 3);
      assert.equal(calls[0].key, state.firstKey);
      assert.equal(calls.filter(c => c.key === state.firstKey).length, 2, 'percobaan dengan Google Search diulang tanpa alat pada kunci yang sama');
      assert.equal(calls.filter(c => c.search).length, 2);
      assert.equal(calls.some(c => c.key !== state.firstKey), true, 'kunci berikutnya yang menyelesaikan');
    });
  });

  await test('verify: jawaban berformat tetap terbaca walau kunci pertama limit', async () => {
    const env = envKeys(3, 14); env.RETRY_DELAY_MS = 0;
    await withGoogle({ text: '1|YA', answer: (key, model, body, state) => key === state.firstKey ? quota() : undefined }, async state => {
      const r = await POST(env, { action: 'verify', units: [{ n: 1, brands: 'OPPO', text: 'A15' }] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.ok, true); assert.deepEqual(j.results, [{ n: 1, verdict: 'ok', fix: '' }]);
      assert.equal(j.model, 'gemini-3.8-flash');
      assert.match(j.warnings.join(' '), /kunci #\d+ kena batas kuota/);
      assert.equal(genCalls(state).some(c => c.key !== state.firstKey), true);
    });
  });

  await test('bentuk alternatif tetap dikenali: GEMINI_API_KEY tunggal, daftar koma/baris baru/JSON, AI_API_KEY_1..N', async () => {
    const cases = [
      [{ GEMINI_API_KEY: kv(901) }, 1],
      [{ GEMINI_API_KEYS: [kv(911), kv(912), kv(913)].join(',') }, 3],
      [{ GEMINI_API_KEYS: [kv(921), kv(922)].join('\n') }, 2],
      [{ AI_API_KEYS: JSON.stringify([kv(931), kv(932)]) }, 2],
      [{ AI_API_KEY: kv(941), AI_API_KEY_2: kv(942) }, 2],
      [{ AI_API_KEY1: kv(951), AI_API_KEY2: kv(952), AI_API_KEY3: kv(953) }, 3],
      [{ GEMINI_API_KEY1: kv(961), GEMINI_API_KEY_1: kv(961), GEMINI_API_KEY2: kv(962) }, 2]     // nilai sama ditulis dua kali tetap satu
    ];
    await withGoogle({}, async () => {
      for (const [env, total] of cases) {
        const j = await (await GET(env)).json();
        assert.equal(j.gemini.configured, true, JSON.stringify(Object.keys(env)));
        assert.equal(j.gemini.keys.total, total, JSON.stringify(Object.keys(env)));
      }
      const j = await (await GET({ GEMINI_API_KEY1: 'x', GEMINI_API_KEY2: kv(971) })).json();
      assert.equal(j.gemini.keys.total, 1, 'nilai terlalu pendek (placeholder) diabaikan');
    });
  });

  await test('nilai kunci tidak bocor ke balasan maupun kode sumber', async () => {
    const env = envKeys(3, 15); env.RETRY_DELAY_MS = 0;
    await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? quota() : undefined }, async state => {
      const r = await POST(env, { imageData: [IMG] }); const j = await r.json(); const first = state.firstKey;
      assert.ok(noSecret(JSON.stringify(j)), 'balasan tidak boleh memuat nilai kunci');
      assert.ok(noSecret(j.warnings.join(' ')), 'peringatan tidak boleh memuat nilai kunci');
      const s = await (await GET(env)).json();
      assert.ok(noSecret(JSON.stringify(s)), 'balasan GET tidak boleh memuat nilai kunci');
      const cool = s.gemini.keys.cooling[0];
      assert.deepEqual(Object.keys(cool).sort(), ['label', 'name', 'reason', 'retryInSec'], 'ringkasan hanya menyebut nama secret, bukan nilainya');
      assert.equal(cool.name, NAM[first]); assert.equal(cool.label, labelOf(first));
      assert.match(src, /FIREBASE_AUTH_API_KEY = "AIzaSy/, 'Firebase web API key is public client config, not a Gemini secret');
      assert.match(src, /Secret GEMINI_API_KEY1/);
    });
  });


  await test('kuota 429 dengan Retry-After lebih lama dari bawaan -> cooldown memakai saran Google', async () => {
    const env = envKeys(2, 16); env.RETRY_DELAY_MS = 0;
    const first = await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? quotaH('180') : undefined }, async state => {
      const r = await POST(env, { imageData: [IMG] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.ok, true); assert.equal(j.items.length, 15);
      assert.match(j.warnings.join(' '), new RegExp(labelOf(state.firstKey) + ' kena batas kuota; cooldown 180 detik'));
      return state.firstKey;
    });
    const s = await withGoogle({}, async () => (await GET(env)).json());
    const cool = s.gemini.keys.cooling[0];
    assert.equal(cool.name, NAM[first]); assert.equal(cool.reason, 'quota');
    assert.ok(cool.retryInSec > 150 && cool.retryInSec <= 180, 'cooldown harus mengikuti saran Google: ' + JSON.stringify(cool));
  });

  await test('kuota 429 dengan Retry-After singkat -> saran Google tidak mempersingkat cooldown bawaan, kunci tetap dilewati', async () => {
    const env = envKeys(3, 17); env.RETRY_DELAY_MS = 0;
    const first = await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? quotaH('3') : undefined }, async state => {
      const j = await (await POST(env, { imageData: [IMG] })).json();
      assert.equal(j.ok, true); assert.equal(j.items.length, 15);
      assert.equal(genCalls(state).length, 2, 'kunci yang kena kuota dilewati, bukan dicoba berulang: ' + JSON.stringify(genCalls(state).map(c => c.key)));
      return state.firstKey;
    });
    const s = await withGoogle({}, async () => (await GET(env)).json());
    const cool = s.gemini.keys.cooling[0];
    assert.ok(cool.retryInSec >= 55 && cool.retryInSec <= 60, 'cooldown minimal tetap 60 detik: ' + JSON.stringify(cool));
    await withGoogle({}, async state => {
      const r = await POST(env, { imageData: [IMG] });
      assert.equal(r.status, 200); assert.equal(genCalls(state).some(c => c.key === first), false);
    });
  });

  await test('Retry-After bentuk tanggal, nilai tak terbaca, atau nol: cooldown tetap benar dan Worker tidak gagal', async () => {
    const cases = [['tanggal ~90 detik ke depan', new Date(Date.now() + 90000).toUTCString(), 60, 90], ['nilai tak terbaca ("oops")', 'oops', 0, 60], ['nol', '0', 0, 60]];
    let seed = 18;
    for (const [name, header, lo, hi] of cases) {
      seed++; const env = envKeys(2, seed); env.RETRY_DELAY_MS = 0;
      await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? quotaH(header) : undefined }, async () => {
        const r = await POST(env, { imageData: [IMG] }); const j = await r.json();
        assert.equal(r.status, 200, `${name}: permintaan tetap dilayani`); assert.equal(j.ok, true, name); assert.equal(j.items.length, 15, name);
      });
      const s = await withGoogle({}, async () => (await GET(env)).json());
      const cool = s.gemini.keys.cooling[0];
      assert.ok(cool && cool.retryInSec >= lo && cool.retryInSec <= hi, `${name}: cooldown ${JSON.stringify(cool)} di luar rentang ${lo}-${hi} detik`);
    }
  });

  await test('kunci ditolak Google (401) disertai Retry-After -> cooldown panjang (>= 10 menit) tidak dipersingkat', async () => {
    const env = envKeys(2, 30); env.RETRY_DELAY_MS = 0;
    const blocked = await withGoogle({ answer: (key, model, body, state) => key === state.firstKey ? jresH({ error: { code: 401, message: 'API key not valid' } }, 401, { 'retry-after': '4' }) : undefined }, async state => {
      const j = await (await POST(env, { imageData: [IMG] })).json();
      assert.equal(j.ok, true, 'permintaan lanjut memakai kunci lain'); assert.equal(j.items.length, 15);
      return state.firstKey;
    });
    const s = await withGoogle({}, async () => (await GET(env)).json());
    const cool = s.gemini.keys.cooling[0];
    assert.equal(cool.reason, 'key'); assert.equal(cool.name, NAM[blocked]);
    assert.ok(cool.retryInSec > 300, 'cooldown kunci ditolak tidak boleh dipersingkat: ' + JSON.stringify(cool));
  });

  await test('semua jenis error HTTP (400/401/403/404/429/500/503) dengan Retry-After: balasan JSON rapi, bukan error runtime', async () => {
    const cases = [[400, 'bad request'], [401, 'API_KEY_INVALID'], [403, 'PERMISSION_DENIED: API key not valid'], [404, 'model not found'], [429, 'quota exceeded'], [500, 'internal error'], [503, 'overloaded']];
    let seed = 31;
    for (const [status, message] of cases) {
      seed++; const env = { GEMINI_API_KEY1: kv(seed) }; env.RETRY_DELAY_MS = 0;
      await withGoogle({ models: { models: ONE_MODEL }, answer: () => jresH({ error: { code: status, message } }, status, { 'retry-after': '7' }) }, async () => {
        const r = await POST(env, { imageData: [IMG] }); const text = await r.text();
        assert.equal(r.status, 502, `HTTP ${status}: harus dibalas 502 yang bisa dibaca aplikasi`);
        const j = JSON.parse(text);
        assert.equal(j.ok, false, `HTTP ${status}`); assert.ok(typeof j.error === 'string' && j.error.length > 0, `HTTP ${status}: pesan error harus ada`);
        assert.ok(noSecret(text), `HTTP ${status}: balasan tidak boleh memuat nilai kunci`);
      });
    }
  });

  console.log('Cadangan Workers AI: harga satuan, harga kosong, dan baris kembar');

  await test('cadangan Llama: angka yang sama dengan jumlah baris dibagi qty (nota "2 x 12.000" -> 6.000/unit, bukan 12.000)', async () => {
    const cands = [
      { name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 108000, line_total: 108000, verified: true },
      { name: 'FLEX VIVO Y91 BLACK MEETOO', qty: 2, buy_price: 12000, line_total: 12000, verified: false }
    ];
    const AI = { run: async () => ({ response: '1|1|108000\n2|2|12000' }) };
    const j = await (await POST({ AI }, { imageData: [IMG], imageCandidates: [cands] })).json();
    assert.equal(j.ok, true);
    assert.equal(j.items[1].buy_price, 6000, 'harga baris 12.000 dengan qty 2 harus jadi 6.000/unit');
    assert.equal(j.items[1].line_total, 12000);
    assert.match(j.warnings.join(' '), /dipakai harga satuan 6000/);
  });

  await test('cadangan Llama: harga yang tidak terbaca dibiarkan 0 dan ditandai perlu dicek, bukan dikarang', async () => {
    const cands = [{ name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 0, line_total: 0, verified: false }];
    const AI = { run: async () => ({ response: '1|1|0' }) };
    const j = await (await POST({ AI }, { imageData: [IMG], imageCandidates: [cands] })).json();
    assert.equal(j.ok, true);
    assert.equal(j.items[0].buy_price, 0, 'harga tidak boleh dikarang');
    assert.equal(j.items[0].price_unsure, true);
    assert.match(j.warnings.join(' '), /harganya belum terbaca/);
  });

  await test('cadangan Llama: harga AI yang jauh dari hasil OCR tidak menimpa harga yang sudah lolos cek hitung', async () => {
    const cands = [{ name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 108000, line_total: 108000, verified: true }];
    const AI = { run: async () => ({ response: '1|1|999999' }) };
    const j = await (await POST({ AI }, { imageData: [IMG], imageCandidates: [cands] })).json();
    assert.equal(j.items[0].buy_price, 108000);
    assert.match(j.warnings.join(' '), /berbeda antara OCR dan AI/);
  });

  await test('cadangan Llama: dua foto bertumpuk -> baris yang sama dibuang sehingga total tidak dobel', async () => {
    const c1 = [
      { name: 'LCD+TS OPPO A15 BLACK MEETOO', qty: 1, buy_price: 1000000, line_total: 1000000, verified: true },
      { name: 'BATERAI BN59 REDMI NOTE 10 ORI', qty: 1, buy_price: 943000, line_total: 943000, verified: true },
      { name: 'LCD+TS REDMI 10 BLUE MEETOO', qty: 1, buy_price: 10000, line_total: 10000, verified: true }
    ];
    const c2 = [{ name: 'LCD+TS REDMI 10 BLUE MEETOO', qty: 1, buy_price: 10000, line_total: 10000, verified: true }];
    let call = 0;
    const AI = { run: async () => ({ response: ++call === 1 ? '1|1|1000000\n2|1|943000\n3|1|10000' : '1|1|10000' }) };
    const j = await (await POST({ AI }, { imageData: [IMG, IMG_B], imageCandidates: [c1, c2] })).json();
    assert.equal(j.ok, true); assert.equal(j.totalImages, 2);
    assert.equal(j.totalItems, 3, 'baris kembar antar foto dibuang');
    assert.match(j.warnings.join(' '), /1 baris dobel dari foto yang bertumpuk dibuang otomatis/);
  });

  await test('failover tetap jalan bersama pembuangan baris kembar (foto 1 kena limit di kunci pertama)', async () => {
    const env = envKeys(2, 91); env.RETRY_DELAY_MS = 0;   // nomor seed jauh dari uji lain: cooldown disimpan per kunci, jadi nilai kunci tidak boleh terulang
    const t = 'ROW|1|1|100000|100000|LCD+TS OPPO A15 BLACK MEETOO\nROW|2|1|943000|943000|BATERAI BN59 REDMI NOTE 10 ORI';
    await withGoogle({ text: t, answer: (key, model, body, state) => key === state.firstKey ? quota() : undefined }, async state => {
      const r = await POST(env, { imageData: [IMG, IMG_B] }); const j = await r.json();
      assert.equal(r.status, 200); assert.equal(j.totalImages, 2);
      assert.equal(j.totalItems, 2, 'dua foto dengan isi sama -> baris dobel dibuang');
      assert.match(j.warnings.join(' '), /2 baris dobel dari foto yang bertumpuk dibuang otomatis/);
      assert.ok(genCalls(state).some(c => c.key !== state.firstKey), 'kunci berikutnya tetap dipakai setelah kunci pertama kena limit');
      assert.ok(j.keys.ready >= 1, 'ringkasan kunci tetap dilaporkan');
    });
  });

  await test('kontrak sumber: bidang error dideklarasikan (pemeriksa tipe editor Worker bersih) & dua salinan worker identik', async () => {
    for (const f of ['worker.js', 'www/worker/worker.js']) {
      const s = fs.readFileSync(path.join(root, f), 'utf8');
      assert.match(s, /class GeminiError[\s\S]{0,500}?this\.kind\s*=/, f + ': kind ditulis di constructor');
      assert.match(s, /class GeminiError[\s\S]{0,500}?this\.status\s*=/, f + ': status ditulis di constructor');
      assert.match(s, /class GeminiError[\s\S]{0,500}?this\.retryAfterMs\s*=\s*0/, f + ': retryAfterMs ditulis di constructor (bidang yang tidak pernah dideklarasikan ditandai pemeriksa tipe editor)');
      assert.match(s, /function retryAfterMsOf\(res\)/, f + ': helper retryAfterMsOf ada');
      assert.match(s, /err\.retryAfterMs = retryAfterMsOf\(res\)/, f + ': saran Retry-After disimpan lewat helper berpengaman');
      assert.match(s, /const retry = Number\(e\?\.retryAfterMs\)/, f + ': pembacaan retryAfterMs lewat pengaman angka');
      assert.ok(!/Number\(res\.headers\?\.get\?\.\("retry-after"\)\)/.test(s), f + ': header Retry-After dibaca lewat helper, bukan langsung (nilai tanggal menghasilkan NaN)');
    }
    assert.equal(fs.readFileSync(path.join(root, 'worker.js'), 'utf8'), fs.readFileSync(path.join(root, 'www/worker/worker.js'), 'utf8'), 'dua salinan worker harus sama persis');
  });

  console.log(`\n${pass} lulus, ${fail} gagal`);
  if (fail) process.exit(1);
})();
