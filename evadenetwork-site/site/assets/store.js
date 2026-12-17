(() => {
const D = window.EVADE_STORE, $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];
const money = c => '$' + (c / 100).toFixed(2);
const esc = s => String(s).replace(/[&<>"']/g, m => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[m]));
const ALL = {}; D.ranks.forEach(r => ALL['rank:' + r.id] = { ...r, id: 'rank:' + r.id, cat: 'ranks' }); D.items.forEach(i => ALL[i.id] = i);
const MC = { 0: '#000', 1: '#0000AA', 2: '#00AA00', 3: '#00AAAA', 4: '#AA0000', 5: '#AA00AA', 6: '#FFAA00', 7: '#AAAAAA', 8: '#555555', 9: '#5555FF', a: '#55FF55', b: '#55FFFF', c: '#FF5555', d: '#FF55FF', e: '#FFFF55', f: '#FFFFFF' };
const mc = (s, you) => { let col = '#fff', bold = false, out = '';
  String(s).split('&').forEach((part, n) => { if (n) { const k = part[0]; part = part.slice(1); if (k === 'l') bold = true; else { col = MC[k] || col; bold = false } }
    if (part) out += `<span style="color:${col}${bold ? ';font-weight:700' : ''}">${esc(part).replace(/\bYou\b/g, esc(you || 'You'))}</span>` }); return out };
const IC = { slot: '<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M7 15h4M7 9h10M15 15h2"/>', flag: '<path d="M5 21V4m0 1h11l-2 4 2 4H5"/>', sign: '<path d="M4 5h16v9H4zM12 14v7"/><path d="M7 9h10"/>', banner: '<path d="M6 3h12v15l-6-3-6 3z"/><path d="M9 8h6"/>', skull: '<path d="M12 3a8 8 0 0 0-5 14v3h10v-3a8 8 0 0 0-5-14z"/><circle cx="9" cy="11" r="1.6"/><circle cx="15" cy="11" r="1.6"/>', card: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 16v-3M11 16V9M15 16v-5"/>', grid: '<rect x="3" y="3" width="7" height="7"/><rect x="14" y="3" width="7" height="7"/><rect x="3" y="14" width="7" height="7"/><rect x="14" y="14" width="7" height="7"/>', fire: '<path d="M12 22c4 0 7-3 7-7 0-5-5-7-5-12-3 2-4 5-4 7-1-1-2-2-2-4-2 2-3 5-3 9 0 4 3 7 7 7z"/>', map: '<path d="m3 6 6-3 6 3 6-3v15l-6 3-6-3-6 3z"/><path d="M9 3v15M15 6v15"/>', trophy: '<path d="M8 4h8v5a4 4 0 0 1-8 0zM5 5h3v3a3 3 0 0 1-3-3zM19 5h-3v3a3 3 0 0 0 3-3zM12 13v4M8 21h8M9 17h6"/>', play: '<circle cx="12" cy="12" r="9"/><path d="m10 8 6 4-6 4z"/>' };
const icon = k => `<svg viewBox="0 0 24 24" aria-hidden="true">${IC[k] || IC.card}</svg>`;
const catName = id => (D.categories.find(c => c.id === id) || {}).name || id;
const store = { get(k, d) { try { return JSON.parse(localStorage.getItem('evs-' + k)) ?? d } catch (e) { return d } }, set(k, v) { try { localStorage.setItem('evs-' + k, JSON.stringify(v)) } catch (e) {} } };
let me = store.get('me', null), cart = store.get('cart', []), trying = null;
const toast = m => { const t = $('#toast'); t.textContent = m; t.classList.add('show'); clearTimeout(t._h); t._h = setTimeout(() => t.classList.remove('show'), 2200) };
const face = (name, ed) => !name || ed === 'bedrock' ? '/assets/steve.png' : 'https://mc-heads.net/avatar/' + encodeURIComponent(name) + '/64';

// ---------- the "Your look" preview: chat, tab list and nametag built from what you are trying on + your cart ----------
function look() {
  const name = me?.name || 'You';
  const pick = cat => { const ids = [trying, ...cart.filter(c => !c.gift).map(c => c.id)].filter(Boolean).map(id => ALL[id]);
    const out = []; ids.forEach(i => { if (!i) return; if (i.cat === cat) out.push(i); if (i.includes) i.includes.forEach(x => ALL[x]?.cat === cat && out.push(ALL[x])) }); return out[0] };
  const rank = pick('ranks'), tag = pick('tag'), col = pick('color'), trail = pick('trail') || pick('kill'), join = pick('join');
  const nameHtml = col ? colorName(name, col) : `<span style="color:${rank ? rank.color : '#fff'}">${esc(name)}</span>`;
  const pre = rank ? `<span class="pre ${rank.id === 'rank:legend' || rank.id === 'rank:evadeplus' ? 'anim' : ''}" style="--c:${rank.color}">[${esc(rank.prefix)}]</span> ` : '';
  const tg = tag ? ` <span class="tg" style="color:${tag.tagColor}">[${esc(tag.name)}]</span>` : '';
  const joinLine = join ? `<p class="sys">${esc(join.msg).replace('{name}', nameHtml)}</p>` : `<p class="sys"><span style="color:#55ff55">+</span> ${nameHtml} <span style="color:#aaa">joined the hub</span></p>`;
  const perk = trying && ALL[trying]?.cap ? `<p>${mc(ALL[trying].cap, me?.name)}</p>` : '';
  $('#look-chat').innerHTML = `${joinLine}${perk}<p>${pre}${nameHtml}${tg}<span style="color:#aaa">:</span> <span class="msg">gg, who's raiding tonight?</span></p>`;
  $('#look-tab').innerHTML = `<img src="${face(me?.name, me?.ed)}" alt="" width="16" height="16">${pre}${nameHtml}${tg}<span class="ping"><i></i><i></i><i></i><i></i></span>`;
  $('#look-tag').innerHTML = `${pre}${nameHtml}`;
  const cv = $('#look-cv'), fx = trail ? trail.fx : 'crimson';
  if (cv.dataset.fx !== fx || !cv._fx) { const n = cv.cloneNode(); n.dataset.fx = fx; cv.replaceWith(n); EvadeFX.add(n) }
}
function colorName(name, col) {
  if (col.color.length === 1) return `<span style="color:${col.color[0]}">${esc(name)}</span>`;
  return `<span class="grad${col.id === 'color-rainbow' ? ' rb' : ''}" style="background-image:linear-gradient(90deg,${col.color.join(',')})">${esc(name)}</span>`;
}

// ---------- catalogue ----------
function cardFor(i) {
  const id = i.cat === 'ranks' ? i.id : i.id;
  let prev = '';
  if (i.cap) prev = `<div class="perk" style="--art:url(${new URL((D.categories.find(c => c.id === i.cat) || {}).art, document.baseURI).href})"><span class="pi">${icon(i.icon)}</span><p class="cap">${mc(i.cap, me?.name)}</p></div>`;
  else if (i.fx) prev = `<canvas class="fx" data-fx="${i.fx}" aria-hidden="true"></canvas>`;
  else if (i.cat === 'color') prev = `<div class="cp"><span class="pre" style="--c:#aaa">[Member]</span> ${colorName(me?.name || 'Steve', i)}<span style="color:#aaa">:</span> <span class="msg">gg</span></div>`;
  else if (i.cat === 'tag') prev = `<div class="cp big"><span class="tg" style="color:${i.tagColor}">[${esc(i.name)}]</span></div>`;
  else if (i.cat === 'join') prev = `<div class="cp">${esc(i.msg).replace('{name}', `<span style="color:#55ffff">${esc(me?.name || 'Steve')}</span>`)}</div>`;
  else if (i.cat === 'bundle') prev = `<div class="bundle-art">${i.includes.map(x => `<span>${esc(ALL[x]?.name || x)}</span>`).join('')}</div>`;
  else if (i.cat === 'gift') prev = `<div class="giftcard"><b>${money(i.credit)}</b><span>Evade Network gift card</span></div>`;
  const badge = i.tag ? `<em class="badge">${esc(i.tag)}</em>` : '';
  const was = i.was ? `<s>${money(i.was)}</s>` : '';
  return `<article class="card" data-id="${esc(id)}" tabindex="0"><div class="prev">${prev}${badge}</div>
    <div class="cb">${i.fair ? '<p class="fair">Fair perk</p>' : ''}<h3>${esc(i.name)}</h3><div class="cr"><span class="price">${was}${money(i.price)}</span>
    <button type="button" class="try" data-try="${esc(id)}" aria-label="Try on ${esc(i.name)}">Try on</button>
    <button type="button" class="plus" data-add="${esc(id)}" aria-label="Add ${esc(i.name)} to cart">+</button></div></div></article>`;
}
function rankCard(r) {
  const id = 'rank:' + r.id;
  return `<article class="rank${r.best ? ' best' : ''}" data-id="${id}" style="--c:${r.color}" tabindex="0">${r.best ? '<em class="ribbon">Most popular</em>' : ''}
    <p class="rn">[${esc(r.prefix)}]</p><h3>${esc(r.name)}</h3><p class="rp">${money(r.price)} <small>one time</small></p>
    <ul>${r.perks.map(p => `<li>${esc(p)}</li>`).join('')}</ul>
    <div class="rk-b"><button type="button" class="try" data-try="${id}">Try on</button><button type="button" class="add" data-add="${id}">Add to cart</button></div></article>`;
}
let render = function () {
  $('#cats').innerHTML = `<div class="cats-in"><button type="button" class="on" data-cat="all">All</button>${D.categories.map(c => `<button type="button" data-cat="${c.id}"${c.mode ? ' class="md"' : ''}>${esc(c.name)}</button>`).join('')}</div>`;
  $('#shop').innerHTML = D.categories.map(c => {
    const body = c.id === 'ranks' ? `<div class="ranks">${D.ranks.map(rankCard).join('')}</div>` : `<div class="grid">${D.items.filter(i => i.cat === c.id).map(cardFor).join('')}</div>`;
    const head = c.mode ? `<div class="mode-h" style="--art:url(${new URL(c.art, document.baseURI).href})"><p class="eyebrow"><span class="pill-safe">Fair perks</span> No one gets stronger</p><h2>${esc(c.name)}</h2><p>${esc(c.blurb)}</p></div>` : `<div class="sec-h"><h2>${esc(c.name)}</h2><p>${esc(c.blurb)}</p></div>`;
    const none = c.id === 'ranks' ? !D.ranks.length : !D.items.some(i => i.cat === c.id);
    const soon = `<div class="soon-box"><span class="sb-ic" aria-hidden="true"><svg viewBox="0 0 24 24"><path d="M12 7v5l3 2"/><circle cx="12" cy="12" r="9"/></svg></span><div><b>Coming soon</b><p>${esc(c.soon || 'Nothing here yet. Join the Discord to hear the moment it opens.')}</p>${c.soonList ? `<ul class="sb-list">${c.soonList.map(x => `<li>${esc(x)}</li>`).join('')}</ul>` : ''}</div><a class="sb-btn" href="https://discord.gg/KPJ3TwpQdm" rel="noopener">Get notified</a></div>`;
    return `<section class="sec${c.mode ? ' mode' : ''}${none ? ' is-empty' : ''}" id="sec-${c.id}" data-sec="${c.id}">${head}${none ? soon : body}</section>`;
  }).join('');
  $$('canvas.fx').forEach(cv => EvadeFX.add(cv));
  $('#faq').innerHTML = D.faq.map(([q, a]) => `<details><summary>${esc(q)}</summary><p>${esc(a)}</p></details>`).join('');
}

// ---------- cart ----------
function saveCart() { store.set('cart', cart); $('#cart-count').textContent = cart.length; $('#cart-count').classList.toggle('on', cart.length > 0); drawCart(); look() }
function add(id, gift) {
  const it = ALL[id]; if (!it) return;
  if (!gift && cart.some(c => c.id === id && !c.gift) && it.cat !== 'gift') { toast('Already in your cart'); return openCart() }
  if (!gift && it.cat === 'ranks') cart = cart.filter(c => c.gift || ALL[c.id].cat !== 'ranks');
  cart.push({ id, gift: gift || null }); saveCart();
  const b = $('#cart-btn'); b.classList.remove('bump'); void b.offsetWidth; b.classList.add('bump');
  toast(gift ? `${it.name} added as a gift for ${gift}` : `${it.name} added to your cart`);
}
function drawCart() {
  $('#dr-for').innerHTML = me ? `<img src="${face(me.name, me.ed)}" alt="" width="32" height="32"><span>For <b>${esc(me.name)}</b> (${me.ed === 'bedrock' ? 'Bedrock' : 'Java'})</span><button type="button" class="link" data-who>Change</button>`
    : `<span>Enter your Minecraft name before checkout.</span><button type="button" class="link" data-who>Enter name</button>`;
  $('#dr-list').innerHTML = cart.length ? cart.map((c, n) => { const i = ALL[c.id]; return `<div class="li"><div><b>${esc(i.name)}</b><span>${esc(catName(i.cat))}${c.gift ? ` &middot; gift for <b>${esc(c.gift)}</b>` : ''}</span></div><span class="lp">${money(i.price)}</span><button type="button" class="rm" data-rm="${n}" aria-label="Remove ${esc(i.name)}">&times;</button></div>` }).join('')
    : `<div class="empty"><p>Your cart is empty.</p><button type="button" class="link" id="browse">Browse the store</button></div>`;
  $('#total').textContent = money(cart.reduce((s, c) => s + ALL[c.id].price, 0));
  $('#checkout').disabled = !cart.length;
}
// The cart is a pop-out drawer on small screens but a fixed side rail on wide ones; only hide it from screen readers when it's really off screen.
const railMode = () => getComputedStyle($('#drawer')).transform === 'none' && $('#drawer').getBoundingClientRect().right <= innerWidth + 1;
function syncDrawer() { const vis = $('#drawer').classList.contains('open') || railMode(); $('#drawer').setAttribute('aria-hidden', vis ? 'false' : 'true'); $('#drawer').inert = !vis }
addEventListener('resize', () => syncDrawer()); requestAnimationFrame(syncDrawer);
// Focus care for pop-ups: remember what opened them, keep Tab inside, and hand focus back on close.
let opener = null;
const remember = () => { if (!opener) opener = document.activeElement };
const openDialog = () => [...document.querySelectorAll('.modal,#paid')].find(m => !m.hidden) || ($('#drawer').classList.contains('open') && !railMode() ? $('#drawer') : null);
document.addEventListener('keydown', e => {
  if (e.key !== 'Tab') return; const d = openDialog(); if (!d) return;
  const f = [...d.querySelectorAll('a[href],button,input,select,textarea,[tabindex]:not([tabindex="-1"])')].filter(x => !x.disabled && !x.hidden && x.offsetParent !== null);
  if (!f.length) return; const i = f.indexOf(document.activeElement);
  if (e.shiftKey && i <= 0) { e.preventDefault(); f[f.length - 1].focus() } else if (!e.shiftKey && (i === -1 || i === f.length - 1)) { e.preventDefault(); f[0].focus() } });
function openCart() { remember(); $('#drawer').classList.add('open'); syncDrawer(); if (!railMode()) setTimeout(() => $('#cart-close').focus({ preventScroll: true }), 50); $('#scrim').hidden = false; document.body.classList.add('lock') }
function closeAll() { $('#drawer').classList.remove('open'); syncDrawer(); $('#scrim').hidden = true; $$('.modal').forEach(m => m.hidden = true); document.body.classList.remove('lock'); if (opener && opener.isConnected) opener.focus({ preventScroll: true }); opener = null }

// ---------- item modal ----------
let cur = null;
function openItem(id) { remember();
  const i = ALL[id]; if (!i) return; cur = id;
  const prev = $('#m-prev');
  if (i.fx) { prev.innerHTML = `<canvas class="fx" data-fx="${i.fx}"></canvas>`; EvadeFX.add(prev.firstChild) }
  else prev.innerHTML = $(`.card[data-id="${CSS.escape(id)}"] .prev`)?.innerHTML || `<div class="cp big"><span class="pre" style="--c:${i.color}">[${esc(i.prefix || i.name)}]</span></div>`;
  $('#m-cat').textContent = catName(i.cat); $('#m-title').textContent = i.name;
  $('#m-desc').textContent = i.desc || (i.cat === 'ranks' ? 'A lifetime cosmetic rank.' : i.cat === 'color' ? 'Your name and messages in this colour.' : i.cat === 'tag' ? 'Shows next to your name in chat and the tab list.' : i.cat === 'join' ? 'Shown to the hub when you log in.' : i.cat === 'gift' ? 'They get a code in game and in their DMs to spend on anything.' : '');
  $('#m-fair').hidden = !i.fair; $('#m-fair').textContent = i.fair ? 'Why it is fair: ' + i.fair : '';
  $('#m-perks').innerHTML = (i.perks || (i.includes || []).map(x => ALL[x]?.name)).filter(Boolean).map(p => `<li>${esc(p)}</li>`).join('');
  $('#m-price').innerHTML = (i.was ? `<s>${money(i.was)}</s> ` : '') + money(i.price);
  $('#m-gift').checked = i.cat === 'gift'; $('#m-gift-name').hidden = !$('#m-gift').checked; $('#m-gift-name').value = '';
  $('#modal').hidden = false; document.body.classList.add('lock'); $('#m-add').focus();
}

// ---------- who ----------
let ed = 'java';
function openWho() { remember(); $('#who').hidden = false; document.body.classList.add('lock'); $('#who-input').value = me?.name || ''; setEd(ed); $('#who-input').focus() }
function setEd(e) { ed = e; $$('[data-ed]').forEach(b => b.classList.toggle('on', b.dataset.ed === e)); upPrev() }
function upPrev() { const v = $('#who-input').value.trim(); $('#who-prev').src = /^[A-Za-z0-9_]{3,16}$/.test(v) ? face(v, ed) : '/assets/steve.png' }
const validName = (v, e) => e === 'bedrock' ? /^[A-Za-z0-9_ ]{3,16}$/.test(v) : /^[A-Za-z0-9_]{3,16}$/.test(v);
function saveWho() {
  const v = $('#who-input').value.trim();
  if (!validName(v, ed)) { $('#who-err').textContent = 'Use 3 to 16 letters, numbers or underscores.'; return }
  me = { name: v, ed }; store.set('me', me); $('#who-err').textContent = ''; showMe(); closeAll(); render(); look(); drawCart(); toast(`Shopping as ${v}`);
}
function showMe() { EvadeFX.setSkin(me && me.ed !== 'bedrock' ? 'https://mc-heads.net/skin/' + encodeURIComponent(me.name) : null); $('#who-name').textContent = me ? me.name : 'Your name'; $('#who-face').src = face(me?.name, me?.ed) }

// ---------- events ----------
document.addEventListener('click', e => {
  const t = e.target.closest('button,[data-id],summary'); if (!t) return;
  if (t.dataset.add) { e.stopPropagation(); return add(t.dataset.add) }
  if (t.dataset.try) { e.stopPropagation(); trying = trying === t.dataset.try ? null : t.dataset.try; $$('[data-try]').forEach(b => b.classList.toggle('on', b.dataset.try === trying)); look();
    if (matchMedia('(max-width: 900px)').matches) $('#look').scrollIntoView({ behavior: 'smooth', block: 'center' }); return }
  if (t.dataset.rm !== undefined) { cart.splice(+t.dataset.rm, 1); return saveCart() }
  if (t.dataset.cat) { $$('[data-cat]').forEach(b => b.classList.toggle('on', b === t)); const c = t.dataset.cat;
    $$('.sec').forEach(s => s.hidden = c !== 'all' && s.dataset.sec !== c); window.scrollTo({ top: $('#cats').offsetTop - 60, behavior: 'smooth' }); return }
  if (t.dataset.ed) return setEd(t.dataset.ed);
  if (t.hasAttribute('data-who') || t.id === 'who-btn') { closeAll(); return openWho() }
  if (t.dataset.id && !t.closest('.modal')) return openItem(t.dataset.id);
});
document.addEventListener('keydown', e => { if (e.key === 'Escape') closeAll(); if (e.key === 'Enter' && e.target.matches('.card,.rank')) { e.preventDefault(); openItem(e.target.dataset.id) } if (e.key === 'Enter' && e.target.id === 'who-input') saveWho() });
$('#cart-btn').onclick = openCart; $('#cart-close').onclick = closeAll; $('#scrim').onclick = closeAll; $('#m-close').onclick = closeAll; $('#who-close').onclick = closeAll;
$$('.modal').forEach(m => m.addEventListener('click', e => { if (e.target === m) closeAll() }));
$('#who-save').onclick = saveWho; $('#who-input').oninput = upPrev;
$('#m-gift').onchange = () => { $('#m-gift-name').hidden = !$('#m-gift').checked; if (!$('#m-gift-name').hidden) $('#m-gift-name').focus() };
$('#m-add').onclick = () => { let g = null; if ($('#m-gift').checked) { g = $('#m-gift-name').value.trim(); if (!validName(g, 'java')) { toast("Type your friend's Minecraft name"); return $('#m-gift-name').focus() } } add(cur, g); closeAll() };
$('#dr-list').addEventListener('click', e => { if (e.target.id === 'browse') closeAll() });
// ---------- checkout: cart -> review -> Stripe ----------
let reviewing = false;
const setReview = on => { reviewing = on; $('#review').hidden = !on; $('#review-back').hidden = !on; $('#drawer').classList.toggle('reviewing', on);
  $('#checkout').textContent = on ? `Pay ${$('#total').textContent} with Stripe` : 'Checkout securely'; $('.dr-h b').textContent = on ? 'Review your order' : 'Your cart' };
$('#review-back').onclick = () => setReview(false);
$('#cart-btn').addEventListener('click', () => setReview(false));
$('#checkout').onclick = async () => {
  if (!me) { toast('Enter your Minecraft name first'); return openWho() }
  if (!reviewing) return setReview(true);
  if (!$('#agree').checked) { toast('Tick the box to accept the store terms'); $('.agree').classList.remove('shake'); void $('.agree').offsetWidth; return $('.agree').classList.add('shake') }
  const b = $('#checkout'); b.disabled = true; b.classList.add('busy'); b.textContent = 'Opening secure payment...';
  try {
    const r = await fetch('/api/store/checkout', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ player: me.name, terms: true, items: cart.map(c => ({ id: c.id, gift: c.gift })) }) });
    const j = await r.json().catch(() => ({}));
    if (r.ok && j.url) { location.href = j.url; return }
    toast(j.error || 'Payments open soon. Your cart is saved on this device.');
  } catch (e) { toast('Payments open soon. Your cart is saved on this device.') }
  b.disabled = false; b.classList.remove('busy'); setReview(true);
};
// ---------- back from Stripe ----------
(async () => {
  const q = new URLSearchParams(location.search), id = q.get('paid');
  if (q.get('cancelled')) toast('Payment cancelled. Your cart is still here.');
  if (!id || !/^cs_[A-Za-z0-9_]+$/.test(id)) return;
  history.replaceState(null, '', location.pathname);
  $('#paid').hidden = false; document.body.classList.add('lock'); celebrate();
  $('#paid-close').onclick = () => { $('#paid').hidden = true; document.body.classList.remove('lock') };
  try {
    const r = await fetch('/api/store/order?id=' + encodeURIComponent(id)); const o = await r.json();
    if (!r.ok) throw new Error(o.error);
    $('#paid-msg').textContent = o.status === 'paid' ? `Order for ${o.player} is paid: ${money(o.total)}.` : 'Your payment is still processing. Items arrive as soon as it clears.';
    $('#paid-items').innerHTML = o.items.map(n => `<li>${esc(n)}</li>`).join('');
    let h = []; try { h = JSON.parse(localStorage.getItem('evs-orders')) || [] } catch (e) {}
    if (!h.some(x => x.sid === id)) { h.unshift({ sid: id, id: 'EV-' + id.slice(-8).toUpperCase(), date: new Date(o.created * 1000).toLocaleString(), total: money(o.total) }); store.set('orders', h.slice(0, 50)) }
    cart = []; saveCart();
  } catch (e) { $('#paid-msg').textContent = 'Payment received. Your items are on the way.' }
})();
function celebrate() {
  const cv = $('#paid-fx'); if (!cv || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const c = cv.getContext('2d'), d = Math.min(devicePixelRatio || 1, 2); cv.width = innerWidth * d; cv.height = innerHeight * d; c.scale(d, d);
  const P = Array.from({ length: 140 }, () => ({ x: innerWidth / 2, y: innerHeight * .42, vx: (Math.random() - .5) * 900, vy: -Math.random() * 900 - 200, s: 4 + Math.random() * 6, r: Math.random() * 6, col: ['#e11d2e', '#ff3b4b', '#ffffff', '#9e0f1d'][Math.random() * 4 | 0] }));
  let t0 = performance.now(), last = t0;
  const step = now => { const dt = Math.min(.04, (now - last) / 1000); last = now; c.clearRect(0, 0, innerWidth, innerHeight);
    for (const p of P) { p.vy += 1400 * dt; p.vx *= .99; p.x += p.vx * dt; p.y += p.vy * dt; p.r += dt * 8; c.save(); c.translate(p.x, p.y); c.rotate(p.r); c.fillStyle = p.col; c.fillRect(-p.s / 2, -p.s / 2, p.s, p.s * .6); c.restore() }
    if (now - t0 < 3200) requestAnimationFrame(step); else c.clearRect(0, 0, innerWidth, innerHeight) };
  requestAnimationFrame(step);
}
// highlight the category in view
const so = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting && $('[data-cat="all"]').classList.contains('on')) $$('[data-cat]').forEach(b => b.classList.toggle('cur', b.dataset.cat === e.target.dataset.sec)) }), { rootMargin: '-45% 0px -50% 0px' });

