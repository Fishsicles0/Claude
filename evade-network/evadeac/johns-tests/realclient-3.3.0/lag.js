// node lag.js LISTEN TARGET ONEWAY_MS JITTER_MS SPIKE_MS : bad-internet proxy. One ordered queue per direction (TCP never reorders);
// every chunk gets its own delay, and about every 8 s everything stalls for up to SPIKE_MS and then arrives at once.
const net = require('net');
const [port, target, delay, jit, spike] = process.argv.slice(2).map(Number);
let stall = 0;
if (spike) setInterval(() => { if (Math.random() < 0.25) stall = Date.now() + spike * (0.3 + 0.7 * Math.random()); }, 2000);
function pipe(src, dst) {
  const q = []; let timer = null, last = 0;
  const flush = () => { timer = null; const now = Date.now(); while (q.length && q[0].t <= now) dst.write(q.shift().d); if (q.length) timer = setTimeout(flush, q[0].t - now); };
  src.on('data', d => { const now = Date.now(); let t = Math.max(last, now + delay + Math.random() * jit, stall); last = t; q.push({ t, d }); if (!timer) timer = setTimeout(flush, t - now); });
  src.on('close', () => setTimeout(() => dst.destroy(), delay + 50)); src.on('error', () => {});
}
net.createServer(c => { c.setNoDelay(true); const s = net.connect(target, '127.0.0.1'); s.setNoDelay(true); pipe(c, s); pipe(s, c); s.on('error', () => c.destroy()); c.on('error', () => s.destroy()); }).listen(port);
