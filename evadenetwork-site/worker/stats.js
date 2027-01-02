// ===================== Leaderboards, player and team pages =====================
// The game server (EvadeHCF, WebStats.java) POSTs its stats here every few minutes, signed with the key it already
// shares with the site (VOICE_SERVER_KEY). The Worker keeps one JSON file in R2 and builds the pages from it, so
// visitors never reach the game server. Until the first numbers arrive every address below is a 404 and every link
// marked data-stats in the menu, footer and sitemap stays hidden. Nothing needs switching on.
//   POST /api/stats/server  (Bearer VOICE_SERVER_KEY) {v:1, at, players:[...], teams:[...]}
//   GET  /leaderboards, /player/<name>, /players?name=..., /team/<name>, /head/<name>.png
// A team may also carry where its points came from: pb (before the list began), ps [[cause, points, times]] and
// pl [[seconds, points, cause]], newest first. They are kept only when pb plus all of ps is exactly p.
// Only names and game stats are accepted. Any other field in the body is dropped.
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } });
const STATS_KEY = '_feed/stats.json', STATS_MAX = 3e6;
const STATS_STALE = 3 * 864e5;          // links are hidden again when the server has sent nothing for 3 days
const PLAYER_RE = /^[A-Za-z0-9_.]{1,17}$/, TEAM_RE = /^[A-Za-z0-9_]{1,24}$/;
const LADDERS = { nodebuff: 'NoDebuff', boxing: 'Boxing', sumo: 'Sumo', archer: 'Archer', classic: 'Classic', hcf: 'HCF', builduhc: 'Build UHC', finaluhc: 'Final UHC' };
const esc = s => String(s).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const int = v => Number.isFinite(v) ? Math.min(1e9, Math.max(0, Math.trunc(v))) : 0;
const ints = (a, n) => Array.from({ length: n }, (_, i) => int(Array.isArray(a) ? a[i] : 0));
const signed = v => Number.isFinite(v) ? Math.min(1e9, Math.max(-1e9, Math.trunc(v))) : 0;
const CAUSE_RE = /^[A-Za-z0-9 .,'&:()\/+-]{1,40}$/;
const fmt = n => n.toLocaleString('en-US');

// Where a team's points came from. Returns null when there is no list, false when it doesn't add up to the points shown.
function cleanPoints(t, now) {
  if (!Array.isArray(t.ps)) return null;
  const pb = signed(t.pb), ps = [];
  for (const s of t.ps) { if (!Array.isArray(s) || typeof s[0] !== "string" || !CAUSE_RE.test(s[0]) || ps.length >= 60) return false; ps.push([s[0], signed(s[1]), int(s[2])]); }
  if (pb + ps.reduce((a, s) => a + s[1], 0) !== signed(t.p)) return false;
  const pl = (Array.isArray(t.pl) ? t.pl : []).slice(0, 30).filter(c => Array.isArray(c) && typeof c[2] === 'string' && CAUSE_RE.test(c[2]) && c[0] > 1.6e9 && c[0] * 1000 < now + 36e5)
    .map(c => [Math.trunc(c[0] / 60) * 60, signed(c[1]), c[2]]).sort((a, b) => b[0] - a[0]);
  return { pb, ps, pl };
}
function cleanStats(d, now = Date.now()) {
  if (!d || d.v !== 1 || !Array.isArray(d.players) || !Array.isArray(d.teams)) return null;
  const players = [], teams = [], seen = new Set(); let unmatched = 0;
  for (const p of d.players.slice(0, 20000)) {
    if (!p || !PLAYER_RE.test(p.n) || seen.has(p.n.toLowerCase())) continue; seen.add(p.n.toLowerCase());
    const o = { n: p.n };
    if (p.hcf) o.hcf = ints(p.hcf, 3);                     // kills, deaths, best streak
    if (p.kp) o.kp = ints(p.kp, 6);                        // kills, deaths, best streak, assists, duel wins, FFA kills
    if (p.elo && typeof p.elo === 'object') for (const k in LADDERS) if (Array.isArray(p.elo[k])) (o.elo = o.elo || {})[k] = ints(p.elo[k], 4); // rating, games, wins, losses
    if (o.hcf || o.kp || o.elo) players.push(o);
  }
  for (const t of d.teams.slice(0, 5000)) {
    if (!t || !TEAM_RE.test(t.n)) continue;
    const pts = cleanPoints(t, now); if (pts === false) unmatched++;
    teams.push({ n: t.n, k: int(t.k), p: signed(t.p), w: int(t.w), x: Math.min(20, int(t.x)),
      m: (Array.isArray(t.m) ? t.m : []).slice(0, 20).filter(m => Array.isArray(m) && PLAYER_RE.test(m[0])).map(m => [m[0], Math.min(2, int(m[1]))]), ...(pts || {}) });
  }
  return { at: Number.isFinite(d.at) && d.at > 0 ? Math.min(now, Math.trunc(d.at)) : now, players, teams, unmatched };
}

let statsMemo = { until: 0, data: null };
async function loadStats(env, now = Date.now()) {
  if (now < statsMemo.until) return statsMemo.data;
  let data = statsMemo.data;
  try { const o = env.MEDIA && await env.MEDIA.get(STATS_KEY); data = o ? indexStats(JSON.parse(await o.text())) : null; } catch (e) { /* keep the last good copy */ }
  statsMemo = { until: now + 60e3, data }; return data;
}
const statsLive = (d, now = Date.now()) => !!d && now - d.at < STATS_STALE && (d.players.length > 0 || d.teams.length > 0);

const kd = (k, d) => k / Math.max(1, d);
const topElo = p => p.elo ? Math.max(...Object.values(p.elo).map(e => e[0])) : 0;
// id, group, title, note, list, value, how it is shown
const BOARDS = [
  ['hcf-kills', 'HCF', 'Kills', '', 'players', p => p.hcf ? p.hcf[0] : 0, fmt],
  ['hcf-kd', 'HCF', 'K/D', '10 kills or more', 'players', p => p.hcf && p.hcf[0] >= 10 ? kd(p.hcf[0], p.hcf[1]) : 0, v => v.toFixed(2)],
  ['hcf-streak', 'HCF', 'Best streak', '', 'players', p => p.hcf ? p.hcf[2] : 0, fmt],
  ['team-points', 'HCF teams', 'Points', '', 'teams', t => t.p, fmt],
  ['team-wins', 'HCF teams', 'Events won', '', 'teams', t => t.w, fmt],
  ['team-kills', 'HCF teams', 'Kills', '', 'teams', t => t.k, fmt],
  ['kp-kills', 'KitPvP', 'Kills', '', 'players', p => p.kp ? p.kp[0] : 0, fmt],
  ['kp-kd', 'KitPvP', 'K/D', '50 kills or more', 'players', p => p.kp && p.kp[0] >= 50 ? kd(p.kp[0], p.kp[1]) : 0, v => v.toFixed(2)],
  ['kp-streak', 'KitPvP', 'Best streak', '', 'players', p => p.kp ? p.kp[2] : 0, fmt],
  ['duel-rating', 'Duels', 'Best rating', '10 ranked games in a kit', 'players', topElo, fmt],
  ['duel-wins', 'Duels', 'Wins', '', 'players', p => p.kp ? p.kp[4] : 0, fmt]
];
function indexStats(d) {
  d.byName = new Map(d.players.map(p => [p.n.toLowerCase(), p])); d.byTeam = new Map(d.teams.map(t => [t.n.toLowerCase(), t]));
  d.teamOf = new Map(); for (const t of d.teams) for (const m of t.m) d.teamOf.set(m[0].toLowerCase(), t);
  d.boards = {};
  for (const [id, , , , list, val] of BOARDS) {
    const rows = d[list].map(x => [x.n, val(x)]).filter(r => r[1] > 0).sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]));
    // equal scores share a place
    let place = 0; d.boards[id] = rows.map((r, i) => [i && rows[i - 1][1] === r[1] ? place : (place = i + 1), r[0], r[1]]);
  }
  return d;
}

