// Bot play-test of the guide upgrades on the local EvadeHCF server (port 25602).
const mineflayer = require('mineflayer');
const fs = require('fs');
const DIR = '/tmp/rig/srvB';
const log = [];
const t0 = Date.now();
function L(s) { const line = `[${((Date.now() - t0) / 1000).toFixed(1)}s] ${s}`; log.push(line); console.log(line); }
function con(c) { fs.writeFileSync(DIR + '/in.fifo', c + '\n'); L('CONSOLE> ' + c); }
const sleep = ms => new Promise(r => setTimeout(r, ms));
const bots = {};
const seen = { T1: [], T2: [], T3: [] };
function mk(name) {
  return new Promise(res => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port: 25602, username: name, version: '1.21.11', auth: 'offline' });
    b.on('messagestr', m => { const s = m.replace(/§./g, ''); seen[name].push(s); L(`${name} <- ${s}`); });
    b.on('actionBar', m => { const s = (m.toString ? m.toString() : String(m)).replace(/§./g, ''); seen[name].push('[bar] ' + s); });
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
  con('op T1'); await sleep(1000);
  for (const n of ['T1', 'T2', 'T3']) { bots[n].chat('/hcf join'); await sleep(2500); bots[n].chat('/pvp enable'); await sleep(800); }
  con('tp T1 500 -60 500'); con('tp T2 501.5 -60 500'); con('tp T3 506 -60 506'); await sleep(3000);
  con('gamemode survival T1'); await sleep(500);

  // 1. combat tag ends with a message
  let m1 = seen.T1.length, m2 = seen.T2.length;
  const e2 = bots.T1.players.T2 && bots.T1.players.T2.entity;
  if (e2) { bots.T1.lookAt(e2.position.offset(0, 1.5, 0)); bots.T1.attack(e2); }
  await sleep(1500);
  check('hit tags both players', said('T1', /combat tagged/i, m1) && said('T2', /combat tagged/i, m2));
  await sleep(31500);
  check('tag ran out: "no longer combat tagged" (new)', said('T1', /no longer combat tagged/i, m1) && said('T2', /no longer combat tagged/i, m2));

  // 2. freeze: no damage of any kind (new) - console /damage with fall and fire causes
  con('freeze T2'); await sleep(1500);
  let h0 = bots.T2.health;
  con('damage T2 5 minecraft:fall'); await sleep(800); con('damage T2 5 minecraft:on_fire'); await sleep(1500);
  check('frozen player takes no fall/fire damage (new)', bots.T2.health === h0, `health ${h0} -> ${bots.T2.health}`);
  con('freeze T2'); await sleep(1000);
  con('damage T2 2 minecraft:fall'); await sleep(1200);
  check('unfrozen player takes damage again', bots.T2.health < h0, `health ${h0} -> ${bots.T2.health}`);
  con('effect give T2 minecraft:instant_health 1 5'); await sleep(1000);

  // 3. staff chat toggle (new)
  m1 = seen.T1.length; let m3 = seen.T3.length;
  bots.T1.chat('/sc'); await sleep(1000);
  bots.T1.chat('secret staff plan 123'); await sleep(1500);
  check('/sc alone turns staff chat mode on', said('T1', /Staff chat on/i, m1));
  check('staff mode line reaches staff', said('T1', /\[Staff\] T1: secret staff plan 123/, m1));
  check('staff mode line hidden from players', !said('T3', /secret staff plan 123/, m3));
  bots.T1.chat('/sc'); await sleep(800);
  m3 = seen.T3.length; bots.T1.chat('public hello 456'); await sleep(1500);
  check('/sc again: back to public chat', said('T3', /public hello 456/, m3));
  bots.T1.chat('/sc quick message 789'); await sleep(1000);
  check('/sc <message> still works', said('T1', /\[Staff\] T1: quick message 789/));

  // 4. vanish extras (new)
  bots.T1.chat('/vanish'); await sleep(1000);
  const p = bots.T1.entity.position;
  const d0 = count(bots.T1, 'diamond');
  con(`summon item ${p.x.toFixed(1)} ${p.y.toFixed(1)} ${p.z.toFixed(1)} {Item:{id:"minecraft:diamond",count:3}}`); await sleep(2500);
  check('vanished staff do not pick up items (new)', count(bots.T1, 'diamond') === d0, `diamonds ${d0} -> ${count(bots.T1, 'diamond')}`);
  h0 = bots.T2.health; m1 = seen.T1.length;
  const e2b = bots.T1.players.T2 && bots.T1.players.T2.entity;
  if (e2b) { bots.T1.lookAt(e2b.position.offset(0, 1.5, 0)); bots.T1.attack(e2b); }
  await sleep(1200);
  check('vanished staff cannot hit players (new)', bots.T2.health === h0, `T2 health ${h0} -> ${bots.T2.health}`);
  bots.T1.chat('/vanish'); await sleep(1500);
  check('items picked up again after unvanish', count(bots.T1, 'diamond') === d0 + 3, `diamonds ${count(bots.T1, 'diamond')}`);

  // 5. SOTW countdown + natural end (new)
  m3 = seen.T3.length;
  con('sotw start 1'); await sleep(64000);
  const sotwLines = seen.T3.slice(m3).filter(s => /SOTW/.test(s));
  check('SOTW counts down (new)', ['30s', '10s', '5s', '1s'].every(x => sotwLines.some(s => s.includes('ends in ' + x) || s.includes('ends in 0:' + x.replace('s', '').padStart(2, '0')))), JSON.stringify(sotwLines).slice(0, 400));
  check('SOTW says when it ends by itself (new)', sotwLines.some(s => /SOTW is over/i.test(s)));

  // 6. per-KOTH cap time + rewards (new): ember has cap-minutes 1 and an emerald reward in config
  m3 = seen.T3.length;
  bots.T1.chat('/koth start ember'); await sleep(1500);
  check('per-KOTH cap time used (new)', said('T3', /Ember.*Cap time 1(:00|m)/i, m3) || said('T3', /Ember.*Cap time 60s/i, m3), seen.T3.slice(m3).filter(s => /KOTH/.test(s)).join(' | ').slice(0, 300));
  con('tp T1 200 -61 -200'); await sleep(66000);
  check('per-KOTH reward given (new)', count(bots.T1, 'emerald') === 3, `emeralds ${count(bots.T1, 'emerald')}`);

  // 7. /stats top (new)
  m3 = seen.T3.length;
  bots.T3.chat('/stats top'); await sleep(1200); bots.T3.chat('/stats top kdr'); await sleep(1200);
  check('/stats top prints a leaderboard (new)', said('T3', /HCF TOP KILLS/, m3) && said('T3', /HCF TOP KDR/, m3), seen.T3.slice(m3).join(' | ').slice(0, 300));
  m3 = seen.T3.length;
  bots.T3.chat('/stats'); await sleep(1000);
  check('/stats still shows own stats', said('T3', /T3: .*kills/, m3));

  fs.writeFileSync('/tmp/bots/testB-results.txt', results.join('\n') + '\n\n' + log.join('\n'));
  for (const n of Object.keys(bots)) bots[n].quit();
  setTimeout(() => process.exit(0), 1500);
})();
