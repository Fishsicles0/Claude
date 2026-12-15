// Projectile launch check: snowball (same physics as a pearl) and full-draw bow, standing and sprinting, 1.8.9 + 1.21.11.
const { mk, cmd, sleep } = require('./lib');
const N = +(process.env.N || 6);
async function shoot(b, item, sprint) {
  cmd(`execute in minecraft:overworld run tp ${b.username} ${b.x0} 100 ${b.z0} 180 0`); await sleep(600);
  cmd(`item replace entity ${b.username} hotbar.0 with ${item}`); cmd(`item replace entity ${b.username} hotbar.1 with arrow 64`); await sleep(300);
  b.setQuickBarSlot(0); await sleep(300);
  for (let k = 0; k < 2; k++) { await b.look(0, -0.2, true); await sleep(250); } // yaw 0 = facing north (-Z), pitch slightly up
  if (sprint) { b.setControlState('forward', true); b.setControlState('sprint', true); await sleep(900); }
  cmd(`say MARK ${b.username} ${item.split('[')[0]} sprint=${sprint}`); await sleep(50);
  b.activateItem();
  if (item === 'bow') { await sleep(1300); }
  else await sleep(60);
  b.deactivateItem(); await sleep(300); b.clearControlStates(); await sleep(900);
}
(async () => {
  const bots = [await mk('Pj18', '1.8.9'), await mk('Pj21', '1.21.11')];
  let x = 130.5;
  for (const b of bots) { cmd(`op ${b.username}`); b.chat('/hcf'); await sleep(2500); b.chat('/pvp enable'); cmd(`gamemode survival ${b.username}`); b.x0 = x; b.z0 = 250.5; x += 30; }
  for (const item of ['snowball', 'bow']) for (const sprint of [false, true]) for (let i = 0; i < N; i++) await Promise.all(bots.map(b => shoot(b, item, sprint)));
  bots.forEach(b => b.quit()); setTimeout(() => process.exit(0), 800);
})();
