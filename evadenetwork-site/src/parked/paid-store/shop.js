// Evade Network store page. Everything here is rendered from window.EVADE_CATALOG (assets/catalog.js):
// category tabs, category cards, live item previews, the cart and the checkout hand-off (assets/checkout.js).
(() => {
'use strict';
const C = window.EVADE_CATALOG;
if (!C) return;
const $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)];
const RM = matchMedia('(prefers-reduced-motion: reduce)');
const NAME_RE = /^[A-Za-z0-9_]{3,16}$/;
const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = c => new Intl.NumberFormat('en-US', { style: 'currency', currency: C.currency || 'USD' }).format(c / 100);
const ls = {
  get(k) { try { return localStorage.getItem(k) } catch { return null } },
  set(k, v) { try { v == null ? localStorage.removeItem(k) : localStorage.setItem(k, v) } catch {} }
};
const CATS = C.categories, ITEMS = C.items, byId = Object.fromEntries(ITEMS.map(i => [i.id, i]));
const catName = id => (CATS.find(c => c.id === id) || {}).name || id;
// An item can only be bought when it is on sale AND has a real price. Everything else is a preview.
const buyable = it => !!it && it.status === 'on_sale' && Number.isInteger(it.price) && it.price > 0;
const label = it => it.name === '???' ? (it.tier ? `Tier ${it.tier} rank` : '???') : it.name;
const ICON = {
  arrow: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12h14M13 6l6 6-6 6"/></svg>',
  back: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M19 12H5M11 6l-6 6 6 6"/></svg>',
  x: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6 6 18"/></svg>',
  film: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="M3 9h18M3 15h18M8 5v4M16 5v4M8 15v4M16 15v4"/></svg>',
  gift: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 12v9H4v-9M2 7h20v5H2zM12 22V7M12 7H7.5a2.5 2.5 0 1 1 0-5C11 2 12 7 12 7zM12 7h4.5a2.5 2.5 0 1 0 0-5C13 2 12 7 12 7z"/></svg>',
  user: '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="8" r="4"/><path d="M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6"/></svg>'
};
const COLOR_NAMES = { '#FF5555': 'Red', '#FFAA00': 'Gold', '#FFFF55': 'Yellow', '#55FF55': 'Green', '#55FFFF': 'Aqua', '#FF55FF': 'Pink', '#5555FF': 'Blue', '#FFFFFF': 'White' };

/* ---------- toast (top center, under the top bar, never over headings) ---------- */
const toastEl = $('#toast'); let toastT = 0;
const say = m => { toastEl.textContent = m; toastEl.classList.add('show'); clearTimeout(toastT); toastT = setTimeout(() => toastEl.classList.remove('show'), 2600) };

/* ---------- Minecraft name ---------- */
let me = ls.get('evn-mc-name'); if (me && !NAME_RE.test(me)) me = null;
const who = () => me || 'Steve';
const headURL = (n, s = 44) => 'https://mc-heads.net/avatar/' + encodeURIComponent(n) + '/' + s;
const nb = $('#name-open');
// Name box and cart stay hidden (body.store-closed) until something can really be bought.
if ((window.EVADE_CATALOG || { items: [] }).items.some(buyable)) document.body.classList.remove('store-closed');
const paintName = () => {
  const img = $('img', nb), ic = $('svg', nb);
  nb.classList.toggle('has', !!me);
  $('.lg', nb).textContent = me || 'Enter Minecraft name'; $('.sm', nb).textContent = me || 'Name';
  if (me) { img.src = headURL(me); img.hidden = false; ic.style.display = 'none'; nb.setAttribute('aria-label', `Minecraft name: ${me}. Change it`) }
  else { img.hidden = true; img.removeAttribute('src'); ic.style.display = ''; nb.removeAttribute('aria-label') }
};

