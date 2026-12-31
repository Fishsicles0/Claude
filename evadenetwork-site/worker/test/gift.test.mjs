// Real Workers runtime: npm i miniflare@4 somewhere, then  MF=/that/folder node worker/test/gift.test.mjs   (run python3 worker/pack.py site first)
import path from 'path'; import { fileURLToPath } from 'url'; import { createRequire } from 'module'; import { createHash, randomUUID } from 'crypto';
const here = path.dirname(fileURLToPath(import.meta.url)), { Miniflare } = createRequire((process.env.MF || here) + '/x.js')('miniflare');
const KEY = 'k'.repeat(40), S = 'https://evadenetwork.com';
const mf = new Miniflare({ modules: true, scriptPath: path.join(here, '../worker.js'), compatibilityDate: '2025-06-01', bindings: { VOICE_SERVER_KEY: KEY, VOICE_OPEN: '0' },
  durableObjects: { VOICE: { className: 'VoiceRoom', useSQLite: true }, GIFT: { className: 'GiftVault', useSQLite: true } }, r2Buckets: ['MEDIA'] });
let n = 0, bad = 0; const ok = (t, v, x) => { n++; if (!v) { bad++; console.log('FAIL', t, x === undefined ? '' : JSON.stringify(x)); } else console.log('PASS', t); };
const call = async (p, b, h = {}) => { const r = await mf.dispatchFetch(S + p, { method: b === undefined ? 'GET' : 'POST', headers: { 'Content-Type': 'application/json', 'CF-Connecting-IP': '9.9.9.9', ...h }, body: b === undefined ? undefined : typeof b === 'string' ? b : JSON.stringify(b) }); return { s: r.status, j: await r.json().catch(() => null) }; };
const sync = async (b, k = KEY) => call('/api/gift/sync', { v: 1, ...b }, { Authorization: 'Bearer ' + k });
const sha = c => createHash('sha256').update(c).digest('hex'), req = () => randomUUID();
const A = randomUUID(), B = randomUUID(), C = randomUUID(), code = 'ABCDEFGHJKLMNPQRSTUV', shown = 'EVADE-ABCDE-FGHJK-LMNPQ-RSTUV', code2 = '23456789ABCDEFGHJKLM';
const items = [{ id: 'switcher', kind: 'ability', name: 'Switcher', text: 'Swap places', price: 15, icon: 'snowball', dayLimit: 6, limitGroup: 'ability' }, { id: 'bone', kind: 'ability', name: 'Anti-Build Bone', text: 'x', price: 20, icon: 'bone', dayLimit: 6, limitGroup: 'ability' },
  { id: 'trail', kind: 'look', name: 'Flame trail', text: 'x', price: 50, once: true }, { id: 'key', kind: 'key', name: 'Common Key', price: 10, qty: 3 }, { id: 'bad', name: 'Free', price: 0 }, { id: 'neg', name: 'Neg', price: -5 }];
const card = { hash: sha(code), uuid: A, name: 'Alpha', to: [{ uuid: A, name: 'Alpha' }, { uuid: B, name: 'Bravo' }] };

