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
  con('op T1'); await sleep(800);
  for (const n of ['T1', 'T2']) { bots[n].chat('/hcf join'); await sleep(2500); bots[n].chat('/pvp enable'); await sleep(800); }
  con('tp T1 500 -60 500'); con('tp T2 540 -60 540'); await sleep(2500); con('gamemode survival T1');

  // vanish pickup again, nobody else near this time
  bots.T1.chat('/vanish'); await sleep(1000);
  let p = bots.T1.entity.position; const d0 = count(bots.T1, 'diamond');
  con(`summon item ${p.x.toFixed(1)} ${p.y.toFixed(1)} ${p.z.toFixed(1)} {Item:{id:"minecraft:diamond",count:3}}`); await sleep(2500);
  check('vanished: item stays on the ground', count(bots.T1, 'diamond') === d0);
  bots.T1.setControlState('sneak', true); await sleep(1500); bots.T1.setControlState('sneak', false);
  check('vanished + sneaking picks it up on purpose', count(bots.T1, 'diamond') === d0 + 3, `diamonds ${count(bots.T1, 'diamond')}`);
  bots.T1.chat('/vanish'); await sleep(800);
  con(`summon item ${p.x.toFixed(1)} ${p.y.toFixed(1)} ${p.z.toFixed(1)} {Item:{id:"minecraft:diamond",count:2}}`); await sleep(2500);
  check('visible again: picks up as normal', count(bots.T1, 'diamond') === d0 + 5, `diamonds ${count(bots.T1, 'diamond')}`);

  // FFA kit editor (guide EvadeKits /kiteditor), T3 in KitPvP
  bots.T3.chat('/kitpvp'); await sleep(4000);
  let m3 = seen.T3.length;
  bots.T3.chat('/kiteditor'); await sleep(2000);
  let w = bots.T3.currentWindow;
  const items = w ? w.slots.slice(0, w.inventoryStart).map((it, i) => it ? [i, it.customName ? JSON.stringify(it.customName) : it.name] : null).filter(Boolean) : [];
  L('picker: ' + JSON.stringify(items).slice(0, 900));
  const tankSlot = w ? w.slots.findIndex((it, i) => i < w.inventoryStart && it && it.customName && /Tank/.test(JSON.stringify(it.customName)) && it.customLore && /FFA/.test(JSON.stringify(it.customLore))) : -1;
  check('editor picker lists FFA kits', tankSlot >= 0, 'tank slot ' + tankSlot);
  if (tankSlot >= 0) {
    await bots.T3.clickWindow(tankSlot, 0, 0); await sleep(1500);
    w = bots.T3.currentWindow;
    L('editor hotbar: ' + JSON.stringify(w.slots.slice(27, 36).map(i => i && i.name)));
    check('editor shows the Tank kit (sword, gapples on the hotbar)', w.slots[27] && w.slots[27].name === 'iron_sword' && w.slots[28] && w.slots[28].name === 'golden_apple');
    await bots.T3.clickWindow(27, 0, 0); await sleep(400);
    await bots.T3.clickWindow(28, 0, 0); await sleep(400);
    await bots.T3.clickWindow(27, 0, 0); await sleep(400);
    await bots.T3.clickWindow(49, 0, 0); await sleep(1200);
    check('layout saved', said('T3', /Saved your .*Tank.*layout/, m3), seen.T3.slice(m3).join(' | ').slice(0, 200));
    bots.T3.chat('/kit'); await sleep(1500);
    w = bots.T3.currentWindow;
    if (w) { await bots.T3.clickWindow(11, 0, 0); await sleep(1500); }
    if (bots.T3.currentWindow) bots.T3.closeWindow(bots.T3.currentWindow);
    const hb = [36, 37].map(s => bots.T3.inventory.slots[s] && bots.T3.inventory.slots[s].name);
    check('taking Tank uses the saved order', hb[0] === 'golden_apple' && hb[1] === 'iron_sword', JSON.stringify(hb));
  }

  // combat logger on EvadeHCF (for the comparison)
  con('tp T2 501.5 -60 500'); await sleep(2000);
  let e2 = bots.T1.players.T2 && bots.T1.players.T2.entity;
  if (e2) { bots.T1.lookAt(e2.position.offset(0, 1.5, 0)); bots.T1.attack(e2); }
  await sleep(1200);
  con('give T2 minecraft:diamond 5'); await sleep(600);
  bots.T2.quit(); await sleep(2500);
  const vil = Object.values(bots.T1.entities).find(en => en.name === 'villager');
  check('EvadeHCF: combat logger villager left behind', !!vil);
  if (vil) { con('kill @e[type=villager,distance=..0]'); }
  con('execute as T1 at T1 run kill @e[type=villager,distance=..10]'); await sleep(1500);
  await mk('T2'); await sleep(3000);
  check('EvadeHCF: told their logger was killed', said('T2', /combat logger was killed/i), seen.T2.slice(-6).join(' | ').slice(0, 300));

  fs.writeFileSync('/tmp/bots/testB2-results.txt', results.join('\n') + '\n\n' + log.join('\n'));
  for (const n of Object.keys(bots)) try { bots[n].quit(); } catch (e) {}
  setTimeout(() => process.exit(0), 1500);
})();
