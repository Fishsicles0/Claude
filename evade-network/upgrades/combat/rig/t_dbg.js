const { mk, cmd, sleep } = require('./lib');
(async () => {
  const a = await mk('F1', '1.8.9'), b = await mk('F2', '1.8.9');
  for (const bot of [a, b]) bot.chat('/hcf'); await sleep(3000);
  cmd('execute in minecraft:overworld run tp F1 150.5 100 120 0 0'); cmd('execute in minecraft:overworld run tp F2 150.5 100 125 180 0'); await sleep(3000);
  console.log('a pos', a.entity.position, 'b id', b.entity.id, 'a sees ids', Object.values(a.entities).filter(e => e.type === 'player').map(e => [e.id, e.username, e.position && e.position.toString()]));
  a.setControlState('forward', true); a.setControlState('sprint', true); await sleep(1000);
  console.log('a pos after 1 s forward', a.entity.position, 'onGround', a.entity.onGround, 'physicsEnabled', a.physicsEnabled);
  a.quit(); b.quit(); setTimeout(() => process.exit(0), 500);
})();