/* ---------- live previews: Minecraft chat lines ---------- */
const fmt = (t, name) => t.replace(/\{name\}/g, name).replace(/\{victim\}/g, 'Opponent');
// segs: [[text, color, bold]]; the aria-label carries the same text for screen readers.
const chat = (lines, note) => {
  const txt = lines.map(l => l.map(s => s[0]).join('')).join('. ');
  return `<div class="mc" role="img" aria-label="${esc('Chat preview: ' + txt)}">${lines.map(l => `<p>${l.map(([t, c, b]) => `<span style="color:${c || '#fff'}"${b ? ' class="b"' : ''}>${esc(t)}</span>`).join('')}</p>`).join('')}</div>${note ? `<p class="mc-note">${note}</p>` : ''}`;
};
const swatches = (it, colors) => `<div class="sw" role="group" aria-label="Try a color">${colors.map((c, i) => `<button type="button" class="swb" style="--c:${c}" data-sw="${it.id}" data-c="${c}" aria-pressed="${i === 0}"><span class="vh">${COLOR_NAMES[c] || c}</span></button>`).join('')}</div>`;
const preview = (it, color) => {
  const p = it.preview || {}, n = who();
  switch (it.type) {
    case 'rank': return chat([[[`[${p.tag}] `, p.tagColor, p.bold], [n, p.color, p.bold], [': gg, good fight', '#FFFFFF']], [[n, p.color], [' joined the Hub', '#AAAAAA']]]);
    case 'chatcolor': { const c = color || p.colors[0]; return chat([[[n, '#FFFFFF'], [': ', '#AAAAAA'], ['anyone up for a 2v2?', c]]]) + swatches(it, p.colors) }
    case 'tag': return chat([[[`[${p.tag}] `, p.tagColor], [n, '#FFFFFF'], [': who wants to duel?', '#FFFFFF']]]);
    case 'joinmsg': return chat([[[fmt(p.text, n), p.color]]]);
    case 'factioncolor': { const c = color || p.colors[0]; return chat([[['[', '#AAAAAA'], [p.faction, c], ['] ', '#AAAAAA'], [n, '#FFFFFF'], [': rally at spawn', '#FFFFFF']]]) + swatches(it, p.colors) }
    case 'deathmsg': case 'broadcast': case 'duelmsg': return chat([[[fmt(p.text, n), p.color]]]);
    case 'killeffect': case 'trail':
      if (p.media) return `<video class="it-vid" src="${esc(p.media)}"${p.poster ? ` poster="${esc(p.poster)}"` : ''} muted loop playsinline preload="none" ${RM.matches ? 'controls' : 'autoplay'} aria-label="${esc(label(it))} in game"></video>`;
      return `<div class="nomedia">${ICON.film}<b>Footage on the way</b><span>We'll show the real effect here before launch.</span></div>`;
    case 'giftcard': return `<div class="gc" role="img" aria-label="Gift card preview"><span class="gc-e" aria-hidden="true">E</span><b>Evade gift card</b><span class="gc-to">To: your friend's Minecraft name</span><span class="gc-amt">Amount: ???</span></div>`;
    default: return '';
  }
};

/* ---------- category bar (real tabs: roving focus, arrow keys, one tabpanel) ---------- */
const tabs = $('#tabs'), panel = $('#panel'), bar = $('#catbar');
const TABS = [{ id: 'all', name: 'All' }, ...CATS];
// The bar and the All cards arrive pre-rendered from src/build.py; render again only if the catalogue changed since.
const tabsHTML = TABS.map((t, i) => `<button type="button" role="tab" class="tab" id="tab-${t.id}" data-cat="${t.id}" aria-controls="panel" aria-selected="${i === 0}" tabindex="${i === 0 ? 0 : -1}">${esc(t.name)}</button>`).join('') + '<span class="tab-pill" aria-hidden="true"></span>';
if (tabs.innerHTML !== tabsHTML) tabs.innerHTML = tabsHTML;
const pill = $('.tab-pill', tabs);
const movePill = () => { const t = $('.tab[aria-selected="true"]', tabs); if (t) { pill.style.width = t.offsetWidth + 'px'; pill.style.height = t.offsetHeight + 'px'; pill.style.transform = `translate(${t.offsetLeft}px,${t.offsetTop}px)` } };
const fades = () => { const m = tabs.scrollWidth - tabs.clientWidth; bar.classList.toggle('fl', tabs.scrollLeft > 4); bar.classList.toggle('fr', m > 4 && tabs.scrollLeft < m - 4) };
tabs.addEventListener('scroll', fades, { passive: true });

