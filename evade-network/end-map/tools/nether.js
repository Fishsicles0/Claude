// 1.60.6/7 bot test: Nether Outpost (capture, boost while held, steal stops boost, hold expiry + retake cooldown, gates).
// Rig config: nether-outpost capture-seconds 10, farm-boost 1.0, hold-minutes 2, retake-cooldown-minutes 1.
const mineflayer = require('/tmp/rig/bots/node_modules/mineflayer'); const V = require('/tmp/rig/bots/node_modules/vec3');
const fs = require('fs'); const sleep = ms => new Promise(r => setTimeout(r, ms));
const LOG = '/tmp/rig/server.log';
const con = c => fs.writeFileSync('/tmp/rig/console', c + '\n', { flag: 'a' });
function logSince(off) { const fd = fs.openSync(LOG, 'r'); const len = fs.statSync(LOG).size - off; const b = Buffer.alloc(Math.max(0, len)); fs.readSync(fd, b, 0, len, off); fs.closeSync(fd); return b.toString().replace(/\x1b\[[0-9;]*m/g, ''); }
const res = []; const check = (n, ok, d = '') => { const l = `${ok ? 'PASS' : 'FAIL'} ${n}${d ? ' - ' + d : ''}`; res.push(l); console.log(l); };
const sfx = Date.now() % 10000;
const flat = j => { const o = []; (function walk(x) { if (x == null) return; if (typeof x === 'string') o.push(x); else if (Array.isArray(x)) x.forEach(walk); else if (typeof x === 'object') Object.values(x).forEach(walk); })(j); return o.join(''); };
async function mk(n) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: n, version: '1.21.11', auth: 'offline' });
  b.chatLog = []; b.on('messagestr', m => b.chatLog.push(m));
  b._client.on('action_bar', p => b.chatLog.push('[AB] ' + flat(p.text)));
  await new Promise(r => b.once('spawn', r)); await sleep(1500);
  b.chat('/hcf join'); await sleep(2500); b.chat('/pvp enable'); await sleep(800);
  con('gamemode survival ' + n); con('effect give ' + n + ' resistance 900 4 true'); con('effect give ' + n + ' fire_resistance 900 0 true');
  b.chat('/f create N' + n.slice(1, 7)); await sleep(1500);
  return b;
}
const said = (b, re, from = 0) => b.chatLog.slice(from).some(m => re.test(m));
const tpN = (n, x, y, z, yaw = 0) => con(`execute in minecraft:the_nether run tp ${n} ${x} ${y} ${z} ${yaw} 0`);
async function wart(b, Z) {
  const n = b.username;
  tpN(n, 11.5, 72, Z - 1.5); await sleep(2500);
  con(`execute in minecraft:the_nether run kill @e[type=item,x=11,y=71,z=${Z},distance=..20]`);
  con(`execute in minecraft:the_nether run fill 9 70 ${Z - 4} 13 70 ${Z + 1} glass`); con(`execute in minecraft:the_nether run fill 9 71 ${Z - 4} 13 74 ${Z + 1} air`);
  con(`execute in minecraft:the_nether run fill 10 70 ${Z} 12 70 ${Z} soul_sand`); tpN(n, 11.5, 71, Z - 1.5); await sleep(1500);
  for (let r = 0; r < 4; r++) {
    con(`execute in minecraft:the_nether run fill 10 71 ${Z} 12 71 ${Z} nether_wart[age=3]`); await sleep(800);
    for (const x of [10, 11, 12]) { const bl = b.blockAt(new V(x, 71, Z)); if (bl && bl.name === 'nether_wart') { try { await b.dig(bl, true); } catch (e) {} } await sleep(300); }
  }
  await sleep(1500);
  let w = 0; for (const e of Object.values(b.entities)) { if (e.name !== 'item') continue; const it = e.getDroppedItem && e.getDroppedItem(); if (it && it.name === 'nether_wart' && e.position.distanceTo(b.entity.position) < 6) w += it.count; }
  return w;
}
(async () => {
  con('difficulty peaceful');
  const A = await mk('Na' + sfx), B = await mk('Nb' + sfx); const a = A.username, bn = B.username;
  let off = fs.statSync(LOG).size; con('koth start Nether 1'); await sleep(1500);
  check('Nether is not a KOTH any more', !/KOTH Nether has started/.test(logSince(off)));
  // gates
  for (const [gx, gz, yaw] of [[137.5, 110.5, 90], [83.5, 110.5, -90], [110.5, 137.5, 180], [110.5, 83.5, 0]]) {
    tpN(a, gx, 61, gz, yaw); await sleep(2500);
    await A.look(A.entity.yaw, 0); A.setControlState('forward', true); A.setControlState('sprint', true);
    let p; for (let i = 0; i < 40; i++) { await sleep(250); p = A.entity.position; if (Math.abs(p.x - 110.5) <= 2 && Math.abs(p.z - 110.5) <= 2) break; }
    A.setControlState('forward', false); A.setControlState('sprint', false); await sleep(800); p = A.entity.position;
    check(`walks in from gate ${gx},${gz} up onto the cap`, Math.abs(p.x - 110.5) <= 4.5 && Math.abs(p.z - 110.5) <= 4.5 && p.y >= 62.9, p.toString());
  }
  // control wart before anyone holds it
  const w0 = await wart(A, 170);
  // A takes it
  tpN(a, 110.5, 63, 110.5); await sleep(1500); off = fs.statSync(LOG).size; let ca = A.chatLog.length;
  await sleep(13000);
  check('A takes the Nether Outpost after 10 s', /NETHER OUTPOST taken by N/.test(logSince(off)), logSince(off).split('\n').filter(l => /OUTPOST/.test(l)).join(' | '));
  check('A told: Farm Boost while held, for up to 2 minutes', said(A, /Farm Boost for the whole team while you hold it.*up to 2 minutes/, ca), A.chatLog.slice(ca).filter(m => !/^\[AB/.test(m)).join(' | ').slice(0, 300));
  check('A sees "Farm Boost (Nether Outpost)" on the HUD', said(A, /Farm Boost \(Nether Outpost\)/, ca));
  const cb = B.chatLog.length; B.chat('/outpost'); await sleep(1200);
  check('/outpost lists both outposts with time left', said(B, /End Outpost/, cb) && said(B, /Nether Outpost.*held by N\S+ \(\d+:\d\d left\)/, cb), B.chatLog.slice(cb).filter(m => /Outpost/.test(m)).join(' | ').slice(0, 400));
  const w1 = await wart(A, 180);
  check(`wart while holding is about doubled (${w0} without, ${w1} holding, 12 plants each)`, w1 >= 1.6 * w0);
  // B steals: A's boost stops
  ca = A.chatLog.length; tpN(bn, 110.5, 63, 110.5); off = fs.statSync(LOG).size; await sleep(13000);
  check('B takes it from A', /NETHER OUTPOST taken by N\S+ from N/.test(logSince(off)));
  check('A told it lost the outpost and the boost', said(A, /You lost the Nether Outpost.*Farm Boost from it has stopped/, ca));
  const w2 = await wart(A, 190);
  check(`A's wart is back to normal after losing it (${w2})`, w2 < 1.5 * w0);
  // hold expiry: B holds 2 min, then free + B can't retake for 1 min
  tpN(bn, 110.5, 63, 110.5); off = fs.statSync(LOG).size; let cB = B.chatLog.length;
  let freed = false; for (let i = 0; i < 30 && !freed; i++) { await sleep(5000); freed = /NETHER OUTPOST is free again/.test(logSince(off)); }
  check('B\'s hold runs out after 2 minutes and the outpost is free', freed, logSince(off).split('\n').filter(l => /OUTPOST/.test(l)).join(' | '));
  await sleep(12000);
  check('B (AFK in the square) can\'t re-take it during the cooldown', !/NETHER OUTPOST taken by Nb/.test(logSince(off)) && said(B, /hold just ran out: you can take it again/, cB));
  check('B told the hold ran out and rewards stopped', said(B, /2-minute hold on the Nether Outpost ran out/, cB));
  // A (other team) can take it while B is in cooldown: B must leave first (contested otherwise)
  tpN(bn, 110.5, 61, 130.5); tpN(a, 110.5, 63, 110.5); off = fs.statSync(LOG).size; await sleep(13000);
  check('another team can take it right away', /NETHER OUTPOST taken by Na/.test(logSince(off)), logSince(off).split('\n').filter(l => /OUTPOST/.test(l)).join(' | '));
  console.log('\n' + res.join('\n')); fs.writeFileSync('/tmp/rig/tests/nether.out', res.join('\n') + '\n'); process.exit(0);
})();