ok('closed before the first sync', (await call('/api/gift/catalog')).j.open === false);
ok('wrong server key', (await sync({}, 'x'.repeat(40))).s === 401 && (await sync({}, '')).s === 401);
ok('broken body', (await call('/api/gift/sync', '{', { Authorization: 'Bearer ' + KEY })).s === 400);
let r = await sync({ credits: [{ id: 'w0', uuid: A, amount: 100, why: 'KOTH' }] }); ok('credit without a card is not answered', r.j.credits.length === 0);
r = await sync({ catalog: { version: 'a1', items, wins: [{ name: 'KOTH', amount: 75 }] }, cards: [card], credits: [{ id: 'w1', uuid: A, amount: 200, why: 'Citadel' }] });
ok('first sync', r.j.ok && r.j.catalogVersion === 'a1' && r.j.cards[0] === A && r.j.credits[0] === 'w1' && r.j.balances[A] === 200, r);
r = await sync({ credits: [{ id: 'w1', uuid: A, amount: 200, why: 'Citadel' }, { id: 'w1', uuid: A, amount: 200 }] }); ok('same win twice counts once', r.j.balances[A] === 200 && r.j.credits.length === 2);
r = await call('/api/gift/catalog'); ok('catalog public, free and negative prices dropped', r.j.open && r.j.items.length === 4 && r.j.wins[0].amount === 75, r.j);
r = await call('/api/gift/card', { code: shown.toLowerCase() }); ok('code opens the card in any writing', r.j.name === 'Alpha' && r.j.balance === 200 && r.j.to.length === 2 && r.j.wins[0].why === 'Citadel', r);
ok('no hash or code leaks', !JSON.stringify(r.j).includes(sha(code)) && !JSON.stringify(r.j).includes(code));
ok('other site refused', (await call('/api/gift/card', { code }, { Origin: 'https://evil.example' })).s === 403);
ok('malformed code', (await call('/api/gift/card', { code: 'EVADE-1' })).s === 400);
const q = req(); r = await call('/api/gift/buy', { code, req: q, items: [{ id: 'switcher', qty: 2, to: A }, { id: 'key', qty: 1, to: B }], price: 0, total: 0 });
ok('buying for two players', r.s === 200 && r.j.balance === 160 && r.j.orders.length === 2, r);
r = await call('/api/gift/buy', { code, req: q, items: [{ id: 'switcher', qty: 2, to: A }, { id: 'key', qty: 1, to: B }] }); ok('same press twice is one order', r.j.balance === 160 && r.j.orders.length === 2);
ok('daily limit is shared', /daily limit/.test((await call('/api/gift/buy', { code, req: req(), items: [{ id: 'bone', qty: 5, to: A }] })).j.error));
ok('daily limit is per player', (r = await call('/api/gift/buy', { code, req: req(), items: [{ id: 'bone', qty: 1, to: B }] })).j.balance === 140, r);
ok('stranger refused', /on your team/.test((await call('/api/gift/buy', { code, req: req(), items: [{ id: 'key', qty: 1, to: C }] })).j.error));
for (const x of [0, -1, 1.5, '2', 65, null]) ok('amount ' + x, (await call('/api/gift/buy', { code, req: req(), items: [{ id: 'key', qty: x }] })).s === 400);
ok('unknown item, empty basket', (await call('/api/gift/buy', { code, req: req(), items: [{ id: 'nope', qty: 1 }] })).s === 400 && (await call('/api/gift/buy', { code, req: req(), items: [] })).s === 400);
ok('look twice in one basket', (await call('/api/gift/buy', { code, req: req(), items: [{ id: 'trail', qty: 1 }, { id: 'trail', qty: 1 }] })).s === 400);
r = await call('/api/gift/buy', { code, req: req(), items: [{ id: 'trail', qty: 1 }] }); ok('look once', r.j.balance === 90 && r.j.to[0].has[0] === 'trail', r);
ok('look again refused', /already has/.test((await call('/api/gift/buy', { code, req: req(), items: [{ id: 'trail', qty: 1 }] })).j.error));
// 30 buys at the same moment with credit for 9
let rs = await Promise.all(Array.from({ length: 30 }, () => call('/api/gift/buy', { code, req: req(), items: [{ id: 'key', qty: 1 }] })));
ok('30 buys at once spend the credit once', rs.filter(x => x.s === 200).length === 9 && (await call('/api/gift/card', { code })).j.balance === 0, rs.map(x => x.s));
ok('too little credit', /you have 0/.test((await call('/api/gift/buy', { code, req: req(), items: [{ id: 'key', qty: 1 }] })).j.error));
r = await sync({}); const all = r.j.orders; ok('orders wait for the server', all.length === 13 && all[0].uuid.length === 36 && !!all[0].items[0].id, all.length);
const trail = all.find(o => o.items[0].id === 'trail'), first = all.find(o => o.items[0].id === 'switcher');
r = await sync({ confirm: [first.id] }); ok('confirmed order leaves the list', r.j.orders.length === 12 && r.j.confirm[0] === first.id);
r = await sync({ refuse: [{ id: trail.id, why: 'Not available' }], cards: [card] }); ok('refused order pays back', r.j.balances[A] === 50 && r.j.orders.length === 11, r.j.balances);
r = await sync({ refuse: [{ id: trail.id }, { id: first.id }], cards: [card] }); ok('no double refund, none after delivery', r.j.balances[A] === 50 && r.j.refuse.length === 2);
r = await call('/api/gift/card', { code }); ok('page shows delivered and refunded', r.j.orders.some(o => o.state === 1) && r.j.orders.some(o => o.state === 2 && o.why === 'Not available'));
r = await sync({ owned: { [A]: ['trail'] } }); ok('owned look refused', /already has/.test((await call('/api/gift/buy', { code, req: req(), items: [{ id: 'trail', qty: 1 }] })).j.error));
r = await sync({ credits: [{ id: 'fix', uuid: A, amount: -80, why: 'Correction' }] }); ok('negative correction', r.j.balances[A] === -30);
await sync({ cards: [{ ...card, hash: sha(code2) }] }); ok('new code replaces the old one, credit stays', (await call('/api/gift/card', { code })).s === 404 && (await call('/api/gift/card', { code: code2 })).j.balance === -30);
r = await sync({ catalog: { version: 'a2', items: [] } }); ok('empty catalog keeps the old one', r.j.catalogVersion === 'a1' && !!r.j.catalogError);
let last; for (let i = 0; i < 11; i++) last = await call('/api/gift/card', { code: '99999999999999999999' }, { 'CF-Connecting-IP': '5.5.5.5' }); ok('locked after 10 wrong codes', last.s === 429, last);
ok('lock also stops a right code, others are fine', (await call('/api/gift/card', { code: code2 }, { 'CF-Connecting-IP': '5.5.5.5' })).s === 429 && (await call('/api/gift/card', { code: code2 })).s === 200);
ok('GET on buy refused', (await call('/api/gift/buy')).s === 405);
ok('voice and store pages still answer', (await call('/api/voice/status')).s === 200 && (await mf.dispatchFetch(S + '/store')).status === 200);
console.log(`${n - bad}/${n} passed`); await mf.dispose(); process.exit(bad ? 1 : 0);
