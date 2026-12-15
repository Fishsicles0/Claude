// 1v1 knockback fight sim: two 1.8.9 bots chase and hit each other (bare hands, ~10 CPS, W-tap after each hit).
// Usage: PAIRS="name:port,name:port;..." DUR=20000 node t_fight.js   (each pair is placed in its own spot)
const { mk, cmd, sleep } = require('./lib');
const world = 'minecraft:overworld';
const DUR = +(process.env.DUR || 20000);
const pairs = (process.env.PAIRS || 'F1:25600,F2:25600').split(';').map(p => p.split(',').map(s => { const [n, port] = s.split(':'); return { n, port: +port }; }));
function ai(me, foe, role) {
  // role: 'fight' (chase and hit), 'passive' (stand still), 'flee' (sprint straight away from the foe)
  let lastSwing = 0, wtap = 0;
  let errs = 0;
  const iv = setInterval(() => { try {
    if (!me.entity || !foe.entity) return;
    const fe = me.entities[foe.entity.id] || Object.values(me.entities).find(e => e.username === foe.username);
    if (!fe) { if (errs++ < 3) console.log(me.username, 'no foe entity', foe.entity && foe.entity.id, Object.keys(me.entities).length); return; }
    if (role === 'passive') return;
    if (role === 'flee') { const p = me.entity.position; me.lookAt(p.plus(p.minus(fe.position)).offset(0, 1.5, 0), true); me.setControlState('forward', true); me.setControlState('sprint', true); return; }
    me.lookAt(fe.position.offset(0, 1.5, 0), true);
    const d = me.entity.position.distanceTo(fe.position);
    me.setControlState('forward', true);
    if (wtap > 0) { wtap--; me.setControlState('sprint', false); } else me.setControlState('sprint', true);
    const now = Date.now();
    if (d < +(process.env.SWING || 3.3) && now - lastSwing >= 100) { lastSwing = now; me.attack(fe); if (d < 3.1) wtap = 2; }
  } catch (e) { if (errs++ < 3) console.log(me.username, 'ai error', e.message); } }, 50);
  return () => { clearInterval(iv); me.clearControlStates(); };
}
(async () => {
  const all = [];
  let z = 120;
  for (const pr of pairs) {
    const [a, b] = [await mk(pr[0].n, '1.8.9', pr[0].port), await mk(pr[1].n, '1.8.9', pr[1].port)];
    for (const bot of [a, b]) { cmd(`op ${bot.username}`); bot.chat('/hcf'); }
    await sleep(3000);
    for (const bot of [a, b]) { bot.chat('/pvp enable'); cmd(`clear ${bot.username}`); cmd(`tag ${bot.username} add probe`); cmd(`gamemode survival ${bot.username}`); }
    cmd(`execute in ${world} run tp ${a.username} 150.5 100 ${z} 0 0`); cmd(`execute in ${world} run tp ${b.username} 150.5 100 ${z + 5} 180 0`);
    a.z0 = z; all.push([a, b]); z += 40;
  }
  await sleep(2500);
  cmd(`say FIGHTSTART ${pairs.map(p => p[0].n + '-' + p[1].n).join(' ')}`);
  const heal = setInterval(() => all.flat().forEach(b => cmd(`effect give ${b.username} instant_health 1 1`)), 2000);
  const RESET = +(process.env.RESET || 0);
  const resetIv = RESET ? setInterval(() => { cmd('say ENGAGE'); for (const [a, b] of all) { cmd(`execute in ${world} run tp ${a.username} 150.5 100 ${a.z0} 0 0`); cmd(`execute in ${world} run tp ${b.username} 150.5 100 ${a.z0 + 4} 180 0`); } }, RESET) : null;
  const role = process.env.ROLE || 'fight';
  const stops = all.flatMap(([a, b]) => [ai(a, b, 'fight'), ai(b, a, role)]);
  await sleep(DUR);
  stops.forEach(s => s()); clearInterval(heal); if (resetIv) clearInterval(resetIv);
  cmd('say FIGHTEND');
  await sleep(500);
  all.flat().forEach(b => b.quit()); setTimeout(() => process.exit(0), 800);
})();