/* ---------- panel: overview cards or one category's items ---------- */
const soonText = c => { const n = ITEMS.filter(i => i.cat === c.id && buyable(i)).length; return n ? `${n} on sale` : 'Opening soon' };
const cardHTML = (c, i) => `<article class="cat c-${c.id}${c.wide ? ' wide' : ''}"${c.artFit ? ` data-fit="${c.artFit}"` : ''} style="--art:url(${c.art})">
  <div class="c-art" aria-hidden="true"></div><span class="glare" aria-hidden="true"></span>
  <span class="c-n" aria-hidden="true">${String(i + 1).padStart(2, '0')}</span><span class="c-soon">${soonText(c)}</span>
  <div class="c-tx"><p class="c-k">${esc(c.kicker)}</p><h3 id="ch-${c.id}">${esc(c.name)}</h3><p>${esc(c.blurb)}</p></div>
  <button type="button" class="c-go" data-go="${c.id}"><span>${esc(c.cta)}</span>${ICON.arrow}</button></article>`;
const itemFoot = it => {
  if (!buyable(it)) return `<p class="it-st"><span class="dotp" aria-hidden="true"></span>Preview: not on sale yet</p>`;
  const inCart = !it.needsRecipient && cart.some(l => l.id === it.id && !l.gift);
  return `<p class="it-price">${money(it.price)}</p>` + (inCart ? `<button type="button" class="btn alt sm" data-open-cart>In your cart</button>` : `<button type="button" class="btn sm" data-add="${it.id}">${it.needsRecipient ? 'Add gift card' : 'Add to cart'}</button>`);
};
const itemHTML = it => `<article class="item" id="item-${it.id}" aria-labelledby="ih-${it.id}">
  <div class="it-prev" data-prev="${it.id}">${preview(it)}</div>
  <div class="it-tx">
    <p class="it-k">${it.tier ? `Tier ${it.tier} · ` : ''}${it.lifetime ? 'Lifetime' : 'Store credit'}</p>
    <h4 id="ih-${it.id}">${esc(label(it))}${it.draft ? ' <span class="draft" title="Placeholder until the store opens">Draft</span>' : ''}</h4>
    <ul class="it-perks">${(it.perks || []).map(p => `<li>${esc(p)}</li>`).join('')}</ul>
  </div>
  <div class="it-f">${itemFoot(it)}</div></article>`;
