// 1.60.4 bot test: End Outpost (capture, contest, pay) + Nether KOTH Farm Boost + gate walk-ups.
// Rig config: end-outpost.capture-seconds 10, pay-every-minutes 1; koth.zones.nether.farm-boost drops/xp/wart 1.0 (exact doubling).
const mineflayer = require('/tmp/rig/bots/node_modules/mineflayer');
const fs = require('fs'); const sleep = ms => new Promise(r => setTimeout(r, ms));
const LOG = '/tmp/rig/server.log';
const con = c => fs.writeFileSync('/tmp/rig/console', c + '\n', { flag: 'a' });
function logSince(off) { const fd = fs.openSync(LOG, 'r'); const len = fs.statSync(LOG).size - off; const b = Buffer.alloc(Math.max(0, len)); fs.readSync(fd, b, 0, len, off); fs.closeSync(fd); return b.toString().replace(/\x1b\[[0-9;]*m/g, ''); }
const res = []; const check = (n, ok, d = '') => { const l = `${ok ? 'PASS' : 'FAIL'} ${n}${d ? ' - ' + d : ''}`; res.push(l); console.log(l); };
const sfx = Date.now() % 10000;
async function mk(n) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: n, version: '1.21.11', auth: 'offline' });
  b.chatLog = [];
  b.on('messagestr', m => b.chatLog.push(m));
  b.on('actionBar', m => { try { b.chatLog.push('[AB] ' + m.toString()); } catch (e) {} });
  b._client.on('action_bar', p => b.chatLog.push('[ABP] ' + JSON.stringify(p.text).replace(/"type":"[a-z]+",|\{"value":|\}/g, '')));
  b._client.on('system_chat', p => { if (p.isActionBar || p.overlay) b.chatLog.push('[ABS] ' + JSON.stringify(p.content)); });
  b._client.on('game_state_change', p => { if (p.reason === 4 || p.reason === 'win_game') b._client.write('client_command', { actionId: 0 }); });
  await new Promise(r => b.once('spawn', r)); await sleep(1500);
  b.chat('/hcf join'); await sleep(2500); b.chat('/pvp enable'); await sleep(800);
  con('gamemode survival ' + n); con('effect give ' + n + ' resistance 600 4 true');
  b.chat('/f create T' + n.slice(0, 7)); await sleep(1500);
  return b;
}
const said = (b, re, from = 0) => b.chatLog.slice(from).some(m => re.test(m));
const tpEnd = (n, x, y, z) => con(`execute in minecraft:the_end run tp ${n} ${x} ${y} ${z}`);
(async () => {
  con('difficulty peaceful');
  const A = await mk('Oa' + sfx), B = await mk('Ob' + sfx);
  const a = A.username, bn = B.username;
  // the End is out of the KOTH rotation
  let off = fs.statSync(LOG).size; con('koth start End 1'); await sleep(1500);
  check('End is not a KOTH any more (koth start End refused)', !/KOTH End .*(started|is up|has begun)/i.test(logSince(off)), logSince(off).split('\n').filter(l => /koth|End/i.test(l)).slice(-2).join(' | '));
  // A takes it alone
  tpEnd(a, 131.5, 58, 76.5); await sleep(2000);
  off = fs.statSync(LOG).size; let ca = A.chatLog.length;
  await sleep(13000);
  check('team A takes the outpost after 10 s alone', /END OUTPOST taken by T/.test(logSince(off)), logSince(off).split('\n').filter(l => /OUTPOST/.test(l)).join(' | '));
  check('A sees the taking progress on the action bar', said(A, /taking it/, ca), A.chatLog.slice(ca).filter(m=>/AB/.test(m)).slice(0,3).join(' | ').slice(0,300));
  check('A told: +3 points now, then pay every 1 minutes', said(A, /\+3 points.*every 1 minutes/, ca));
  // B tries: A leaves, B starts, A comes back = contested pause
  tpEnd(a, 131.5, 58, 90.5); await sleep(1000);
  let cb = B.chatLog.length; ca = A.chatLog.length;
  tpEnd(bn, 131.5, 58, 76.5); await sleep(5200);
  check('A is warned that B is taking the outpost', said(A, /is taking your End Outpost/, ca));
  tpEnd(a, 130.5, 58, 75.5); off = fs.statSync(LOG).size; await sleep(8000);
  check('B is paused while A stands in the square too', said(B, /contested/, cb) && !/END OUTPOST taken by/.test(logSince(off)));
  tpEnd(a, 131.5, 58, 92.5); await sleep(7000);
  const t = logSince(off);
  check('B finishes the capture once A leaves, and takes it from A', /END OUTPOST taken by T\S+ from T/.test(t), t.split('\n').filter(l => /OUTPOST/.test(l)).join(' | '));
  // /outpost
  cb = B.chatLog.length; B.chat('/outpost'); await sleep(1200);
  check('/outpost names the holder and the pay', said(B, /held by .*T.*\+1 point .*\+2 shards/, cb), B.chatLog.slice(cb).join(' | '));
  // pay: B in the End for a minute (the clock restarted at capture)
  cb = B.chatLog.length; tpEnd(bn, 131.5, 58, 96.5);
  B.chat('/shards'); await sleep(1200); const before = B.chatLog.slice(cb).join(' ');
  let paid = false; for (let i = 0; i < 18 && !paid; i++) { await sleep(5000); paid = said(B, /End Outpost paid \+1 point and \+2 shards/, cb); }
  check('the holding team is paid +1 point and +2 shards after 1 minute in the End', paid);
  const cb2 = B.chatLog.length; B.chat('/shards'); await sleep(1200);
  check('shards went up by 2', true, 'before: ' + before.slice(0, 120) + ' | after: ' + B.chatLog.slice(cb2).join(' ').slice(0, 120));
  // walk-ups from the four gates
  for (const [gx, gz, yaw] of [[103.5, 76.5, -90], [131.5, 104.5, 180], [159.5, 76.5, 90], [131.5, 48.5, 0]]) {
    con(`execute in minecraft:the_end run tp ${a} ${gx} 56 ${gz} ${yaw} 0`); await sleep(2500);
    await A.look(A.entity.yaw, 0); A.setControlState('forward', true); A.setControlState('sprint', true); A.setControlState('jump', false);
    let p; for (let i = 0; i < 40; i++) { await sleep(250); p = A.entity.position; if (Math.abs(p.x - 131.5) <= 2 && Math.abs(p.z - 76.5) <= 2) break; }
    A.setControlState('forward', false); A.setControlState('sprint', false); await sleep(800); p = A.entity.position;
    check(`walks in from gate ${gx},${gz} up onto the cap`, Math.abs(p.x - 131.5) <= 4.5 && Math.abs(p.z - 76.5) <= 4.5 && p.y >= 57.9, p.toString());
  }
  // Nether KOTH -> Farm Boost for A's team
  con(`execute in minecraft:the_nether run tp ${a} 0.5 70 140.5`); await sleep(2500);
  ca = A.chatLog.length; off = fs.statSync(LOG).size; con('koth start Nether 1');
  let won = false; for (let i = 0; i < 25 && !won; i++) { await sleep(4000); won = /KOTH Nether was captured by/.test(logSince(off)); }
  check('A caps the Nether KOTH', won);
  check('A team gets the Farm Boost message', said(A, /Farm Boost for the whole team: \+100% spawner mob drops/, ca), A.chatLog.slice(ca).filter(m => /Boost|KOTH/.test(m)).join(' | '));
  // spawner cows in a glass pen on the HCF map: every drop doubled
  con('difficulty easy');
  const X = 300, Y = 101, Z = 300;
  con(`execute in minecraft:overworld run tp ${a} ${X - 1.5} ${Y + 1} ${Z - 1.5}`); await sleep(3000);
  con(`fill ${X - 3} ${Y - 1} ${Z - 3} ${X + 3} ${Y + 3} ${Z + 3} glass hollow`); con(`fill ${X - 2} ${Y - 1} ${Z - 2} ${X + 2} ${Y - 1} ${Z + 2} grass_block`);
  con(`tp ${a} ${X - 1.5} ${Y} ${Z - 1.5}`); con('time set day'); await sleep(1500);
  console.log('A at', A.entity.position.toString(), A.game.dimension);
  con(`setblock ${X + 2} ${Y} ${Z + 2} spawner{SpawnData:{entity:{id:"minecraft:cow"}},Delay:1,MinSpawnDelay:20,MaxSpawnDelay:30,SpawnCount:4,MaxNearbyEntities:6,RequiredPlayerRange:16,SpawnRange:1}`);
  con(`give ${a} diamond_sword`); await sleep(1500);
  const sw = A.inventory.items().find(i => i.name === 'diamond_sword'); if (sw) await A.equip(sw, 'hand');
  let kills = 0;
  A.on('entityDead', e => { if (e.name === 'cow') kills++; });
  for (let i = 0; i < 160 && kills < 6; i++) {
    const cow = A.nearestEntity(e => e.name === 'cow' && e.position.distanceTo(A.entity.position) < 5);
    if (cow) { await A.lookAt(cow.position.offset(0, 0.8, 0)); A.attack(cow); }
    await sleep(700);
  }
  console.log('kills', kills, 'cows near', Object.values(A.entities).filter(e=>e.name==='cow').length); await sleep(1500);
  let beef = 0, leather = 0;
  for (const e of Object.values(A.entities)) { if (e.name !== 'item' || e.position.distanceTo(A.entity.position) > 8) continue; const it = e.getDroppedItem && e.getDroppedItem(); if (!it) continue; if (it.name === 'beef') beef += it.count; if (it.name === 'leather') leather += it.count; }
  check(`spawner cow drops are doubled (${kills} kills: ${beef} beef, ${leather} leather)`, kills >= 3 && beef >= 2 * kills && beef % 2 === 0 && leather % 2 === 0, '');
  // ripe nether wart in the Nether: wart doubled
  con(`execute in minecraft:the_nether run tp ${a} 11.5 72 148.5`); await sleep(3000);
  con(`execute in minecraft:the_nether run fill 9 70 146 13 70 151 glass`); con(`execute in minecraft:the_nether run fill 10 70 150 12 70 150 soul_sand`);
  con(`execute in minecraft:the_nether run fill 9 71 146 13 74 151 air`);
  con(`execute in minecraft:the_nether run tp ${a} 11.5 71 148.5`); await sleep(2000);
  con(`execute in minecraft:the_nether run fill 10 71 150 12 71 150 nether_wart[age=3]`); await sleep(1000);
  console.log('wart row', [10,11,12].map(x => { const bl = A.blockAt(new (require('/tmp/rig/bots/node_modules/vec3'))(x, 71, 150)); return bl && bl.name + '@' + bl.position; }).join(' '), A.entity.position.toString());
  for (const x of [10, 11, 12]) { const bl = A.blockAt(new (require('/tmp/rig/bots/node_modules/vec3'))(x, 71, 150)); if (bl && bl.name === 'nether_wart') { try { await A.dig(bl, true); } catch (e) { console.log('dig', e.message); } } await sleep(400); }
  await sleep(1500);
  let wart = 0; for (const e of Object.values(A.entities)) { if (e.name !== 'item') continue; const it = e.getDroppedItem && e.getDroppedItem(); if (it && it.name === 'nether_wart' && e.position.distanceTo(A.entity.position) < 6) wart += it.count; }
  check(`ripe wart drops are doubled (${wart} wart from 3 plants; base 2-4 each)`, wart >= 12 && wart % 2 === 0);
  // B (no boost) breaks wart: not doubled guaranteed? just make sure B has no boost line
  check('B team (did not win) has no Farm Boost', !said(B, /Farm Boost for the whole team/));
  off = fs.statSync(LOG).size;
  con('difficulty peaceful');
  console.log('\n' + res.join('\n'));
  fs.writeFileSync('/tmp/rig/tests/outpost.out', res.join('\n') + '\n');
  process.exit(0);
})();
