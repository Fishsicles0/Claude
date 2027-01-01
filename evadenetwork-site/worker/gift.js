// ===================== Store credit: gift cards won on HCF =====================
// Credit can only be won in game. There is no payment anywhere in this file, and no way to add credit from a browser.
// The game server (EvadeHCF) calls POST /api/gift/sync with the key it already shares with the site (VOICE_SERVER_KEY).
// It sends cards (only the SHA-256 of each code), wins and the item list, and gets back the orders it has to hand out.
// One Durable Object ("GiftVault", SQLite) holds everything and runs one request at a time, so credit can't be spent twice.
//   GET  /api/gift/catalog                                   -> {open, items, wins}
//   POST /api/gift/card  {code}                              -> {name, balance, to, wins, orders, ...}
//   POST /api/gift/buy   {code, req, items:[{id,qty,to}]}    -> the same card, after the order
//   POST /api/gift/sync  (Bearer VOICE_SERVER_KEY)           see LINK.md in the project files
const GIFT_ABC = /^[A-HJ-NP-Z2-9]{20}$/, GIFT_ID = /^[A-Za-z0-9_.:-]{1,80}$/, GIFT_HASH = /^[0-9a-f]{64}$/;
const GIFT_RARITY = ['common', 'rare', 'legendary'];
const GIFT_STALE = 5 * 60e3;            // no word from the game server for this long: buying pauses
const GIFT_TRIES = 10, GIFT_LOCK = 10 * 60e3;   // wrong codes from one address, and how long it then waits
const GIFT_DAY = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/New_York' });
const gInt = (v, lo, hi) => Number.isInteger(v) && v >= lo && v <= hi;
const gText = (v, n) => typeof v === 'string' ? v.replace(/[\u0000-\u001f\u007f§]/g, ' ').trim().slice(0, n) : '';
const gUuid = v => typeof v === 'string' && UUID_RE.test(v) ? v.toLowerCase().replace(/-/g, '') : null;
const gName = v => typeof v === 'string' && PLAYER_RE.test(v) ? v : null;
const gList = (v, n) => Array.isArray(v) ? v.slice(0, n).filter(x => x !== null && x !== undefined) : [];
const giftCode = v => { const c = String(v || '').toUpperCase().replace(/[^A-Z0-9]/g, ''), k = c.length === 25 && c.startsWith('EVADE') ? c.slice(5) : c; return GIFT_ABC.test(k) ? k : null; };
const sha256 = async s => [...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(s)))].map(b => b.toString(16).padStart(2, '0')).join('');