const catHTML = c => {
  const items = ITEMS.filter(i => i.cat === c.id);
  return `<div class="cview c-${c.id}"${c.artFit ? ` data-fit="${c.artFit}"` : ''} style="--art:url(${c.art})">
    <div class="cv-h"><div class="cv-art" aria-hidden="true"></div>
      <div class="cv-tx"><p class="c-k">${esc(c.kicker)}</p><h3 id="cv-${c.id}" tabindex="-1">${esc(c.name)}</h3><p>${esc(c.blurb)}</p>
      ${me ? '' : `<p class="cv-hint">${ICON.user}<span>Previews use the name “Steve”. <button type="button" class="linkb" data-name>Add your Minecraft name</button> to see yours.</span></p>`}</div></div>
    <div class="items">${items.map(itemHTML).join('')}</div>
    <button type="button" class="btn alt sm" data-cat-go="all">${ICON.back}<span>All categories</span></button></div>`;
};
let cur = null;
const render = () => {
  const h = cur === 'all' ? `<div class="cats">${CATS.map(cardHTML).join('')}</div>` : catHTML(CATS.find(c => c.id === cur));
  const old = panel.querySelector('.cats, .cview'); if (!old || old.outerHTML !== h) { panel.innerHTML = h }
  panel.setAttribute('aria-labelledby', 'tab-' + cur);
  lazyArt(); tilt();
};
const barBottom = () => bar.getBoundingClientRect().bottom;
const select = (id, { focusTab = false, reveal = false, focusHead = false, push = true } = {}) => {
  if (!TABS.some(t => t.id === id)) id = 'all';
  const changed = id !== cur; cur = id;
  $$('.tab', tabs).forEach(t => { const on = t.dataset.cat === id; t.setAttribute('aria-selected', on); t.tabIndex = on ? 0 : -1 });
  const t = $('#tab-' + id); if (focusTab) t.focus();
  movePill(); tabs.scrollTo({ left: t.offsetLeft - (tabs.clientWidth - t.offsetWidth) / 2, behavior: RM.matches ? 'auto' : 'smooth' });
  if (changed) {
    render();
    if (!RM.matches) $$('.cat, .cv-h, .item', panel).forEach((el, i) => el.animate([{ opacity: 0, transform: 'translateY(16px)' }, { opacity: 1, transform: 'none' }], { duration: 450, delay: Math.min(i, 6) * 45, easing: 'cubic-bezier(.16,1,.3,1)', fill: 'backwards' }));
  }
  if (push) history.replaceState(null, '', id === 'all' ? location.pathname + location.search : '#' + id);
  // Keep the top of the new content just under the sticky bar.
  if (reveal || panel.getBoundingClientRect().top < barBottom()) panel.scrollIntoView({ behavior: RM.matches ? 'auto' : 'smooth', block: 'start' });
  if (focusHead && id !== 'all') $('#cv-' + id).focus({ preventScroll: true });
};
tabs.addEventListener('click', e => { const t = e.target.closest('.tab'); if (t) select(t.dataset.cat) });
tabs.addEventListener('keydown', e => {
  const list = $$('.tab', tabs), i = list.indexOf(document.activeElement); if (i < 0) return;
  const k = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: list.length - 1 }[e.key];
  if (k === undefined) return; e.preventDefault(); select(list[(k + list.length) % list.length].dataset.cat, { focusTab: true });
});
panel.addEventListener('click', e => {
  const go = e.target.closest('[data-go]'); if (go) return select(go.dataset.go, { reveal: true, focusHead: true });
  const back = e.target.closest('[data-cat-go]'); if (back) { select('all', { reveal: true }); $('#tab-all').focus({ preventScroll: true }); return }
  const sw = e.target.closest('[data-sw]'); if (sw) {
    const it = byId[sw.dataset.sw], box = $(`[data-prev="${it.id}"]`, panel);
    box.innerHTML = preview(it, sw.dataset.c); $$('.swb', box).forEach(b => b.setAttribute('aria-pressed', b.dataset.c === sw.dataset.c)); $(`.swb[data-c="${sw.dataset.c}"]`, box).focus(); return;
  }
  const add = e.target.closest('[data-add]'); if (add) return addToCart(add.dataset.add);
  if (e.target.closest('[data-open-cart]')) return openCart();
  if (e.target.closest('[data-name]')) openName();
});
// Only category hashes switch tabs; section links (#faq, #promise...) must not pull the page back to the store panel.
const isTabHash = h => !h || TABS.some(t => t.id === h);
addEventListener('hashchange', () => { const h = location.hash.slice(1); if (isTabHash(h)) select(h, { push: false }) });

/* ---------- card art: load when near the screen ---------- */
const artIO = 'IntersectionObserver' in window ? new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add('near'); artIO.unobserve(e.target) } }), { rootMargin: '300px 0px' }) : null;
function lazyArt() { $$('.cat:not(.near)', panel).forEach(c => artIO ? artIO.observe(c) : c.classList.add('near')) }

