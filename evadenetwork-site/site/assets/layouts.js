// Page structures for designs 11, 17, 21, 23 and 25. Each one rearranges the same store
// into a different layout. They re-run after the store re-renders (for example after a name change).
(() => {
const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];
const D = window.EVADE_STORE, d = +document.documentElement.dataset.d || 0;
const LAYOUT = { 11: 'side', 17: 'mag', 21: 'menu', 23: 'show', 25: 'bento', 26: 'final' }[d];
if (!LAYOUT) return;
document.documentElement.dataset.l = LAYOUT;
const esc = s => String(s).replace(/[&<>"']/g, m => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[m]));
const money = c => '$' + (c / 100).toFixed(2);
const items = Object.fromEntries([...D.items.map(i => [i.id, i]), ...D.ranks.map(r => ['rank:' + r.id, { ...r, cat: 'ranks' }])]);
const count = id => id === 'ranks' ? D.ranks.length : D.items.filter(i => i.cat === id).length;
const go = id => { const b = $(`#cats [data-cat="${id}"]`); if (b) b.click() };

// ---------- 17 Magazine: numbered chapters ----------
function mag() {
  $$('#shop .sec').forEach((s, n) => { const h = s.querySelector('.sec-h,.mode-h'); if (h && !h.querySelector('.chap')) h.insertAdjacentHTML('afterbegin', `<span class="chap">Chapter ${String(n + 1).padStart(2, '0')}</span>`) });
}

// ---------- 21 Ender: game main menu + swipe rows ----------
function rowNav(scope) {
  $$(scope).forEach(s => { const g = s.querySelector('.grid,.ranks'); if (g && !s.querySelector('.row-nav')) {
    s.querySelector('.sec-h,.mode-h').insertAdjacentHTML('beforeend', '<div class="row-nav"><button type="button" data-dir="-1" aria-label="Scroll left">&lsaquo;</button><button type="button" data-dir="1" aria-label="Scroll right">&rsaquo;</button></div>');
    s.querySelector('.row-nav').addEventListener('click', e => { const b = e.target.closest('[data-dir]'); if (b) g.scrollBy({ left: +b.dataset.dir * g.clientWidth * .8, behavior: 'smooth' }) });
  } });
}
function menu() {
  if (!$('.menu-list')) {
    const list = document.createElement('nav'); list.className = 'menu-list'; list.setAttribute('aria-label', 'Store menu');
    list.innerHTML = D.categories.map((c, n) => `<button type="button" data-go="${c.id}" style="--n:${n}"><b>${esc(c.name)}</b><span>${count(c.id)} items</span><i>&rsaquo;</i></button>`).join('');
    $('.hero-copy').appendChild(list);
    list.addEventListener('click', e => { const b = e.target.closest('[data-go]'); if (b) { go(b.dataset.go); setTimeout(() => document.getElementById('sec-' + b.dataset.go)?.scrollIntoView({ behavior: 'smooth' }), 30) } });
  }
  $$('#shop .sec').forEach(s => { const g = s.querySelector('.grid,.ranks'); if (g && !s.querySelector('.row-nav')) {
    s.querySelector('.sec-h,.mode-h').insertAdjacentHTML('beforeend', '<div class="row-nav"><button type="button" data-dir="-1" aria-label="Scroll left">&lsaquo;</button><button type="button" data-dir="1" aria-label="Scroll right">&rsaquo;</button></div>');
    s.querySelector('.row-nav').addEventListener('click', e => { const b = e.target.closest('[data-dir]'); if (b) g.scrollBy({ left: +b.dataset.dir * g.clientWidth * .8, behavior: 'smooth' }) });
  } });
}

// ---------- 23 Gold Rush: showroom spotlight per section ----------
function spotFor(sec, id) {
  const i = items[id]; if (!i) return;
  let sp = sec.querySelector('.spot');
  if (!sp) { sp = document.createElement('div'); sp.className = 'spot'; sec.querySelector('.grid').before(sp) }
  const card = sec.querySelector(`.card[data-id="${CSS.escape(id)}"]`);
  sp.innerHTML = `<div class="sp-prev">${card ? card.querySelector('.prev').innerHTML : ''}</div>
    <div class="sp-info"><p class="sp-cat">${esc((D.categories.find(c => c.id === i.cat) || {}).name || '')}</p><h3>${esc(i.name)}</h3>
    <p class="sp-desc">${esc(i.desc || (i.fair ? i.fair : 'A permanent cosmetic for your account.'))}</p>
    ${i.fair ? `<p class="sp-fair">Fair perk: ${esc(i.fair)}</p>` : ''}
    <div class="sp-buy"><b>${i.was ? `<s>${money(i.was)}</s> ` : ''}${money(i.price)}</b><button type="button" class="add" data-add="${esc(id)}">Add to cart</button><button type="button" class="try" data-try="${esc(id)}">Try on</button></div></div>`;
  sp.querySelectorAll('canvas.fx').forEach(cv => { cv._fx = null; window.EvadeFX && EvadeFX.add(cv) });
  sec.querySelectorAll('.card').forEach(c => c.classList.toggle('sel', c.dataset.id === id));
  sp.animate([{ opacity: 0, transform: 'translateY(10px)' }, { opacity: 1, transform: 'none' }], { duration: 450, easing: 'cubic-bezier(.16,1,.3,1)' });
}
function show(scope = '#shop .sec') {
  $$(scope).forEach(s => { if (s.querySelector('.grid') && !s.querySelector('.spot')) { const first = s.querySelector('.card'); if (first) spotFor(s, first.dataset.id) } });
}
if (LAYOUT === 'show' || LAYOUT === 'final') document.addEventListener('click', e => {
  const c = e.target.closest(LAYOUT === 'final' ? '.ly-show .grid .card' : '.grid .card'); if (!c || e.target.closest('button')) return;
  e.stopPropagation(); spotFor(c.closest('.sec'), c.dataset.id);
}, true);

// ---------- 25 Aurora: bento hero tiles ----------
function bento() {
  if ($('.bento-tiles')) return;
  const t = document.createElement('div'); t.className = 'bento-tiles';
  const feat = items['kill-sigil'], perks = D.items.filter(i => i.fair).length;
  t.innerHTML = `<button type="button" class="bt bt-rank" data-go="ranks"><span>Lifetime ranks</span><b>${D.ranks.length ? 'From ' + money(Math.min(...D.ranks.map(r => r.price))) : 'Coming soon'}</b></button>
    <button type="button" class="bt bt-perk" data-go="hcf"><span>Fair perks</span><b>${perks ? perks + ' for HCF and KitPvP' : 'For HCF and KitPvP'}</b></button>
    ${feat ? `<button type="button" class="bt bt-feat" data-go="kill"><canvas class="fx" data-fx="${feat.fx}"></canvas><span>Featured</span><b>${esc(feat.name)}</b></button>` : `<button type="button" class="bt bt-feat bt-nofx" data-go="kill"><span>Cosmetics</span><b>Kill effects, trails, tags</b></button>`}
    <button type="button" class="bt bt-gift" data-go="gift"><span>Gift cards</span><b>Send one to a friend</b></button>`;
  $('.hero-in').appendChild(t); t.querySelectorAll('canvas.fx').forEach(cv => EvadeFX.add(cv));
  t.addEventListener('click', e => { const b = e.target.closest('[data-go]'); if (b) { go(b.dataset.go); setTimeout(() => document.getElementById('sec-' + b.dataset.go)?.scrollIntoView({ behavior: 'smooth' }), 30) } });
}

// ---------- 26 Final: everything combined ----------
const KIND = { ranks: 'ly-pillar', hcf: 'ly-show', kitpvp: 'ly-show', kill: 'ly-bento', trail: 'ly-bento', color: 'ly-row', tag: 'ly-row', join: 'ly-row', bundle: 'ly-row', gift: 'ly-bento' };
function final() {
  $$('#shop .sec').forEach(s => s.classList.add(KIND[s.dataset.sec] || 'ly-bento'));
  mag(); bento(); show('#shop .sec.ly-show'); rowNav('#shop .sec.ly-row');
}
const RUN = { mag, menu, show, bento, final, side() {} }[LAYOUT];
const run = () => RUN();
run(); new MutationObserver(run).observe($('#shop'), { childList: true });
})();
