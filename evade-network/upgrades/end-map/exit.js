const mineflayer = require('/tmp/rig/bots/node_modules/mineflayer');
const fs = require('fs'); const sleep = ms => new Promise(r => setTimeout(r, ms));
const con = c => fs.writeFileSync('/tmp/rig/console', c + '\n', { flag: 'a' });
(async () => {
  const n = 'Px' + (Date.now() % 10000);
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: n, version: '1.21.11', auth: 'offline' });
  b.on('message', m => { const t = m.toString(); if (/END|End|road|exit/i.test(t)) console.log('MSG', t.slice(0, 160)); });
  b._client.on('game_state_change', p => { console.log('GSC', JSON.stringify(p)); if (p.reason === 4 || p.reason === 'win_game') { b._client.write('client_command', { actionId: 0 }); console.log('answered credits'); } });
  await new Promise(r => b.once('spawn', () => { b.registry.blocksByName.end_portal.boundingBox = 'empty'; b.registry.blockCollisionShapes.blocks.end_portal = 0; r(); })); await sleep(1500);
  b.chat('/hcf join'); await sleep(2500); b.chat('/pvp enable'); await sleep(1000); con('gamemode survival ' + n);
  con(`execute in minecraft:the_end run tp ${n} -9.5 55.3 123.5`); await sleep(3000);
  b.setControlState('forward', true); await sleep(300); b.setControlState('forward', false);
  for (let i = 0; i < 8; i++) { await sleep(1000); console.log(i, b.game.dimension, b.entity.position.toString()); }
  process.exit(0);
})();