/* ---------- 3D tilt on desktop pointers, driven by a spring so it settles with a little overshoot ---------- */
const fine = matchMedia('(hover:hover) and (pointer:fine)');
function tilt() {
  if (!fine.matches || RM.matches) return;
  $$('.cat', panel).forEach(c => {
    let tx = 0, ty = 0, tl = 0, x = 0, y = 0, l = 0, vx = 0, vy = 0, vl = 0, raf = 0, last = 0;
    const K = 180, D = 15;
    const step = t => {
      const dt = Math.min((t - last) / 1000 || .016, .032); last = t;
      vx += ((tx - x) * K - vx * D) * dt; x += vx * dt;
      vy += ((ty - y) * K - vy * D) * dt; y += vy * dt;
      vl += ((tl - l) * K - vl * D) * dt; l += vl * dt;
      const moving = Math.abs(tx - x) + Math.abs(ty - y) + Math.abs(tl - l) + Math.abs(vx) + Math.abs(vy) + Math.abs(vl) > .02;
      c.style.transform = moving || tl ? `translateY(${-l.toFixed(2)}px) rotateX(${y.toFixed(2)}deg) rotateY(${x.toFixed(2)}deg)` : '';
      raf = moving ? requestAnimationFrame(step) : 0;
    };
    const go = () => { if (!raf) { last = performance.now(); raf = requestAnimationFrame(step) } };
    c.addEventListener('pointerenter', () => { c.classList.add('tilt'); tl = 8; go() });
    c.addEventListener('pointermove', e => { const r = c.getBoundingClientRect(), px = (e.clientX - r.left) / r.width, py = (e.clientY - r.top) / r.height; c.style.setProperty('--gx', px * 100 + '%'); c.style.setProperty('--gy', py * 100 + '%'); tx = (px - .5) * 9; ty = (.5 - py) * 7; go() });
    c.addEventListener('pointerleave', () => { c.classList.remove('tilt'); tx = ty = tl = 0; go() });
  });
}

