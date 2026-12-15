const { mk, cmd, sleep } = require('./lib');
(async () => {
  const bs = [];
  for (const [n, p] of [['P10', 25610], ['P40', 25640], ['P75', 25675]]) { const b = await mk(n, '1.8.9', p); cmd(`tag ${n} add probe`); bs.push(b); }
  await sleep(20000); bs.forEach(b => b.quit()); setTimeout(() => process.exit(0), 500);
})();
