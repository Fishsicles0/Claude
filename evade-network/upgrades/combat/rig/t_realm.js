const { mk, cmd, sleep } = require('./lib');
(async () => {
  process.env.CHAT = 1;
  const a = await mk('Atk21', '1.21.11');
  await sleep(1500); a.chat('/hcf'); await sleep(4000);
  console.log('pos', a.entity.position, a.game.dimension);
  cmd('execute as Atk21 run say world=@s'); cmd('data get entity Atk21 Dimension');
  await sleep(1000); a.quit(); setTimeout(() => process.exit(0), 500);
})();