const GIFT_FMT = 4;                     // raise this when cleanCatalog keeps a new field: the saved list is then asked for again
// How a rank looks in game, for the preview on the store page. Every field is optional; what isn't sent falls back to the page's own list.
function cleanLook(l) {
  if (!l || typeof l !== 'object') return null; const o = {}, hex = a => gList(a, 6).filter(c => typeof c === 'string' && /^#[0-9a-f]{6}$/i.test(c));
  if (gText(l.tag, 24)) o.tag = gText(l.tag, 24);
  for (const k of ['tagColors', 'shine']) if (hex(l[k]).length) o[k] = hex(l[k]);
  for (const k of ['hues', 'ready']) { const v = gList(l[k], 24).map(h => [gText(h && h.name, 20), ...hex(h && h.colors)]).filter(h => h[0] && h.length > 1); if (v.length) o[k] = v; }
  for (const k of ['pets', 'wings']) { const v = gList(l[k], 12).map(p => gText(p, 20)).filter(Boolean); if (v.length) o[k] = v; }
  for (const k of ['join', 'kill', 'tagText', 'gradient']) if (gInt(l[k], 1, 60)) o[k] = l[k];   // most letters, or most colors
  for (const k of ['moves', 'tagFollows']) if (l[k] === true) o[k] = true;   // tagFollows: the tag takes the colors picked for the name
  return Object.keys(o).length ? o : null;
}
function cleanCatalog(c) {
  if (!c || !Array.isArray(c.items) || !gText(String(c.version ?? ''), 80)) return null;
  const items = [], seen = new Set();
  for (const i of gList(c.items, 300)) {
    if (!GIFT_ID.test(i.id || '') || seen.has(i.id) || !gInt(i.price, 1, 1e6) || !gText(i.name, 60)) continue; seen.add(i.id);
    const o = { id: i.id, kind: gText(i.kind, 24) || 'item', name: gText(i.name, 60), text: String(typeof i.text === 'string' ? i.text : '').split('\n').map(l => gText(l, 240)).filter(Boolean).slice(0, 4).join('\n'), price: i.price, icon: gText(i.icon, 48), qty: gInt(i.qty, 1, 64) ? i.qty : 1 };
    if (gInt(i.dayLimit, 1, 1000)) { o.dayLimit = i.dayLimit; o.group = gText(i.limitGroup, 40) || 'item:' + i.id; }
    // Rarity groups the page. Books and keys carry it in their name, so an older plugin that doesn't send it still gets groups.
    const r = GIFT_RARITY.includes(i.rarity) ? i.rarity : /^(book|key)$/.test(o.kind) ? o.name.split(' ')[0].toLowerCase() : ''; if (GIFT_RARITY.includes(r)) o.rarity = r;
    if (gInt(i.mapLimit, 1, 1000)) { o.mapLimit = i.mapLimit; o.mapGroup = gText(i.mapGroup, 40) || 'item:' + i.id; }   // per player per map
    if (gInt(i.opensAt, 1, 1e14)) o.opensAt = i.opensAt;                                                                  // can be seen, can't be bought before this moment
    if (i.kind === 'rank') { if (!gInt(i.rank, 1, 9)) continue; o.rank = i.rank; o.once = true; o.perks = gList(i.perks, 12).map(l => gText(l, 100)).filter(Boolean); const look = cleanLook(i.look); if (look) o.look = look; }
    if (i.once === true || i.kind === 'look') o.once = true;   // looks are kept for good, so a second one would waste credit
    items.push(o);
  }
  const wins = gList(c.wins, 40).filter(w => gText(w.name, 80) && gInt(w.amount, 1, 1e6)).map(w => ({ name: gText(w.name, 80), amount: w.amount }));
  return items.length ? { fmt: GIFT_FMT, version: gText(String(c.version), 80), map: gText(String(c.map ?? ''), 40), items, wins } : null;
}

// A rank costs the difference to the best rank the player already has. null = has it, or a better one.
function rankPrice(it, has, items) { const own = items.filter(i => i.rank && has.has(i.id)).sort((a, b) => b.rank - a.rank)[0]; return !own ? it.price : own.rank >= it.rank ? null : Math.max(1, it.price - own.price); }

export class GiftVault {
  constructor(ctx, env) {
    this.ctx = ctx; this.sql = ctx.storage.sql; this.tries = new Map();
    for (const q of ['CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT)',
      'CREATE TABLE IF NOT EXISTS cards(uuid TEXT PRIMARY KEY, hash TEXT UNIQUE, name TEXT, bal INTEGER NOT NULL DEFAULT 0, recips TEXT)',
      'CREATE TABLE IF NOT EXISTS credits(id TEXT PRIMARY KEY, uuid TEXT, amount INTEGER, why TEXT, at INTEGER)',
      'CREATE INDEX IF NOT EXISTS credits_u ON credits(uuid, at)',
      'CREATE TABLE IF NOT EXISTS orders(id TEXT PRIMARY KEY, req TEXT, payer TEXT, uuid TEXT, name TEXT, items TEXT, total INTEGER, at INTEGER, state INTEGER NOT NULL DEFAULT 0, why TEXT, done INTEGER, UNIQUE(payer, req, uuid))',
      'CREATE INDEX IF NOT EXISTS orders_s ON orders(state, at)',
      'CREATE TABLE IF NOT EXISTS lines(oid TEXT, uuid TEXT, item TEXT, grp TEXT, qty INTEGER, day TEXT)',
      'CREATE INDEX IF NOT EXISTS lines_u ON lines(uuid, day)',
      'CREATE TABLE IF NOT EXISTS owned(uuid TEXT PRIMARY KEY, items TEXT)']) this.sql.exec(q);
    const cols = this.rows('PRAGMA table_info(lines)').map(c => c.name);
    for (const c of ['map', 'mgrp']) if (!cols.includes(c)) this.sql.exec(`ALTER TABLE lines ADD COLUMN ${c} TEXT`);
  }
  rows(q, ...a) { return this.sql.exec(q, ...a).toArray(); }
  meta(k) { const r = this.rows('SELECT v FROM meta WHERE k=?', k)[0]; return r ? r.v : null; }
  setMeta(k, v) { this.sql.exec('INSERT INTO meta(k,v) VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v', k, v); }
  catalog() { const c = this.meta('catalog'), o = c ? JSON.parse(c) : null; return o && o.fmt !== GIFT_FMT ? { ...cleanCatalog({ ...o, items: o.items.map(i => ({ ...i, limitGroup: i.group, look: i.look && { ...i.look, ...Object.fromEntries(['hues', 'ready'].map(k => [k, gList(i.look[k], 24).map(h => ({ name: h[0], colors: h.slice(1) }))])) } })) }), fmt: 0 } : o; }
  open(now) { return now - (+this.meta('sync') || 0) < GIFT_STALE && !!this.meta('catalog'); }

  async fetch(req) {
    const p = new URL(req.url).pathname, now = Date.now();
    if (p === '/catalog') { const c = this.catalog(); return json({ open: this.open(now), map: c ? c.map || '' : '', items: c ? c.items : [], wins: c ? c.wins : [] }); }
    const b = await req.json();
    // Everything below is one block without a single await, inside one transaction: nothing else can run in between.
    if (p === '/sync') return json(this.ctx.storage.transactionSync(() => this.sync(b, now)));
    const ip = req.headers.get('x-ip') || '?', wait = this.locked(ip, now);
    if (wait) return json({ error: `Too many wrong codes. Try again in ${Math.ceil(wait / 60e3)} minutes.` }, 429);
    const card = b.hash && this.rows('SELECT * FROM cards WHERE hash=?', b.hash)[0];
    if (!card) { this.miss(ip, now); return json({ error: "That code doesn't match a gift card. Check it and try again." }, 404); }
    this.tries.delete(ip);
    if (p === '/card') return json(this.view(card, now));
    if (p === '/buy') { const r = this.ctx.storage.transactionSync(() => this.buy(card, b, now)); return r.error ? json(r, r.status || 400) : json(r); }
    return json({ error: 'Not found.' }, 404);
  }
  locked(ip, now) { const t = this.tries.get(ip); if (!t) return 0; if (now >= t.until) { this.tries.delete(ip); return 0; } return t.n >= GIFT_TRIES ? t.until - now : 0; }
  miss(ip, now) {
    if (this.tries.size > 5000) for (const [k, t] of this.tries) if (now >= t.until) this.tries.delete(k);
    const t = this.tries.get(ip) || { n: 0 }; t.n++; t.until = now + GIFT_LOCK; this.tries.set(ip, t);
  }
  recips(card) { const l = JSON.parse(card.recips || '[]'); return l.some(r => r.uuid === card.uuid) ? l : [{ uuid: card.uuid, name: card.name }, ...l]; }
  used(uuid, day) { const o = {}; for (const r of this.rows('SELECT l.grp g, SUM(l.qty) n FROM lines l JOIN orders o ON o.id=l.oid WHERE l.uuid=? AND l.day=? AND o.state<2 AND l.grp IS NOT NULL GROUP BY l.grp', uuid, day)) o[r.g] = r.n; return o; }
  usedMap(uuid, map) { const o = {}; for (const r of this.rows('SELECT l.mgrp g, SUM(l.qty) n FROM lines l JOIN orders o ON o.id=l.oid WHERE l.uuid=? AND l.map=? AND o.state<2 AND l.mgrp IS NOT NULL GROUP BY l.mgrp', uuid, map)) o[r.g] = r.n; return o; }
  // Looks a player has, plus the ones on their way or handed out so recently that the game server may not have told us yet.
  has(uuid, now) {
    const r = this.rows('SELECT items FROM owned WHERE uuid=?', uuid)[0], s = new Set(r ? JSON.parse(r.items) : []);
    for (const l of this.rows('SELECT l.item i FROM lines l JOIN orders o ON o.id=l.oid WHERE l.uuid=? AND (o.state=0 OR (o.state=1 AND o.done>?))', uuid, now - 864e5)) s.add(l.i);
    return s;
  }
  view(card, now) {
    const day = GIFT_DAY.format(now), cat = this.catalog(), map = cat?.map || '', once = new Set((cat?.items || []).filter(i => i.once).map(i => i.id));
    return {
      open: this.open(now), name: card.name, uuid: card.uuid, balance: card.bal,
      to: this.recips(card).map(r => ({ uuid: r.uuid, name: r.name, used: this.used(r.uuid, day), usedMap: this.usedMap(r.uuid, map), has: [...this.has(r.uuid, now)].filter(i => once.has(i)) })),
      wins: this.rows('SELECT amount, why, at FROM credits WHERE uuid=? ORDER BY at DESC, id LIMIT 10', card.uuid),
      orders: this.rows('SELECT id, name, items, total, at, state, why FROM orders WHERE payer=? ORDER BY at DESC, id LIMIT 15', card.uuid).map(o => ({ ...o, items: JSON.parse(o.items) }))
    };
  }
  buy(card, b, now) {
    if (typeof b.req !== 'string' || !/^[A-Za-z0-9-]{8,64}$/.test(b.req)) return { error: 'Reload the page and try again.' };
    // The same press sent twice (slow phone, double tap) is the same order.
    if (this.rows('SELECT 1 x FROM orders WHERE payer=? AND req=? LIMIT 1', card.uuid, b.req).length) return this.view(card, now);
    if (!this.open(now)) return { error: 'The game server is offline, so buying is paused. Your credit is safe.', status: 503 };
    const full = this.catalog(), map = full.map || '', cat = new Map(full.items.map(i => [i.id, i])), to = new Map(this.recips(card).map(r => [r.uuid, r.name]));
    const want = new Map(), cost = new Map(), day = GIFT_DAY.format(now); let total = 0;
    for (const x of gList(b.items, 60)) {
      const it = cat.get(x.id), u = gUuid(x.to) || card.uuid;
      if (!it) return { error: 'An item in your basket is no longer on sale. If the map just ended, it will be sold again when the next map starts.' };
      if (!gInt(x.qty, 1, 64)) return { error: 'Pick an amount from 1 to 64.' };
      if (!to.has(u)) return { error: 'You can only send items to players on your team.' };
      const m = want.get(u) || want.set(u, new Map()).get(u); m.set(it.id, (m.get(it.id) || 0) + x.qty); if (!it.rank) total += it.price * x.qty;
    }
    if (!want.size) return { error: 'Your basket is empty.' };
    for (const [u, m] of want) {
      const used = this.used(u, day), usedMap = this.usedMap(u, map), has = this.has(u, now), who = to.get(u);
      const ranks = [...m.keys()].filter(id => cat.get(id).rank);
      if (ranks.length > 1) return { error: 'Pick one rank. The higher one already includes the lower ones.' };
      if (ranks.length) {
        const it = cat.get(ranks[0]), way = this.rows('SELECT l.item i FROM lines l JOIN orders o ON o.id=l.oid WHERE l.uuid=? AND o.state=0', u).find(l => cat.get(l.i)?.rank);
        if (way) return { error: `${who}'s last rank is still on its way. Try again once it's delivered.` };   // a refund of the lower rank after a cheap upgrade would give credit away
        const c = rankPrice(it, has, full.items); if (c === null) return { error: `${who} already has ${it.name} or a higher rank.` }; cost.set(u + it.id, c); total += c * m.get(it.id);
      }
      for (const [id, n] of m) {
        const it = cat.get(id);
        if (it.once && (n > 1 || has.has(id))) return { error: n > 1 ? `${it.name} can only be bought once.` : `${who} already has ${it.name}.` };
        if (it.opensAt > now) return { error: `${it.name} can't be bought yet. It opens later this map.` };
        if (it.mapLimit) { usedMap[it.mapGroup] = (usedMap[it.mapGroup] || 0) + n; if (usedMap[it.mapGroup] > it.mapLimit) return { error: `${it.name} goes over the limit of ${it.mapLimit} per map for ${who}.` }; }
        if (it.dayLimit) { used[it.group] = (used[it.group] || 0) + n; if (used[it.group] > it.dayLimit) return { error: `${it.name} goes over the daily limit of ${it.dayLimit} for ${who}. It resets at midnight Eastern.` }; }
      }
    }
    if (total > card.bal) return { error: `That costs ${total} credit and you have ${card.bal}.` };
    this.sql.exec('UPDATE cards SET bal=bal-? WHERE uuid=?', total, card.uuid);
    for (const [u, m] of want) {
      const oid = crypto.randomUUID(); let sum = 0;
      const items = [...m].map(([id, n]) => { const it = cat.get(id); sum += (cost.get(u + id) ?? it.price) * n; this.sql.exec('INSERT INTO lines(oid,uuid,item,grp,qty,day,map,mgrp) VALUES(?,?,?,?,?,?,?,?)', oid, u, id, it.group || null, n, day, map, it.mapGroup || null); return { id, name: it.name, qty: n, gives: it.qty * n }; });
      this.sql.exec('INSERT INTO orders(id,req,payer,uuid,name,items,total,at) VALUES(?,?,?,?,?,?,?,?)', oid, b.req, card.uuid, u, to.get(u), JSON.stringify(items), sum, now);
    }
    return this.view(this.rows('SELECT * FROM cards WHERE uuid=?', card.uuid)[0], now);
  }
  sync(b, now) {
    const out = { ok: true, catalogVersion: null, cards: [], credits: [], confirm: [], refuse: [], balances: {}, orders: [] };
    if (b.catalog) { const c = cleanCatalog(b.catalog); if (c) this.setMeta('catalog', JSON.stringify(c)); else out.catalogError = 'The catalog was not accepted. The old one stays.'; }
    this.setMeta('sync', String(now)); const cur = this.catalog(); out.catalogVersion = cur && cur.fmt === GIFT_FMT ? cur.version : null;
    for (const c of gList(b.cards, 5000)) {
      const u = gUuid(c.uuid), n = gName(c.name), h = typeof c.hash === 'string' ? c.hash.toLowerCase() : ''; if (!u || !n || !GIFT_HASH.test(h)) continue;
      const r = JSON.stringify(gList(c.to, 60).map(t => ({ uuid: gUuid(t.uuid), name: gName(t.name) })).filter(t => t.uuid && t.name));
      const old = this.rows('SELECT * FROM cards WHERE uuid=?', u)[0], clash = this.rows('SELECT uuid FROM cards WHERE hash=? AND uuid<>?', h, u)[0]; if (clash) continue;
      if (!old) this.sql.exec('INSERT INTO cards(uuid,hash,name,bal,recips) VALUES(?,?,?,0,?)', u, h, n, r);
      else if (old.hash !== h || old.name !== n || old.recips !== r) this.sql.exec('UPDATE cards SET hash=?, name=?, recips=? WHERE uuid=?', h, n, r, u);
      out.cards.push(c.uuid); 
    }
    for (const c of gList(b.credits, 5000)) {
      const u = gUuid(c.uuid); if (!u || !GIFT_ID.test(c.id || '') || !gInt(c.amount, -1e6, 1e6) || !c.amount) continue;
      if (!this.rows('SELECT 1 x FROM credits WHERE id=?', c.id).length) {
        if (!this.rows('SELECT 1 x FROM cards WHERE uuid=?', u).length) continue;     // no card yet: not answered, so it is sent again
        this.sql.exec('INSERT INTO credits VALUES(?,?,?,?,?)', c.id, u, c.amount, gText(c.why, 80), gInt(c.at, 1, now + 6e4) ? c.at : now);
        this.sql.exec('UPDATE cards SET bal=bal+? WHERE uuid=?', c.amount, u);
      }
      out.credits.push(c.id);
    }
    if (b.owned && typeof b.owned === 'object') for (const [k, l] of Object.entries(b.owned).slice(0, 5000)) {
      const u = gUuid(k); if (!u) continue; const v = JSON.stringify(gList(l, 300).filter(i => typeof i === 'string' && GIFT_ID.test(i)));
      if ((this.rows('SELECT items FROM owned WHERE uuid=?', u)[0] || {}).items !== v) this.sql.exec('INSERT INTO owned VALUES(?,?) ON CONFLICT(uuid) DO UPDATE SET items=excluded.items', u, v);
    }
    for (const id of gList(b.confirm, 1000)) { if (typeof id !== 'string') continue; this.sql.exec('UPDATE orders SET state=1, done=? WHERE id=? AND state=0', now, id); out.confirm.push(id); }
    for (const r of gList(b.refuse, 1000)) {
      if (typeof r.id !== 'string') continue; const o = this.rows('SELECT * FROM orders WHERE id=? AND state=0', r.id)[0];
      if (o) { this.sql.exec('UPDATE orders SET state=2, why=?, done=? WHERE id=?', gText(r.why, 120), now, r.id); this.sql.exec('UPDATE cards SET bal=bal+? WHERE uuid=?', o.total, o.payer); }
      out.refuse.push(r.id);
    }
    const bal = this.rows('SELECT uuid, bal FROM cards').reduce((m, r) => m.set(r.uuid, r.bal), new Map());
    for (const x of [...gList(b.cards, 5000), ...gList(b.credits, 5000)]) { const u = gUuid(x.uuid); if (u && bal.has(u)) out.balances[x.uuid] = bal.get(u); }
    const dash = u => u.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5');
    out.orders = this.rows('SELECT * FROM orders WHERE state=0 ORDER BY at, id LIMIT 100').map(o => ({ id: o.id, uuid: dash(o.uuid), name: o.name, from: dash(o.payer), at: o.at, total: o.total, items: JSON.parse(o.items).map(i => ({ id: i.id, qty: i.qty })) }));
    return out;
  }
}

let giftMemo = { until: 0, body: null };
async function giftApi(req, env, url) {
  if (!env.GIFT) return json({ error: 'The store is not open yet.' }, 503);
  const vault = env.GIFT.get(env.GIFT.idFromName('main')), p = url.pathname.slice('/api/gift'.length), now = Date.now();
  const pass = async (path, body, ip) => { const r = await vault.fetch('https://vault' + path, { method: 'POST', body: JSON.stringify(body), headers: ip ? { 'x-ip': ip } : {} }); return json(await r.json(), r.status); };
  if (p === '/catalog') {
    if (req.method !== 'GET') return json({ error: 'GET only.' }, 405);
    if (now >= giftMemo.until) giftMemo = { until: now + 20e3, body: await (await vault.fetch('https://vault/catalog')).json() };
    return json(giftMemo.body);
  }
  if (!['/sync', '/card', '/buy'].includes(p)) return json({ error: 'Not found.' }, 404);
  if (req.method !== 'POST') return json({ error: 'POST only.' }, 405);
  if (p === '/sync') {
    const auth = (req.headers.get('Authorization') || '').replace(/^Bearer\s+/i, '');
    if (!env.VOICE_SERVER_KEY || !safeEq(auth, env.VOICE_SERVER_KEY)) return json({ error: 'Bad server key.' }, 401);
    const t = await req.text(); if (t.length > 3e6) return json({ error: 'Too big.' }, 413);
    let d; try { d = JSON.parse(t); } catch (e) { d = null; } if (!d || d.v !== 1) return json({ error: 'Bad body.' }, 400);
    giftMemo.until = 0; return pass('/sync', d);
  }
  // Browser calls: only from this site, small bodies only. The code goes no further than this function; the vault sees its hash.
  const o = req.headers.get('Origin'); if (o && o !== url.origin) return json({ error: 'Wrong site.' }, 403);
  const t = await req.text(); if (t.length > 2e4) return json({ error: 'Too big.' }, 413);
  let d; try { d = JSON.parse(t); } catch (e) { d = null; } if (!d || typeof d !== 'object') return json({ error: 'Bad request.' }, 400);
  const code = giftCode(d.code); if (!code) return json({ error: 'A code looks like EVADE-XXXXX-XXXXX-XXXXX-XXXXX.' }, 400);
  const ip = req.headers.get('CF-Connecting-IP') || '?', net = ip.includes(':') ? ip.split(':').slice(0, 4).join(':') : ip;   // one home = one IPv6 /64
  return pass(p, { hash: await sha256(code), req: d.req, items: d.items }, (await sha256('evade-gift|' + net)).slice(0, 24));
}
