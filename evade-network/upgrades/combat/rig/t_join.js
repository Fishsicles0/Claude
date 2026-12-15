const { mk, cmd, sleep } = require('./lib');
(async () => {
  process.env.CHAT = 1;
  const a = await mk('Atk21', '1.21.11');
  const b = await mk('Blk18', '1.8.9');
  await sleep(3000);
  console.log('A at', a.entity.position, a.game.dimension, 'B at', b.entity.position);
  a.quit(); b.quit();
  setTimeout(() => process.exit(0), 1000);
})();
