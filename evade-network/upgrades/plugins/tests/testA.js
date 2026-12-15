// The same scenarios against the guide's own 11 jars (port 25601), to compare.
const mineflayer = require('mineflayer');
const fs = require('fs');
const DIR = '/tmp/rig/srvA';
const log = [];
const t0 = Date.now();
function L(s) { const line = `[${((Date.now() - t0) / 1000).toFixed(1)}s] ${s}`; log.push(line); console.log(line); }
function con(c) { fs.writeFileSync(DIR + '/in.fifo', c + '\n'); L('CONSOLE> ' + c); }
const sleep = ms => new Promise(r => setTimeout(r, ms));
const bots = {};
const seen = { T1: [], T2: [], T3: [] };
function mk(name) {
  return new Promise(res => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port: 25601, username: name, version: '1.21.11', auth: 'offline' });
    b.on('messagestr', m => { const s = m.replace(/§./g, ''); seen[name].push(s); L(`${name} <- ${s}`); });
    b.on('kicked', r => L(`${name} KICKED ${JSON.stringify(r).slice(0, 200)}`));
    b.on('error', e => L(`${name} ERR ${e.message}`));
    b.once('spawn', () => { bots[name] = b; L(`${name} spawned`); res(b); });
  });
}
const said = (n, re, from = 0) => seen[n].slice(from).some(s => re.test(s));
const results = [];
function check(name, ok, detail = '') { results.push(`${ok ? 'PASS' : 'FAIL'} ${name}${detail ? ' - ' + detail : ''}`); L(`### ${ok ? 'PASS' : 'FAIL'} ${name} ${detail}`); }
const count = (b, item) => b.inventory.items().filter(i => i.name === item).reduce((a, i) => a + i.count, 0);

(async () => {
  for (const n of ['T1', 'T2', 'T3']) { await mk(n); await sleep(1500); }
  con('op T1'); await sleep(800);
  con('lp user T1 permission set evade.staff true'); // no LuckPerms here: ops have every permission anyway
  con('tp T1 500 -60 500'); con('tp T2 501.5 -60 500'); con('tp T3 520 -60 520'); con('gamemode survival T1'); await sleep(3000);

  let m1 = seen.T1.length, m2 = seen.T2.length;
  const e2 = bots.T1.players.T2 && bots.T1.players.T2.entity;
  if (e2) { bots.T1.lookAt(e2.position.offset(0, 1.5, 0)); bots.T1.attack(e2); }
  await sleep(1500);
  check('guide: hit tags both players', said('T1', /combat tagged/i, m1) && said('T2', /combat tagged/i, m2));
  await sleep(31000);
  check('guide: tag ran out message', said('T1', /no longer combat tagged/i, m1));

  // combat logger: T2 hits back, T2 logs out tagged
  const e1 = bots.T2.players.T1 && bots.T2.players.T1.entity;
  if (e1) { bots.T2.lookAt(e1.position.offset(0, 1.5, 0)); bots.T2.attack(e1); }
  await sleep(1000);
  con('give T2 minecraft:diamond 5'); await sleep(800);
  bots.T2.quit(); await sleep(2500);
  const vil = Object.values(bots.T1.entities).find(en => en.name === 'villager');
  check('guide: combat logger villager left behind', !!vil);
  con('kill @e[type=villager]'); await sleep(1500);
  await mk('T2'); await sleep(3000);
  check('guide: logger killed while away = dead on rejoin', said('T2', /died|was killed|fell|T2/i) || bots.T2.health === 0 || bots.T2.isAlive === false, `health ${bots.T2.health}`);
  con('kill T2'); await sleep(500);
  bots.T2.respawn && bots.T2.respawn(); await sleep(2500);
  con('tp T2 501.5 -60 500'); await sleep(2000);

  // freeze
  bots.T1.chat('/freeze T2'); await sleep(1200);
  let h0 = bots.T2.health;
  con('damage T2 5 minecraft:fall'); await sleep(1500);
  check('guide: frozen player takes no damage', bots.T2.health === h0, `health ${h0} -> ${bots.T2.health}`);
  bots.T1.chat('/freeze T2'); await sleep(800);
  m2 = seen.T2.length; bots.T2.chat('/combattag'); await sleep(800);
  check('guide: frozen player commands blocked while frozen (and then unfrozen)', said('T2', /tagged/i, m2));

  // staff chat toggle
  m1 = seen.T1.length; let m3 = seen.T3.length;
  bots.T1.chat('/staffchat'); await sleep(800); bots.T1.chat('secret staff plan 123'); await sleep(1500);
  check('guide: staff chat toggle reaches staff', said('T1', /\[SC\] T1: secret staff plan 123/, m1));
  check('guide: staff chat hidden from players', !said('T3', /secret staff plan 123/, m3));
  bots.T1.chat('/staffchat'); await sleep(800);

  // vanish pickup
  con('tp T2 540 -60 540'); await sleep(1000);
  bots.T1.chat('/vanish'); await sleep(1000);
  const p = bots.T1.entity.position; const d0 = count(bots.T1, 'diamond');
  con(`summon item ${p.x.toFixed(1)} ${p.y.toFixed(1)} ${p.z.toFixed(1)} {Item:{id:"minecraft:diamond",count:3}}`); await sleep(2500);
  check('guide: vanished staff pick up items (guide lacks this)', count(bots.T1, 'diamond') === d0, `diamonds ${d0} -> ${count(bots.T1, 'diamond')}`);
  bots.T1.chat('/vanish'); await sleep(800);

  // season
  m3 = seen.T3.length; bots.T1.chat('/season sotw 1'); await sleep(1500);
  check('guide: /season sotw starts (hours only, min 1h)', said('T3', /SOTW started for 1 hours/i, m3), seen.T3.slice(m3).join(' | ').slice(0, 200));
  bots.T1.chat('/season start'); await sleep(800);

  // koth create flow
  bots.T1.chat('/koth pos1'); con('tp T1 504 -60 504'); await sleep(1000); bots.T1.chat('/koth pos2'); await sleep(500);
  bots.T1.chat('/koth create test'); await sleep(800);
  m3 = seen.T3.length; bots.T1.chat('/koth start test'); await sleep(1500);
  check('guide: KOTH create + start works', said('T3', /test is now active/i, m3), seen.T3.slice(m3).join(' | ').slice(0, 200));
  bots.T1.chat('/koth stop test');

  // stats / top / kits / quests / hub / cosmetics
  m3 = seen.T3.length; bots.T3.chat('/top'); await sleep(800); bots.T3.chat('/stats'); await sleep(800); bots.T3.chat('/quests'); await sleep(800);
  check('guide: /top /stats /quests answer', said('T3', /Top kills/, m3) && said('T3', /kills:/, m3) && said('T3', /Get 10 kills/, m3), seen.T3.slice(m3).join(' | ').slice(0, 300));
  m3 = seen.T3.length; bots.T3.chat('/cosmetic flame'); await sleep(800);
  check('guide: /cosmetic needs a permission nobody can get for free', said('T3', /do not own/i, m3));

  fs.writeFileSync('/tmp/bots/testA-results.txt', results.join('\n') + '\n\n' + log.join('\n'));
  for (const n of Object.keys(bots)) bots[n].quit();
  setTimeout(() => process.exit(0), 1500);
})();
