import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const source = await readFile(new URL("../worker.js", import.meta.url));
const { default: worker, AiDailyBudget } = await import("data:text/javascript;base64," + source.toString("base64"));
let saved, queue = Promise.resolve();
const storage = {
  transaction(callback) {
    const operation = queue.then(() => callback({
      get: async () => saved,
      put: async (_, value) => { saved = value; }
    }));
    queue = operation.catch(() => {});
    return operation;
  }
};
const budget = new AiDailyBudget({ storage }, { AI_DAILY_CALL_LIMIT: "3" });
const reserve = () => budget.fetch(new Request("https://budget.internal/reserve", { method: "POST" }));
const results = await Promise.all(Array.from({ length: 12 }, reserve));
assert.equal(results.filter(r => r.status === 204).length, 3);
assert.equal(results.filter(r => r.status === 429).length, 9);
assert.equal(saved.count, 3);
saved = { day: "2000-01-01", count: 3 };
assert.equal((await reserve()).status, 204);
assert.equal(saved.count, 1);
assert.equal((await new AiDailyBudget({ storage }, {}).fetch(new Request("https://budget.internal/", { method: "POST" }))).status, 503);

const original = globalThis.fetch;
const calls = [];
globalThis.fetch = async url => {
  calls.push(String(url));
  return Response.json({ users: [{ localId: "budget-test" }] });
};
try {
  const config = await worker.fetch(new Request("https://example.test/client-config"), {});
  assert.equal((await config.json()).projectId, "stoky-ff1be");
  assert.equal(calls.length, 0);
  const response = await worker.fetch(new Request("https://example.test/", {
    headers: { Authorization: "Bearer budget-test-token" }
  }), { GEMINI_API_KEY: "test-key" });
  assert.equal(response.status, 200);
  assert.match((await response.json()).gemini.error, /kuota global/i);
  assert.ok(calls.every(url => url.includes("identitytoolkit.googleapis.com")), "No provider calls without budget");

  // POST /analyze when budget is exhausted returns 429 and skips misleading Workers AI fallback message
  let aiRunCalled = false;
  const analyzeRes = await worker.fetch(new Request("https://example.test/analyze", {
    method: "POST",
    headers: { Authorization: "Bearer budget-test-token", "Content-Type": "application/json" },
    body: JSON.stringify({ imageData: "data:image/jpeg;base64,/9j/" })
  }), {
    GEMINI_API_KEY: "test-key",
    GEMINI_MODEL: "gemini-3.8-flash",
    AI: { run: async () => { aiRunCalled = true; return { response: "" }; } },
    AI_BUDGET: { idFromName: () => "id", get: () => ({ fetch: async () => new Response(null, { status: 429 }) }) }
  });
  assert.equal(analyzeRes.status, 429);
  const analyzeJson = await analyzeRes.json();
  assert.equal(aiRunCalled, false);
  assert.doesNotMatch(analyzeJson.error, /Memakai cadangan Workers AI/i);
  assert.match(analyzeJson.error, /harian tercapai/i);
} finally { globalThis.fetch = original; }
console.log("AI global budget tests passed");
