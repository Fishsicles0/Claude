// Block-hit check: does a blocking sword cut damage for a 1.8.9 and a 1.21.11 client? Atk21 hits each blocker unblocked then blocked.
const { mk, cmd, sleep } = require('./lib');
const world = process.env.WORLD || 'minecraft:overworld';
const X = +(process.env.X || 200), Z = +(process.env.Z || 200), Y = process.env.Y || '-60';
async function setup(b, x, z, yaw) {
  cmd(`op ${b.username}`); b.chat('/hcf'); await sleep(2500); cmd(`gamemode survival ${b.username}`);
  cmd(`execute in ${world} run tp ${b.username} ${x} ${Y} ${z} ${yaw} 0`);
  await sleep(1500);
  b.chat('/pvp enable'); await sleep(500);
  cmd(`clear ${b.username}`); cmd(`give ${b.username} iron_sword`); cmd(`tag ${b.username} add probe`);
}
(async () => {
  const atk = await mk('Atk21', '1.21.11');
  const order = (process.env.ORDER || 'Blk18:1.8.9,Blk21:1.21.11').split(','); const blockers = []; for (const o of order) { const [n, v] = o.split(':'); blockers.push(await mk(n, v)); }
  await setup(atk, X, Z, 0);
  let off = 2;
  for (const b of blockers) { await setup(b, X + 0.0, Z + off, 180); off += 30; }
  await sleep(2000);
  for (const b of blockers) {
    cmd(`execute in ${world} run tp ${atk.username} ${X} ${Y} ${b.entity.position.z - 2.2} 0 0`); await sleep(1500);
    b.setQuickBarSlot(0); atk.setQuickBarSlot(0); await sleep(500);
    for (const phase of ['open', 'blocking', 'open']) {
      if (phase === 'blocking') { b.activateItem(); await sleep(400); } else { b.deactivateItem(); await sleep(400); }
      for (let i = 0; i < 3; i++) {
        cmd(`effect give ${b.username} instant_health 1 5`); await sleep(700);
        await atk.lookAt(b.entity.position.offset(0, 1.5, 0), true);
        console.log(`HIT ${b.username} ${b.version} phase=${phase} i=${i}`);
        cmd(`say MARK ${b.username} ${phase} ${i}`);
        atk.attack(b.entity); await sleep(900);
        cmd(`execute in ${world} run tp ${b.username} ${X} ${Y} ${b.entity.position.z > 0 ? Math.round(b.entity.position.z) : b.entity.position.z} 180 0`);
        cmd(`execute in ${world} run tp ${atk.username} ${X} ${Y} ${b.entity.position.z - 2.2} 0 0`); await sleep(600);
        if (phase === 'blocking') { b.activateItem(); await sleep(300); }
      }
    }
    b.deactivateItem();
    await sleep(500);
    console.log(b.username, 'offhand slot now', b.inventory.slots[45] && b.inventory.slots[45].name);
  }
  for (const b of [atk, ...blockers]) b.quit();
  setTimeout(() => process.exit(0), 1000);
})();
