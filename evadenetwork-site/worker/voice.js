// ===================== Evade Network proximity voice =====================
// How it works:
//  - The Minecraft server (plugin EvadeVoice) keeps one WebSocket open to /api/voice/server, signed in with
//    the Worker secret VOICE_SERVER_KEY. It sends a one-time link token when a player types /voice, and, only
//    while someone is in voice, every player's position 4 times a second.
//  - Each player's browser (evadenetwork.com/voice) opens /api/voice/ws?t=<token>. The room tells it who is
//    near and passes the WebRTC handshake between browsers. Audio goes browser to browser (peer to peer),
//    never through Cloudflare, so the free plan easily covers it.
//  - One Durable Object ("VoiceRoom", SQLite backed, so it works on the free plan) holds the room. It uses
//    hibernatable WebSockets, so it costs nothing while nobody talks.
//   GET /api/voice/status                       -> {server:bool, inVoice:n}
//   GET /api/voice/server   (WebSocket, Bearer VOICE_SERVER_KEY)
//   GET /api/voice/ws?t=... (WebSocket, player token)
const VOICE_RANGE = 48;          // blocks: voices fade to silent here
const VOICE_LINK = 8;            // extra blocks before a connection is dropped (stops flapping at the edge)
const TOKEN_TTL = 24 * 3600e3;   // a /voice link works for 24 hours
const UUID_RE = /^[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}$/i;
const TOKEN_RE = /^[A-Za-z0-9_-]{20,64}$/;
const vjson = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } });

function safeEq(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let d = 0; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i); return d === 0;
}

async function voiceApi(req, env, url) {
  if (!env.VOICE) return vjson({ error: 'Voice chat is not set up yet.' }, 503);
  const room = env.VOICE.get(env.VOICE.idFromName('main'));
  const p = url.pathname;
  if (p === '/api/voice/status') return room.fetch('https://room/status');
  if (req.headers.get('Upgrade') !== 'websocket') return vjson({ error: 'WebSocket only.' }, 426);
  if (p === '/api/voice/server') {
    const auth = (req.headers.get('Authorization') || '').replace(/^Bearer\s+/i, '');
    if (!env.VOICE_SERVER_KEY || !safeEq(auth, env.VOICE_SERVER_KEY)) return vjson({ error: 'Bad server key.' }, 401);
    return room.fetch('https://room/server', req);
  }
  if (p === '/api/voice/ws') {
    const o = req.headers.get('Origin');
    if (o && o !== url.origin && !/^https?:\/\/localhost(:\d+)?$/.test(o)) return vjson({ error: 'Wrong site.' }, 403);
    const t = url.searchParams.get('t') || '';
    if (!TOKEN_RE.test(t)) return vjson({ error: 'Bad link.' }, 400);
    return room.fetch('https://room/client?t=' + encodeURIComponent(t), req);
  }
  return vjson({ error: 'Not found.' }, 404);
}

async function iceServers(env) {
  const ice = [{ urls: ['stun:stun.cloudflare.com:3478', 'stun:stun.l.google.com:19302'] }];
  // Optional relay for players behind strict networks: set TURN_KEY_ID + TURN_KEY_TOKEN (Cloudflare Realtime TURN,
  // first 1,000 GB a month free). Without them, voice still works for almost everyone over STUN.
  if (env.TURN_KEY_ID && env.TURN_KEY_TOKEN) {
    try {
      const r = await fetch(`https://rtc.live.cloudflare.com/v1/turn/keys/${env.TURN_KEY_ID}/credentials/generate-ice-servers`, {
        method: 'POST', headers: { Authorization: 'Bearer ' + env.TURN_KEY_TOKEN, 'Content-Type': 'application/json' }, body: JSON.stringify({ ttl: 86400 })
      });
      if (r.ok) { const j = await r.json(); if (Array.isArray(j.iceServers)) return j.iceServers; if (j.iceServers) return [j.iceServers]; }
    } catch (e) { }
  }
  return ice;
}

export class VoiceRoom {
  constructor(ctx, env) {
    this.ctx = ctx; this.env = env;
    this.pos = new Map();      // uuid -> {n:name, w:world, x, y, z, yaw}  (lost on hibernation; the plugin resends)
    this.posAt = 0;
    this.lastUsers = '';
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping', 'pong'));
  }
  open(l) { return l.filter(w => w.readyState === 1); }
  server() { return this.open(this.ctx.getWebSockets('server'))[0] || null; }
  clients() { return this.open(this.ctx.getWebSockets('c')); }
  info(ws) { try { return ws.deserializeAttachment() || {}; } catch (e) { return {}; } }
  send(ws, o) { try { ws.send(typeof o === 'string' ? o : JSON.stringify(o)); } catch (e) { } }

