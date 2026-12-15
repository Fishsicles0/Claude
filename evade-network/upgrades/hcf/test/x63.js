const mineflayer = require(process.env.HOME + '/rig/bots/node_modules/mineflayer');
const fs = require('fs');
const { Vec3 } = require(process.env.HOME + '/rig/bots/node_modules/vec3');
const con = c => fs.appendFileSync(process.env.HOME + '/rig/server/fifo', c + '\n');
const sleep = ms => new Promise(r => setTimeout(r, ms));
const log = (...a) => console.log(new Date().toISOString().slice(11, 19), ...a);
function mk(name) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25599, username: name, version: '1.21.11', auth: 'offline' });
  b.on('messagestr', m => { if (m.trim()) log(`[${name} chat]`, m); });
  b.on('actionBar', m => log(`[${name} actionbar]`, m.toString()));
  b.on('kicked', r => log(name, 'kicked', JSON.stringify(r)));
  b.on('error', e => log(name, 'error', e.message));
  return new Promise(r => b.once('spawn', () => r(b)));
}
const tp = (n, x, y, z) => con(`execute in minecraft:overworld run tp ${n} ${x} ${y} ${z}`);
(async () => {
  const mode = process.argv[2] || 'full';
  const L = await mk('Leader'); await sleep(1500);
  if (mode === 'after') { // after restart: only read the log
    L.chat('/hcf join'); await sleep(5000); L.chat('/f raidlog'); await sleep(3000); process.exit(0);
  }
  const T = await mk('Traitor'); await sleep(1500);
  const R = await mk('Outsider'); await sleep(1500);
  for (const b of [L, T, R]) { b.chat('/hcf join'); await sleep(1500); b.chat('/pvp enable'); await sleep(800); }
  con('gamemode survival Leader'); con('gamemode survival Traitor'); con('gamemode survival Outsider');
  await sleep(1000);
  L.chat('/f create Alpha'); await sleep(1200);
  tp('Leader', 500.5, -60, 500.5); await sleep(2500);
  L.chat('/f claim'); await sleep(1500);
  const wand = L.inventory.items().find(i => /hoe|axe|stick|rod/.test(i.name));
  log('wand item', wand && wand.name);
  if (wand) await L.equip(wand, 'hand');
  const g1 = L.blockAt(new Vec3(500, -61, 500));
  L._client.write('block_dig', { status: 0, location: g1.position, face: 1, sequence: 1 });
  L._client.write('block_dig', { status: 1, location: g1.position, face: 1, sequence: 2 });
  await sleep(1000);
  tp('Leader', 510.5, -60, 510.5); await sleep(2500);
  const g2 = L.blockAt(new Vec3(510, -61, 510));
  await L.activateBlock(g2).catch(e => log('activate', e.message)); await sleep(1000);
  L.chat('/f claim confirm'); await sleep(1500);
  L.chat('/f invite Traitor'); await sleep(1000);
  T.chat('/f join Alpha'); await sleep(1500);
  con('execute in minecraft:overworld run setblock 505 -60 505 minecraft:chest');
  con('execute in minecraft:overworld run setblock 507 -60 507 minecraft:oak_planks');
  con('execute in minecraft:overworld run setblock 503 -60 503 minecraft:oak_planks');
  tp('Leader', 540.5, -60, 540.5);
  tp('Traitor', 525.5, -60, 525.5); await sleep(2000);
  T.chat('/f leave'); await sleep(1500);
  con('hcf setdtr Alpha -1'); await sleep(1000);
  tp('Traitor', 506.5, -60, 506.5); await sleep(2500);
  try { await T.dig(T.blockAt(new Vec3(507, -60, 507))); log('Traitor dug planks'); } catch (e) { log('dig fail', e.message); }
  await sleep(800);
  try { const w = await T.openContainer(T.blockAt(new Vec3(505, -60, 505))); log('Traitor opened chest'); await sleep(500); w.close(); } catch (e) { log('open fail', e.message); }
  await sleep(1500);
  tp('Outsider', 502.5, -60, 502.5); await sleep(2500);
  try { await R.dig(R.blockAt(new Vec3(503, -60, 503))); log('Outsider dug planks'); } catch (e) { log('dig fail', e.message); }
  await sleep(1500);
  L.chat('/f raidlog'); await sleep(3000);
  process.exit(0);
})();