const ago = (t, now = Date.now()) => { const m = Math.max(0, Math.round((now - t) / 6e4)); return m < 1 ? 'just now' : m < 60 ? `${m} min ago` : m < 2880 ? `${Math.round(m / 60)} h ago` : `${Math.round(m / 1440)} days ago`; };
const head = (n, s) => `<img src="/head/${encodeURIComponent(n)}.png" alt="" width="${s}" height="${s}" loading="lazy" decoding="async">`;
const link = (list, n) => `/${list === 'teams' ? 'team' : 'player'}/${encodeURIComponent(n)}`;
const find = (v = '') => `<form class="s-find" action="/players" method="get" role="search"><label for="s-q">Find a player</label><div><input id="s-q" name="name" value="${esc(v)}" maxlength="17" placeholder="Minecraft name" autocomplete="off" autocapitalize="off" spellcheck="false" required><button type="submit">Search</button></div></form>`;
const top = (h, lead, extra = '', pic = '') => `<section class="up-top s-top"><div class="wrap">${pic}<h1>${h}</h1><p class="g-lead">${lead}</p>${extra}</div></section>`;
const stat = (label, v, place) => `<div><dt>${label}</dt><dd>${v}${place ? `<span>#${place}</span>` : ''}</dd></div>`;
const placeIn = (d, id, n) => { const r = d.boards[id].find(x => x[1] === n); return r ? r[0] : 0; };