/* ---------- cart: saved in this browser, checked against the catalogue on every load ---------- */
const CART_KEY = 'evn-cart';
let cart = [];
try { cart = JSON.parse(ls.get(CART_KEY) || '[]') } catch { cart = [] }
cart = (Array.isArray(cart) ? cart : []).filter(l => l && byId[l.id]).map(l => ({ id: l.id, giftTo: typeof l.giftTo === 'string' ? l.giftTo.slice(0, 16) : null, gift: !!l.gift || byId[l.id].needsRecipient || !!l.giftTo, key: l.key || Math.random().toString(36).slice(2) }));
const saveCart = () => ls.set(CART_KEY, cart.length ? JSON.stringify(cart.map(({ id, giftTo, gift, key }) => ({ id, giftTo, gift, key }))) : null);
const dlgCart = $('#cart'), body = $('#cart-body'), msg = $('#cart-msg'), co = $('#checkout');
const live = () => cart.filter(l => buyable(byId[l.id]));
const total = () => live().reduce((s, l) => s + byId[l.id].price, 0);
const paintCount = () => {
  const n = cart.length; $('#cart-n').textContent = n; $('#cart-sr').textContent = n ? `, ${n} item${n > 1 ? 's' : ''}` : ', empty';
};
const lineHTML = (l, i) => {
  const it = byId[l.id], ok = buyable(it), needs = it.needsRecipient;
  return `<li class="cl${ok ? '' : ' gone'}" data-key="${l.key}">
    <div class="cl-h"><div><p class="it-k">${esc(catName(it.cat))}</p><b>${esc(label(it))}</b></div>
    <span class="cl-p">${ok ? money(it.price) : 'Not on sale'}</span>
    <button type="button" class="x sm" data-rm="${l.key}" aria-label="Remove ${esc(label(it))}">${ICON.x}</button></div>
    ${ok ? '' : '<p class="cl-warn">This item is not on sale right now, so it is left out of your total.</p>'}
    ${it.giftable ? `${needs ? '' : `<label class="gt"><input type="checkbox" data-gift="${l.key}"${l.gift ? ' checked' : ''}><span>Send as a gift</span></label>`}
    <div class="gto"${l.gift ? '' : ' hidden'}><label for="gto-${l.key}">${ICON.gift}<span>Recipient's Minecraft name</span></label>
      <input id="gto-${l.key}" data-gto="${l.key}" maxlength="16" spellcheck="false" autocapitalize="off" autocomplete="off" value="${esc(l.giftTo || '')}" placeholder="Their name"></div>` : ''}</li>`;
};
const paintCart = () => {
  paintCount();
  $('#cart-who').innerHTML = me ? `Delivering to <img src="${headURL(me, 32)}" alt="" width="20" height="20"> <b>${esc(me)}</b> <button type="button" class="linkb" data-name>Change</button>` : `<button type="button" class="linkb" data-name>Set your Minecraft name</button> so we know where to deliver.`;
  if (!cart.length) {
    body.innerHTML = `<div class="dr-empty">${ICON.gift.replace('<svg', '<svg class="big"')}<b>Your cart is empty</b><p>${ITEMS.some(buyable) ? 'Pick something from the store to get started.' : 'Nothing is on sale yet. Join the Discord to hear the moment the store opens.'}</p>${ITEMS.some(buyable) ? '' : `<a class="btn alt sm" href="${esc(C.store.discord)}" rel="noopener">Join the Discord</a>`}</div>`;
  } else body.innerHTML = `<ul class="cls">${cart.map(lineHTML).join('')}</ul>`;
  $('#cart-total').textContent = money(total());
  co.disabled = !live().length; msg.textContent = '';
  if (cur && cur !== 'all') $$('.it-f', panel).forEach(f => { const id = f.closest('.item').id.slice(5); f.innerHTML = itemFoot(byId[id]) });
};
function addToCart(id) {
  const it = byId[id]; if (!buyable(it)) return say('That item is not on sale yet.');
  if (!it.needsRecipient && cart.some(l => l.id === id && !l.gift)) { openCart(); return }
  cart.push({ id, giftTo: null, gift: !!it.needsRecipient, key: Math.random().toString(36).slice(2) });
  saveCart(); paintCart(); say(`${label(it)} added to your cart.`);
  if (it.needsRecipient) { openCart(); setTimeout(() => { const inp = $(`[data-gto="${cart[cart.length - 1].key}"]`); inp && inp.focus() }, 80) }
}
body.addEventListener('click', e => {
  const rm = e.target.closest('[data-rm]'); if (!rm) return;
  const i = cart.findIndex(l => l.key === rm.dataset.rm), name = label(byId[cart[i].id]); cart.splice(i, 1); saveCart(); paintCart();
  say(`${name} removed.`); (body.querySelector('[data-rm]') || $('#cart-close')).focus();
});
body.addEventListener('change', e => {
  const g = e.target.closest('[data-gift]'); if (!g) return;
  const l = cart.find(x => x.key === g.dataset.gift); l.gift = g.checked; if (!g.checked) l.giftTo = null; saveCart();
  const box = g.closest('.cl').querySelector('.gto'); box.hidden = !g.checked; if (g.checked) $('input', box).focus();
});
body.addEventListener('input', e => { const g = e.target.closest('[data-gto]'); if (!g) return; const l = cart.find(x => x.key === g.dataset.gto); l.giftTo = g.value.trim() || null; g.removeAttribute('aria-invalid'); saveCart() });
dlgCart.addEventListener('click', e => { if (e.target === dlgCart) closeCart(); if (e.target.closest('[data-name]')) openName('Set the name your purchases are delivered to.') });
co.addEventListener('click', () => {
  msg.textContent = '';
  if (!live().length) return;
  if (!me) { msg.textContent = 'Set your Minecraft name before checking out.'; return openName('Set the name your purchases are delivered to.') }
  const bad = live().find(l => l.gift && !NAME_RE.test(l.giftTo || ''));
  if (bad) { const inp = $(`[data-gto="${bad.key}"]`); inp.setAttribute('aria-invalid', 'true'); inp.focus(); msg.textContent = 'Enter a valid Minecraft name for each gift (3 to 16 letters, numbers or _).'; return }
  const order = { buyer: me, currency: C.currency, lines: live().map(l => ({ id: l.id, qty: 1, giftTo: l.gift ? l.giftTo : null })), clientTotal: total() };
  co.disabled = true; co.textContent = 'Opening checkout…';
  Promise.resolve().then(() => window.EvadeCheckout.start(order)).catch(err => { msg.textContent = err && err.message ? err.message : 'Checkout failed. Nothing has been charged.' })
    .finally(() => { co.disabled = !live().length; co.textContent = 'Checkout' });
});