  async fetch(req) {
    const url = new URL(req.url);
    if (url.pathname === '/status') return vjson({ server: !!this.server(), inVoice: this.clients().length, range: VOICE_RANGE });
    if (url.pathname === '/server') {
      for (const old of this.ctx.getWebSockets('server')) { try { old.close(4000, 'replaced'); } catch (e) { } }
      const [a, b] = Object.values(new WebSocketPair());
      this.ctx.acceptWebSocket(b, ['server']);
      b.serializeAttachment({ server: true });
      this.send(b, { t: 'hello', range: VOICE_RANGE });
      this.pushUsers(true, b);
      for (const c of this.clients()) this.send(c, { t: 'server', online: true });
      return new Response(null, { status: 101, webSocket: a });
    }
    if (url.pathname === '/client') {
      const t = url.searchParams.get('t');
      const tok = await this.ctx.storage.get('t:' + t);
      if (!tok || tok.exp < Date.now()) return vjson({ error: 'This voice link has run out. Type /voice in game for a new one.' }, 401);
      // One browser per player: a new tab takes over from the old one.
      for (const old of this.ctx.getWebSockets(tok.u)) { this.send(old, { t: 'replaced' }); try { old.close(4001, 'Opened somewhere else'); } catch (e) { } }
      const [a, b] = Object.values(new WebSocketPair());
      this.ctx.acceptWebSocket(b, ['c', tok.u]);
      b.serializeAttachment({ u: tok.u, n: tok.n, m: false, d: false });
      this.send(b, { t: 'hello', me: { u: tok.u, n: tok.n }, range: VOICE_RANGE, link: VOICE_RANGE + VOICE_LINK, server: !!this.server(), ice: await iceServers(this.env), exp: tok.exp });
      this.pushUsers();
      return new Response(null, { status: 101, webSocket: a });
    }
    return vjson({ error: 'Not found.' }, 404);
  }

  // Tell the plugin who is in voice; it only sends positions while this list is not empty.
  pushUsers(force, to) {
    const users = this.clients().map(c => this.info(c)).map(i => ({ u: i.u, m: !!i.m, d: !!i.d, v: i.v || {}, x: i.x || [] }));
    const key = JSON.stringify(users);
    if (!force && key === this.lastUsers) return;
    this.lastUsers = key;
    const s = to || this.server(); if (s) this.send(s, { t: 'voice', users });
  }

  async webSocketMessage(ws, raw) {
    if (typeof raw !== 'string' || raw.length > 64000) return;
    let m; try { m = JSON.parse(raw); } catch (e) { return; }
    const me = this.info(ws);
    if (me.server) return this.fromServer(m);
    if (!me.u) return;
    if (m.t === 'sig' && typeof m.to === 'string' && m.d && typeof m.d === 'object') {
      // Only pass handshakes between players who are actually near each other.
      if (!this.near(me.u, m.to, VOICE_RANGE + VOICE_LINK + 8)) return;
      for (const peer of this.ctx.getWebSockets(m.to)) if (this.info(peer).u === m.to) this.send(peer, { t: 'sig', from: me.u, d: m.d });
      return;
    }
    if (m.t === 'state') {
      me.m = !!m.m; me.d = !!m.d;
      if (m.v && typeof m.v === 'object') { const v = {}; for (const [k, n] of Object.entries(m.v).slice(0, 100)) if (UUID_RE.test(k) && Number.isFinite(+n)) v[k.toLowerCase()] = Math.max(0, Math.min(200, Math.round(+n))); me.v = v; }
      if (Array.isArray(m.x)) me.x = m.x.filter(k => typeof k === 'string' && UUID_RE.test(k)).slice(0, 100).map(k => k.toLowerCase());
      ws.serializeAttachment(me);
      this.pushUsers();
      return;
    }
  }

  near(a, b, r) {
    const p = this.pos.get(a), q = this.pos.get(b);
    if (!p || !q || p.w !== q.w) return false;
    const dx = p.x - q.x, dy = p.y - q.y, dz = p.z - q.z; return dx * dx + dy * dy + dz * dz <= r * r;
  }

