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
  for (const n of ['T3']) { await mk(n); await sleep(1500); }
  con('op T1'); await sleep(800);
  

  // FFA kit editor (guide EvadeKits /kiteditor), T3 in KitPvP
  con('op T3'); await sleep(1000); bots.T3.chat('/kitpvp'); await sleep(4000); let w; let m3 = seen.T3.length; {
    bots.T3.chat('/kit'); await sleep(1500);
    w = bots.T3.currentWindow;
    if (w) { await bots.T3.clickWindow(11, 0, 0); await sleep(1500); }
    if (bots.T3.currentWindow) bots.T3.closeWindow(bots.T3.currentWindow);
    const hb = [36, 37].map(s => bots.T3.inventory.slots[s] && bots.T3.inventory.slots[s].name);
    check('taking Tank uses the saved order', hb[0] === 'golden_apple' && hb[1] === 'iron_sword', JSON.stringify(hb));
  }

  fs.writeFileSync('/tmp/bots/testB4-results.txt', results.join('\n') + '\n\n' + log.join('\n'));
  for (const n of Object.keys(bots)) try { bots[n].quit(); } catch (e) {}
  setTimeout(() => process.exit(0), 1500);
})();