function boardsPage(d) {
  let out = top('Leader<span class="o">boards</span><span class="dot">.</span>', `Straight from the game server. Updated ${ago(d.at)}.`, find());
  for (const g of [...new Set(BOARDS.map(b => b[1]))]) {
    const bs = BOARDS.filter(b => b[1] === g && d.boards[b[0]].length); if (!bs.length) continue;
    const id = g.toLowerCase().replace(' ', '-');
    out += `<section class="sec s-sec" id="${id}" aria-labelledby="${id}-h"><div class="wrap"><h2 id="${id}-h">${g}</h2><div class="s-boards">` + bs.map(([bid, , title, note, list, , show]) =>
      `<div class="s-board"><h3>${title}${note ? ` <span>${note}</span>` : ''}</h3><ol>` + d.boards[bid].slice(0, 10).map(([pl, n, v]) =>
        `<li${pl === 1 ? ' class="s-1"' : ''}><span class="s-pl">${pl}</span>${list === 'players' ? head(n, 28) : ''}<a href="${link(list, n)}">${esc(n)}</a><b>${show(v)}</b></li>`).join('') + '</ol></div>').join('') + `</div>${g === 'HCF teams' && d.teams.some(t => t.ps) ? '<p class="g-fine">Open a team to see where its points came from.</p>' : ''}</div></section>`;
  }
  return out + joinBox('Want your name <span class="o">here?</span>', 'Join, win fights and your name turns up on its own. To keep it off the site, type <code>/webstats off</code> in game.');
}
const joinBox = (h, t) => `<section class="sec g-end" aria-labelledby="end-h"><div class="wrap"><div class="join-box g-join"><h2 id="end-h">${h}</h2><p class="g-lead">${t}</p><div class="g-act"><button class="sbtn" type="button" data-copy="play.evadenetwork.com" aria-label="Copy server address play.evadenetwork.com"><span><svg class="ic" aria-hidden="true"><use href="#i-copy"/></svg>play.evadenetwork.com</span></button><a class="ghost-btn" href="/join"><span>How to join</span></a></div></div></div></section>`;

