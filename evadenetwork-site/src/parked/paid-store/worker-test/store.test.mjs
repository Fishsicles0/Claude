// Test catalogue in the same shape pack.py builds from site/assets/catalog.js.
const CATALOG = { 'rank-1': { name: 'Rank One', price: 500, cat: 'ranks', tier: 1 }, 'rank-2': { name: 'Rank Two', price: 1000, cat: 'ranks', tier: 2 }, 'rank-3': { name: 'Rank Three', price: 2000, cat: 'ranks', tier: 3 },
  'cos-kill-effect': { name: 'Kill effect', price: 300, cat: 'cosmetics' }, 'cos-tag': { name: 'Tag', price: 200, cat: 'cosmetics' }, 'gift-card': { name: 'Gift card', price: 1000, cat: 'gifts' } };
globalThis.CATALOG = CATALOG;
const api = await import('../store-api.js');
import assert from 'node:assert/strict'; import crypto from 'node:crypto';
let pass = 0; const ok = (n, f) => Promise.resolve(f()).then(() => { pass++; console.log('PASS', n) }, e => { console.log('FAIL', n, e.message); process.exitCode = 1 });
// --- pricing comes from the catalog, never the browser
await ok('prices from catalog', () => { const l = api.priceCart([{ id: 'cos-kill-effect', price: 1 }]); assert.equal(l[0].amount, CATALOG['cos-kill-effect'].price) });
await ok('unknown item rejected', () => assert.throws(() => api.priceCart([{ id: 'diamond-sword' }]), /Unknown/));
await ok('empty cart rejected', () => assert.throws(() => api.priceCart([]), /empty/));
await ok('duplicate rejected', () => assert.throws(() => api.priceCart([{ id: 'cos-tag' }, { id: 'cos-tag' }]), /twice/));
await ok('same item as gift is fine', () => assert.equal(api.priceCart([{ id: 'cos-tag' }, { id: 'cos-tag', gift: 'Steve' }]).length, 2));
await ok('bad gift name rejected', () => assert.throws(() => api.priceCart([{ id: 'cos-tag', gift: 'x y<script>' }]), /Gift/));
await ok('rank upgrade charges difference', () => { const l = api.priceCart([{ id: 'rank-3' }], 0); assert.equal(l[0].amount, CATALOG['rank-3'].price - CATALOG['rank-1'].price); assert.match(l[0].name, /upgrade/) });
await ok('owning higher rank blocks lower', () => assert.throws(() => api.priceCart([{ id: 'rank-2' }], 2), /already own/));
await ok('gift rank is full price', () => assert.equal(api.priceCart([{ id: 'rank-3', gift: 'Alex' }], 2)[0].amount, CATALOG['rank-3'].price));
await ok('cart size cap', () => assert.throws(() => api.priceCart(Array.from({ length: 41 }, (_, i) => ({ id: 'cos-tag', gift: 'P' + (100 + i) }))), /too big/));
// --- webhook signatures
const sign = (secret, t, body) => 't=' + t + ',v1=' + crypto.createHmac('sha256', secret).update(t + '.' + body).digest('hex');
const now = Math.floor(Date.now() / 1000);
await ok('valid signature', async () => assert.equal(await api.verifyStripe('{"a":1}', sign('whsec_x', now, '{"a":1}'), 'whsec_x'), true));
await ok('wrong secret', async () => assert.equal(await api.verifyStripe('{"a":1}', sign('whsec_y', now, '{"a":1}'), 'whsec_x'), false));
await ok('tampered body', async () => assert.equal(await api.verifyStripe('{"a":2}', sign('whsec_x', now, '{"a":1}'), 'whsec_x'), false));
await ok('old timestamp', async () => assert.equal(await api.verifyStripe('{}', sign('whsec_x', now - 900, '{}'), 'whsec_x'), false));
await ok('missing header', async () => assert.equal(await api.verifyStripe('{}', null, 'whsec_x'), false));
// --- full API with a fake Stripe
const calls = []; const PIs = [];
globalThis.fetch = async (u, o = {}) => { calls.push([o.method, u, o.body]); const url = new URL(u);
  const r = j => new Response(JSON.stringify(j), { status: 200 });
  if (url.pathname === '/v1/payment_intents/search') return r({ data: PIs });
  if (url.pathname === '/v1/checkout/sessions' && o.method === 'POST') return r({ url: 'https://checkout.stripe.com/c/pay/cs_test_1' });
  if (url.pathname.startsWith('/v1/payment_intents/') && o.method === 'POST') { const pi = PIs.find(p => url.pathname.endsWith(p.id)); pi.metadata.delivered = '1'; return r(pi) }
  return new Response('{"error":{"message":"nope"}}', { status: 404 }) };
