const mineflayer = require(process.env.HOME + '/rig/bots/node_modules/mineflayer');
const fs = require('fs'); const { Vec3 } = require(process.env.HOME + '/rig/bots/node_modules/vec3');
const con = c => fs.appendFileSync(process.env.HOME + '/rig/server/fifo', c + '\n');
const sleep = ms => new Promise(r => setTimeout(r, ms));
function mk(name) { const b = mineflayer.createBot({ host: '127.0.0.1', port: 25599, username: name, version: '1.21.11', auth: 'offline' });
  b.on('messagestr', m => { if (m.trim()) console.log(`[${name}]`, m); }); b.on('actionBar', m => console.log(`[${name} actionbar]`, m.toString()));
  return new Promise(r => b.once('spawn', () => r(b))); }
(async () => {
  const T = await mk('Traitor'); await sleep(1500); T.chat('/hcf join'); await sleep(3000);
  con('execute in minecraft:overworld run setblock 508 -60 508 minecraft:oak_planks');
  con('execute in minecraft:overworld run tp Traitor 509.5 -60 509.5'); await sleep(2500);
  try { await T.dig(T.blockAt(new Vec3(508, -60, 508))); console.log('dug'); } catch (e) { console.log('dig fail', e.message); }
  T.quit(); await sleep(1500);
  const L = await mk('Leader'); await sleep(1500); L.chat('/hcf join'); await sleep(6000);
  process.exit(0);
})();