function playerPage(d, p) {
  const t = d.teamOf.get(p.n.toLowerCase()), n = p.n; let out = '';
  const sec = (id, title, body) => `<section class="sec s-sec" aria-labelledby="${id}-h"><div class="wrap"><h2 id="${id}-h">${title}</h2>${body}</div></section>`;
  if (p.hcf) out += sec('hcf', 'HCF', `<dl class="s-stats">${stat('Kills', fmt(p.hcf[0]), placeIn(d, 'hcf-kills', n))}${stat('Deaths', fmt(p.hcf[1]))}${stat('K/D', kd(p.hcf[0], p.hcf[1]).toFixed(2), placeIn(d, 'hcf-kd', n))}${stat('Best streak', fmt(p.hcf[2]), placeIn(d, 'hcf-streak', n))}</dl>`);
  if (p.kp && (p.kp[0] || p.kp[1])) out += sec('kitpvp', 'KitPvP', `<dl class="s-stats">${stat('Kills', fmt(p.kp[0]), placeIn(d, 'kp-kills', n))}${stat('Deaths', fmt(p.kp[1]))}${stat('K/D', kd(p.kp[0], p.kp[1]).toFixed(2), placeIn(d, 'kp-kd', n))}${stat('Best streak', fmt(p.kp[2]), placeIn(d, 'kp-streak', n))}${stat('Assists', fmt(p.kp[3]))}</dl>`);
  if (p.elo || (p.kp && (p.kp[4] || p.kp[5]))) out += sec('duels', 'Duels', `<dl class="s-stats">${p.kp ? stat('Wins', fmt(p.kp[4]), placeIn(d, 'duel-wins', n)) + (p.kp[5] ? stat('FFA kills', fmt(p.kp[5])) : '') : ''}${p.elo ? stat('Best rating', fmt(topElo(p)), placeIn(d, 'duel-rating', n)) : ''}</dl>` +
    (p.elo ? `<table class="g-tbl"><caption class="sr">Ranked ladders</caption><thead><tr><th scope="col">Ranked kit</th><th scope="col">Rating</th><th scope="col">Won</th><th scope="col">Lost</th></tr></thead><tbody>${Object.entries(p.elo).sort((a, b) => b[1][0] - a[1][0]).map(([k, e]) => `<tr><th scope="row">${LADDERS[k]}</th><td data-l="Rating">${fmt(e[0])}</td><td data-l="Won">${fmt(e[2])}</td><td data-l="Lost">${fmt(e[3])}</td></tr>`).join('')}</tbody></table>` : ''));
  const lead = t ? `Plays HCF for <a href="${link('teams', t.n)}">${esc(t.n)}</a>. Updated ${ago(d.at)}.` : `Player on Evade Network. Updated ${ago(d.at)}.`;
  return top(esc(n), lead, '', head(n, 96)) + out + `<section class="sec s-sec"><div class="wrap">${find()}<p class="g-fine">#1 means first on that <a href="/leaderboards">leaderboard</a>. Is this you? <code>/webstats off</code> in game takes your name off the site.</p></div></section>`;
}
const plus = n => (n > 0 ? '+' : n < 0 ? '\u2212' : '') + fmt(Math.abs(n));
const when = s => `<time datetime="${new Date(s * 1000).toISOString()}">${new Date(s * 1000).toLocaleString('en-US', { timeZone: 'America/New_York', month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })}</time>`;
function pointsList(t) {
  if (!t.ps || !(t.ps.length || t.pb)) return '';
  const row = (name, small, v) => `<li><div>${name}${small ? `<span>${small}</span>` : ''}</div><b>${v}</b></li>`;
  const sums = [...t.ps].sort((a, b) => b[1] - a[1]).map(([c, v, n]) => row(esc(c), n ? `${fmt(n)} ${n === 1 ? 'time' : 'times'}` : '', plus(v))).join('') + (t.pb ? row('Before this list began', '', plus(t.pb)) : '');
  const news = t.pl.map(([s, v, c]) => row(esc(c), when(s), plus(v)));
  return `<section class="sec s-sec" aria-labelledby="pt-h"><div class="wrap"><h2 id="pt-h">Where the points <span class="o">came from</span></h2><div class="s-points"><div class="s-board"><h3>All points</h3><ul>${sums}<li class="s-sum"><div>Total</div><b>${(t.p < 0 ? '\u2212' : '') + fmt(Math.abs(t.p))}</b></li></ul></div>` +
    (news.length ? `<div class="s-board"><h3>Newest changes</h3><ul>${news.slice(0, 8).join('')}</ul>${news.length > 8 ? `<details><summary>Show ${news.length - 8} more</summary><ul>${news.slice(8).join('')}</ul></details>` : ''}<p class="g-fine" data-zone>Times are US Eastern.</p></div>` : '') + '</div></div></section>';
}
function teamPage(d, t) {
  const role = ['Member', 'Captain', 'Leader'], ms = [...t.m].sort((a, b) => b[1] - a[1]);
  return top(esc(t.n), `HCF team. Updated ${ago(d.at)}.`) +
    `<section class="sec s-sec" aria-labelledby="tm-h"><div class="wrap"><h2 id="tm-h">This <span class="o">team</span></h2><dl class="s-stats">${stat('Points', fmt(t.p), placeIn(d, 'team-points', t.n))}${stat('Kills', fmt(t.k), placeIn(d, 'team-kills', t.n))}${stat('Events won', fmt(t.w), placeIn(d, 'team-wins', t.n))}</dl></div></section>` + pointsList(t) +
    `<section class="sec s-sec" aria-labelledby="mb-h"><div class="wrap"><h2 id="mb-h">Members</h2><ul class="s-mem">${ms.map(([n, r]) => `<li>${head(n, 40)}<div>${d.byName.has(n.toLowerCase()) ? `<a href="${link('players', n)}">${esc(n)}</a>` : `<b>${esc(n)}</b>`}<span>${role[r]}</span></div></li>`).join('')}</ul>${t.x ? `<p class="g-fine">${t.x} more, not shown.</p>` : ''}<p class="g-fine"><a class="g-link" href="/leaderboards#hcf-teams">All team leaderboards</a></p></div></section>` +
    joinBox('Play for a team<span class="dot">.</span>', 'Join, pick HCF in the Hub and type <code>/f find</code>. It shows every team with room, and you can ask to join with one click.');
}

