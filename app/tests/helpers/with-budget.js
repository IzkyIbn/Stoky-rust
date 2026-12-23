/** Worker unit tests isolate provider behavior from Cloudflare runtime bindings. */
module.exports = worker => {
  const budget = { idFromName: name => name, get: () => ({ fetch: async () => new Response(null, { status: 204 }) }) };
  return { fetch: (request, env = {}) => worker.fetch(request, Object.assign(Object.create(env), { AI_BUDGET: budget })) };
};