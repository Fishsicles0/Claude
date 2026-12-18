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

  const start = () => { cursorOn(); parallaxOn() };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
