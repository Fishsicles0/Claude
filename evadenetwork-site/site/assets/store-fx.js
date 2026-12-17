// Animated previews for kill effects and trails, drawn on small canvases. Only visible canvases animate.
(() => {
const R = (a, b) => a + Math.random() * (b - a);
const TAU = Math.PI * 2;
// The shopper's own skin (64x64 Minecraft skin), drawn on "you" in every preview
let SKIN = null;
function setSkin(url) {
  if (!url) { SKIN = null; return }
  const im = new Image(); im.onload = () => { if (im.naturalWidth === 64) SKIN = { im, slim: false, tall: im.naturalHeight === 64 } }; im.src = url;
}
function part(c, sx, sy, sw, sh, x, y, w, h) { c.drawImage(SKIN.im, sx, sy, sw, sh, x, y, w, h) }
function skinned(c, k, sw) {
  const T = SKIN.tall;
  c.save(); c.translate(-2 * k, -12 * k); c.rotate(sw * 0.04); part(c, 4, 20, 4, 12, -2 * k, 0, 4 * k, 12 * k); c.restore();
  c.save(); c.translate(2 * k, -12 * k); c.rotate(-sw * 0.04); T ? part(c, 20, 52, 4, 12, -2 * k, 0, 4 * k, 12 * k) : (c.scale(-1, 1), part(c, 4, 20, 4, 12, -2 * k, 0, 4 * k, 12 * k)); c.restore();
  part(c, 20, 20, 8, 12, -4 * k, -24 * k, 8 * k, 12 * k); if (T) part(c, 20, 36, 8, 12, -4 * k, -24 * k, 8 * k, 12 * k);
  c.save(); c.translate(-6 * k, -24 * k); c.rotate(-sw * 0.05); part(c, 44, 20, 4, 12, -2 * k, 0, 4 * k, 12 * k); if (T) part(c, 44, 36, 4, 12, -2 * k, 0, 4 * k, 12 * k); c.restore();
  c.save(); c.translate(6 * k, -24 * k); c.rotate(sw * 0.05); T ? part(c, 36, 52, 4, 12, -2 * k, 0, 4 * k, 12 * k) : (c.scale(-1, 1), part(c, 44, 20, 4, 12, -2 * k, 0, 4 * k, 12 * k)); if (T) part(c, 52, 52, 4, 12, -2 * k, 0, 4 * k, 12 * k); c.restore();
  part(c, 8, 8, 8, 8, -4 * k, -32 * k, 8 * k, 8 * k); part(c, 40, 8, 8, 8, -4.4 * k, -32.4 * k, 8.8 * k, 8.8 * k);
}
// A blocky Minecraft-style player, drawn from rectangles (units = 1 "pixel" of the skin)
function player(c, x, y, s, t, o = {}) {
  const k = s / 32, sw = Math.sin(t * 6) * (o.walk ? 5 : 0);
  c.save(); c.translate(x, y); c.globalAlpha = o.alpha ?? 1;
  if (o.lie) { c.rotate(-Math.PI / 2); c.translate(-6 * k, -4 * k) }
  if (o.me && SKIN) { c.imageSmoothingEnabled = false; skinned(c, k, sw); c.restore(); return }
  const body = o.dim ? '#5b4a4e' : '#3f6fd1', legs = o.dim ? '#3e3336' : '#2c3a7a', skin = o.dim ? '#8a7a70' : '#c69472', hair = '#3a2618';
  // legs
  c.save(); c.translate(-2 * k, -12 * k); c.rotate(sw * 0.04); c.fillStyle = legs; c.fillRect(-2 * k, 0, 4 * k, 12 * k); c.restore();
  c.save(); c.translate(2 * k, -12 * k); c.rotate(-sw * 0.04); c.fillStyle = legs; c.fillRect(-2 * k, 0, 4 * k, 12 * k); c.restore();
  // body + arms
  c.fillStyle = body; c.fillRect(-4 * k, -24 * k, 8 * k, 12 * k);
  c.save(); c.translate(-6 * k, -24 * k); c.rotate(-sw * 0.05); c.fillStyle = skin; c.fillRect(-2 * k, 0, 4 * k, 12 * k); c.fillStyle = body; c.fillRect(-2 * k, 0, 4 * k, 4 * k); c.restore();
  c.save(); c.translate(6 * k, -24 * k); c.rotate(sw * 0.05); c.fillStyle = skin; c.fillRect(-2 * k, 0, 4 * k, 12 * k); c.fillStyle = body; c.fillRect(-2 * k, 0, 4 * k, 4 * k); c.restore();
  // head
  c.fillStyle = skin; c.fillRect(-4 * k, -32 * k, 8 * k, 8 * k); c.fillStyle = hair; c.fillRect(-4 * k, -32 * k, 8 * k, 2 * k);
  c.fillStyle = '#fff'; c.fillRect(-3 * k, -28 * k, 2 * k, 1 * k); c.fillRect(1 * k, -28 * k, 2 * k, 1 * k);
  c.fillStyle = '#4a3020'; c.fillRect(-2 * k, -28 * k, 1 * k, 1 * k); c.fillRect(2 * k, -28 * k, 1 * k, 1 * k);
  c.restore();
}
function ground(c, w, h, gy) {
  const g = c.createLinearGradient(0, gy, 0, h); g.addColorStop(0, '#2a1a1d'); g.addColorStop(1, '#120a0c');
  c.fillStyle = g; c.fillRect(0, gy, w, h - gy);
  c.fillStyle = 'rgba(255,255,255,.04)'; for (let x = 0; x < w; x += 16) c.fillRect(x, gy, 1, h - gy);
  c.fillStyle = 'rgba(255,74,87,.25)'; c.fillRect(0, gy, w, 1);
}
function sq(c, x, y, s, col, a) { c.globalAlpha = a; c.fillStyle = col; c.fillRect(x - s / 2, y - s / 2, s, s) }
function heartPx(c, x, y, s, col, a) { // 7x6 pixel heart
  const m = ['0110110', '1111111', '1111111', '0111110', '0011100', '0001000'];
  c.globalAlpha = a; c.fillStyle = col; const p = s / 7;
  m.forEach((r, j) => [...r].forEach((v, i) => { if (v === '1') c.fillRect(x + (i - 3.5) * p, y + (j - 3) * p, p + .3, p + .3) }));
}
function noteGlyph(c, x, y, s, col, a) { c.globalAlpha = a; c.fillStyle = col; c.fillRect(x, y - s, s * .22, s); c.fillRect(x - s * .35, y - s * .15, s * .45, s * .35); c.fillRect(x, y - s, s * .5, s * .2) }

// Each effect returns a draw(c,w,h,t,dt,state) for a looping scene
const KILL = (draw) => (c, w, h, t, dt, st) => { // 2.6 s loop: fight, fall, effect
  const L = 2.6, lt = t % L, gy = h * .78, x = w * .55;
  if (st.loop !== Math.floor(t / L)) { st.loop = Math.floor(t / L); st.p = []; st.f = 0 }
  ground(c, w, h, gy);
  const fell = lt > .55;
  if (!fell) { player(c, x, gy, h * .42, t, { walk: false }); const hit = lt > .3 && lt < .5; if (hit) { c.globalAlpha = .5; c.fillStyle = '#ff2030'; c.fillRect(x - h * .1, gy - h * .42, h * .2, h * .42) } }
  else player(c, x + h * .05, gy, h * .42, t, { lie: true, dim: true, alpha: Math.max(0, 1 - (lt - 1.6) * 1.6) });
  player(c, w * .2, gy, h * .42, t, { walk: !fell, me: true });
  c.globalAlpha = 1; if (fell) draw(c, w, h, lt - .55, dt, st, x, gy);
  c.globalAlpha = 1;
};
const TRAIL = (spawn, drawP) => (c, w, h, t, dt, st) => {
  const gy = h * .78; ground(c, w, h, gy);
  const x = w * (.12 + ((t * .16) % 1) * .76);
  st.p = st.p || []; st.acc = (st.acc || 0) + dt;
  while (st.acc > .035) { st.acc -= .035; st.p.push(spawn(x, gy, h, t)) }
  st.p = st.p.filter(p => (p.life -= dt) > 0);
  for (const p of st.p) { p.x += p.vx * dt; p.y += p.vy * dt; p.vy += (p.g || 0) * dt; drawP(c, p, h) }
  c.globalAlpha = 1; player(c, x, gy, h * .42, t, { walk: true, me: true });
};

const FX = {
  lightning: KILL((c, w, h, lt, dt, st, x, gy) => {
    if (lt < .45) { const a = 1 - lt / .45; c.globalAlpha = a * .35; c.fillStyle = '#dfe8ff'; c.fillRect(0, 0, w, h);
      c.globalAlpha = a; c.strokeStyle = '#eaf2ff'; c.lineWidth = 3; c.shadowColor = '#8fb4ff'; c.shadowBlur = 16; c.beginPath();
      let yy = 0, xx = x + R(-6, 6); c.moveTo(xx, yy); st.bolt = st.bolt || Array.from({ length: 9 }, () => R(-14, 14));
      st.bolt.forEach((d, i) => { yy = gy * (i + 1) / 9; c.lineTo(x + d, yy) }); c.stroke(); c.shadowBlur = 0 }
    if (lt < .1 && !st.f) { st.f = 1; for (let i = 0; i < 26; i++) st.p.push({ x, y: gy, vx: R(-70, 70), vy: R(-120, -30), life: R(.5, 1) }) }
    st.p.forEach(p => { p.x += p.vx * dt; p.y += p.vy * dt; p.vy += 220 * dt; p.life -= dt; sq(c, p.x, p.y, 3, '#555', Math.max(0, p.life)) });
  }),
  blood: KILL((c, w, h, lt, dt, st, x, gy) => {
    if (!st.f) { st.f = 1; for (let i = 0; i < 46; i++) st.p.push({ x, y: gy - h * .1, vx: R(-110, 110), vy: R(-200, -40), life: R(.7, 1.4), s: R(3, 7), c: Math.random() < .3 ? '#7a0710' : '#d4141f' }) }
    st.p.forEach(p => { p.x += p.vx * dt; p.y += p.vy * dt; p.vy += 420 * dt; if (p.y > gy) { p.y = gy; p.vx *= .6; p.vy = 0 } p.life -= dt; sq(c, p.x, p.y, p.s, p.c, Math.min(1, Math.max(0, p.life * 1.5))) });
  }),
  firework: KILL((c, w, h, lt, dt, st, x, gy) => {
    const top = h * .22;
    if (lt < .5) { const y = gy - (gy - top) * (lt / .5); sq(c, x, y, 4, '#fff', 1); for (let i = 1; i < 6; i++) sq(c, x + R(-1, 1), y + i * 6, 3, '#ffb3b9', .6 - i * .1) }
    else { if (!st.f) { st.f = 1; for (let i = 0; i < 60; i++) { const a = i / 60 * TAU, v = R(70, 130); st.p.push({ x, y: top, vx: Math.cos(a) * v, vy: Math.sin(a) * v, life: R(.9, 1.4), c: i % 3 ? '#ff4a57' : '#ffffff' }) } }
      st.p.forEach(p => { p.x += p.vx * dt; p.y += p.vy * dt; p.vx *= .97; p.vy = p.vy * .97 + 40 * dt; p.life -= dt; const a = Math.max(0, p.life); c.shadowColor = p.c; c.shadowBlur = 8; sq(c, p.x, p.y, 3, p.c, a) }); c.shadowBlur = 0 }
  }),
  soul: KILL((c, w, h, lt, dt, st, x, gy) => {
    if (lt < 1.4 && Math.random() < .9) st.p.push({ x: x + R(-18, 18), y: gy, vx: R(-8, 8), vy: R(-70, -35), life: R(.8, 1.4), s: R(4, 8) });
    st.p.forEach(p => { p.x += p.vx * dt + Math.sin((p.y + lt * 90) / 14) * .5; p.y += p.vy * dt; p.life -= dt; const a = Math.max(0, Math.min(1, p.life)); c.shadowColor = '#4fe3ff'; c.shadowBlur = 12; sq(c, p.x, p.y, p.s * a, a > .5 ? '#9ff4ff' : '#28b6d6', a) }); c.shadowBlur = 0;
  }),
  heart: KILL((c, w, h, lt, dt, st, x, gy) => {
    const y = gy - h * .45;
    if (lt < .6) { const s = h * .18 * Math.min(1, lt * 4) * (1 + Math.sin(lt * 30) * .06); heartPx(c, x, y, s, '#ff3b4d', 1) }
    else { if (!st.f) { st.f = 1; for (let i = 0; i < 2; i++) st.p.push({ side: i ? 1 : -1, t: 0 }); for (let i = 0; i < 18; i++) st.p.push({ x, y, vx: R(-90, 90), vy: R(-120, 0), life: R(.6, 1), s: R(3, 6) }) }
      const k = lt - .6; c.save(); c.globalAlpha = Math.max(0, 1 - k * 1.2);
      [-1, 1].forEach(sd => { c.save(); c.translate(x + sd * k * 40, y + k * k * 120); c.rotate(sd * k * 1.2); c.beginPath(); c.rect(sd < 0 ? -h * .2 : 0, -h * .2, h * .2, h * .4); c.clip(); heartPx(c, 0, 0, h * .18, '#ff3b4d', 1); c.restore() }); c.restore();
      st.p.forEach(p => { if (p.x === undefined) return; p.x += p.vx * dt; p.y += p.vy * dt; p.vy += 300 * dt; p.life -= dt; sq(c, p.x, p.y, p.s, '#ff8a96', Math.max(0, p.life)) }) }
  }),
  shatter: KILL((c, w, h, lt, dt, st, x, gy) => {
    if (!st.f) { st.f = 1; for (let i = 0; i < 40; i++) st.p.push({ x: x + R(-10, 10), y: gy - R(0, h * .4), vx: R(-80, 80), vy: R(-160, -20), r: R(0, TAU), vr: R(-8, 8), life: R(.8, 1.5), s: R(4, 9) }) }
    st.p.forEach(p => { p.x += p.vx * dt; p.y += p.vy * dt; p.vy += 380 * dt; p.r += p.vr * dt; if (p.y > gy) { p.y = gy; p.vy *= -.25; p.vx *= .5 } p.life -= dt;
      c.save(); c.translate(p.x, p.y); c.rotate(p.r); c.globalAlpha = Math.max(0, Math.min(1, p.life)) * .85; c.fillStyle = 'rgba(200,235,255,.7)'; c.strokeStyle = '#fff'; c.lineWidth = 1; c.beginPath(); c.moveTo(0, -p.s); c.lineTo(p.s * .8, p.s * .6); c.lineTo(-p.s * .7, p.s * .4); c.closePath(); c.fill(); c.stroke(); c.restore() });
  }),
  tornado: KILL((c, w, h, lt, dt, st, x, gy) => {
    for (let i = 0; i < 3; i++) st.p.push({ a: R(0, TAU), y: gy, life: 1.5, s: R(3, 7) });
    st.p.forEach(p => { p.life -= dt; p.y -= 70 * dt; p.a += 7 * dt; const r = 6 + (gy - p.y) * .35; const px = x + Math.cos(p.a) * r, front = Math.sin(p.a) > 0;
      sq(c, px, p.y, p.s, front ? '#d9d2d4' : '#7d7376', Math.max(0, Math.min(1, p.life)) * (lt < 1.6 ? 1 : Math.max(0, 1 - (lt - 1.6) * 2))) });
    st.p = st.p.filter(p => p.life > 0);
  }),
  sigil: KILL((c, w, h, lt, dt, st, x, gy) => {
    const a = lt < .3 ? lt / .3 : Math.max(0, 1 - (lt - 1.2) * 1.2), s = h * .55;
    c.save(); c.translate(x, gy - 2); c.scale(1, .32); c.globalAlpha = a; c.shadowColor = '#ff2a3a'; c.shadowBlur = 24; c.strokeStyle = '#ff4a57'; c.lineWidth = 4;
    c.beginPath(); c.arc(0, 0, s * .55, 0, TAU); c.stroke();
    c.rotate(lt * .8); for (let i = 0; i < 8; i++) { c.rotate(TAU / 8); c.fillStyle = '#ff4a57'; c.fillRect(s * .6, -3, 10, 6) }
    c.restore();
    c.save(); c.translate(x - s * .22, gy - 6 - s * .5 * Math.min(1, lt * 2)); c.globalAlpha = a; c.shadowColor = '#ff2a3a'; c.shadowBlur = 20; c.fillStyle = '#ff4a57';
    const u = s / 64; c.transform(1, 0, -.29, 1, 0, 0); [[14, 10, 9, 44], [25, 10, 29, 9], [25, 45, 25, 9], [29, 27.5, 21, 9]].forEach(r => c.fillRect(r[0] * u, r[1] * u, r[2] * u, r[3] * u)); c.restore(); c.shadowBlur = 0;
  }),
  flame: TRAIL((x, gy) => ({ x: x + R(-8, 8), y: gy - R(0, 4), vx: R(-10, 10), vy: R(-50, -20), life: R(.3, .7), s: R(3, 6) }),
    (c, p) => { const a = Math.min(1, p.life * 2); c.shadowColor = '#ff8a00'; c.shadowBlur = 8; sq(c, p.x, p.y, p.s * a + 1, a > .5 ? '#ffd23a' : '#ff5a00', a); c.shadowBlur = 0 }),
  ender: TRAIL((x, gy, h) => ({ x: x + R(-16, 16), y: gy - R(0, h * .45), vx: R(-20, 20), vy: R(-20, 20), life: R(.5, 1.1), s: R(2, 4) }),
    (c, p) => sq(c, p.x, p.y, p.s, Math.random() < .5 ? '#c04dff' : '#7a1fd6', Math.min(1, p.life))),
  hearts: TRAIL((x, gy, h) => Math.random() < .25 ? ({ x: x + R(-10, 10), y: gy - h * .3, vx: R(-8, 8), vy: R(-40, -25), life: 1.2, s: R(8, 12) }) : ({ life: 0 }),
    (c, p) => heartPx(c, p.x, p.y, p.s, '#ff3b4d', Math.min(1, p.life))),
  crimson: TRAIL((x, gy) => ({ x: x + R(-6, 6), y: gy - R(0, 8), vx: R(-6, 6), vy: R(-6, 2), life: R(.6, 1.2), s: R(3, 5) }),
    (c, p) => sq(c, p.x, p.y, p.s, '#e11d2e', Math.min(1, p.life))),
  notes: TRAIL((x, gy, h) => Math.random() < .2 ? ({ x: x + R(-12, 12), y: gy - h * .35, vx: R(-15, 15), vy: R(-40, -20), life: 1.1, s: R(8, 12), col: ['#55ff55', '#ffff55', '#55ffff', '#ff55ff', '#ff5555'][Math.floor(R(0, 5))] }) : ({ life: 0 }),
    (c, p) => noteGlyph(c, p.x, p.y, p.s, p.col, Math.min(1, p.life))),
  sparks: TRAIL((x, gy) => ({ x: x + R(-6, 6), y: gy - 2, vx: R(-70, 70), vy: R(-130, -40), g: 380, life: R(.3, .6), s: R(2, 3) }),
    (c, p) => { c.shadowColor = '#ffd27a'; c.shadowBlur = 6; sq(c, p.x, p.y, p.s, Math.random() < .5 ? '#fff' : '#ffcc55', Math.min(1, p.life * 2)); c.shadowBlur = 0 })
};

const live = new Set();
function mount(cv) {
  const fx = FX[cv.dataset.fx]; if (!fx) return;
  const st = {}; cv._fx = { fx, st, t: R(0, 2) };
  live.add(cv);
}
const io = new IntersectionObserver(es => es.forEach(e => { e.target._vis = e.isIntersecting }), { rootMargin: '80px' });
// Canvas sizes come from a ResizeObserver, so the draw loop never forces a layout.
const ro = new ResizeObserver(es => es.forEach(e => { const b = e.contentBoxSize && e.contentBoxSize[0]; e.target._w = b ? b.inlineSize : e.contentRect.width; e.target._h = b ? b.blockSize : e.contentRect.height }));
let last = performance.now();
const STILL = matchMedia('(prefers-reduced-motion: reduce)').matches;
function frame(now) {
  const dt = Math.min(.05, (now - last) / 1000); last = now;
  for (const cv of live) {
    if (!cv._vis || !cv.isConnected || (STILL && cv._drawn === cv._w + 'x' + cv._h)) continue;
    const d = Math.min(devicePixelRatio || 1, 2), w = cv._w, h = cv._h; if (!w || !h) continue;
    if (cv.width !== Math.round(w * d)) { cv.width = Math.round(w * d); cv.height = Math.round(h * d) }
    const c = cv.getContext('2d'); c.setTransform(d, 0, 0, d, 0, 0); c.imageSmoothingEnabled = false;
    const bg = c.createRadialGradient(w / 2, h * .55, 0, w / 2, h * .55, w * .7); bg.addColorStop(0, '#2a1216'); bg.addColorStop(1, '#0e0809');
    c.globalAlpha = 1; c.fillStyle = bg; c.fillRect(0, 0, w, h);
    if (STILL) { // reduced motion: one calm still frame, mid-effect, no movement
      const st = {}; for (let k = 0; k < 20; k++) { c.globalAlpha = 1; c.fillStyle = bg; c.fillRect(0, 0, w, h); cv._fx.fx(c, w, h, .9 + k * .03, .03, st) }
      cv._drawn = w + 'x' + h; c.globalAlpha = 1; continue }
    cv._fx.t += dt; cv._fx.fx(c, w, h, cv._fx.t, dt, cv._fx.st); c.globalAlpha = 1;
  }
  requestAnimationFrame(frame);
}
window.EvadeFX = { add(cv) { mount(cv); io.observe(cv); ro.observe(cv) }, has: id => !!FX[id], setSkin };
// Start drawing once the page has loaded so effects never slow the first paint, and pause while the tab is hidden.
const start = () => requestAnimationFrame(t => { last = t; frame(t) });
if (document.readyState === 'complete') setTimeout(start, 100); else addEventListener('load', () => setTimeout(start, 100), { once: true });
})();
