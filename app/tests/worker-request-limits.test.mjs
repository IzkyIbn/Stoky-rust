import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const root = await readFile(new URL('../worker.js', import.meta.url));
const copy = await readFile(new URL('../www/worker/worker.js', import.meta.url));
assert.deepEqual(root, copy, 'Worker copies must match byte for byte');
const { default: rawWorker } = await import('data:text/javascript;base64,' + root.toString('base64'));
import withBudget from './helpers/with-budget.js';
const worker = withBudget(rawWorker);
const originalFetch = globalThis.fetch;
let authCalls = 0;
globalThis.fetch = async () => {
  authCalls++;
  return Response.json({ users: [{ localId: 'limit-test-user' }] });
};
try {
  const request = (body, headers = {}) => new Request('https://example.test/analyze', {
    method: 'POST', headers: { Authorization: 'Bearer limit-test-token', ...headers }, body
  });
  assert.equal((await worker.fetch(request('{}', { 'Content-Length': String(20 * 1024 * 1024 + 1) }), { AI: {} })).status, 413);
  assert.equal(authCalls, 0);
  const beforeHealth = authCalls;
  const health = await worker.fetch(new Request('https://example.test/'), { GEMINI_API_KEY: 'test-key' });
  assert.equal(health.status, 200);
  assert.equal((await health.json()).worker, 'StokHP');
  assert.equal(authCalls, beforeHealth, 'Public health must not contact providers');
  const savedFetch = globalThis.fetch;
  const contacted = [];
  globalThis.fetch = async url => { contacted.push(String(url)); return new Response('', { status: 401 }); };
  try {
    const denied = await worker.fetch(new Request('https://example.test/', {
      headers: { Authorization: 'Bearer invalid-diagnostic-token' }
    }), { GEMINI_API_KEY: 'test-key' });
    assert.equal(denied.status, 401);
    assert.ok(contacted.every(url => url.includes('identitytoolkit.googleapis.com')));
  } finally { globalThis.fetch = savedFetch; }
  assert.equal((await worker.fetch(request('x'.repeat(20 * 1024 * 1024 + 1)), { AI: {} })).status, 413);
  assert.equal((await worker.fetch(request('null'), { AI: {} })).status, 400);
  assert.equal((await worker.fetch(request('{'), { AI: {} })).status, 400);
  console.log('Worker request limits passed');
} finally { globalThis.fetch = originalFetch; }
