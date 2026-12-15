// Per-port lag proxy: node lagproxy.js <listenPort> <oneWayDelayMs>  (RTT = 2 x delay). Keeps byte order.
const net = require('net');
const [port, delay] = [+process.argv[2], +process.argv[3]];
function pipeDelayed(src, dst) {
  const q = []; let timer = null;
  const flush = () => { timer = null; const now = Date.now();
    while (q.length && q[0].t <= now) dst.write(q.shift().d);
    if (q.length) timer = setTimeout(flush, q[0].t - now); };
  src.on('data', d => { q.push({ t: Date.now() + delay, d }); if (!timer) timer = setTimeout(flush, delay); });
  src.on('close', () => setTimeout(() => dst.destroy(), delay + 5)); src.on('error', () => {});
}
net.createServer(c => { const s = net.connect(25565, '127.0.0.1'); pipeDelayed(c, s); pipeDelayed(s, c); s.on('error', () => c.destroy()); c.on('error', () => s.destroy()); })
  .listen(port, () => console.log('lagproxy', port, 'delay', delay));
