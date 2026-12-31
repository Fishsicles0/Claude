// ===================== Evade store API (Stripe) =====================
// Off until the Worker has the secret STRIPE_SECRET_KEY. Prices always come from CATALOG (built from
// site/assets/catalog.js at pack time: only items marked on_sale with a whole-cent price), never from the browser. Orders live in Stripe itself (PaymentIntent
// metadata), so no database is needed:
//   POST /api/store/checkout   {player, items:[{id,gift}]}         -> {url} (Stripe Checkout)
//   GET  /api/store/order?id=cs_...                                 -> {status, player, items, total}
//   POST /api/store/webhook    (Stripe, signed with STRIPE_WEBHOOK_SECRET) -> 200
//   GET  /api/store/pending    (Bearer STORE_PLUGIN_TOKEN)          -> {orders:[...]} paid, not delivered
//   POST /api/store/delivered  (Bearer STORE_PLUGIN_TOKEN) {ids:[pi_...]} -> marks them delivered
const NAME_RE = /^[A-Za-z0-9_]{3,16}$/;
// Ranks from lowest to highest tier, read from the catalogue (rank-1, rank-2, ...).
const rankOrder = () => Object.keys(CATALOG).filter(k => CATALOG[k].cat === 'ranks').sort((a, b) => (CATALOG[a].tier || 0) - (CATALOG[b].tier || 0));
// Constant-time string compare, so a wrong token can't be guessed one character at a time.
function sameStr(a, b) { if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false; let d = 0; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i); return d === 0 }
// Stripe search returns 100 at a time; follow next_page so nothing is missed (capped at 20 pages).
async function searchAll(env, query) {
  const out = []; let page = null;
  for (let i = 0; i < 20; i++) {
    const q = { query, limit: '100' }; if (page) q.page = page;
    const res = await stripe(env, 'GET', 'payment_intents/search?' + new URLSearchParams(q));
    out.push(...res.data); if (!res.has_more || !res.next_page) break; page = res.next_page;
  }
  return out;
}
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } });

async function stripe(env, method, path, form) {
  const r = await fetch('https://api.stripe.com/v1/' + path, {
    method, headers: { Authorization: 'Bearer ' + env.STRIPE_SECRET_KEY, ...(form ? { 'Content-Type': 'application/x-www-form-urlencoded' } : {}) },
    body: form ? new URLSearchParams(form).toString() : undefined
  });
  const j = await r.json(); if (!r.ok) throw new Error((j.error && j.error.message) || 'Stripe error ' + r.status); return j;
}
// Highest rank a player already owns, from their paid orders (so upgrades only charge the difference).
async function ownedRank(env, player) {
  const q = `status:'succeeded' AND metadata['player']:'${player.toLowerCase()}'`;
  const RANK_ORDER = rankOrder(); let best = -1;
  for (const pi of await searchAll(env, q)) for (const id of (pi.metadata.items || '').split(',')) { const k = RANK_ORDER.indexOf(id); if (k > best && !(pi.metadata.gifts || '').split(',').includes(id)) best = k }
  return best;
}
export function priceCart(items, owned = -1) {
  if (!Array.isArray(items) || !items.length || items.length > 40) throw new Error('Your cart is empty or too big.');
  const lines = []; const seen = new Set(); const RANK_ORDER = rankOrder();
  for (const it of items) {
    const c = CATALOG[it && it.id]; if (!c) throw new Error('Unknown item.');
    const gift = it.gift ? String(it.gift).trim() : '';
    if (gift && !NAME_RE.test(gift)) throw new Error('Gift names must be real Minecraft names.');
    const key = it.id + '|' + gift.toLowerCase(); if (seen.has(key) && c.cat !== 'gifts') throw new Error('An item is in your cart twice.'); seen.add(key);
    let amount = c.price, note = '';
    const r = RANK_ORDER.indexOf(it.id);
    if (r >= 0 && !gift && owned >= 0) {
      if (owned >= r) throw new Error('You already own ' + c.name + ' or higher.');
      amount = c.price - CATALOG[RANK_ORDER[owned]].price; note = ' (upgrade)';
    }
    lines.push({ id: it.id, gift, name: c.name + note + (gift ? ' for ' + gift : ''), amount });
  }
  return lines;
}
async function checkout(req, env, origin) {
  if (!env.STRIPE_SECRET_KEY) return json({ error: 'Payments open soon. Your cart is saved on this device.' }, 503);
  let b; try { b = await req.json() } catch (e) { return json({ error: 'Bad request.' }, 400) }
  const player = String(b.player || '').trim(); if (!NAME_RE.test(player)) return json({ error: 'Enter your Minecraft name first.' }, 400);
  if (!b.terms) return json({ error: 'Please accept the store terms.' }, 400);
  let lines; try { lines = priceCart(b.items, await ownedRank(env, player)) } catch (e) { return json({ error: e.message }, 400) }
  const form = { mode: 'payment', success_url: origin + '/store?paid={CHECKOUT_SESSION_ID}', cancel_url: origin + '/store?cancelled=1', allow_promotion_codes: 'true',
    'metadata[player]': player.toLowerCase(), 'metadata[name]': player, 'payment_intent_data[metadata][player]': player.toLowerCase(), 'payment_intent_data[metadata][name]': player,
    'payment_intent_data[metadata][items]': lines.map(l => l.id).join(','), 'payment_intent_data[metadata][gifts]': lines.filter(l => l.gift).map(l => l.id).join(','),
    'payment_intent_data[metadata][giftto]': lines.map(l => l.gift).join(','), 'payment_intent_data[description]': 'Evade Network store: ' + player };
  lines.forEach((l, i) => { form[`line_items[${i}][quantity]`] = '1'; form[`line_items[${i}][price_data][currency]`] = 'usd'; form[`line_items[${i}][price_data][unit_amount]`] = String(l.amount); form[`line_items[${i}][price_data][product_data][name]`] = l.name });
  try { const s = await stripe(env, 'POST', 'checkout/sessions', form); return json({ url: s.url }) } catch (e) { return json({ error: 'Payment could not start: ' + e.message }, 502) }
}
async function order(url, env) {
  if (!env.STRIPE_SECRET_KEY) return json({ error: 'Payments are not open.' }, 503);
  const id = url.searchParams.get('id') || ''; if (!/^cs_[A-Za-z0-9_]+$/.test(id)) return json({ error: 'Bad order id.' }, 400);
  try {
    const s = await stripe(env, 'GET', 'checkout/sessions/' + id + '?expand[]=line_items');
    return json({ status: s.payment_status, player: s.metadata.name || s.metadata.player, total: s.amount_total, created: s.created, items: s.line_items.data.map(l => l.description) });
  } catch (e) { return json({ error: 'Order not found.' }, 404) }
}
async function hmacHex(secret, msg) {
  const k = await crypto.subtle.importKey('raw', new TextEncoder().encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return [...new Uint8Array(await crypto.subtle.sign('HMAC', k, new TextEncoder().encode(msg)))].map(b => b.toString(16).padStart(2, '0')).join('');
}
export async function verifyStripe(payload, header, secret, now = Date.now() / 1000) {
  const parts = Object.fromEntries((header || '').split(',').map(p => p.split('=')).filter(p => p.length === 2 && p[0] !== 'v1'));
  const sigs = (header || '').split(',').filter(p => p.startsWith('v1=')).map(p => p.slice(3));
  const t = +parts.t; if (!t || !sigs.length || Math.abs(now - t) > 300) return false;
  const want = await hmacHex(secret, t + '.' + payload);
  return sigs.some(s => s.length === want.length && [...s].reduce((d, c, i) => d | (c.charCodeAt(0) ^ want.charCodeAt(i)), 0) === 0);
}
async function webhook(req, env) {
  const body = await req.text();
  if (!env.STRIPE_WEBHOOK_SECRET || !(await verifyStripe(body, req.headers.get('Stripe-Signature'), env.STRIPE_WEBHOOK_SECRET))) return json({ error: 'Bad signature.' }, 400);
  // Orders are read straight from Stripe by /pending, so the webhook only needs to acknowledge.
  return json({ ok: true });
}
const authed = (req, env) => !!env.STORE_PLUGIN_TOKEN && sameStr(req.headers.get('Authorization') || '', 'Bearer ' + env.STORE_PLUGIN_TOKEN);
async function pending(env) {
  const since = Math.floor(Date.now() / 1000) - 30 * 86400;
  const all = await searchAll(env, `status:'succeeded' AND created>${since}`);
  const orders = all.filter(pi => pi.metadata.player && pi.metadata.delivered !== '1').map(pi => {
    const ids = (pi.metadata.items || '').split(','), to = (pi.metadata.giftto || '').split(',');
    return { id: pi.id, player: pi.metadata.name || pi.metadata.player, created: pi.created, items: ids.map((id, i) => ({ id, giftTo: to[i] || null })) };
  });
  return json({ orders });
}
async function delivered(req, env) {
  let b; try { b = await req.json() } catch (e) { return json({ error: 'Bad request.' }, 400) }
  const ids = (b.ids || []).filter(id => /^pi_[A-Za-z0-9_]+$/.test(id)).slice(0, 50);
  for (const id of ids) await stripe(env, 'POST', 'payment_intents/' + id, { 'metadata[delivered]': '1', 'metadata[delivered_at]': String(Math.floor(Date.now() / 1000)) });
  return json({ ok: true, marked: ids.length });
}
export async function storeApi(req, env, url) {
  const p = url.pathname.replace(/\/$/, '');
  if (p === '/api/store/checkout' && req.method === 'POST') return checkout(req, env, url.origin);
  if (p === '/api/store/order' && req.method === 'GET') return order(url, env);
  if (p === '/api/store/webhook' && req.method === 'POST') return webhook(req, env);
  if (p === '/api/store/pending' && req.method === 'GET') return authed(req, env) ? pending(env) : json({ error: 'Unauthorized' }, 401);
  if (p === '/api/store/delivered' && req.method === 'POST') return authed(req, env) ? delivered(req, env) : json({ error: 'Unauthorized' }, 401);
  return json({ error: 'Not found' }, 404);
}
