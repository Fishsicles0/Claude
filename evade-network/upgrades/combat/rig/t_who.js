const { mk, cmd, sleep } = require('./lib');
(async () => {
  const b = await mk('Blk21', '1.21.11');
  b.on('messagestr', m => { if (!m.startsWith('[Server')) console.log('CHAT', m); });
  b.chat('/hcf'); await sleep(2500); b.chat('/pvp enable'); await sleep(1500);
  b.quit(); setTimeout(() => process.exit(0), 500);
})();