const rv = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add('in'); rv.unobserve(e.target) } }), { rootMargin: '0px 0px -8% 0px' });
const reveal = () => $$('.card,.rank,.mode-h,.sec-h').forEach((el, n) => { if (el.classList.contains('in')) return; el.classList.add('rv'); el.style.setProperty('--d', (n % 4) * 70 + 'ms'); rv.observe(el) });
const _render = render; render = function () { _render(); reveal() };
document.addEventListener('error', e => { const t = e.target; if (t.tagName === 'IMG' && !t.src.endsWith('steve.png')) t.src = '/assets/steve.png' }, true); // onerror fallback
render(); showMe(); saveCart(); $$('.sec').forEach(s => so.observe(s));
})();

// ---------- live server pill: real player count, tap to copy the address ----------
(() => { const $ = s => document.querySelector(s), toast = m => { const t = $('#toast'); t.textContent = m; t.classList.add('show'); clearTimeout(t._h); t._h = setTimeout(() => t.classList.remove('show'), 2200) };
  const pill = $('#live'); if (!pill) return; const IP = 'play.evadenetwork.com';
  const get = () => fetch('https://api.mcsrvstat.us/3/' + IP).then(r => r.json()).then(d => {
    if (!d.online) return; const n = d.players?.online ?? 0;
    $('#live-n').textContent = n === 1 ? '1 player online' : n + ' players online'; pill.hidden = false }).catch(() => {});
  get(); setInterval(() => { if (!document.hidden) get() }, 60000);
  pill.onclick = () => { (navigator.clipboard ? navigator.clipboard.writeText(IP) : Promise.reject()).then(() => { toast('Server address copied'); pill.classList.add('ok'); setTimeout(() => pill.classList.remove('ok'), 1500) }, () => toast('Join at ' + IP)) } })();
