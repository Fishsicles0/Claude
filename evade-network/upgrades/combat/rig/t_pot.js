// Pot throwing: where does a splash potion land when thrown down (pitch 80/90) standing and while sprinting, per client?
const { mk, cmd, sleep } = require('./lib');
const world = 'minecraft:overworld';
async function throwPot(b, pitchDeg, sprint) {
  cmd(`execute in ${world} run tp ${b.username} ${b.x0} -60 ${b.z0} 0 0`); await sleep(700);
  cmd(`item replace entity ${b.username} hotbar.0 with splash_potion[potion_contents={potion:"minecraft:strong_healing"}]`); await sleep(300);
  b.setQuickBarSlot(0); await sleep(150);
  await sleep(400); await b.look(Math.PI, -pitchDeg * Math.PI / 180, true); await sleep(300); await b.look(Math.PI, -pitchDeg * Math.PI / 180, true); await sleep(200);
  if (sprint) { b.setControlState('forward', true); b.setControlState('sprint', true); await sleep(900); }
  cmd(`say MARK ${b.username} pitch=${pitchDeg} sprint=${sprint}`); await sleep(50);
  b.activateItem(); await sleep(60); b.deactivateItem();
  await sleep(sprint ? 250 : 50); b.clearControlStates(); await sleep(1800);
}
(async () => {
  const bots = [await mk('Pot18', '1.8.9'), await mk('Pot21', '1.21.11')];
  let z = 150;
  for (const b of bots) {
    cmd(`op ${b.username}`); b.chat('/hcf'); await sleep(2500); b.chat('/pvp enable'); cmd(`tag ${b.username} add probe`);
    b.x0 = 150.5; b.z0 = z; z += 40; cmd(`gamemode survival ${b.username}`);
  }
  for (const pitch of [90, 80, 60]) for (const sprint of [false, true]) for (let i = 0; i < 3; i++) await Promise.all(bots.map(b => throwPot(b, pitch, sprint)));
  bots.forEach(b => b.quit()); setTimeout(() => process.exit(0), 800);
})();