  async fromServer(m) {
    if (m.t === 'token' && TOKEN_RE.test(m.token || '') && UUID_RE.test(m.u || '') && typeof m.n === 'string') {
      await this.ctx.storage.put('t:' + m.token, { u: m.u.toLowerCase(), n: m.n.slice(0, 16), exp: Date.now() + TOKEN_TTL });
      if (!(await this.ctx.storage.getAlarm())) await this.ctx.storage.setAlarm(Date.now() + 6 * 3600e3);
      return;
    }
    if (m.t === 'kick' && UUID_RE.test(m.u || '')) {
      for (const c of this.ctx.getWebSockets(m.u.toLowerCase())) { this.send(c, { t: 'kicked', why: String(m.why || '').slice(0, 200) }); try { c.close(4002, 'kicked'); } catch (e) { } }
      return;
    }
    if (m.t === 'ctl' && UUID_RE.test(m.u || '') && ['mute', 'deaf', 'vol', 'pmute'].includes(m.a)) {
      const out = { t: 'ctl', a: m.a, v: m.a === 'vol' ? Math.max(0, Math.min(200, Math.round(+m.v || 0))) : !!m.v };
      if (m.p !== undefined) { if (!UUID_RE.test(m.p)) return; out.p = m.p.toLowerCase(); }
      for (const c of this.ctx.getWebSockets(m.u.toLowerCase())) this.send(c, out);
      return;
    }
    if (m.t === 'pos' && Array.isArray(m.p)) {
      this.pos.clear();
      for (const r of m.p.slice(0, 500)) {
        if (!Array.isArray(r) || r.length < 7 || typeof r[0] !== 'string') continue;
        this.pos.set(r[0].toLowerCase(), { n: String(r[1]).slice(0, 16), w: String(r[2]).slice(0, 64), x: +r[3], y: +r[4], z: +r[5], yaw: +r[6] || 0 });
      }
      this.posAt = Date.now();
      this.broadcast();
    }
  }

  // Send every player in voice the people near them, positions relative to the listener.
  broadcast() {
    const list = this.clients();
    const inVoice = new Map();
    for (const c of list) { const i = this.info(c); if (i.u) inVoice.set(i.u, i); }
    const lim = VOICE_RANGE + VOICE_LINK, lim2 = lim * lim;
    for (const c of list) {
      const i = this.info(c); const p = this.pos.get(i.u);
      if (!p) { this.send(c, { t: 'pos', ingame: false }); continue; }
      const near = [];
      for (const [u, q] of this.pos) {
        if (u === i.u || q.w !== p.w) continue;
        const dx = q.x - p.x, dy = q.y - p.y, dz = q.z - p.z, d2 = dx * dx + dy * dy + dz * dz;
        if (d2 > lim2) continue;
        const v = inVoice.get(u);
        near.push([u, q.n, Math.round(dx * 10) / 10, Math.round(dy * 10) / 10, Math.round(dz * 10) / 10, v ? 1 : 0, v && v.m ? 1 : 0, v && v.d ? 1 : 0]);
      }
      near.sort((a, b) => (a[2] * a[2] + a[3] * a[3] + a[4] * a[4]) - (b[2] * b[2] + b[3] * b[3] + b[4] * b[4]));
      this.send(c, { t: 'pos', ingame: true, w: p.w, yaw: Math.round(p.yaw), near: near.slice(0, 40) });
    }
  }

  async webSocketClose(ws) { this.gone(ws); }
  async webSocketError(ws) { this.gone(ws); }
  gone(ws) {
    const i = this.info(ws);
    if (i.server) { for (const c of this.clients()) this.send(c, { t: 'server', online: false }); this.pos.clear(); return; }
    if (i.u) { this.pushUsers(); this.broadcast(); }
  }

  // Twice a day: forget run-out links.
  async alarm() {
    const now = Date.now(); const all = await this.ctx.storage.list({ prefix: 't:' }); const dead = [];
    for (const [k, v] of all) if (!v || v.exp < now) dead.push(k);
    for (let i = 0; i < dead.length; i += 128) await this.ctx.storage.delete(dead.slice(i, i + 128));
    if (all.size > dead.length) await this.ctx.storage.setAlarm(now + 6 * 3600e3);
  }
}
