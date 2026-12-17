// Evade Store page: category tabs with a sliding pill, empty category panel, cart drawer, reveal on scroll.
(() => {
const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];
const tabs = $$('.tab'), pill = $('.tab-pill'), cats = $('#cats'), empty = $('#empty');
const NAMES = { ranks: 'Ranks', hcf: 'HCF perks', kitpvp: 'KitPvP perks', cosmetics: 'Cosmetics', gifts: 'Gift cards' };
const movePill = () => { const t = $('.tab.on'); if (!t) return; pill.style.width = t.offsetWidth + 'px'; pill.style.transform = `translateX(${t.offsetLeft}px)` };
const RM = matchMedia('(prefers-reduced-motion: reduce)').matches, EASE = 'cubic-bezier(.16,1,.3,1)';
let cur = 'all', busy = false, queued = null;
const setTabs = cat => { tabs.forEach(t => { const on = t.dataset.cat === cat; t.classList.toggle('on', on); t.setAttribute('aria-selected', on) }); movePill(); const t = $('.tab.on'), bar = $('.tabs'); bar.scrollTo({ left: t.offsetLeft - (bar.clientWidth - t.offsetWidth) / 2, behavior: 'smooth' }) };
const apply = cat => {
  $$('.cat').forEach(c => { c.classList.add('in'); c.style.transitionDelay = '' });
  $$('.cat').forEach(c => c.classList.toggle('out', cat !== 'all' && c.dataset.cat !== cat));
  cats.classList.toggle('one', cat !== 'all');
  empty.hidden = cat === 'all';
  if (cat !== 'all') $('#empty-t').textContent = NAMES[cat] + ' are on the way';
};
// FLIP: cards that leave fade out, cards that stay glide to their new place, new ones rise in.
const pick = (cat, scroll) => {
  if (cat === cur) return; if (busy) { queued = [cat, scroll]; return }
  setTabs(cat); if (scroll) scrollTo({ top: $('.sh').getBoundingClientRect().bottom + scrollY - 20, behavior: 'smooth' });
  const all = $$('.cat'), was = all.filter(c => !c.classList.contains('out')), willStay = c => cat === 'all' || c.dataset.cat === cat;
  cur = cat;
  if (RM || !cats.animate) { apply(cat); return }
  busy = true;
  const leaving = was.filter(c => !willStay(c)), first = new Map(was.map(c => [c, c.getBoundingClientRect()]));
  const h0 = cats.offsetHeight;
  const outs = leaving.map((c, i) => c.animate([{ opacity: 1, transform: 'none' }, { opacity: 0, transform: 'scale(.92) translateY(10px)', filter: 'blur(4px)' }], { duration: 220, delay: i * 25, easing: 'ease-in', fill: 'forwards' }));
  const emptyOut = !empty.hidden ? empty.animate([{ opacity: 1 }, { opacity: 0, transform: 'translateY(12px)' }], { duration: 200, fill: 'forwards' }) : null;
  Promise.all([...outs.map(a => a.finished), emptyOut && emptyOut.finished]).then(() => {
    apply(cat); outs.forEach(a => a.cancel()); emptyOut && emptyOut.cancel();
    const h1 = cats.offsetHeight; cats.animate([{ height: h0 + 'px' }, { height: h1 + 'px' }], { duration: 560, easing: EASE });
    let n = 0;
    $$('.cat').filter(c => !c.classList.contains('out')).forEach(c => {
      const a = first.get(c), b = c.getBoundingClientRect();
      if (a) c.animate([{ transform: `translate(${a.left - b.left + (a.width - b.width) / 2}px,${a.top - b.top + (a.height - b.height) / 2}px) scale(${Math.min(a.width / b.width, a.height / b.height)})`, opacity: .7 }, { transform: 'none', opacity: 1 }], { duration: 640, easing: EASE });
      else c.animate([{ opacity: 0, transform: 'translateY(28px) scale(.96)' }, { opacity: 1, transform: 'none' }], { duration: 600, delay: 40 + n++ * 60, easing: EASE, fill: 'backwards' });
    });
    if (!empty.hidden) {
      empty.animate([{ opacity: 0, transform: 'translateY(30px)', clipPath: 'inset(0 0 100% 0 round 22px)' }, { opacity: 1, transform: 'none', clipPath: 'inset(0 0 0 0 round 22px)' }], { duration: 700, delay: 120, easing: EASE, fill: 'backwards' });
      $$('.slots i').forEach((s, i) => s.animate([{ opacity: 0, transform: 'translateY(16px)' }, { opacity: 1, transform: 'none' }], { duration: 500, delay: 260 + i * 70, easing: EASE, fill: 'backwards' }));
      $$('#empty-k,#empty-t,#empty p,#empty-back').forEach((s, i) => s.animate([{ opacity: 0, transform: 'translateY(12px)' }, { opacity: 1, transform: 'none' }], { duration: 500, delay: 360 + i * 60, easing: EASE, fill: 'backwards' }));
    }
    setTimeout(() => { busy = false; if (queued) { const q = queued; queued = null; pick(...q) } }, 300);
  });
};
// tilt + glare on desktop pointers
if (matchMedia('(hover:hover) and (pointer:fine)').matches && !RM) $$('.cat').forEach(c => {
  let raf = 0;
  c.addEventListener('pointerenter', () => c.classList.add('tilt'));
  c.addEventListener('pointermove', e => { cancelAnimationFrame(raf); raf = requestAnimationFrame(() => { const r = c.getBoundingClientRect(), x = (e.clientX - r.left) / r.width, y = (e.clientY - r.top) / r.height; c.style.setProperty('--gx', x * 100 + '%'); c.style.setProperty('--gy', y * 100 + '%'); if (!busy) c.style.transform = `rotateX(${(.5 - y) * 6}deg) rotateY(${(x - .5) * 8}deg) translateY(-4px)` }) });
  c.addEventListener('pointerleave', () => { cancelAnimationFrame(raf); c.classList.remove('tilt'); c.style.transform = '' });
});
tabs.forEach(t => t.addEventListener('click', () => pick(t.dataset.cat)));
$$('.cat').forEach(c => { const go = () => { if (!cats.classList.contains('one')) pick(c.dataset.cat, true) }; c.addEventListener('click', go); c.addEventListener('keydown', e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); go() } }) });
$('#empty-back').addEventListener('click', () => pick('all', true));
addEventListener('resize', movePill); document.fonts && document.fonts.ready.then(movePill); movePill();
// cart drawer
const dr = $('#drawer'), sc = $('#scrim'); let from = null;
const open = () => { from = document.activeElement; dr.classList.add('open'); dr.setAttribute('aria-hidden', 'false'); dr.inert = false; sc.hidden = false; document.body.classList.add('lock'); setTimeout(() => $('#cart-close').focus(), 60) };
const close = () => { dr.classList.remove('open'); dr.setAttribute('aria-hidden', 'true'); dr.inert = true; sc.hidden = true; document.body.classList.remove('lock'); from && from.focus() };
$('#cart-open').addEventListener('click', open); $('#cart-close').addEventListener('click', close); sc.addEventListener('click', close);
addEventListener('keydown', e => { if (e.key === 'Escape' && dr.classList.contains('open')) close() });
// reveal as you scroll
const els = [$('.sh'), $('.tabs'), ...$$('.cat'), ...$$('.promise li')]; els.forEach((e, i) => { e.classList.add('rv'); e.style.transitionDelay = (e.classList.contains('cat') || e.tagName === 'LI' ? (i % 4) * 70 : 0) + 'ms' });
const io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add('in'); io.unobserve(e.target); setTimeout(() => e.target.style.transitionDelay = '', 1200) } }), { rootMargin: '0px 0px -8% 0px' });
els.forEach(e => io.observe(e));
// edge fades on the pill bar when it scrolls
const tb = $('.tabbar'), tbs = $('.tabs');
const fades = () => { const m = tbs.scrollWidth - tbs.clientWidth; tb.classList.toggle('fl', tbs.scrollLeft > 4); tb.classList.toggle('fr', m > 4 && tbs.scrollLeft < m - 4) };
tbs.addEventListener('scroll', fades, { passive: true }); addEventListener('resize', fades); fades();
// toast
const toast = $('#toast'); let tt = 0;
const say = m => { toast.textContent = m; toast.classList.add('show'); clearTimeout(tt); tt = setTimeout(() => toast.classList.remove('show'), 2200) };
// one-tap copy IP
const ipb = $('#ip-copy'), IP = 'play.evadenetwork.com';
ipb.addEventListener('click', async () => {
  try { await navigator.clipboard.writeText(IP) } catch { const t = document.createElement('textarea'); t.value = IP; document.body.append(t); t.select(); document.execCommand('copy'); t.remove() }
  const sp = ipb.querySelector('span'); sp.textContent = 'IP copied!'; ipb.classList.add('ok'); say('IP copied. Paste it in Multiplayer.');
  setTimeout(() => { sp.textContent = IP; ipb.classList.remove('ok') }, 1800);
});
// Minecraft name
const nb = $('#name-open'), box = $('#namebox'), inp = $('#mc-name'), KEY = 'evn-mc-name';
const showName = n => { const img = nb.querySelector('img'), ic = nb.querySelector('svg'); nb.classList.toggle('has', !!n);
  if (n) { img.src = 'https://mc-heads.net/avatar/' + encodeURIComponent(n) + '/44'; img.hidden = false; ic.style.display = 'none'; nb.querySelector('.lg').textContent = n; nb.querySelector('.sm').textContent = n; nb.setAttribute('aria-label', 'Minecraft name: ' + n + '. Change it') }
  else { img.hidden = true; ic.style.display = ''; nb.querySelector('.lg').textContent = 'Enter Minecraft name'; nb.querySelector('.sm').textContent = 'Name'; nb.removeAttribute('aria-label') } };
let saved = ''; try { saved = localStorage.getItem(KEY) || '' } catch {} showName(saved);
const openBox = () => { box.hidden = false; nb.setAttribute('aria-expanded', 'true'); inp.value = saved; setTimeout(() => inp.focus(), 30) };
const closeBox = () => { box.hidden = true; nb.setAttribute('aria-expanded', 'false') };
nb.addEventListener('click', e => { e.stopPropagation(); box.hidden ? openBox() : closeBox() });
box.addEventListener('submit', e => { e.preventDefault(); const n = inp.value.trim(); if (!/^[A-Za-z0-9_]{3,16}$/.test(n)) { inp.setCustomValidity('Use 3 to 16 letters, numbers or _'); inp.reportValidity(); return }
  saved = n; try { localStorage.setItem(KEY, n) } catch {} showName(n); closeBox(); nb.focus(); say('Saved. Purchases will go to ' + n + '.') });
inp.addEventListener('input', () => inp.setCustomValidity(''));
document.addEventListener('click', e => { if (!box.hidden && !box.contains(e.target)) closeBox() });
addEventListener('keydown', e => { if (e.key === 'Escape' && !box.hidden) { closeBox(); nb.focus() } });
})();
