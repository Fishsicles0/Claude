// Block-hit check per client: hits unblocked / blocking with sword, and with an axe, logging damage + knockback.
const { mk, cmd, sleep } = require('./lib');
const world = 'minecraft:overworld', Y = '-60';
async function setup(b, x, z, yaw, item) {
  cmd(`op ${b.username}`); b.chat('/hcf'); await sleep(2500); cmd(`gamemode survival ${b.username}`);
  cmd(`execute in ${world} run tp ${b.username} ${x} ${Y} ${z} ${yaw} 0`); await sleep(1500);
  b.chat('/pvp enable'); await sleep(400);
  cmd(`clear ${b.username}`); cmd(`give ${b.username} ${item}`); cmd(`tag ${b.username} add probe`);
}
async function duel(atk, vic, x, z) {
  const place = async () => { cmd(`execute in ${world} run tp ${vic.username} ${x} ${Y} ${z} 180 0`); cmd(`execute in ${world} run tp ${atk.username} ${x} ${Y} ${z - 2.6} 0 0`); await sleep(700); };
  for (const [weapon, slot] of [['sword', 0], ['axe', 1]]) {
    atk.setQuickBarSlot(slot); vic.setQuickBarSlot(0);
    for (const phase of ['open', 'blocking', 'open', 'blocking']) {
      for (let i = 0; i < 3; i++) {
        await place(); cmd(`effect give ${vic.username} instant_health 1 5`);
        if (phase === 'blocking') { vic.activateItem(); } else vic.deactivateItem();
        await sleep(500);
        await atk.lookAt(vic.entity.position.offset(0, 1.4, 0), true);
        cmd(`say MARK ${vic.username} ${weapon} ${phase} ${i}`); await sleep(100);
        atk.attack(vic.entity); await sleep(1000);
      }
    }
  }
  vic.deactivateItem();
}
(async () => {
  const pairs = [['A1', 'V18', '1.8.9', 150, 150], ['A2', 'V21', '1.21.11', 150, 190]];
  const bots = {};
  for (const [a, v, ver, x, z] of pairs) {
    bots[a] = await mk(a, '1.21.11'); bots[v] = await mk(v, ver);
    await setup(bots[a], x, z - 2.6, 0, 'iron_sword'); cmd(`give ${a} iron_axe`);
    await setup(bots[v], x, z, 180, 'iron_sword');
  }
  await sleep(1500);
  await Promise.all(pairs.map(([a, v, , x, z]) => duel(bots[a], bots[v], x, z)));
  await sleep(500);
  for (const [, v] of pairs) console.log(v, 'offhand after', bots[v].inventory.slots[45] ? bots[v].inventory.slots[45].name : 'empty');
  Object.values(bots).forEach(b => b.quit());
  setTimeout(() => process.exit(0), 1000);
})();
