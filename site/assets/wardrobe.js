// The 3D wardrobe on the home page: your own skin, wearing any mix of Evade's cosmetics. The 3D engine is player3d.js,
// shared with the cosmetics page, and loads when the section comes near the screen.
(() => {
"use strict";
const root = document.querySelector("#wardrobe");
if (!root) return;
const one = (s, r = root) => r.querySelector(s), all = (s, r = root) => [...r.querySelectorAll(s)];
const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
const stage = one("#wdStage"), grid = one("#wdGrid"), note = one("#wdNote"), tabs = one("#wdTabs"), worn = one("#wdWorn");
const calm = matchMedia("(prefers-reduced-motion: reduce)");
const CATS = [["capes", "Capes"], ["wings", "Wings"], ["hats", "Hats"], ["masks", "Masks"], ["back", "Back"], ["outfits", "Outfits"], ["auras", "Auras"], ["pets", "Pets"], ["emotes", "Emotes"]];
let P = null, sv = null, viewer = null, items = [], byId = new Map(), cat = "capes", look = [], moving = calm.matches ? "idle" : "walk", back = true, env = "studio", emote = null, visible = false, starting = null;

const say = (t, bad) => { note.textContent = t; note.classList.toggle("bad", !!bad); };
const script = src => new Promise((ok, no) => { if (window.EvadePlayer) return ok(); const s = document.createElement("script"); s.src = src; s.onload = ok; s.onerror = no; document.head.append(s); });

// ---------------------------------------------------------------- light: the scene behind, and what colour falls on you
const LIGHT = {
  studio: { key: [1.04, 1, .95, .62], fill: [.55, .62, .78, .22], all: [1, 1, 1, .44] },
  overworld: { img: "overworld", key: [1.1, 1, .84, .78], fill: [.5, .68, 1, .3], all: [.95, 1, 1.05, .5] },
  nether: { img: "nether", key: [1.2, .55, .3, .7], fill: [1.1, .25, .12, .4], all: [1, .72, .62, .4] },
  end: { img: "end", key: [.86, .78, 1.1, .5], fill: [.75, .35, 1.1, .42], all: [.82, .8, 1, .36] },
};
const pics = new Map();
const picture = n => { if (!pics.has(n)) pics.set(n, new Promise((ok, no) => { const i = new Image(); i.onload = () => ok(i); i.onerror = no; i.src = `/assets/light-${n}.webp`; })); return pics.get(n); };
async function light() {
  const want = env, L = LIGHT[want];
  const img = L.img ? await picture(L.img).catch(() => null) : null;
  if (want !== env || !viewer) return;
  const w = Math.min(1280, stage.clientWidth), h = Math.round(w * stage.clientHeight / stage.clientWidth), c = document.createElement("canvas"); c.width = w; c.height = h;
  const g = c.getContext("2d");
  if (img) { const k = Math.max(w / img.width, h / img.height); g.drawImage(img, (w - img.width * k) / 2, (h - img.height * k) / 2, img.width * k, img.height * k); g.fillStyle = "rgba(6,7,10,.34)"; g.fillRect(0, 0, w, h); }
  else { g.fillStyle = "#0d0f15"; g.fillRect(0, 0, w, h); const r = g.createRadialGradient(w * .5, h * .44, 0, w * .5, h * .44, h * .75); r.addColorStop(0, "#2a2e3a"); r.addColorStop(1, "rgba(13,15,21,0)"); g.fillStyle = r; g.fillRect(0, 0, w, h); }
  const f = g.createLinearGradient(0, h * .72, 0, h); f.addColorStop(0, "rgba(6,7,10,0)"); f.addColorStop(1, "rgba(6,7,10,.6)"); g.fillStyle = f; g.fillRect(0, 0, w, h);
  viewer.loadBackground(c);
  const set = (l, v) => { if (l) { l.color.setRGB(v[0], v[1], v[2]); l.intensity = v[3] * Math.PI; } };
  set(viewer.globalLight, L.all); if (viewer._lights) { set(viewer._lights[0], L.key); set(viewer._lights[1], L.fill); }
}

// ---------------------------------------------------------------- the player
function size() {
  if (!viewer || !stage.clientWidth) return;
  viewer.pixelRatio = P.pixelRatioFor(stage.clientWidth, stage.clientHeight); viewer.setSize(stage.clientWidth, stage.clientHeight); light();
}
function face() { viewer.autoRotate = false; viewer.resetCameraPose(); viewer._item = null; P.pose(viewer, "wardrobe", back); viewer.playerWrapper.position.set(0, stage.clientWidth < 560 ? -2 : -2.5, 0); viewer.zoom = stage.clientWidth < 560 ? .45 : .58; one("#wdSide").textContent = back ? "See the front" : "See the back"; }
function anim() {
  if (!viewer) return;
  try { viewer.playerObject.resetJoints(); } catch (e) { /* older skinview3d */ }
  P.resetBody(viewer);
  viewer.animation = emote && emote.emote ? P.emoteAnimation(sv, emote.emote) : new sv[P.ANIMS[moving]]();
  if (moving === "walk" && !emote) viewer.animation.speed = .7;
  (viewer._motion || (viewer._motion = { moving: 0 })).moving = moving === "walk" && !emote ? 1 : 0;
  all("[data-move]").forEach(b => b.setAttribute("aria-pressed", String(!emote && b.dataset.move === moving)));
}
let raf = 0, t0 = 0;
function loop(now) { raf = requestAnimationFrame(loop); if (viewer && viewer._tick) viewer._tick((now - t0) / 1000 + 1.3); }
function run() { if (!viewer) return; viewer.renderPaused = !visible; if (visible && !raf) { t0 = t0 || performance.now(); raf = requestAnimationFrame(loop); } else if (!visible && raf) { cancelAnimationFrame(raf); raf = 0; } }
async function start() {
  await script(root.dataset.engine);
  P = window.EvadePlayer;
  await load();
  if (!P.hasWebGL()) { root.classList.add("flat"); say("3D needs WebGL, which this browser has switched off. Every cosmetic is still listed here."); return; }
  sv = await P.loadSV();
  const canvas = one("canvas", stage), w = stage.clientWidth, h = stage.clientHeight;
  viewer = new sv.SkinViewer({ canvas, width: w, height: h, pixelRatio: P.pixelRatioFor(w, h), skin: P.defaultSkin(), model: "default" });
  try { P.enhanceViewer(viewer); } catch (e) { /* the plain look still works */ }
  viewer.controls.enablePan = false; viewer.controls.enableZoom = false; viewer.controls.enableDamping = true; viewer.controls.dampingFactor = .06; viewer.controls.rotateSpeed = .75;
  new ResizeObserver(size).observe(stage);
  await light(); await redress(); face(); anim(); run();
  stage.classList.add("ready");
}
async function redress() {
  if (!viewer) return;
  const got = await P.wear(viewer, look.map(id => byId.get(id)).filter(Boolean));
  if (got === false) return;
  emote = look.map(id => byId.get(id)).find(i => i && i.emote) || null; anim();
}

// An item with no small still picture yet (scripts/build-stills.py) shows its shop picture instead.
grid.addEventListener("error", e => { const t = e.target, i = t.tagName === "IMG" && byId.get(t.closest("button").dataset.id); if (i && i.image && !t.dataset.f) { t.dataset.f = 1; t.src = i.image; } }, true);
// ---------------------------------------------------------------- things to wear
async function load() {
  for (const u of P.CATALOG_URLS) {
    try { const r = await fetch(u); if (!r.ok) continue; const d = await r.json(); items = (d.items || d).filter(i => !i.exclusive && !i.partner).map(P.normItem).filter(Boolean); if (items.length) break; } catch (e) { /* next */ }
  }
  byId = new Map(items.map(i => [i.id, i])); look = look.filter(id => byId.has(id)); draw();
}
function draw() {
  const list = items.filter(i => i.cat === cat);
  all("button", tabs).forEach(b => { const on = b.dataset.cat === cat; b.setAttribute("aria-selected", on); b.tabIndex = on ? 0 : -1; });
  slide();
  grid.setAttribute("aria-label", (CATS.find(c => c[0] === cat) || [])[1] || "");
  grid.innerHTML = list.length ? list.map(i => `<button type="button" data-id="${esc(i.id)}" aria-pressed="${look.includes(i.id)}" title="${esc(i.name)}"><span><img src="/cosmetics/${esc(i.id)}/still.webp" alt="" width="320" height="320" loading="lazy" decoding="async"></span><b>${esc(i.name)}</b></button>`).join("")
    : `<p class="wd-empty">The cosmetics didn't load. <a class="link" href="/shop">Open the full list</a></p>`;
  grid.scrollTop = 0; tell();
}
function tell() {
  const on = look.map(id => byId.get(id)).filter(Boolean);
  worn.innerHTML = on.length ? on.map(i => `<button type="button" data-off="${esc(i.id)}" aria-label="Take off ${esc(i.name)}">${esc(i.name)}<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M7 7l10 10M17 7 7 17"/></svg></button>`).join("") + `<b class="mono">Free</b>` : "<span>Nothing on yet. Pick something below.</span>";
  all("[data-id]", grid).forEach(b => b.setAttribute("aria-pressed", look.includes(b.dataset.id)));
}
function slide() { const b = one('[aria-selected="true"]', tabs), i = one(".wd-ind"); if (b && i) { i.style.transform = `translateX(${b.offsetLeft}px) scaleX(${b.offsetWidth / 100})`; } }
const FACE = { capes: true, wings: true, back: true, hats: false, masks: false, outfits: false, auras: false, pets: false, emotes: false };
function put(id) {
  const it = byId.get(id); if (!it) return;
  const on = !look.includes(id);
  look = look.filter(x => { const o = byId.get(x); return x !== id && o && o.cat !== it.cat && !(it.cat === "outfits" && o.cat === "hats"); }); if (on) look.push(id);
  if (on && viewer && back !== FACE[it.cat]) { back = FACE[it.cat]; face(); }
  tell(); redress(); go();
}
tabs.addEventListener("click", e => { const b = e.target.closest("[data-cat]"); if (b) { cat = b.dataset.cat; draw(); b.scrollIntoView({ block: "nearest", inline: "center", behavior: calm.matches ? "auto" : "smooth" }); } });
tabs.addEventListener("keydown", e => { const d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (!d) return; e.preventDefault(); const l = all("button", tabs), n = l[(l.findIndex(b => b.dataset.cat === cat) + d + l.length) % l.length]; cat = n.dataset.cat; draw(); n.focus(); });
grid.addEventListener("click", e => { const b = e.target.closest("[data-id]"); if (b) put(b.dataset.id); });
worn.addEventListener("click", e => { const b = e.target.closest("[data-off]"); if (b) { put(b.dataset.off); (one("[data-off]", worn) || one('[aria-selected="true"]', tabs)).focus({ preventScroll: true }); } });
stage.addEventListener("click", e => {
  const b = e.target.closest("button"); if (!b || b.type === "submit") return;
  if (b.dataset.move) { moving = b.dataset.move; if (emote) { look = look.filter(id => id !== emote.id); emote = null; tell(); } anim(); }
  else if (b.dataset.env) { env = b.dataset.env; all("[data-env]").forEach(x => x.setAttribute("aria-pressed", x === b)); stage.dataset.env = env; light(); }
  else if (b.id === "wdSide" && viewer) { back = !back; face(); }
});

// ---------------------------------------------------------------- your skin
let turn = 0;
one("#wdForm").addEventListener("submit", async e => {
  e.preventDefault();
  const input = one("#wdName"), name = input.value.trim(), btn = one("#wdForm button"), mine = ++turn;
  if (!/^[A-Za-z0-9_]{1,16}$/.test(name)) { say("A username has up to 16 letters, numbers or underscores.", true); input.focus(); return; }
  btn.disabled = true; say("Fetching the skin");
  await go();
  let text, bad = false;
  try {
    const r = await fetch("/api/skin/" + encodeURIComponent(name));
    if (!r.ok) throw r.status;
    const bmp = await createImageBitmap(await r.blob()), c = document.createElement("canvas"); c.width = bmp.width; c.height = bmp.height; c.getContext("2d").drawImage(bmp, 0, 0);
    if (mine !== turn) return;
    if (viewer) await viewer.loadSkin(c, { model: "auto-detect" });
    text = "That's " + name + ". Now try something on.";
  } catch (s) {
    if (mine !== turn) return;
    if (viewer) await viewer.loadSkin(P.defaultSkin(), { model: "default" });
    bad = true; text = s === 404 ? `No Minecraft account is called ${name}. Showing the default skin.` : s === 429 ? "That was a lot of names. Try again in a minute." : "The skin didn't load, so here's the default one. Try again in a moment.";
  }
  btn.disabled = false; say(text, bad);
});

// ---------------------------------------------------------------- start when it comes near; rest when it's off screen
const go = () => starting || (starting = start().catch(() => { say("The 3D preview didn't load. Refresh to try again.", true); }));
addEventListener("evade:look", e => { look = e.detail.slice(); if (items.length) { tell(); redress(); } });
if (window.evadeLook && window.evadeLook.length) look = window.evadeLook.slice(); else look = ["wyrmspan_wings", "regal_crown"];
new IntersectionObserver(es => { if (es.some(e => e.isIntersecting)) go(); }, { rootMargin: "260px 0px" }).observe(root);
new IntersectionObserver(es => { visible = es[es.length - 1].isIntersecting; run(); }).observe(stage);
addEventListener("resize", slide, { passive: true });
document.fonts && document.fonts.ready.then(slide);
})();
