/* Evade Store, spatial layer: cursor spotlight, border light, scroll parallax.
   Plain JS, no libraries. Everything here is decoration: the store works the same without it.
   Reduced motion turns off the follower and the parallax. Touch screens get parallax only. */
(() => {
  const RM = matchMedia('(prefers-reduced-motion: reduce)');
  const FINE = matchMedia('(hover:hover) and (pointer:fine)');
  const root = document.documentElement;
  // Panels whose border lights up as the cursor comes near. Matches the glass list in spatial.css.
  const GLASS = '.cat,.item,.cview,.follow-in,.promise li,.qa,.tabs,.console,.lead-glass,.nav-store,.ipb';

  /* ---------- cursor spotlight + border light (desktop pointers only) ---------- */
  let mx = -9999, my = -9999, raf = 0;
  const cur = document.createElement('div');
  cur.className = 'cur'; cur.setAttribute('aria-hidden', 'true');
  cur.innerHTML = '<i class="cur-glow"></i><i class="cur-ring"></i>';
  // spring state for the glow (slow, soft) and the ring (quick, snappy)
  const g = { x: 0, y: 0, vx: 0, vy: 0 }, r = { x: 0, y: 0, vx: 0, vy: 0, s: 1, vs: 0 };
  let ringTarget = 1, last = 0, seen = false;
  const spring = (o, tx, ty, k, d, dt) => { o.vx += ((tx - o.x) * k - o.vx * d) * dt; o.x += o.vx * dt; o.vy += ((ty - o.y) * k - o.vy * d) * dt; o.y += o.vy * dt };

  function light() {
    // Each panel near the pointer gets the pointer's position in its own box; the CSS ring reads it.
    document.querySelectorAll(GLASS).forEach(el => {
      const b = el.getBoundingClientRect();
      const near = mx > b.left - 160 && mx < b.right + 160 && my > b.top - 160 && my < b.bottom + 160;
      if (near) { el.style.setProperty('--lx', (mx - b.left).toFixed(0) + 'px'); el.style.setProperty('--ly', (my - b.top).toFixed(0) + 'px'); el.classList.add('lit') }
      else if (el.classList.contains('lit')) el.classList.remove('lit');
    });
  }
  function frame(t) {
    const dt = Math.min((t - last) / 1000 || .016, .032); last = t;
    spring(g, mx, my, 60, 13, dt);
    spring(r, mx, my, 520, 34, dt);
    r.vs += ((ringTarget - r.s) * 300 - r.vs * 20) * dt; r.s += r.vs * dt;
    cur.style.setProperty('--gx', g.x.toFixed(1) + 'px'); cur.style.setProperty('--gy', g.y.toFixed(1) + 'px');
    cur.style.setProperty('--rx', r.x.toFixed(1) + 'px'); cur.style.setProperty('--ry', r.y.toFixed(1) + 'px'); cur.style.setProperty('--rs', r.s.toFixed(3));
    light();
    const busy = Math.abs(g.vx) + Math.abs(g.vy) + Math.abs(r.vx) + Math.abs(r.vy) + Math.abs(r.vs) + Math.abs(mx - g.x) + Math.abs(my - g.y) > .05;
    raf = busy ? requestAnimationFrame(frame) : 0;
  }
  const kick = () => { if (!raf) { last = performance.now(); raf = requestAnimationFrame(frame) } };

  function cursorOn() {
    if (!FINE.matches) return;
    document.body.appendChild(cur);
    addEventListener('pointermove', e => {
      if (e.pointerType !== 'mouse' && e.pointerType !== 'pen') return;
      if (!seen && !e.clientX && !e.clientY) return;
      mx = e.clientX; my = e.clientY;
      if (!seen) { seen = true; g.x = r.x = mx; g.y = r.y = my; cur.classList.add('on') }
      ringTarget = e.target.closest && e.target.closest('a,button,summary,input,label,[role=tab]') ? 1.9 : 1;
      if (RM.matches) { cur.style.setProperty('--gx', mx + 'px'); cur.style.setProperty('--gy', my + 'px'); cur.style.setProperty('--rx', mx + 'px'); cur.style.setProperty('--ry', my + 'px'); light(); return }
      kick();
    }, { passive: true });
    document.addEventListener('pointerleave', () => cur.classList.remove('on'));
    document.addEventListener('pointerenter', () => seen && cur.classList.add('on'));
    addEventListener('pointerdown', () => { ringTarget = .7; kick() }, { passive: true });
    addEventListener('pointerup', () => { ringTarget = 1.9; kick() }, { passive: true });
    addEventListener('scroll', () => { if (seen) { light() } }, { passive: true });
  }

  /* ---------- scroll parallax: foreground text moves faster than the backdrop ---------- */
  // data-px="0.2" on an element: moves by 0.2 x its distance from the middle of the screen.
  // data-px-mode="page": moves by factor x scroll (positive = slower than the page, negative = faster).
  // Otherwise: positive = faster than the page (foreground), negative = slower (background).
  let pxEls = [], pxRaf = 0;
  function measure() {
    // cards float at slightly different depths so the grid never reads as one flat sheet
    document.querySelectorAll('.cat,.item').forEach((c, i) => { if (!c.dataset.px) c.dataset.px = ['0.03', '0.06', '0.045'][i % 3] });
    pxEls = [...document.querySelectorAll('[data-px]')].map(el => ({ el, f: parseFloat(el.dataset.px) || 0, fixed: el.dataset.pxMode === 'page' })) }
  function parallax() {
    pxRaf = 0;
    const vh = innerHeight, sy = scrollY;
    for (const p of pxEls) {
      let d;
      if (p.fixed) d = sy * p.f;
      else {
        const b = p.el.getBoundingClientRect(); const ty = parseFloat(p.el.style.getPropertyValue('--py')) || 0;
        const mid = b.top - ty + b.height / 2;
        if (mid < -vh || mid > vh * 2) continue;
        d = Math.max(-20, Math.min(20, (mid - vh / 2) * p.f));
      }
      p.el.style.setProperty('--py', d.toFixed(1) + 'px');
    }
  }
  function parallaxOn() {
    if (RM.matches) return;
    root.classList.add('px-on');
    measure(); parallax();
    addEventListener('scroll', () => { if (!pxRaf) pxRaf = requestAnimationFrame(parallax) }, { passive: true });
    addEventListener('resize', () => { measure(); parallax() }, { passive: true });
    // cards are re-rendered when tabs change
    const panel = document.getElementById('panel');
    if (panel) new MutationObserver(() => { measure(); parallax() }).observe(panel, { childList: true });
  }

  /* ---------- iridescent mesh: paint a 96x60 canvas, CSS stretches it smoothly over the screen ---------- */
  function meshOn() {
    const cv = document.querySelector('canvas.mesh'); if (!cv || !cv.getContext) return;
    const x = cv.getContext('2d'), W = cv.width, H = cv.height;
    // color fields: [r,g,b, alpha, size, speed x, speed y, phase]
    const F = [[225, 29, 46, .85, .75, .07, .05, 0], [176, 36, 160, .6, .7, .05, .08, 2], [88, 56, 214, .55, .8, .06, .04, 4], [22, 170, 170, .28, .5, .04, .07, 1], [255, 90, 110, .35, .45, .09, .06, 3]];
    let last = 0, t0 = performance.now();
    const paint = t => {
      const s = (t - t0) / 1000;
      x.globalCompositeOperation = 'source-over'; x.fillStyle = '#050407'; x.fillRect(0, 0, W, H);
      x.globalCompositeOperation = 'lighter';
      for (const [r, g, b, a, z, sx, sy, ph] of F) {
        const cx = W * (.5 + .42 * Math.sin(s * sx + ph)), cy = H * (.5 + .45 * Math.cos(s * sy + ph * 1.3)), rad = W * z;
        const gr = x.createRadialGradient(cx, cy, 0, cx, cy, rad);
        gr.addColorStop(0, `rgba(${r},${g},${b},${a * .55})`); gr.addColorStop(.5, `rgba(${r},${g},${b},${a * .18})`); gr.addColorStop(1, `rgba(${r},${g},${b},0)`);
        x.fillStyle = gr; x.fillRect(0, 0, W, H);
      }
      // a slow rotating sheen: the "oil on glass" shift
      if (x.createConicGradient) {
        const cg = x.createConicGradient(s * .05, W / 2, H / 2);
        ['#e11d2e', '#b0249f', '#5a3bd6', '#1aa7a7', '#e8c66a', '#e11d2e'].forEach((c, i, a) => cg.addColorStop(i / (a.length - 1), c));
        x.globalAlpha = .06; x.fillStyle = cg; x.fillRect(0, 0, W, H); x.globalAlpha = 1;
      }
      // keep the top-left and the middle of the page dark enough for white text
      x.globalCompositeOperation = 'source-over';
      const v = x.createRadialGradient(W / 2, H * .45, 0, W / 2, H * .45, W * .7);
      v.addColorStop(0, 'rgba(5,4,7,.25)'); v.addColorStop(1, 'rgba(5,4,7,0)'); x.fillStyle = v; x.fillRect(0, 0, W, H);
    };
    paint(t0 + 20000);
    if (RM.matches) return;
    // ~15 redraws a second is plenty for a drift this slow. It holds still while the page scrolls,
    // so frosted panels over it never have to re-blur mid-scroll; the drift resumes a moment later.
    let quietAt = 0, held = 0;
    addEventListener('scroll', () => { quietAt = performance.now() + 180 }, { passive: true });
    const loop = t => {
      if (t < quietAt) held += t - (last || t); else if (t - last > 66) paint(t + 20000 - held);
      if (t >= quietAt && t - last > 66) last = t; else if (t < quietAt) last = t;
      requestAnimationFrame(loop);
    };
    requestAnimationFrame(loop);
  }

  function scrim() {
    const el = document.createElement('div'); el.className = 'top-scrim'; el.setAttribute('aria-hidden', 'true'); document.body.appendChild(el);
    const on = () => root.classList.toggle('scrolled', scrollY > 60); on();
    addEventListener('scroll', on, { passive: true });
  }

  const start = () => { meshOn(); scrim(); cursorOn(); parallaxOn() };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