async function statsPost(req, env) {
  if (req.method !== 'POST') return json({ error: 'POST only.' }, 405);
  const auth = (req.headers.get('Authorization') || '').replace(/^Bearer\s+/i, '');
  if (!env.VOICE_SERVER_KEY || !safeEq(auth, env.VOICE_SERVER_KEY)) return json({ error: 'Bad server key.' }, 401);
  if (!env.MEDIA) return json({ error: 'No storage.' }, 503);
  const text = await req.text(); if (text.length > STATS_MAX) return json({ error: 'Too big.' }, 413);
  let d; try { d = cleanStats(JSON.parse(text)); } catch (e) { d = null; }
  if (!d) return json({ error: 'Bad stats.' }, 400);
  await env.MEDIA.put(STATS_KEY, JSON.stringify(d), { httpMetadata: { contentType: 'application/json' } });
  statsMemo.until = 0; return json({ ok: true, players: d.players.length, teams: d.teams.length, unmatched: d.unmatched });
}

// Player heads come through the Worker, so visitors' browsers don't contact another site. Only names in the stats.
async function headPic(name, d, ctx) {
  const known = d.byName.has(name.toLowerCase()) || d.teamOf.has(name.toLowerCase()); if (!known) return null;
  const c = caches.default, key = new Request('https://evadenetwork.com/head/' + name.toLowerCase() + '.png');
  let r = await c.match(key);
  if (!r) {
    let ok = null; try { const f = await fetch('https://mc-heads.net/avatar/' + encodeURIComponent(name) + '/96', { signal: AbortSignal.timeout(5000) }); if (f.ok && /^image\//.test(f.headers.get('Content-Type') || '')) ok = await f.arrayBuffer(); } catch (e) { }
    if (!ok) return null;
    r = new Response(ok, { headers: { 'Content-Type': 'image/png', 'Cache-Control': 'public, max-age=86400' } });
    ctx && ctx.waitUntil ? ctx.waitUntil(c.put(key, r.clone())) : await c.put(key, r.clone());
  }
  const h = new Headers(SEC); h.set('Content-Type', 'image/png'); h.set('Cache-Control', 'public, max-age=86400'); return new Response(r.body, { headers: h });
}

// Returns a Response, or null for "not one of these pages / nothing to show": the caller then serves the normal 404.
async function statsRoute(req, env, url, ctx) {
  const m = url.pathname.match(/^\/(leaderboards|players|player|team|head)(?:\/([^/]+))?\/?$/); if (!m) return null;
  const d = await loadStats(env); if (!d || !(d.players.length || d.teams.length)) return null;
  let name = ''; try { name = decodeURIComponent(m[2] || ''); } catch (e) { return null; }
  const go = to => new Response(null, { status: 302, headers: { ...SEC, Location: to, 'Cache-Control': 'no-store' } });
  const html = (title, desc, main, path, o = {}) => {
    const h = new Headers(SEC); h.set('Content-Type', 'text/html; charset=utf-8'); h.set('Cache-Control', 'public, max-age=60');
    if (o.noindex) h.set('X-Robots-Tag', 'noindex, follow');
    const fill = { TITLE: esc(title), DESC: esc(desc), URL: 'https://evadenetwork.com' + path, BODY: main };
    const page = statsLinks(new TextDecoder().decode(body('/_stats.html')), statsLive(d)).replace(/\{\{(TITLE|DESC|URL|BODY)\}\}/g, (_, k) => fill[k]);
    return new Response(req.method === 'HEAD' ? null : page, { status: o.status || 200, headers: h });
  };
  if (m[1] === 'head') return name.endsWith('.png') && PLAYER_RE.test(name.slice(0, -4)) ? headPic(name.slice(0, -4), d, ctx) : null;
  if (m[1] === 'leaderboards') return m[2] ? null : html('Leaderboards: HCF, KitPvP and Duels | Evade Network', 'The best players and teams on Evade Network right now: HCF kills and team points, KitPvP kills and streaks, and ranked duel ratings.', boardsPage(d), '/leaderboards', { noindex: !statsLive(d) });
  if (m[1] === 'players') {
    if (m[2]) return null;
    const q = (url.searchParams.get('name') || '').trim(), hit = d.byName.get(q.toLowerCase());
    if (hit) return go(link('players', hit.n));
    if (!q) return go('/leaderboards');
    return html('Player not found | Evade Network', 'No stats for that name.', top('No stats <span class="o">yet</span><span class="dot">.</span>', `We have no stats for <b>${esc(q.slice(0, 32))}</b>. Check the spelling. Someone who just joined shows up after their first fight.`, find(q.slice(0, 17))), '/players', { noindex: true, status: 404 });
  }
  if (!name) return go('/leaderboards');
  if (m[1] === 'player') {
    const p = d.byName.get(name.toLowerCase()); if (!p) return go('/players?name=' + encodeURIComponent(name.slice(0, 32)));
    if (p.n !== name) return go(link('players', p.n));
    const bits = [p.hcf && `${fmt(p.hcf[0])} HCF kills`, p.kp && p.kp[0] && `${fmt(p.kp[0])} KitPvP kills`, p.kp && p.kp[4] && `${fmt(p.kp[4])} duel wins`].filter(Boolean);
    return html(`${p.n}: Player Stats | Evade Network`, bits.length ? `${p.n} on Evade Network: ${bits.join(', ')}.` : `${p.n} on Evade Network.`, playerPage(d, p), link('players', p.n), { noindex: true });
  }
  const t = d.byTeam.get(name.toLowerCase()); if (!t) return null;
  if (t.n !== name) return go(link('teams', t.n));
  return html(`${t.n}: HCF Team | Evade Network`, `${t.n} on Evade Network HCF: ${fmt(t.p)} points, ${fmt(t.k)} kills, ${fmt(t.w)} events won.`, teamPage(d, t), link('teams', t.n), { noindex: true });
}
// Links marked data-stats: shown while the numbers are live, taken out of the page otherwise.
const statsLinks = (h, on) => on ? h.replace(/ data-stats hidden/g, '') : h.replace(/<li data-stats hidden>.*?<\/li>|<a [^>]*data-stats hidden>.*?<\/a>/g, '');
