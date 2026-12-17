// Store motion: intro, embers, card tilt, fly-to-cart, sliding category pill, price count-up.
(() => {
const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];
const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
const fine = matchMedia('(hover: hover) and (pointer: fine)').matches;
const ease = t => 1 - Math.pow(1 - t, 3);

// ---------- intro: E rises, name and bar ease in, then the E glides into the header logo ----------
const intro = $('#intro');
if (intro) {
  const done = () => { document.documentElement.classList.remove('st-intro'); intro.remove() };
  let seen = false; try { seen = !!sessionStorage.getItem('evs-intro'); sessionStorage.setItem('evs-intro', '1') } catch (e) {}
  if (calm || seen) done();
  else {
    const go = () => {
      const from = intro.querySelector('.in-e').getBoundingClientRect(), to = $('.brand svg').getBoundingClientRect();
      const e = intro.querySelector('.in-e');
      e.style.transform = `translate(${to.left + to.width / 2 - (from.left + from.width / 2)}px,${to.top + to.height / 2 - (from.top + from.height / 2)}px) scale(${to.width / from.width})`;
      intro.classList.add('fly'); document.documentElement.classList.remove('st-intro');
      setTimeout(() => intro.classList.add('gone'), 820); setTimeout(() => intro.remove(), 1500);
    };
    const ready = Promise.all([document.fonts.ready, new Promise(r => setTimeout(r, 1450))]);
    ready.then(() => requestAnimationFrame(go));
  }
}

// ---------- embers in the hero ----------
const cv = $('#embers');
if (cv && !calm) {
  const c = cv.getContext('2d'); let w, h, d, P = [], vis = true;
  const size = () => { d = Math.min(devicePixelRatio || 1, 2); w = cv.clientWidth; h = cv.clientHeight; cv.width = w * d; cv.height = h * d };
  size(); addEventListener('resize', size);
  new IntersectionObserver(([e]) => vis = e.isIntersecting).observe(cv);
  const spawn = y => ({ x: Math.random() * w, y: y ?? h + 10, s: 1 + Math.random() * 2.2, v: 12 + Math.random() * 26, sway: Math.random() * 6.28, a: .25 + Math.random() * .6, sq: Math.random() < .35 });
  for (let i = 0; i < 46; i++) P.push(spawn(Math.random() * h));
  let last = performance.now();
  const tick = now => {
    const dt = Math.min(.05, (now - last) / 1000); last = now;
    if (vis) {
      c.setTransform(d, 0, 0, d, 0, 0); c.clearRect(0, 0, w, h);
      for (const p of P) {
        p.y -= p.v * dt; p.sway += dt * 1.3; p.x += Math.sin(p.sway) * 8 * dt;
        if (p.y < -10) Object.assign(p, spawn());
        const fade = Math.min(1, p.y / (h * .35));
        c.globalAlpha = p.a * fade; c.fillStyle = p.sq ? '#ff6a77' : '#e11d2e';
        if (p.sq) c.fillRect(Math.round(p.x), Math.round(p.y), p.s * 1.6, p.s * 1.6);
        else { c.beginPath(); c.arc(p.x, p.y, p.s, 0, 7); c.fill() }
      }
    }
    requestAnimationFrame(tick);
  };
  requestAnimationFrame(tick);
}

// ---------- hero parallax: the backdrop and the look panel lean with the mouse ----------
if (fine && !calm) {
  const hero = $('.hero'), bg = $('.hero-bg'), look = $('#look');
  hero.addEventListener('pointermove', e => {
    const r = hero.getBoundingClientRect(), x = (e.clientX - r.left) / r.width - .5, y = (e.clientY - r.top) / r.height - .5;
    bg.style.translate = `${x * -18}px ${y * -12}px`;
    look.style.transform = `perspective(1200px) rotateY(${x * 5}deg) rotateX(${y * -4}deg)`;
  });
  hero.addEventListener('pointerleave', () => { bg.style.translate = ''; look.style.transform = '' });
}

// ---------- card tilt + glare (desktop) ----------
if (fine && !calm) {
  let cur = null;
  document.addEventListener('pointermove', e => {
    const card = e.target.closest('.card,.rank');
    if (cur && cur !== card) { cur.style.removeProperty('--rx'); cur.style.removeProperty('--ry'); cur.classList.remove('tilt'); cur = null }
    if (!card) return;
    cur = card; card.classList.add('tilt');
    const r = card.getBoundingClientRect(), x = (e.clientX - r.left) / r.width, y = (e.clientY - r.top) / r.height;
    card.style.setProperty('--rx', ((.5 - y) * 7).toFixed(2) + 'deg'); card.style.setProperty('--ry', ((x - .5) * 9).toFixed(2) + 'deg');
    card.style.setProperty('--gx', (x * 100).toFixed(1) + '%'); card.style.setProperty('--gy', (y * 100).toFixed(1) + '%');
  }, { passive: true });
}

// ---------- fly to cart ----------
document.addEventListener('click', e => {
  const b = e.target.closest('[data-add],#m-add'); if (!b || calm) return;
  const src = b.closest('.card,.rank')?.querySelector('.pi,.prev,.rn') || b.closest('.m-card')?.querySelector('.m-prev') || b;
  const r = src.getBoundingClientRect(), t = $('#cart-btn').getBoundingClientRect();
  const dot = document.createElement('div'); dot.className = 'fly-dot'; document.body.appendChild(dot);
  const sx = r.left + r.width / 2, sy = r.top + r.height / 2, tx = t.left + t.width / 2, ty = t.top + t.height / 2;
  const t0 = performance.now(), dur = 700;
  const step = now => {
    const k = Math.min(1, (now - t0) / dur), q = ease(k);
    const x = sx + (tx - sx) * q, y = sy + (ty - sy) * q - Math.sin(Math.PI * k) * 120;
    dot.style.transform = `translate(${x - 14}px,${y - 14}px) scale(${1 - k * .55})`;
    dot.style.opacity = k > .9 ? (1 - k) * 10 : 1;
    if (k < 1) requestAnimationFrame(step); else { dot.remove(); $('#cart-btn').classList.add('hit'); setTimeout(() => $('#cart-btn').classList.remove('hit'), 500) }
  };
  requestAnimationFrame(step);
}, true);

// ---------- sliding pill behind the active category ----------
const cats = $('#cats');
const pill = () => {
  const inner = cats.querySelector('.cats-in'); if (!inner) return;
  let p = inner.querySelector('.cat-pill'); if (!p) { p = document.createElement('span'); p.className = 'cat-pill'; inner.prepend(p) }
  const on = inner.querySelector('button.on'); if (!on) return;
  p.style.width = on.offsetWidth + 'px'; p.style.transform = `translateX(${on.offsetLeft}px)`;
  const want = on.offsetLeft - inner.clientWidth / 2 + on.offsetWidth / 2; inner.scrollTo({ left: want, behavior: 'smooth' });
};
new MutationObserver(pill).observe(cats, { subtree: true, attributes: true, attributeFilter: ['class'], childList: true });
addEventListener('resize', pill); document.fonts.ready.then(pill); setTimeout(pill, 50);

// ---------- total counts up ----------
const tot = $('#total'); let shown = 0, mine = '', run = 0;
new MutationObserver(() => {
  if (tot.textContent === mine) return;
  const want = parseFloat(tot.textContent.replace(/[^0-9.]/g, '')) || 0, from = shown, t0 = performance.now(), id = ++run; shown = want;
  const step = now => { if (id !== run) return; const k = Math.min(1, (now - t0) / 450); mine = tot.textContent = '$' + (from + (want - from) * ease(k)).toFixed(2); if (k < 1) requestAnimationFrame(step) };
  if (from === want) { mine = tot.textContent; return } requestAnimationFrame(step);
}).observe(tot, { childList: true, characterData: true, subtree: true });

// ---------- card opens into the item window ----------
let fromRect = null;
document.addEventListener('click', e => { const c = e.target.closest('.card,.rank'); if (c && !e.target.closest('button')) fromRect = (c.querySelector('.prev') || c).getBoundingClientRect() }, true);
const modal = $('#modal');
new MutationObserver(() => {
  if (modal.hidden || !fromRect || calm) { fromRect = null; return }
  const card = modal.querySelector('.m-card'), to = card.getBoundingClientRect(), f = fromRect; fromRect = null;
  card.style.animation = 'none';
  card.animate([
    { transformOrigin: 'top left', transform: `translate(${f.left - to.left}px,${f.top - to.top}px) scale(${f.width / to.width},${f.height / to.height})`, borderRadius: '30px', opacity: .6 },
    { transformOrigin: 'top left', transform: 'none', borderRadius: getComputedStyle(card).borderRadius, opacity: 1 }
  ], { duration: 520, easing: 'cubic-bezier(.16,1,.3,1)' });
  modal.animate([{ backgroundColor: 'rgba(0,0,0,0)' }, { backgroundColor: 'rgba(0,0,0,.6)' }], { duration: 400 });
}).observe(modal, { attributes: true, attributeFilter: ['hidden'] });

// ---------- phone checkout bar ----------
const bar = document.createElement('button'); bar.type = 'button'; bar.className = 'cbar';
bar.innerHTML = '<span class="cb-n"></span><b class="cb-t"></b><span class="cb-go">View cart</span>';
document.body.appendChild(bar); bar.onclick = () => $('#cart-btn').click();
const upBar = () => {
  const n = +$('#cart-count').textContent || 0, drawer = $('#drawer').classList.contains('open');
  bar.querySelector('.cb-n').textContent = n + (n === 1 ? ' item' : ' items');
  bar.querySelector('.cb-t').textContent = $('#total').textContent;
  bar.classList.toggle('show', n > 0 && !drawer && scrollY > 300);
};
new MutationObserver(upBar).observe($('#cart-count'), { childList: true, characterData: true, subtree: true });
new MutationObserver(upBar).observe($('#drawer'), { attributes: true, attributeFilter: ['class'] });
addEventListener('scroll', upBar, { passive: true }); upBar();
})();
