// Bot test for the 1.60.0 End map: arrival, no-build, End KOTH (5 min cap, team Speed III 20 min, comes back after milk), exit portal.
const mineflayer = require('/tmp/rig/bots/node_modules/mineflayer');
const fs = require('fs');
const sleep = ms => new Promise(r => setTimeout(r, ms));
const LOG = '/tmp/rig/server.log';
const con = c => fs.writeFileSync('/tmp/rig/console', c + '\n', { flag: 'a' });
const results = [];
const RUN = String(Date.now() % 100000);
const NA = 'Ea' + RUN, NB = 'Eb' + RUN, NC = 'Ec' + RUN;
const seen = {};
function check(name, ok, detail = '') { results.push(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? ' - ' + detail : ''}`); console.log(`### ${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`); }
function logSince(off) { const fd = fs.openSync(LOG, 'r'); const len = fs.statSync(LOG).size - off; const b = Buffer.alloc(Math.max(0, len)); fs.readSync(fd, b, 0, len, off); fs.closeSync(fd); return b.toString().replace(/\x1b\[[0-9;]*m/g, ''); }
function mk(name) {
  return new Promise((res, rej) => {
    seen[name] = [];
    const b = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: name, version: '1.21.11', auth: 'offline', checkTimeoutInterval: 600000 });
    b.on('message', m => seen[name].push(m.toString()));
    b.on('kicked', r => console.log(name, 'KICKED', JSON.stringify(r).slice(0, 200)));
    b.on('error', e => console.log(name, 'ERR', e.message));
    b._client.on('game_state_change', p => { if (p.reason === 'win_game' || p.reason === 4) b._client.write('client_command', { actionId: 0 }); });
    b.once('spawn', () => { b.registry.blocksByName.end_portal.boundingBox = 'empty'; b.registry.blockCollisionShapes.blocks.end_portal = 0; res(b); });
    setTimeout(() => rej(new Error('spawn timeout ' + name)), 60000);
  });
}
async function speedOf(n) {
  const off = fs.statSync(LOG).size; con(`data get entity ${n} active_effects`); await sleep(1500);
  const t = logSince(off); const m = t.match(new RegExp(n + ' has the following entity data: (.*)'));
  if (!m) return null;
  const s = m[1].match(/\{[^{}]*id: "minecraft:speed"[^{}]*\}/); if (!s) return { none: true, raw: m[1].slice(0, 200) };
  const amp = s[0].match(/amplifier: (\d+)b/); const dur = s[0].match(/duration: (-?\d+)/);
  return { amp: amp ? +amp[1] : 0, dur: dur ? +dur[1] : 0 };
}
async function pos(n) {
  const off = fs.statSync(LOG).size; con(`data get entity ${n} Pos`); con(`data get entity ${n} Dimension`); await sleep(1500);
  const t = logSince(off);
  const p = t.match(new RegExp(n + ' has the following entity data: \\[(-?[\\d.]+)d, (-?[\\d.]+)d, (-?[\\d.]+)d\\]'));
  const d = t.match(new RegExp(n + ' has the following entity data: "([^"]+)"'));
  return { x: p ? +p[1] : NaN, y: p ? +p[2] : NaN, z: p ? +p[3] : NaN, dim: d ? d[1] : '?' };
}
(async () => {
  const off0 = fs.statSync(LOG).size;
  const A = await mk(NA); await sleep(1500); const B = await mk(NB); await sleep(1500); const C = await mk(NC); await sleep(1500);
  for (const [b, n] of [[A, NA], [B, NB], [C, NC]]) { b.chat('/hcf join'); await sleep(2000); b.chat('/pvp enable'); await sleep(1200); con('gamemode survival ' + n); }
  A.chat('/f create Ea' + RUN); await sleep(1500); A.chat('/f invite ' + NB); await sleep(1500); B.chat('/f join Ea' + RUN); await sleep(1500);
  C.chat('/f create Ec' + RUN); await sleep(1500);
  // 1) walk into an End portal in the overworld wilderness
  con(`execute in minecraft:overworld run tp ${NA} 598.5 -60 600.5 -90 0`); await sleep(2500);
  con('execute in minecraft:overworld run setblock 600 -61 600 minecraft:end_portal'); await sleep(1200);
  A.setControlState('forward', true); await sleep(1500); A.setControlState('forward', false);
  await sleep(6000);
  let p = await pos(NA);
  check('portal into the End lands on the End map platform', p.dim === 'minecraft:the_end' && Math.abs(p.x + 21.5) < 2 && Math.abs(p.z + 90.5) < 2 && Math.abs(p.y - 60) < 1.5, JSON.stringify(p));
  check('arrival message names the End Spawn', seen[NA].some(s => /safe End Spawn/.test(s)), '');
  const obs = logSince(off0);
  // 2) no building outside the safezone: dig the island ground at 0, 60?, 20
  con(`execute in minecraft:the_end run tp ${NA} -22.5 61 -60.5`); await sleep(3000);
  const below = A.blockAt(A.entity.position.offset(0, -1, 0));
  let name0 = below && below.name;
  try { await A.dig(below, true); } catch (e) { }
  await sleep(1500);
  const after = A.blockAt(below.position);
  check('blocks in the End can\'t be broken (whole End is warzone)', name0 && after && after.name === name0, `${name0} -> ${after && after.name}`);
  { const off = fs.statSync(LOG).size; con('execute in minecraft:the_end run data get block -29 57 -19 MinSpawnDelay'); con('execute in minecraft:the_end run data get block -29 57 -19 SpawnData.entity.id'); await sleep(2000);
    const t = logSince(off); check('the map\'s enderman spawners run at grinder speed (min delay 60)', /has the following block data: 60s/.test(t) && /minecraft:enderman/.test(t), t.replace(/\n/g, ' ').slice(0, 200)); }
  // 3) End KOTH: 5 minute cap, team Speed III for 20 min
  B.chat('/f home'); await sleep(500);
  con(`execute in minecraft:overworld run tp ${NB} 650.5 -60 650.5`);
  const offK = fs.statSync(LOG).size; if (process.env.QUICK) { console.log('QUICK'); }
  con('koth start End'); await sleep(1500);
  const startLog = logSince(offK);
  check('End KOTH starts with a 5 minute cap', /KOTH End has started[^\n]*Cap time 5:00|End[^\n]*Cap time 5:00/.test(startLog) || /Cap time 5:00/.test(startLog), (startLog.match(/.*Cap time.*/) || [''])[0].slice(-80));
  con(`execute in minecraft:the_end run tp ${NA} 131.5 56 76.5`);
  const t0 = Date.now();
  let won = false;
  while (Date.now() - t0 < 330000) { await sleep(5000); if (/KOTH End was captured by/.test(logSince(offK))) { won = true; break; } }
  const secs = Math.round((Date.now() - t0) / 1000);
  check('End KOTH is captured after about 5 minutes', won && secs >= 290 && secs <= 320, `${secs} s`);
  await sleep(3000);
  const sa = await speedOf(NA), sb = await speedOf(NB), sc = await speedOf(NC);
  check('capper has Speed III for ~20 min', sa && sa.amp === 2 && sa.dur > 20 * 60 * 20 - 400, JSON.stringify(sa));
  check('teammate elsewhere on the map has Speed III too', sb && sb.amp === 2 && sb.dur > 20 * 60 * 20 - 400, JSON.stringify(sb));
  check('another team gets nothing', !sc || sc.none, JSON.stringify(sc));
  check('team told about the reward', seen[NB].some(s => /Speed III.*20 minutes/.test(s)), seen[NB].filter(s => /Speed/.test(s)).join(' | ').slice(0, 200));
  check('no Rare key / loot for the End KOTH', !seen[NA].some(s => /Rare key/.test(s)) && !/give [^\n]*golden_apple/.test(logSince(offK)), '');
  // 4) "perm": milk/clear comes back within a few seconds
  con(`effect clear ${NB}`); await sleep(4500);
  const sb2 = await speedOf(NB);
  check('Speed III comes back after milk / effect clear', sb2 && sb2.amp === 2, JSON.stringify(sb2));
  // 5) the exit portal drops you on a road in the overworld
  con(`execute in minecraft:the_end run tp ${NA} -9.5 55.3 123.5`); await sleep(2500);
  A.setControlState('forward', true); await sleep(300); A.setControlState('forward', false);
  await sleep(7000);
  p = await pos(NA);
  const onRoad = p.dim === 'minecraft:overworld' && (Math.abs(p.x) < 3 || Math.abs(p.z) < 3) && Math.max(Math.abs(p.x), Math.abs(p.z)) > 250;
  check('the exit pool takes you to the overworld on a road', onRoad, JSON.stringify(p));
  const sa2 = await speedOf(NA);
  check('Speed III stays on after leaving the End', sa2 && sa2.amp === 2, JSON.stringify(sa2));
  check('no server errors during the test', !/(Exception|Could not pass event)/.test(logSince(off0).replace(/UpdateNotification[\s\S]*?403/g, '')), '');
  console.log('ENDMAP ' + results.filter(r => r.startsWith('PASS')).length + '/' + results.length);
  results.forEach(r => console.log(r));
  fs.writeFileSync('/tmp/rig/tests/endmap.out', results.join('\n') + '\n');
  process.exit(0);
})().catch(e => { console.log('CRASH', e); process.exit(1); });