const env = { STRIPE_SECRET_KEY: 'sk_test_x', STORE_PLUGIN_TOKEN: 'tok', STRIPE_WEBHOOK_SECRET: 'whsec_x' };
const call = (path, init = {}, e = env) => api.storeApi(new Request('https://evadenetwork.com' + path, init), e, new URL('https://evadenetwork.com' + path));
await ok('off without key', async () => { const r = await call('/api/store/checkout', { method: 'POST', body: '{}' }, {}); assert.equal(r.status, 503) });
await ok('needs terms', async () => { const r = await call('/api/store/checkout', { method: 'POST', body: JSON.stringify({ player: 'Steve', items: [{ id: 'cos-tag' }] }) }); assert.equal(r.status, 400) });
await ok('bad name', async () => { const r = await call('/api/store/checkout', { method: 'POST', body: JSON.stringify({ player: 'a b', terms: true, items: [{ id: 'cos-tag' }] }) }); assert.equal(r.status, 400) });
await ok('checkout creates session with server prices', async () => {
  calls.length = 0; const r = await call('/api/store/checkout', { method: 'POST', body: JSON.stringify({ player: 'Steve', terms: true, items: [{ id: 'cos-kill-effect', price: 1 }, { id: 'cos-tag', gift: 'Alex' }] }) });
  const j = await r.json(); assert.equal(r.status, 200, JSON.stringify(j)); assert.match(j.url, /checkout\.stripe\.com/);
  const body = new URLSearchParams(calls.find(c => c[1].endsWith('/checkout/sessions'))[2]);
  assert.equal(body.get('line_items[0][price_data][unit_amount]'), String(CATALOG['cos-kill-effect'].price));
  assert.equal(body.get('payment_intent_data[metadata][items]'), 'cos-kill-effect,cos-tag');
  assert.equal(body.get('payment_intent_data[metadata][giftto]'), ',Alex');
  assert.equal(body.get('allow_promotion_codes'), 'true');
  assert.match(body.get('success_url'), /paid=\{CHECKOUT_SESSION_ID\}/) });
await ok('upgrade uses past orders', async () => {
  PIs.push({ id: 'pi_1', created: now, metadata: { player: 'steve', items: 'rank-1', gifts: '', giftto: '' } });
  calls.length = 0; await call('/api/store/checkout', { method: 'POST', body: JSON.stringify({ player: 'Steve', terms: true, items: [{ id: 'rank-3' }] }) });
  const body = new URLSearchParams(calls.find(c => c[1].endsWith('/checkout/sessions'))[2]);
  assert.equal(body.get('line_items[0][price_data][unit_amount]'), String(CATALOG['rank-3'].price - CATALOG['rank-1'].price)) });
await ok('plugin needs token', async () => assert.equal((await call('/api/store/pending')).status, 401));
await ok('plugin gets pending orders', async () => { const j = await (await call('/api/store/pending', { headers: { Authorization: 'Bearer tok' } })).json(); assert.equal(j.orders.length, 1); assert.equal(j.orders[0].items[0].id, 'rank-1') });
await ok('delivered marks and hides', async () => {
  await call('/api/store/delivered', { method: 'POST', headers: { Authorization: 'Bearer tok' }, body: JSON.stringify({ ids: ['pi_1', 'bad id'] }) });
  const j = await (await call('/api/store/pending', { headers: { Authorization: 'Bearer tok' } })).json(); assert.equal(j.orders.length, 0) });
await ok('webhook rejects unsigned', async () => assert.equal((await call('/api/store/webhook', { method: 'POST', body: '{}' })).status, 400));
await ok('webhook accepts signed', async () => { const b = '{"type":"checkout.session.completed"}'; assert.equal((await call('/api/store/webhook', { method: 'POST', body: b, headers: { 'Stripe-Signature': sign('whsec_x', now, b) } })).status, 200) });
console.log(pass, 'passed');

// --- pending follows Stripe's next_page
await ok('pending reads every page', async () => {
  const real = globalThis.fetch; let n = 0;
  globalThis.fetch = async (u) => { const url = new URL(u); n++; const pg = url.searchParams.get('page');
    const mk = i => ({ id: 'pi_p' + i, created: now, metadata: { player: 'p' + i, items: 'cos-tag' } });
    return new Response(JSON.stringify(pg ? { data: [mk(2)], has_more: false } : { data: [mk(1)], has_more: true, next_page: 'pg2' }), { status: 200 }) };
  const j = await (await call('/api/store/pending', { headers: { Authorization: 'Bearer tok' } })).json();
  globalThis.fetch = real; assert.equal(j.orders.length, 2); assert.equal(n, 2) });
await ok('token check rejects near-miss', async () => assert.equal((await call('/api/store/pending', { headers: { Authorization: 'Bearer tox' } })).status, 401));
console.log(pass, 'passed (with paging)');
