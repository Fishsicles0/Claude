// Twinkling + and x sparkles across the whole store, like the home page.
(() => {
if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
const cv = document.querySelector('.pg-spark'); if (!cv) return; const c = cv.getContext('2d'); let W, H, sp = [], run = true;
const mk = () => ({ x: Math.random() * W, y: Math.random() * H, s: Math.random() * 3.5 + 2, p: Math.random() * 6.28, v: Math.random() * .02 + .008, k: Math.random() < .5, dy: -(Math.random() * .1 + .02), r: Math.random() < .3 });
const size = () => { const d = Math.min(devicePixelRatio || 1, 2); W = innerWidth; H = innerHeight; cv.width = W * d; cv.height = H * d; c.setTransform(d, 0, 0, d, 0, 0); sp = Array.from({ length: Math.round(Math.min(40, W * H / 22000)) }, mk) };
const draw = () => { if (!run) return; c.clearRect(0, 0, W, H); c.lineCap = 'round';
  for (const s of sp) { s.p += s.v; s.y += s.dy; if (s.y < -10) Object.assign(s, mk(), { y: H + 10 });
    const a = Math.max(0, Math.sin(s.p)); if (a < .02) continue; c.globalAlpha = a * .7; c.strokeStyle = s.r ? '#ff6a77' : '#f3e7e9'; c.lineWidth = 1.3;
    c.save(); c.translate(s.x, s.y); if (s.k) c.rotate(Math.PI / 4); const z = s.s * (.6 + a * .4); c.beginPath(); c.moveTo(-z, 0); c.lineTo(z, 0); c.moveTo(0, -z); c.lineTo(0, z); c.stroke(); c.restore() }
  requestAnimationFrame(draw) };
size(); addEventListener('resize', size);
document.addEventListener('visibilitychange', () => { run = !document.hidden; if (run) draw() });
addEventListener('load', () => setTimeout(draw, 300), { once: true });
})();
