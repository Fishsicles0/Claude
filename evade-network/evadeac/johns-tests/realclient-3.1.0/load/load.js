// node load.js PORT COUNT SECONDS PREFIX : light players that walk in circles, look, swing, hit their neighbour and mine/open nothing
const mc = require('minecraft-protocol'); const [port, count, secs, pre='L'] = process.argv.slice(2); let on = 0, kicked = {};
const bots = [];
function mk(i) {
  const c = mc.createClient({ host: '127.0.0.1', port: +port, username: pre + String(i).padStart(3, '0'), version: '1.21.11', auth: 'offline' });
  const b = { c, i, x: 0, y: -60, z: 0, ready: false, a: Math.random() * 6.28, n: Math.floor(Math.random() * 100), ents: new Map() }; bots.push(b);
  c.on('login', p => { b.id = p.entityId; });
  c.on('position', p => { b.x = p.x; b.y = p.y; b.z = p.z; c.write('teleport_confirm', { teleportId: p.teleportId }); c.write('position_look', { x: b.x, y: b.y, z: b.z, yaw: 0, pitch: 0, flags: { onGround: true, hasHorizontalCollision: false } }); if (!b.ready) { b.ready = true; on++; c.write('player_loaded', {}); c.write('settings', { locale: 'en_us', viewDistance: 5, chatFlags: 0, chatColors: true, skinParts: 127, mainHand: 1, enableTextFiltering: false, enableServerListing: true, particleStatus: 0 }); } });
  c.on('ping', p => c.write('pong', { id: p.id }));
  c.on('spawn_entity', p => { if (p.entityId !== b.id) b.ents.set(p.entityId, [p.x, p.y, p.z]); });
  c.on('entity_destroy', p => p.entityIds.forEach(e => b.ents.delete(e)));
  c.on('entity_teleport', p => { const e = b.ents.get(p.entityId); if (e) { e[0] = p.x; e[1] = p.y; e[2] = p.z; } });
  for (const k of ['rel_entity_move', 'entity_move_look']) c.on(k, p => { const e = b.ents.get(p.entityId); if (e) { e[0] += p.dX / 4096; e[1] += p.dY / 4096; e[2] += p.dZ / 4096; } });
  c.on('kick_disconnect', p => { kicked[JSON.stringify(p.reason).slice(0, 120)] = 1; }); c.on('disconnect', p => { kicked[JSON.stringify(p.reason).slice(0, 120)] = 1; }); c.on('error', e => { kicked[String(e).slice(0, 120)] = 1; }); c.on('end', () => { if (b.ready) on--; b.ready = false; });
}
function step(b) {
  const c = b.c; b.n++;
  // walk back and forth along x: same speed every tick, like holding W on flat ground
  const leg = 60, dir = Math.floor(b.n / leg) % 2 ? 1 : -1, k = b.n % leg; const v = k < 3 ? 0 : 0.21585;
  const yaw = (dir > 0 ? -90 : 90) + Math.sin(b.n * 0.13) * 0;
  if (b.n % 12 === 0) { for (const [id, e] of b.ents) if (Math.hypot(e[0] - b.x, e[2] - b.z) < 2.6 && Math.abs(e[1] - b.y) < 1) { c.write('use_entity', { target: id, mouse: 1, sneaking: false }); break; } c.write('arm_animation', { hand: 0 }); }
  if (k === 0) c.write('player_input', { inputs: { forward: false } }); if (k === 3) c.write('player_input', { inputs: { forward: true } });
  if (v) { b.x += v * dir; c.write('position_look', { x: b.x, y: b.y, z: b.z, yaw, pitch: 5 + Math.sin(b.n * 0.3) * 3, flags: { onGround: true, hasHorizontalCollision: false } }); }
  c.write('tick_end', {});
}
let i = 0; const j = setInterval(() => { if (i >= +count) return clearInterval(j); mk(i++); }, 60);
let t0 = Date.now(), t = 0; setInterval(() => { while (Date.now() - t0 >= t * 50) { t++; for (const b of bots) if (b.ready) try { step(b); } catch (e) { kicked[String(e).slice(0, 120)] = 1; } } }, 10);
setInterval(() => console.log(new Date().toISOString().slice(11, 19), 'online', on, Object.keys(kicked).slice(0, 4).join(' | ')), 10000); setTimeout(() => process.exit(0), secs * 1000);
