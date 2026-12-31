// The cosmetics page (/shop): every item in the catalogue, searchable, each with a 3D preview (player3d.js).
// Everything is free for every Evade player, so there is nothing to buy: no prices, no cart, no account.
(() => {
"use strict";
const one = (s, r = document) => r.querySelector(s);
const all = (s, r = document) => Array.from(r.querySelectorAll(s));
const esc = s => String(s == null ? "" : s).replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const grid = one("#shopGrid");
if (!grid) return;
// The 3D player and the catalogue helpers live in player3d.js, shared with the home page's wardrobe.
const { CATALOG_URLS, LOCAL, CATS, CAT_LABEL, RARITIES, RARITY_LABEL, RARITY_COLOR, BACK_VIEW, normItem, detailsOf, hasWebGL, loadSV, defaultSkin, stageBackground, dress, pose, emoteAnimation, resetBody, ANIMS, enhanceViewer, pixelRatioFor } = window.EvadePlayer;


// Small line icons, used when an item has no picture and 3D isn't available.
const GLYPH = {
  outfits: "M8 3h8l1 4 3 2-2 5-2-1v8H8v-8l-2 1-2-5 3-2z", capes: "M7 3h10l2 18-7-3-7 3z", wings: "M12 7C9 3 4 3 2 5c2 1 3 3 3 5-1 3 1 6 7 9 6-3 8-6 7-9 0-2 1-4 3-5-2-2-7-2-10 2z",
  hats: "M4 17h16M7 17V8a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v9M7 13h10", masks: "M3 8c3-2 15-2 18 0 0 6-3 9-6 9-1.5 0-2-2-3-2s-1.5 2-3 2c-3 0-6-3-6-9zM8 11h2M14 11h2",
  back: "M8 7V5a4 4 0 0 1 8 0v2M6 7h12v13H6zM9 12h6", auras: "M12 2v4M12 18v4M2 12h4M18 12h4M5 5l3 3M16 16l3 3M5 19l3-3M16 8l3-3",
  trails: "M3 20c4-1 6-4 8-8s5-7 10-8M6 14h.01M10 18h.01M14 9h.01", pets: "M7 14c-2 0-3 2-3 4s2 3 4 2l4-1 4 1c2 1 4 0 4-2s-1-4-3-4M8 9a1.5 2 0 1 0 0 .1M16 9a1.5 2 0 1 0 0 .1M12 7a1.5 2 0 1 0 0 .1",
  emotes: "M8 13V5a1.5 1.5 0 0 1 3 0v6m0-1V3.5a1.5 1.5 0 0 1 3 0V11m0-1V5a1.5 1.5 0 0 1 3 0v9a7 7 0 0 1-7 7c-3 0-5-2-7-5l-2-3a1.5 1.5 0 0 1 2.5-1.5L8 14",
  killfx: "M12 2l2 6 6-2-4 5 5 3-6 1 1 6-4-4-4 4 1-6-6-1 5-3-4-5 6 2z", winfx: "M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0zM7 6H4a3 3 0 0 0 3 4M17 6h3a3 3 0 0 1-3 4", skins: "M14 3h7v7L9 22l-3-3-3 3-1-1 3-3-3-3z",
  partner: "M12 2l3 6 7 1-5 5 1 7-6-3-6 3 1-7-5-5 7-1z",
};
const glyph = cat => `<svg class="glyph" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${GLYPH[cat] || GLYPH.partner}"/></svg>`;

const state = { items: [], byId: new Map(), cat: "", q: "", rarity: "", sort: "featured", thumbs: new Map() };

// ---------------------------------------------------------------- catalogue
// The raw catalogue, shared with store.js (the store front above the grid) so the page fetches it once.
let shareCatalog;
window.evadeCatalog = new Promise(res => { shareCatalog = res; });
async function loadCatalog() {
  try { return await loadCatalogFrom(); } finally { shareCatalog(null); }
}
async function loadCatalogFrom() {
  for (const url of CATALOG_URLS) {
    try {
      const r = await fetch(url, { headers: { accept: "application/json" } });
      if (!r.ok) continue;
      const data = await r.json();
      shareCatalog(data);
      // exclusive items (granted by hand to single accounts) and partner servers' items (site-src/parked) are never listed or opened in the store
      const items = (Array.isArray(data.items) ? data.items : []).filter(r => !(r && (r.exclusive || r.partner))).map(normItem).filter(Boolean);
      if (!items.length) continue;
      return { items };
    } catch (e) { /* try the next */ }
  }
  return { items: [] };
}

// ---- thumbnails: the catalogue's thumb.png; without one, a hidden viewer renders a picture, one item at a time
let thumbViewer = null, thumbQueue = Promise.resolve();
function thumbFor(item) {
  if (item.image) return Promise.resolve(item.image);
  if (state.thumbs.has(item.id)) return state.thumbs.get(item.id);
  const p = thumbQueue = thumbQueue.then(async () => {
    if (!hasWebGL()) return null;
    const sv = await loadSV();
    if (!thumbViewer) {
      const canvas = document.createElement("canvas");
      thumbViewer = new sv.SkinViewer({ canvas, width: 300, height: 300, pixelRatio: 2, skin: defaultSkin(), model: "default",
        preserveDrawingBuffer: true, renderPaused: true, enableControls: false });
    }
    thumbViewer.loadBackground(stageBackground(RARITY_COLOR[item.rarity] || "#e11d2e"));
    await dress(thumbViewer, item);
    pose(thumbViewer, item.cat, BACK_VIEW.has(item.cat));
    thumbViewer.render();
    return thumbViewer.canvas.toDataURL("image/webp", .9);
  }).catch(() => null);
  state.thumbs.set(item.id, p);
  return p;
}
// Without WebGL the detail view shows the thumbnail picture instead.
const stillFor = item => Promise.resolve(item.image || null);

// ---------------------------------------------------------------- catalogue view
const cats = one("#shopCats"), count = one("#shopCount"), empty = one("#shopEmpty");
function inCat(it, cat) { return !cat || (cat === "partner" ? !!it.partner : it.cat === cat); }
function renderCats() {
  const n = c => state.items.filter(i => inCat(i, c)).length;
  cats.innerHTML = [["", "All"], ...CATS].map(([k, label]) => {
    const c = n(k);
    return `<button class="tab${state.cat === k ? " on" : ""}" role="tab" aria-selected="${state.cat === k}" data-cat="${k}">${esc(label)}${k && !c ? '<span class="soon">Soon</span>' : `<small>${c}</small>`}</button>`;
  }).join("");
}
function card(it) {
  return `<button class="card item-card" type="button" data-id="${esc(it.id)}" data-r="${it.rarity}">
    <span class="item-thumb">${glyph(it.cat)}</span>
    <span class="item-body"><span class="rarity" data-r="${it.rarity}">${esc(RARITY_LABEL[it.rarity])}</span><span class="item-name">${esc(it.name)}</span>
    <span class="item-row"><span class="item-cat">${esc(it.partner ? it.partner.name : CAT_LABEL[it.cat])}</span></span></span></button>`;
}
// Thumbnails are smooth renders (antialiased, 128-256 px a frame). Blown up 2x or more on the screen's own pixels (any
// phone, a retina desktop) they are drawn pixel for pixel (nearest), which keeps the texels sharp instead of blurring
// them; at smaller steps (a 1x desktop) smooth scaling looks better than uneven blocks.
function crisp(img) {
  const box = img.getBoundingClientRect().width;
  if (!box || !img.naturalWidth) return;
  img.classList.toggle("px", box * (window.devicePixelRatio || 1) / img.naturalWidth >= 1.9);
}
let crispT = 0;
addEventListener("resize", () => { clearTimeout(crispT); crispT = setTimeout(() => all(".item-thumb img.ok, #itemStill").forEach(crisp), 150); });
let io = null, playIO = null;
// The grid grows by a page at a time, so the footer stays in reach (379 cards are some 60 phone screens).
const PAGE = matchMedia("(max-width: 760px)").matches ? 24 : 48;
const moreBtn = document.createElement("button");
moreBtn.type = "button"; moreBtn.className = "btn btn-ghost shop-more"; moreBtn.hidden = true; grid.after(moreBtn);
let rest = [];
const nextPage = () => {
  const from = grid.children.length;
  grid.insertAdjacentHTML("beforeend", rest.splice(0, PAGE).map(card).join(""));
  moreBtn.hidden = !rest.length;
  moreBtn.textContent = `Show ${Math.min(PAGE, rest.length)} more`;
  return [...grid.children].slice(from);
};
let watch = () => {};
moreBtn.addEventListener("click", () => { const fresh = nextPage(); watch(fresh); if (fresh[0]) fresh[0].focus({ preventScroll: true }); });
function renderGrid() {
  const q = state.q.trim().toLowerCase();
  let list = state.items.filter(i => (!state.ids || state.ids.has(i.id)) && inCat(i, state.cat) && (!state.rarity || i.rarity === state.rarity) && (!q || q.split(/\s+/).every(w => i.search.includes(w))));
  if (state.sort === "name") list.sort((a, b) => a.name.localeCompare(b.name));
  else list.sort((a, b) => a.order - b.order);
  grid.innerHTML = ""; rest = list.slice(); const first = nextPage();
  count.textContent = state.items.length ? `${list.length} item${list.length === 1 ? "" : "s"}${state.idsLabel ? " in " + state.idsLabel : state.cat ? " in " + CAT_LABEL[state.cat] : ""}` : "";
  const clr = one("#shopIdsClear");
  if (clr) { clr.hidden = !state.ids; clr.textContent = state.ids ? "Show every item" : ""; }
  empty.hidden = list.length > 0;
  if (!list.length) {
    one("#shopEmptyText").textContent = !state.items.length ? "The catalogue couldn't be loaded. Please try again later."
      : state.cat && !state.items.some(i => inCat(i, state.cat)) ? `${CAT_LABEL[state.cat]} are on the way. Check back soon.`
      : "No cosmetics match. Try another category or clear the search.";
  }
  // Thumbnails, rendered as the cards scroll into view.
  if (io) io.disconnect();
  const fill = el => {
    const it = state.byId.get(el.dataset.id);
    const show = src => {
      if (!src) return;
      const t = el.querySelector(".item-thumb"), g = t.querySelector(".glyph"); const img = new Image(); img.decoding = "async";
      img.alt = ""; // the card's own text (rarity, name, category) is its name for screen readers
      // an animated item's thumb.png is a strip of square frames, one per texture frame: play it (stepped, at the
      // texture's frametime from item.json). The picture stays hidden until it is laid out, so a strip never flashes
      // squashed, and it fades in without moving anything (the box has its size already).
      img.onload = () => {
        const n = Math.round(img.naturalHeight / img.naturalWidth);
        if (n >= 2 && img.naturalHeight === n * img.naturalWidth) {
          t.classList.add("strip"); img.style.setProperty("--n", n);
          const dur = () => { const an = it.animation || {}, ft = Math.max(.5, +an.frametime || 1); img.style.setProperty("--dur", (n * ft * .05).toFixed(2) + "s"); };
          dur(); detailsOf(it).then(dur);
        }
        crisp(img); img.classList.add("ok");
      };
      img.src = src; g ? g.replaceWith(img) : t.prepend(img);
    };
    (hasWebGL() ? thumbFor(it) : stillFor(it)).then(show);
  };
  if ("IntersectionObserver" in window) {
    io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { io.unobserve(e.target); fill(e.target); } }), { rootMargin: "200px" });
    // animated thumbnails only play while their card is on screen (hundreds of looping strips cost phones a lot)
    if (playIO) playIO.disconnect();
    playIO = new IntersectionObserver(es => es.forEach(e => e.target.classList.toggle("off", !e.isIntersecting)), { rootMargin: "100px" });
    watch = els => els.forEach(el => { io.observe(el); playIO.observe(el); });
  } else watch = els => els.forEach(fill);
  watch(first);
}
cats.addEventListener("click", e => {
  const b = e.target.closest("[data-cat]");
  if (!b) return;
  state.cat = b.dataset.cat; state.ids = null; state.idsLabel = ""; renderCats(); renderGrid();
});
one("#shopSearch").addEventListener("input", e => { state.q = e.target.value; renderGrid(); });
one("#shopRarity").addEventListener("change", e => { state.rarity = e.target.value; renderGrid(); });
one("#shopSort").addEventListener("change", e => { state.sort = e.target.value; renderGrid(); });
all("[data-cat-jump]").forEach(b => b.addEventListener("click", () => {
  state.cat = b.dataset.catJump; renderCats(); renderGrid();
  one("#shop").scrollIntoView({ behavior: "smooth", block: "start" });
}));