/* ---------- dialogs (native <dialog>: focus stays inside while open, Escape closes) ---------- */
let cartFrom = null;
function openCart() {
  if (dlgCart.open) return; cartFrom = document.activeElement; paintCart(); dlgCart.showModal(); document.body.classList.add('lock');
  requestAnimationFrame(() => dlgCart.classList.add('in')); $('#cart-close').focus();
}
function closeCart() {
  if (!dlgCart.open) return; dlgCart.classList.remove('in'); document.body.classList.remove('lock');
  const done = () => { dlgCart.close(); cartFrom && cartFrom.focus && cartFrom.focus() };
  RM.matches ? done() : setTimeout(done, 320);
}
dlgCart.addEventListener('cancel', e => { e.preventDefault(); closeCart() });
$('#cart-open').addEventListener('click', openCart); $('#cart-close').addEventListener('click', closeCart);

const dlgName = $('#name-dlg'), inp = $('#mc-name'), err = $('#name-err'), why = $('#name-why'), WHY = why.textContent;
let nameFrom = null;
function openName(reason) {
  nameFrom = document.activeElement; why.textContent = reason || WHY; err.textContent = ''; inp.removeAttribute('aria-invalid'); inp.value = me || '';
  dlgName.showModal(); inp.focus();
}
const closeName = () => { dlgName.close(); nameFrom && nameFrom.focus && nameFrom.focus() };
nb.addEventListener('click', () => openName());
$('#name-close').addEventListener('click', closeName);
dlgName.addEventListener('cancel', e => { e.preventDefault(); closeName() });
dlgName.addEventListener('click', e => { if (e.target === dlgName) closeName() });
$('#name-form').addEventListener('submit', e => {
  e.preventDefault(); const n = inp.value.trim();
  if (!NAME_RE.test(n)) { err.textContent = 'Use 3 to 16 letters, numbers or _ (no spaces).'; inp.setAttribute('aria-invalid', 'true'); inp.focus(); return }
  me = n; ls.set('evn-mc-name', n); paintName(); closeName(); say(`Saved. Purchases will go to ${n}.`);
  if (cur !== 'all') render(); if (dlgCart.open) paintCart();
});
inp.addEventListener('input', () => { err.textContent = ''; inp.removeAttribute('aria-invalid') });

/* ---------- copy the server address ---------- */
$$('[data-copy-ip]').forEach(b => b.addEventListener('click', async () => {
  const ip = C.store.ip;
  try { await navigator.clipboard.writeText(ip) } catch { const t = document.createElement('textarea'); t.value = ip; t.setAttribute('readonly', ''); t.style.position = 'fixed'; t.style.opacity = '0'; document.body.append(t); t.select(); document.execCommand('copy'); t.remove() }
  const s = $('.ipt', b); s.textContent = 'Copied!'; b.classList.add('ok'); say('IP copied. Paste it in Multiplayer.');
  setTimeout(() => { s.textContent = ip; b.classList.remove('ok') }, 1800);
}));

/* ---------- structured data for items that are actually on sale (none until prices exist) ---------- */
const sale = ITEMS.filter(buyable);
if (sale.length) {
  const s = document.createElement('script'); s.type = 'application/ld+json';
  s.textContent = JSON.stringify({ '@context': 'https://schema.org', '@graph': sale.map(it => ({ '@type': 'Product', name: label(it), description: (it.perks || []).join('. '), brand: { '@type': 'Brand', name: 'Evade Network' }, category: catName(it.cat), offers: { '@type': 'Offer', price: (it.price / 100).toFixed(2), priceCurrency: C.currency, availability: 'https://schema.org/InStock', url: 'https://evadenetwork.com/store#' + it.cat } })) });
  document.head.append(s);
}

/* ---------- sticky bar shadow once it is stuck ---------- */
if ('IntersectionObserver' in window) new IntersectionObserver(([e]) => bar.classList.toggle('stuck', e.intersectionRatio < 1 && e.boundingClientRect.top < 1), { threshold: [1] }).observe(bar);

/* ---------- start ---------- */
paintName(); paintCount();
const h0 = location.hash.slice(1); if (isTabHash(h0)) select(h0, { push: false, reveal: CATS.some(c => c.id === h0) }); else select('all', { push: false });
movePill(); fades();
addEventListener('resize', () => { movePill(); fades() });
document.fonts && document.fonts.ready.then(() => { movePill(); fades() });
})();
