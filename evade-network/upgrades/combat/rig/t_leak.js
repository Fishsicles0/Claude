// Does OCM's temporary shield ever stay behind? Block, then die / change world / quit, and look for a shield.
const { mk, cmd, sleep } = require('./lib');
const has = b => b.inventory.items().concat([b.inventory.slots[45]]).filter(Boolean).some(i => i.name === 'shield');
(async () => {
  const b = await mk('Leak18', '1.8.9');
  cmd('op Leak18'); b.chat('/hcf'); await sleep(2500);
  cmd('execute in minecraft:overworld run tp Leak18 150 -60 150'); b.chat('/pvp enable'); await sleep(800);
  cmd('clear Leak18'); cmd('give Leak18 iron_sword'); await sleep(800);
  b.activateItem(); await sleep(600); console.log('blocking, shield seen by client:', has(b));
  cmd('kill Leak18'); await sleep(1500); b.respawn && b.respawn(); await sleep(3000);
  console.log('after death: shield?', has(b), 'items', b.inventory.items().map(i => i.name).join(','));
  b.chat('/hcf'); await sleep(2000);
  cmd('execute in minecraft:overworld run tp Leak18 150 -60 150'); cmd('clear Leak18'); cmd('give Leak18 iron_sword'); await sleep(800);
  b.activateItem(); await sleep(600);
  cmd('execute in minecraft:the_nether run tp Leak18 0 80 0'); await sleep(3000); b.deactivateItem(); await sleep(1000);
  console.log('after world change: shield?', has(b), 'items', b.inventory.items().map(i => i.name).join(','));
  b.activateItem(); await sleep(600); b.quit(); await sleep(2000);
  const c = await mk('Leak18', '1.8.9'); await sleep(2500);
  console.log('after quit+rejoin: shield?', has(c), 'items', c.inventory.items().map(i => i.name).join(','));
  cmd('clear Leak18 shield 0'); await sleep(500);
  c.quit(); setTimeout(() => process.exit(0), 800);
})();