// ---------------------------------------------------------------- item detail
const modal = one("#itemModal"), stage = one("#itemStage"), canvas = one("#itemCanvas"), still = one("#itemStill");
const loading = one("#itemLoading"), controls = one("#itemControls"), hint = one("#itemHint");
let viewer = null, current = null, lastFocus = null, fxRaf = 0, backView = false;
function sizeViewer() {
  if (viewer && stage.clientWidth) {
    const pr = pixelRatioFor(stage.clientWidth, stage.clientHeight);
    if (viewer.pixelRatio !== pr) viewer.pixelRatio = pr;
    viewer.setSize(stage.clientWidth, stage.clientHeight);
  }
  frameStage();
  if (viewer && current && viewer._item === current && !modal.hidden) pose(viewer, current.cat, backView); // refit
}
// The pose buttons and the hint sit over the bottom of the stage: the picture is moved up so the model is framed in the
// space above them (and scaled to fit it, see pose()), and the canvas fades out just above them (shop.css), so nothing
// is ever drawn over the buttons or the hint, on a phone or a desktop.
function stageBand() {
  if (controls.hidden) return 0;
  const s = stage.getBoundingClientRect(), c = controls.getBoundingClientRect();
  return Math.max(0, Math.round(s.bottom - c.top + 10));
}
function frameStage() {
  if (!viewer || !stage.clientWidth) return;
  const band = stageBand(), W = stage.clientWidth, H = stage.clientHeight;
  stage.style.setProperty("--band", band + "px");
  if (band) viewer.camera.setViewOffset(W, H, 0, band / 2, W, H); else viewer.camera.clearViewOffset();
  viewer.camera.updateProjectionMatrix();
  viewer._fit = H > 0 ? Math.max(.5, (H - band) / H) : 1;
}
function fxLoop() {
  cancelAnimationFrame(fxRaf);
  const t0 = performance.now();
  const step = now => { if (viewer && viewer._tick) viewer._tick((now - t0) / 1000 + 1.3); fxRaf = requestAnimationFrame(step); };
  if (viewer && viewer._tick) fxRaf = requestAnimationFrame(step);
}
function setAnim(sv, name) {
  try { viewer.playerObject.resetJoints(); } catch (e) { /* older skinview3d */ }
  resetBody(viewer);
  viewer.animation = name === "emote" && current && current.emote ? emoteAnimation(sv, current.emote) : new sv[ANIMS[name] || ANIMS.idle]();
  if (name === "walk" || name === "run") viewer.animation.speed = .8;
  (viewer._motion || (viewer._motion = { moving: 0 })).moving = name === "run" || name === "fly" ? 2 : name === "walk" ? 1 : 0;
  all("[data-anim]", controls).forEach(b => { b.classList.toggle("on", b.dataset.anim === name); b.setAttribute("aria-pressed", String(b.dataset.anim === name)); });
}
async function openItem(id, push = true) {
  const it = state.byId.get(id);
  if (!it) return;
  current = it;
  lastFocus = document.activeElement;
  if (modal.hidden && window.evadeLock) evadeLock(true);
  modal.hidden = false;
  document.documentElement.classList.add("modal-open");
  modal.style.setProperty("--rc", RARITY_COLOR[it.rarity]);
  stage.style.setProperty("--rc", RARITY_COLOR[it.rarity]);
  const r = one("#itemRarity"); r.textContent = RARITY_LABEL[it.rarity]; r.dataset.r = it.rarity;
  one("#itemCat").textContent = CAT_LABEL[it.cat];
  one("#itemName").textContent = it.name;
  one("#itemDesc").textContent = it.desc;
  detailsOf(it).then(() => { if (current === it) one("#itemDesc").textContent = it.desc; });
  const pp = one("#itemPartner");
  pp.hidden = !it.partner;
  if (it.partner) pp.innerHTML = `<b>Partner item from ${esc(it.partner.name)}.</b> ${esc(it.partnerHow || "Earned on the partner server.")}`;
  if (push) history.replaceState(null, "", "#item=" + encodeURIComponent(it.id));
  one(".item-close", modal).focus({ preventScroll: true });

  backView = BACK_VIEW.has(it.cat);
  if (!hasWebGL()) return showStill(it);
  canvas.hidden = false; still.hidden = true; loading.hidden = false; loading.textContent = "Loading 3D preview…";
  controls.hidden = false; hint.hidden = false;
  let sv;
  try { sv = await loadSV(); } catch (e) { return showStill(it); }
  if (current !== it || modal.hidden) return;
  if (!viewer) {
    const w = stage.clientWidth || 400, h = stage.clientHeight || 400;
    viewer = new sv.SkinViewer({ canvas, width: w, height: h, pixelRatio: pixelRatioFor(w, h), skin: defaultSkin(), model: "default" });
    try { enhanceViewer(viewer); } catch (e) { /* the plain skinview3d look still works */ }
    viewer.controls.enablePan = false;
    viewer.autoRotateSpeed = .8;
    addEventListener("resize", sizeViewer);
  } else viewer.renderPaused = false;
  sizeViewer();
  viewer.loadBackground(stageBackground(RARITY_COLOR[it.rarity] || "#e11d2e", 512, 512));
  await dress(viewer, it);
  if (current !== it) return;
  viewer.resetCameraPose();
  pose(viewer, it.cat, backView);
  viewer.autoRotate = false;
  // one filled state (the pose); Back/Front is a plain switch and Spin an outlined toggle, so only one looks selected
  all("[data-rotate]", controls).forEach(b => { b.classList.remove("pressed"); b.setAttribute("aria-pressed", "false"); });
  all("[data-view]", controls).forEach(b => { b.textContent = backView ? "Front" : "Back"; });
  one("[data-anim=emote]", controls).hidden = !it.emote;
  setAnim(sv, it.emote ? "emote" : it.cat === "capes" || it.cat === "trails" ? "walk" : "idle");
  fxLoop();
  loading.hidden = true;
}
async function showStill(it) {
  canvas.hidden = true; controls.hidden = true; hint.hidden = true;
  const src = await stillFor(it);
  await detailsOf(it);
  if (current !== it) return;
  if (src) {
    still.classList.remove("strip", "px");
    still.onload = () => {
      const n = Math.round(still.naturalHeight / still.naturalWidth);
      if (n >= 2 && still.naturalHeight === n * still.naturalWidth) {
        const an = it.animation || {}, ft = Math.max(.5, +an.frametime || 1);
        still.classList.add("strip"); still.style.setProperty("--n", n); still.style.setProperty("--dur", (n * ft * .05).toFixed(2) + "s");
      }
      crisp(still);
    };
    still.src = src; still.alt = it.name; still.hidden = false; loading.hidden = true;
  }
  else { still.hidden = true; loading.hidden = false; loading.innerHTML = glyph(it.cat) + "<br>3D preview needs WebGL"; }
}
function closeItem() {
  if (modal.hidden) return;
  modal.hidden = true; current = null;
  document.documentElement.classList.remove("modal-open");
  if (window.evadeLock) evadeLock(false);
  cancelAnimationFrame(fxRaf);
  if (viewer) viewer.renderPaused = true;
  if (/^#item=/.test(location.hash)) history.replaceState(null, "", location.pathname + location.search);
  if (lastFocus && lastFocus.focus) lastFocus.focus({ preventScroll: true });
}
grid.addEventListener("click", e => { const c = e.target.closest(".item-card"); if (c) openItem(c.dataset.id); });
// the 3D library (about 480 kB) starts loading as soon as a card is pointed at, so the preview opens sooner
let svWarm = false;
grid.addEventListener("pointerover", e => { if (!svWarm && e.target.closest(".item-card") && hasWebGL()) { svWarm = true; loadSV().catch(() => {}); } }, { passive: true });
all("[data-close]", modal).forEach(b => b.addEventListener("click", closeItem));
addEventListener("keydown", e => {
  if (modal.hidden) return;
  if (e.key === "Escape") closeItem();
  if (e.key === "Tab") { // keep focus inside the dialog
    const f = all("button:not([hidden]):not(:disabled), a[href]", modal).filter(x => x.offsetParent);
    if (!f.length) return;
    if (e.shiftKey && document.activeElement === f[0]) { e.preventDefault(); f[f.length - 1].focus(); }
    else if (!e.shiftKey && document.activeElement === f[f.length - 1]) { e.preventDefault(); f[0].focus(); }
  }
});
controls.addEventListener("click", async e => {
  const b = e.target.closest("button");
  if (!b || !viewer) return;
  const sv = await loadSV();
  if (b.dataset.anim) setAnim(sv, b.dataset.anim);
  else if (b.hasAttribute("data-view")) {
    backView = !backView; viewer.autoRotate = false;
    all("[data-rotate]", controls).forEach(x => { x.classList.remove("pressed"); x.setAttribute("aria-pressed", "false"); });
    viewer.resetCameraPose(); pose(viewer, current.cat, backView);
    b.textContent = backView ? "Front" : "Back";
  } else if (b.hasAttribute("data-rotate")) { viewer.autoRotate = !viewer.autoRotate; b.classList.toggle("pressed", viewer.autoRotate); b.setAttribute("aria-pressed", String(viewer.autoRotate)); }
});
// ---------------------------------------------------------------- for the store front (store.js)
// Opens an item, or narrows the grid to a collection or bundle (ids) and scrolls to it.
window.evadeShop = {
  openItem: id => openItem(id),
  show(label, ids, cat) {
    state.ids = ids ? new Set(ids) : null; state.idsLabel = ids ? label : ""; state.cat = cat || "";
    renderCats(); renderGrid();
    one("#shop").scrollIntoView({ behavior: "smooth", block: "start" });
  },
};
addEventListener("click", e => { if (e.target.closest("#shopIdsClear")) window.evadeShop.show("", null); });

// ---------------------------------------------------------------- start
(async () => {
  grid.innerHTML = '<div class="skeleton"></div>'.repeat(6);
  const cat = await loadCatalog();
  state.items = cat.items;
  state.byId = new Map(cat.items.map(i => [i.id, i]));
  const want = (location.hash.match(/^#cat=([a-z]+)/) || [])[1];
  if (want && CAT_LABEL[want]) state.cat = want;
  renderCats(); renderGrid();
  const fromLink = () => { const item = (location.hash.match(/^#item=(.+)$/) || [])[1]; if (item) openItem(decodeURIComponent(item), false); };
  fromLink(); addEventListener("hashchange", fromLink);
})();
})();
