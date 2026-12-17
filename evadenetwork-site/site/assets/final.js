// Evade Final extras: search + filters + sort, rank comparison table, footer links and purchase history.
(() => {
if (document.documentElement.dataset.l !== 'final') return;
const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];
const D = window.EVADE_STORE;
const esc = s => String(s).replace(/[&<>"']/g, m => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[m]));
const items = Object.fromEntries([...D.items.map(i => [i.id, i]), ...D.ranks.map(r => ['rank:' + r.id, { ...r, cat: 'ranks' }])]);
const catName = id => (D.categories.find(c => c.id === id) || {}).name || '';

// ---------- toolbar: search, filter chips, sort ----------
const EMPTY = !D.items.length && !D.ranks.length;
const bar = document.createElement('div'); bar.className = 'tools'; if (EMPTY) bar.style.display = 'none';
bar.innerHTML = `<label class="search"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>
  <input id="q" type="search" placeholder="Search ranks, effects, perks..." autocomplete="off" aria-label="Search the store"><kbd>/</kbd></label>
  <div class="chips" role="group" aria-label="Filter">${[['all', 'Everything'], ['fair', 'Fair perks'], ['cos', 'Cosmetics'], ['new', 'New'], ['cheap', 'Under $3']].map(([k, n], i) => `<button type="button" data-f="${k}"${i ? '' : ' class="on"'}>${n}</button>`).join('')}</div>
  <label class="sort"><span>Sort</span><select id="sort" aria-label="Sort"><option value="">Featured</option><option value="lo">Price: low to high</option><option value="hi">Price: high to low</option><option value="az">Name: A to Z</option></select></label>
  <p class="tools-n" id="tools-n" aria-live="polite"></p>`;
$('#shop').before(bar);
const empty = document.createElement('div'); empty.className = 'empty-res'; empty.hidden = true;
empty.innerHTML = '<p><b>Nothing matches that.</b><br>Try a shorter word, or clear the filters.</p><button type="button" class="add" id="clear-f">Clear search and filters</button>';
$('#shop').after(empty);
let f = 'all', q = '', sort = '';
const match = i => {
  if (!i) return true;
  if (f === 'fair' && !i.fair) return false;
  if (f === 'cos' && (i.fair || i.cat === 'gift')) return false;
  if (f === 'new' && !/new/i.test(i.tag || '')) return false;
  if (f === 'cheap' && i.price >= 300) return false;
  if (q) { const hay = `${i.name} ${i.desc || ''} ${catName(i.cat)} ${(i.perks || []).join(' ')} ${i.tag || ''}`.toLowerCase(); return q.split(/\s+/).every(w => hay.includes(w)) }
  return true;
};
function apply() {
  if (EMPTY) { empty.hidden = true; return }
  let shown = 0;
  $$('#shop .sec').forEach(sec => {
    const list = sec.querySelector('.grid,.ranks'); if (!list) return;
    const cards = [...list.querySelectorAll('.card,.rank')];
    if (!list._order) list._order = cards.map(c => c.dataset.id);
    const by = { lo: (a, b) => items[a.dataset.id].price - items[b.dataset.id].price, hi: (a, b) => items[b.dataset.id].price - items[a.dataset.id].price, az: (a, b) => items[a.dataset.id].name.localeCompare(items[b.dataset.id].name) }[sort];
    const ordered = by ? cards.slice().sort(by) : list._order.map(id => cards.find(c => c.dataset.id === id)).filter(Boolean);
    ordered.forEach(c => list.appendChild(c));
    let n = 0; cards.forEach(c => { const ok = match(items[c.dataset.id]); c.hidden = !ok; if (ok) n++ });
    sec.classList.toggle('filtered-out', n === 0); shown += n;
    const spot = sec.querySelector('.spot'); if (spot) spot.hidden = !!(q || f !== 'all') && n === 0;
  });
  const busy = q || f !== 'all';
  $('#tools-n').textContent = busy ? `${shown} ${shown === 1 ? 'item' : 'items'} found` : '';
  empty.hidden = shown > 0; document.documentElement.classList.toggle('searching', !!busy);
}
let t; $('#q').addEventListener('input', e => { clearTimeout(t); t = setTimeout(() => { q = e.target.value.trim().toLowerCase(); apply() }, 120) });
bar.querySelector('.chips').addEventListener('click', e => { const b = e.target.closest('[data-f]'); if (!b) return; f = b.dataset.f; bar.querySelectorAll('[data-f]').forEach(x => x.classList.toggle('on', x === b)); apply() });
$('#sort').addEventListener('change', e => { sort = e.target.value; apply() });
$('#clear-f').addEventListener('click', () => { q = ''; f = 'all'; sort = ''; $('#q').value = ''; $('#sort').value = ''; bar.querySelectorAll('[data-f]').forEach((x, i) => x.classList.toggle('on', !i)); apply() });
addEventListener('keydown', e => { if (e.key === '/' && !/input|textarea|select/i.test(document.activeElement.tagName)) { e.preventDefault(); $('#q').focus() } });

// ---------- rank comparison table ----------
const ROWS = [
  ['Prefix in chat and tab', ['SUPPORTER', 'ELITE', 'LEGEND (animated)', 'EVADE+']],
  ['Name colour', ['Aqua', 'Aqua', 'Every colour', 'Every colour']],
  ['Join messages', ['1', '1', '1', 'All']],
  ['Kill effects', ['', '2', '5', 'All']],
  ['Trails', ['', '1', '3', 'All']],
  ['Chat colours', ['', '', 'All', 'All']],
  ['Tags', ['', '', 'All', 'All + custom']],
  ['Bold name in chat', ['', true, true, true]],
  ['/nick (cosmetic)', ['', '', '', true]],
  ['New cosmetics free', ['', '', '', true]],
  ['Discord role', [true, true, true, true]]
];
function compare() {
  const sec = $('#sec-ranks'); if (!sec || !D.ranks.length || sec.querySelector('.cmp')) return;
  const cell = v => v === true ? '<span class="yes" aria-label="Yes"></span>' : v ? esc(v) : '<span class="no" aria-label="No">-</span>';
  const wrap = document.createElement('details'); wrap.className = 'cmp';
  wrap.innerHTML = `<summary>Compare every rank</summary><div class="cmp-scroll"><table><thead><tr><th></th>${D.ranks.map(r => `<th style="--c:${r.color}">${esc(r.name)}<small>$${(r.price / 100).toFixed(2)}</small></th>`).join('')}</tr></thead>
    <tbody>${ROWS.map(([n, v]) => `<tr><th scope="row">${esc(n)}</th>${v.map((x, i) => `<td${D.ranks[i].best ? ' class="best"' : ''}>${cell(x)}</td>`).join('')}</tr>`).join('')}</tbody></table></div>
    <p class="cmp-note">Ranks are lifetime and stack. Upgrading only charges the difference.</p>`;
  sec.appendChild(wrap);
}

// ---------- footer: policies + purchase history ----------
const ftr = $('.ftr');
if (ftr && !ftr.querySelector('.ftr-links')) {
  ftr.insertAdjacentHTML('afterbegin', `<div class="ftr-top"><div class="ftr-brand"><b>EVADE <span>STORE</span></b><p>Cosmetics and fair perks for Evade Network. Never pay-to-win.</p></div>
    <nav class="ftr-links" aria-label="Store links"><a href="#" data-hist>Purchase history</a>${D.items.length || D.ranks.length ? '<a href="/store-terms.html#terms">Terms of sale</a><a href="/store-terms.html#refunds">Refunds</a><a href="/store-terms.html#privacy">Privacy</a>' : ''}<a href="https://discord.gg/KPJ3TwpQdm" rel="noopener">Support on Discord</a></nav></div>`);
}
const hist = document.createElement('div'); hist.className = 'modal'; hist.id = 'hist'; hist.hidden = true; hist.setAttribute('role', 'dialog'); hist.setAttribute('aria-modal', 'true'); hist.setAttribute('aria-labelledby', 'hist-t');
hist.innerHTML = `<div class="m-card small"><button type="button" class="x" aria-label="Close" data-close>&times;</button><h3 id="hist-t">Purchase history</h3>
  <p class="m-desc">Every purchase made on this device is listed here. Stripe also emails you a receipt for each order.</p><div id="hist-list"></div></div>`;
document.body.appendChild(hist);
document.addEventListener('click', e => {
  if (e.target.closest('[data-hist]')) { e.preventDefault(); let o = []; try { o = JSON.parse(localStorage.getItem('evs-orders')) || [] } catch (x) {}
    $('#hist-list').innerHTML = o.length ? o.map(x => `<div class="li"><div><b>${esc(x.id)}</b><span>${esc(x.date)}</span></div><span class="lp">${esc(x.total)}</span></div>`).join('') : '<p class="empty">No purchases yet.</p>';
    hist._from = document.activeElement; hist.hidden = false; document.body.classList.add('lock'); hist.querySelector('.x').focus() }
  if (!hist.hidden && (e.target.closest('[data-close]') || e.target === hist)) { hist.hidden = true; document.body.classList.remove('lock'); hist._from && hist._from.focus() }
});

const run = () => { compare(); apply() };
run(); new MutationObserver(() => setTimeout(run, 0)).observe($('#shop'), { childList: true });
})();
document.documentElement.classList.remove('ly-wait');
