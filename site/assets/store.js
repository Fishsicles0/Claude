// Evade Cosmetics store front: the rotating featured banner, categories, bundles and collections above the item grid.
// Reads /cosmetics/store.json (scripts/build-cosmetics-store.py) and /cosmetics/catalog.json; every picture is the item's
// own thumb.png (animated items: a strip of square frames, stepped through in CSS). Opening an item or narrowing the
// grid goes through window.evadeShop (shop.js). Everything is free, so there are no prices here.
(() => {
"use strict";
const root = document.getElementById("storeFront");
if (!root) return;
const esc = s => String(s == null ? "" : s).replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
const CAT_OF = { OUTFIT: "outfits", WINGS: "wings", CAPE: "capes", HAT: "hats", MASK: "masks", BACK: "back", PET: "pets", AURA: "auras", TRAIL: "trails",
  EMOTE: "emotes", KILL_EFFECT: "killfx", WIN_EFFECT: "winfx", ITEM_SKIN: "skins" };

let byId = new Map();
const thumb = id => {
  const it = byId.get(id);
  // still items have a 512 px retina picture: on 3x-class screens (phones) use it, so small pictures stay sharp there;
  // the 128 px thumb.png is already enough for 1x and 2x screens and costs a fraction of the bytes
  const hd = devicePixelRatio > 2 && it && it.thumbHd && typeof it.thumbHd.file === "string" && /^[\w.-]+\.png$/.test(it.thumbHd.file) ? it.thumbHd : null;
  if (hd) return "/cosmetics/" + encodeURIComponent(id) + "/" + hd.file + (hd.sha256 ? "?v=" + String(hd.sha256).slice(0, 12) : "");
  // animated items: the 512 px frame strip on any retina screen (the 168-256 px strip looks soft there)
  const an = devicePixelRatio > 1 && it && it.thumbAnim && typeof it.thumbAnim.file === "string" && /^[\w.-]+\.png$/.test(it.thumbAnim.file) ? it.thumbAnim : null;
  if (an) return "/cosmetics/" + encodeURIComponent(id) + "/" + an.file + (an.sha256 ? "?v=" + String(an.sha256).slice(0, 12) : "");
  const sha = it && it.assets && it.assets.files && it.assets.files["thumb.png"];
  return "/cosmetics/" + encodeURIComponent(id) + "/thumb.png" + (sha ? "?v=" + sha.slice(0, 12) : "");
};
// One item picture: a still image, or its frames played in a square window once the strip has loaded.
const art = (id, cls = "") => `<span class="sf-art ${cls}" data-art="${esc(id)}"><span class="sf-win"><img alt="" loading="lazy" decoding="async" src="${thumb(id)}"></span></span>`;
// The small category icons: the item's one-frame picture. Their full animations were 2.4 MB for thirteen icons.
const still = id => `<span class="sf-art" data-art="${esc(id)}"><span class="sf-win"><img alt="" loading="lazy" decoding="async" src="/cosmetics/${encodeURIComponent(id)}/still.webp?${thumb(id).split("?")[1] || ""}"></span></span>`;
function wireArt(scope) {
  scope.querySelectorAll(".sf-art img").forEach(img => {
    const done = () => {
      const n = Math.round(img.naturalHeight / img.naturalWidth);
      if (n >= 2 && img.naturalHeight === n * img.naturalWidth) {
        img.closest(".sf-art").classList.add("strip");
        img.style.setProperty("--n", n);
        img.style.setProperty("--dur", (n / 12).toFixed(2) + "s");
      }
      img.classList.add("ok");
    };
    if (img.complete && img.naturalWidth) done(); else img.addEventListener("load", done, { once: true });
  });
}
// A bundle's key art (scripts/build-bundle-art.py): the player wearing the whole set on its stage.
// The website uses the WebP copies where the store lists them (about half the bytes): the banner picks the 800 or
// 1600 px one for the screen, cards the 800 px one. A banner slide's picture after the first waits ("data-" src)
// until that slide is next, so opening /shop doesn't download every slide's key art at once.
const keyArt = (b, file, cls = "") => {
  if (!(b && b.art && b.art[file])) return "";
  const url = f => `/cosmetics/_store/${encodeURIComponent(b.id)}/${f}?v=${esc(b.art[f])}`;
  const eager = cls.includes("eager"), banner = file === "hero.jpg", later = banner && !eager ? "data-" : "";
  let src = url(file), set = "";
  if (banner && b.art["hero.webp"] && b.art["hero-800.webp"]) set = `${url("hero-800.webp")} 800w, ${url("hero.webp")} 1600w`;
  else if (!banner && b.art["card.webp"]) src = url("card.webp");
  return `<img class="sf-key ${cls}" alt="" decoding="async"${eager ? ' fetchpriority="high"' : later ? "" : ' loading="lazy"'} ${later}src="${src}"`
    + (set ? ` ${later}srcset="${set}" sizes="(max-width: 640px) 100vw, 1200px"` : "") + ">";
};
const wake = slide => slide && slide.querySelectorAll("img[data-src]").forEach(img => {
  if (img.dataset.srcset) img.srcset = img.dataset.srcset;
  img.src = img.dataset.src;
  img.removeAttribute("data-src"); img.removeAttribute("data-srcset");
});
const stage = (c, inner, cls = "") => `<div class="sf-stage ${cls}" style="--acc:${esc(c.accent)};--top:${esc(c.backdrop[0])};--bot:${esc(c.backdrop[1])}">${inner}</div>`;

function render(store) {
  const cols = new Map(store.collections.map(c => [c.id, c]));
  const setOf = id => store.bundles.find(b => b.collection === id);
  const feat = store.featured.map(id => cols.get(id)).filter(Boolean);
  const slides = feat.map((c, i) => {
    const set = setOf(c.id);
    return `<article class="sf-slide${i === 0 ? " on" : ""}" data-i="${i}" aria-hidden="${i !== 0}">
      ${stage(c, keyArt(set, "hero.jpg", "sf-key-banner" + (i === 0 ? " eager" : "")) || `<div class="sf-heroes">${c.hero.map((h, k) => art(h, "h" + k)).join("")}</div>`, "sf-banner-stage")}
      <div class="sf-copy">
        <h2>${esc(c.name)}</h2>
        <p>${esc(c.tagline)} All free.</p>
        <div class="sf-cta">
          <button class="btn btn-red" type="button" data-col="${esc(c.id)}">View collection</button>
          ${set ? `<button class="btn btn-ghost" type="button" data-bundle="${esc(set.id)}">See the bundle</button>` : ""}
        </div>
      </div>
    </article>`;
  }).join("");
  const dots = feat.map((c, i) => `<button class="sf-dot${i === 0 ? " on" : ""}" type="button" data-go="${i}" aria-label="Show ${esc(c.name)}"><i></i></button>`).join("");
  // Only what the grid lists: store.json's own counts include the exclusive and partner items.
  const listed = slot => [...byId.values()].filter(i => i.slot === slot && !i.exclusive && !i.partner).length;
  const cats = store.categories.map(c => `<button class="sf-cat" type="button" data-cat="${CAT_OF[c.slot] || ""}">${still(c.icon)}<b>${esc(c.name)}</b><small>${listed(c.slot)}</small></button>`).join("");
  const bundle = b => {
    const c = cols.get(b.collection) || { accent: "#e11d2e", backdrop: ["#1b1d24", "#0c0d11"] };
    return `<button class="sf-bundle" type="button" data-bundle="${esc(b.id)}">
      ${stage(c, `` + (keyArt(b, "card.jpg") || `<div class="sf-group">${b.items.slice(0, 4).map((id, k) => art(id, "g" + k)).join("")}</div>`))}
      <span class="sf-name"><b>${esc(b.name)}</b><small>${b.items.length} items · free</small></span></button>`;
  };
  const collection = c => `<button class="sf-col" type="button" data-col="${esc(c.id)}">
      ${stage(c, keyArt(setOf(c.id), "card.jpg") || `<div class="sf-group">${c.hero.slice(0, 3).map((id, k) => art(id, "g" + k)).join("")}</div>`)}
      <span class="sf-name"><b>${esc(c.name)}</b><small>${c.items.length} items</small></span></button>`;
  root.classList.remove("pre");
  root.innerHTML = `
    <div class="sf-banner" role="region" aria-roledescription="carousel" aria-label="Featured collections">
      ${slides}
      <div class="sf-dots">${dots}</div>
      <div class="sf-arrows"><button type="button" class="sf-arrow" data-step="-1" aria-label="Previous">‹</button><button type="button" class="sf-arrow" data-step="1" aria-label="Next">›</button></div>
    </div>
    <div class="sf-head"><h2>Categories</h2></div>
    <div class="sf-cats">${cats}</div>
    <div class="sf-head"><h2>Bundles</h2><p>A whole look, one item per slot. Open one to see every piece.</p></div>
    <div class="sf-row">${store.bundles.map(bundle).join("")}</div>
    <div class="sf-head"><h2>Collections</h2><p>Themed sets: wings, capes, hats, pets, effects and blades that go together.</p></div>
    <div class="sf-row sf-cols">${store.collections.map(collection).join("")}</div>`;
  wireArt(root);

  // the banner: one slide at a time, every 7 seconds unless the pointer is on it (or motion is reduced)
  let at = 0, timer = 0;
  const all = [...root.querySelectorAll(".sf-slide")], dotEls = [...root.querySelectorAll(".sf-dot")];
  const go = i => {
    at = (i + all.length) % all.length;
    wake(all[at]); wake(all[(at + 1) % all.length]);
    all.forEach((s, k) => { s.classList.toggle("on", k === at); s.setAttribute("aria-hidden", String(k !== at)); });
    dotEls.forEach((d, k) => d.classList.toggle("on", k === at));
    restart();
  };
  const restart = () => { clearInterval(timer); if (!reduce && all.length > 1) timer = setInterval(() => go(at + 1), 7000); };
  const banner = root.querySelector(".sf-banner");
  banner.addEventListener("pointerenter", () => clearInterval(timer));
  banner.addEventListener("pointerleave", restart);
  // fetch the second slide's picture once the page has settled, so the first change is instant
  const soon = window.requestIdleCallback || (f => setTimeout(f, 1500));
  addEventListener("load", () => soon(() => wake(all[1])), { once: true });
  if (document.readyState === "complete") soon(() => wake(all[1]));
  restart();

  root.addEventListener("click", e => {
    const t = e.target.closest("[data-go],[data-step],[data-col],[data-bundle],[data-cat]");
    if (!t) return;
    const shop = window.evadeShop;
    if (t.dataset.go) go(+t.dataset.go);
    else if (t.dataset.step) go(at + +t.dataset.step);
    else if (t.dataset.col && shop) { const c = cols.get(t.dataset.col); shop.show(c.name + " Collection", c.items); }
    else if (t.dataset.bundle) openBundle(store, cols, t.dataset.bundle);
    else if (t.dataset.cat !== undefined && shop) shop.show("", null, t.dataset.cat);
  });
}

// A bundle: every piece on its stage, then Open on any of them (the 3D view) and how to wear the set in game.
function openBundle(store, cols, id) {
  const b = store.bundles.find(x => x.id === id);
  if (!b) return;
  const c = cols.get(b.collection) || { accent: "#e11d2e", backdrop: ["#1b1d24", "#0c0d11"], name: "" };
  let dlg = document.getElementById("sfBundle");
  if (!dlg) {
    dlg = document.createElement("dialog");
    dlg.id = "sfBundle";
    dlg.className = "sf-dialog";
    document.body.append(dlg);
    dlg.addEventListener("close", () => { if (window.evadeLock) evadeLock(false); });
    dlg.addEventListener("click", e => {
      if (e.target === dlg || e.target.closest("[data-close]")) dlg.close();
      const it = e.target.closest("[data-item]");
      if (it && window.evadeShop) { dlg.close(); window.evadeShop.openItem(it.dataset.item); }
      const all = e.target.closest("[data-all]");
      if (all && window.evadeShop) { dlg.close(); setTimeout(() => window.evadeShop.show(b.name, b.items), 40); } // after the page is let go again
    });
  }
  dlg.innerHTML = `<div class="sf-sheet">
    <button class="sf-x" type="button" data-close aria-label="Close">×</button>
    ${stage(c, keyArt(b, "hero.jpg", "eager") || `<div class="sf-pieces">${b.items.map((x, k) => art(x, "p" + k)).join("")}</div>`, "sf-dialog-stage")}
    <div class="sf-info">
      <h2>${esc(b.name)}</h2>
      <p>${esc(b.description)} Free, like every Evade cosmetic.</p>
      <ul class="sf-list">${b.items.map(x => {
        const it = byId.get(x) || { name: x, slot: "" };
        return `<li><button type="button" data-item="${esc(x)}">${art(x)}<span><b>${esc(it.name)}</b><small>${esc(String(it.slot || "").replace(/_/g, " ").toLowerCase())}</small></span><em>3D ›</em></button></li>`;
      }).join("")}</ul>
      <p class="sf-how">Wear it: in the <b>Evade Launcher</b>, open Cosmetics and press <b>Equip all</b> on this bundle. Or pick each piece in the in-game <b>Wardrobe</b>.</p>
      <button class="btn btn-ghost" type="button" data-all>Show these in the grid</button>
    </div></div>`;
  wireArt(dlg);
  if (window.evadeLock) evadeLock(true);
  dlg.showModal();
}

// The catalogue: the one shop.js already loads (window.evadeCatalog), so /shop doesn't download it twice.
const catalog = () => Promise.resolve(window.evadeCatalog).then(c => c && c.items && c.items.length ? c : fetch("/cosmetics/catalog.json").then(r => r.json()));
Promise.all([fetch("/cosmetics/store.json").then(r => r.json()), catalog()])
  .then(([store, cat]) => { byId = new Map((cat.items || []).map(i => [i.id, i])); render(store); })
  .catch(() => { root.hidden = true; });
})();
