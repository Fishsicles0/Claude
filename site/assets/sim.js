// The menu and HUD on the home page: the client's own mod list, settings and share codes, running in the page.
// Markup: site-src/sim.html. Data: /assets/sim-mods.json (names, for search) and /assets/mods.json (every setting).
(() => {
"use strict";
const root = document.querySelector("#sim");
if (!root) return;
const one = (s, r = root) => r.querySelector(s), all = (s, r = root) => [...r.querySelectorAll(s)];
const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
const stage = one("#simStage"), win = one("#simWin"), body = one("#simBody"), hud = one("#simHud"), q = one("#simQ"), cats = one("#simCats");
const calm = matchMedia("(prefers-reduced-motion: reduce)");
const phone = matchMedia("(max-width: 760px)");
const S = { mods: [], full: null, on: new Map(), vals: {}, fav: new Set(), recent: [], cat: "all", show: "all", view: "mods", mod: null, open: true, pos: {}, look: [], wp: new Set(["Home"]) };
const byName = new Map();

// ---------------------------------------------------------------- small parts
let toastT = 0;
const say = text => { const t = one("#simToast"); t.textContent = text; t.classList.add("show"); clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove("show"), 2600); };
// Scroll only the menu, never the page behind it.
const toMid = e => { body.scrollTop += e.getBoundingClientRect().top - body.getBoundingClientRect().top - (body.clientHeight - e.offsetHeight) / 2; };
const paint = (html, label) => { body.classList.remove("in"); body.innerHTML = html; body.scrollTop = 0; body.setAttribute("aria-label", label); void body.offsetWidth; body.classList.add("in"); };
const touched = name => { S.recent = [name, ...S.recent.filter(n => n !== name)].slice(0, 20); };
const setOf = (mod, name, def) => (S.vals[mod] && name in S.vals[mod] ? S.vals[mod][name] : def);
const isOn = n => !!S.on.get(n);

// ---------------------------------------------------------------- mods
// The PvP tab: the mods people fight with, whatever group they live in (gui/menu/MenuPage.java).
const PVP = ["Toggle Sprint", "Keystrokes", "CPS", "Reach Display", "Combo Counter", "Target HUD", "Armor HUD", "Potion Effects", "Cooldowns", "Totem Counter", "Item Counter", "Ping", "FPS", "Crosshair", "Hitboxes", "Hit Colour", "Damage Numbers", "1.7 Animations", "No Hurt Cam", "Damage Tint", "TNT Timer", "Shiny Pots", "Particles", "FOV Changer", "Inventory Blur", "Break Guard"];
const mark = (text, term) => {
  const i = term ? text.toLowerCase().indexOf(term) : -1;
  return i < 0 ? esc(text) : esc(text.slice(0, i)) + "<mark>" + esc(text.slice(i, i + term.length)) + "</mark>" + esc(text.slice(i + term.length));
};
const card = (m, term, hit) => `<div class="mc" data-m="${esc(m.name)}"><button class="mc-t" type="button" role="switch" aria-checked="${isOn(m.name)}"><i class="si si-${m.slug}"></i><span><b>${mark(m.name, term)}</b><small>${hit ? "Setting: " + mark(hit, term) : esc(m.desc)}</small></span><i class="sw"></i></button><button class="mc-g" type="button" aria-label="${esc(m.name)} settings"${hit ? ` data-hit="${esc(hit)}"` : ""}><i class="si si-settings"></i></button></div>`;
function drawMods(animate) {
  S.mod = null; cats.hidden = false;
  const term = q.value.trim().toLowerCase(), flat = term.replace(/[\s_.-]+/g, "");
  let list = S.mods.map(m => {
    if (S.show === "on" && !isOn(m.name) || S.show === "off" && isOn(m.name) || S.show === "fav" && !S.fav.has(m.name) || S.show === "recent" && !S.recent.includes(m.name)) return null;
    if (!term) return S.cat === "all" || (S.cat === "pvp" ? PVP.includes(m.name) : m.slug === S.cat) ? { m, r: 0 } : null;
    // a search looks through every group: names first, then descriptions, then the settings inside each mod
    const n = m.name.toLowerCase();
    if (n.replace(/[\s_.-]+/g, "").includes(flat)) return { m, r: n.startsWith(term) ? 0 : 1 };
    const hit = m.sets.find(s => s.toLowerCase().includes(term));
    if (hit) return { m, r: 3, hit };
    return m.desc.toLowerCase().includes(term) ? { m, r: 2 } : null;
  }).filter(Boolean);
  if (!term && S.cat === "pvp" && S.show !== "recent") list.sort((a, b) => PVP.indexOf(a.m.name) - PVP.indexOf(b.m.name));
  if (S.show === "recent") list.sort((a, b) => S.recent.indexOf(a.m.name) - S.recent.indexOf(b.m.name));
  else if (term) list.sort((a, b) => a.r - b.r);
  all("[data-cat]").forEach(b => b.setAttribute("aria-pressed", String(!term && b.dataset.cat === S.cat)));
  const html = list.length ? `<div class="mcs">${list.map(x => card(x.m, term, x.hit)).join("")}</div>`
    : term ? `<div class="sim-none"><b>Nothing matches “${esc(q.value.trim())}”</b>Try a mod, or a setting such as “opacity” or “key”.<br><button class="sim-btn" type="button" data-clear>Clear the search</button></div>`
    : S.show === "fav" ? `<div class="sim-none"><b>No favourites yet</b>Open a mod's settings and press the star to keep it here.<br><button class="sim-btn" type="button" data-clear>Show every mod</button></div>`
    : `<div class="sim-none"><b>${S.show === "recent" ? "You haven't changed anything yet" : "Nothing here"}</b>Pick another group, or show every mod.<br><button class="sim-btn" type="button" data-clear>Show every mod</button></div>`;
  if (animate) paint(html, "Mods"); else { body.classList.remove("in"); body.innerHTML = html; body.scrollTop = 0; body.setAttribute("aria-label", "Mods"); }
}
function toggle(name, want) {
  const on = want === undefined ? !isOn(name) : want;
  S.on.set(name, on); touched(name); syncHud(); syncWorld();
  return on;
}
const DRAWN = new Set(["FPS", "CPS", "Keystrokes", "Coordinates", "Armor HUD", "Cooldowns", "Potion Effects", "Module List", "Clock", "Direction HUD", "Server Address", "Target HUD", "Stopwatch", "Crosshair", "Fullbright", "Color Grading", "Menu Blur", "Zoom", "Waypoints", "Day Counter", "Watermark"]);

// ---------------------------------------------------------------- a mod's settings
const full = () => S.full || (S.full = fetch(root.dataset.mods || "/assets/mods.json").then(r => r.json()).then(d => new Map(d.map(m => [m.name, m.settings]))).catch(() => { S.full = null; return null; }));
const hex = v => /^#[0-9a-f]{6}$/i.test(v) ? v : "#ffffff";
const num = v => { const n = parseFloat(v); return Number.isFinite(n) ? n : 0; };
const stepOf = s => { const span = num(s.max) - num(s.min); const dec = Math.max(...[s.min, s.max, s.default].map(v => (String(v).split(".")[1] || "").length)); return dec ? Math.pow(10, -Math.min(2, dec)) : span <= 5 ? .05 : 1; };
const show = (s, v) => String(+num(v).toFixed(2));
async function openMod(name, focusOn) {
  const m = byName.get(name); if (!m) return;
  S.mod = name; cats.hidden = true;
  const list = ((await full()) || new Map()).get(name);
  if (S.mod !== name) return;
  const row = (s, i) => {
    const v = setOf(name, s.name, s.default), id = "ss" + i, d = s.desc ? `<small>${esc(s.desc)}</small>` : "", lab = `<span><b>${esc(s.name)}</b>${d}</span>`;
    if (s.type === "toggle") return `<button class="set-row" type="button" role="switch" aria-checked="${v === "On" || v === true}" data-i="${i}">${lab}<i class="sw"></i></button>`;
    if (s.type === "slider") { const lo = num(s.min), hi = num(s.max); return `<label class="set-row" data-i="${i}">${lab}<span class="set-sl"><input type="range" min="${lo}" max="${hi}" step="${stepOf(s)}" value="${num(v)}" style="--p:${(num(v) - lo) / (hi - lo || 1) * 100}%"><output class="val">${show(s, v)}</output></span></label>`; }
    if (s.type === "mode" && (s.options || []).length) return `<label class="set-row" data-i="${i}">${lab}<select>${s.options.map(o => `<option${o === v ? " selected" : ""}>${esc(o)}</option>`).join("")}</select></label>`;
    if (s.type === "color") return `<label class="set-row" data-i="${i}">${lab}<input type="color" id="${id}" value="${hex(v)}"></label>`;
    if (s.type === "text") return `<label class="set-row" data-i="${i}">${lab}<input type="text" maxlength="60" value="${esc(v === "Empty" || v === "None" ? "" : v)}"></label>`;
    return `<div class="set-row">${lab}<span class="val">${esc(v)}</span></div>`;
  };
  paint(`<div class="set-head"><button class="set-back" type="button" aria-label="Back to mods"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m15 18-6-6 6-6"/></svg></button><h3>${esc(name)}</h3>
    <button class="set-star" type="button" aria-pressed="${S.fav.has(name)}" aria-label="Favourite"><i class="si si-star"></i></button><button class="set-on" type="button" role="switch" aria-checked="${isOn(name)}" aria-label="${esc(name)}"><i class="sw"></i></button></div>
    <p class="pg-p" style="margin-top:12px">${esc(m.desc)}</p>${list ? list.map(row).join("") || "" : '<div class="sim-none"><b>The settings didn\'t load</b>Check your connection and open them again.</div>'}`, name + " settings");
  S.list = list;
  const at = focusOn && list ? one(`[data-i="${list.findIndex(s => s.name === focusOn)}"]`, body) : null;
  if (at) { toMid(at); (at.matches("button") ? at : at.querySelector("input,select") || at).focus({ preventScroll: true }); } else one(".set-back").focus({ preventScroll: true });
}
let savedT = 0;
function change(i, v) {
  const s = S.list[i], mod = S.mod;
  (S.vals[mod] || (S.vals[mod] = {}))[s.name] = v; touched(mod); syncHud(); syncWorld();
  clearTimeout(savedT); savedT = setTimeout(() => say("Saved"), 350);
}
body.addEventListener("input", e => {
  const r = e.target.closest("[data-i]"); if (!r || !S.mod) return;
  const el = e.target, s = S.list[+r.dataset.i];
  if (el.type === "range") { r.querySelector("output").textContent = show(s, el.value); el.style.setProperty("--p", (el.value - el.min) / (el.max - el.min) * 100 + "%"); change(+r.dataset.i, +el.value); }
  else change(+r.dataset.i, el.value);
});
body.addEventListener("click", e => {
  const t = e.target.closest("button"); if (!t) return;
  if (t.matches(".mc-t")) { const n = t.parentNode.dataset.m, on = toggle(n); t.setAttribute("aria-checked", on); say(on ? (DRAWN.has(n) ? n + " on" : n + " on. You'll see this one in the game") : n + " off"); }
  else if (t.matches(".mc-g")) openMod(t.parentNode.dataset.m, t.dataset.hit);
  else if (t.matches(".set-back")) { const n = S.mod; drawMods(true); const c = all(".mc").find(x => x.dataset.m === n); if (c) { toMid(c); one(".mc-g", c).focus({ preventScroll: true }); } }
  else if (t.matches(".set-on")) t.setAttribute("aria-checked", toggle(S.mod));
  else if (t.matches(".set-star")) { const on = !S.fav.has(S.mod); on ? S.fav.add(S.mod) : S.fav.delete(S.mod); t.setAttribute("aria-pressed", on); say(on ? "Added to favourites" : "Removed from favourites"); }
  else if (t.matches(".set-row")) { const v = t.getAttribute("aria-checked") !== "true"; t.setAttribute("aria-checked", v); change(+t.dataset.i, v); }
  else if (t.hasAttribute("data-clear")) { q.value = ""; S.cat = S.show = "all"; one("#simShow").value = "all"; drawMods(); q.focus({ preventScroll: true }); }
  else if (t.dataset.wear) wear(t);
  else if (t.dataset.preset) preset(t.dataset.preset);
  else if (t.id === "copyCode") copyCode(t);
  else if (t.dataset.wp) { const on = !S.wp.has(t.dataset.wp); on ? S.wp.add(t.dataset.wp) : S.wp.delete(t.dataset.wp); t.setAttribute("aria-checked", on); syncWorld(); }
  else if ("acc" in t.dataset) { root.style.setProperty("--acc", t.dataset.acc); ink(); all("[data-acc]", body).forEach(b => b.setAttribute("aria-checked", b === t)); }
  else if (t.dataset.themeSet) theme(t.dataset.themeSet);
  else if (t.id === "blurSw") { t.setAttribute("aria-checked", toggle("Menu Blur")); }
});

// ---------------------------------------------------------------- pages
const TITLES = { mods: "Mods", hud: "HUD Editor", wardrobe: "Wardrobe", profiles: "Loadout Profiles", waypoints: "Waypoints", settings: "Performance & Settings" };
const COS = [["dragonhide_cape", "Dragonhide Cape", "Cape"], ["aurora_wings", "Aurora Wings", "Wings"], ["regal_crown", "Regal Crown", "Hat"], ["imperial_dragon_cape", "Imperial Dragon Cape", "Cape"], ["kitsune_mask", "Kitsune Mask", "Mask"], ["ember_fox", "Ember Fox", "Pet"], ["wyrmspan_wings", "Wyrmspan Wings", "Wings"], ["torii_sunset_cape", "Torii Sunset Cape", "Cape"], ["rocket_jetpack", "Rocket Jetpack", "Back"], ["cat_ears", "Cat Ears", "Hat"], ["starlit_veil", "Starlit Veil", "Cape"], ["seraph_wings", "Seraph Wings", "Wings"]];
const thumb = id => `/cosmetics/${id}/thumb-hd.png`;
const SPOTS = [["Home", "#3ddc84", 23, 34, "128, 71, -342"], ["Nether portal", "#b06cff", 60, 30, "96, 64, -210"], ["Diamond cave", "#3bc9ff", 82, 40, "311, -54, -402"]];
const SPOTS_P = { "Home": [62, 26], "Nether portal": [30, 37], "Diamond cave": [80, 41] }; // clear of the HUD on a phone
const THEMES = all(".sim-themes button").map(b => [b.dataset.themeSet, b.title, b.getAttribute("style")]); // the list is in site-src/sim.html
const ACCS = [["Theme", ""], ["Red", "#e11d2e"], ["Blue", "#2f7bff"], ["Purple", "#8b5cf6"], ["Pink", "#ec4899"], ["Orange", "#f97316"], ["Gold", "#eab308"], ["Green", "#22c55e"], ["Cyan", "#06b6d4"]];
const PRESETS = { pvp: ["PvP", "Sprint, cooldowns, armour and hit info", ["Toggle Sprint", "Keystrokes", "CPS", "FPS", "Ping", "Cooldowns", "Armor HUD", "Totem Counter", "Combo Counter", "Reach Display", "Crosshair", "No Hurt Cam", "Potion Effects"]],
  build: ["Building", "Clear view, materials and placement helpers", ["Schematics", "Schematic Materials", "Placement Lock", "Light Overlay", "Fullbright", "Coordinates", "Direction HUD", "Item Counter", "World Map", "Waypoints", "FPS"]],
  clean: ["Recording", "Nothing on screen, softer colours", ["Color Grading", "Clips", "Replay", "Streamer Mode"]] };
const PIECES = ["FPS", "CPS", "Keystrokes", "Coordinates", "Armor HUD", "Cooldowns", "Potion Effects", "Module List", "Clock", "Direction HUD", "Server Address", "Target HUD"];
function go(view, focus) {
  if (view === "hud") return edit(true);
  S.view = view; S.mod = null;
  all("[data-view]").forEach(b => { const on = b.dataset.view === view; b.setAttribute("aria-selected", on); b.tabIndex = on ? 0 : -1; if (on && focus) b.focus({ preventScroll: true }); });
  slide(); cats.hidden = view !== "mods";
  if (view === "mods") return drawMods(true);
  if (view === "wardrobe") {
    const pick = COS.find(c => c[0] === S.look[S.look.length - 1]) || COS[0];
    paint(`<div class="wd"><div class="wd-look"><img src="${thumb(pick[0])}" alt="" width="512" height="512"><b>${pick[1]}</b><small>${pick[2]}, free</small><a class="sim-btn" href="#wardrobe">See it on your skin</a></div>
      <div class="wd-grid">${COS.map(c => `<button type="button" data-wear="${c[0]}" aria-pressed="${S.look.includes(c[0])}" aria-label="${c[1]}, ${c[2]}"><img src="${thumb(c[0])}" alt="" width="512" height="512" loading="lazy" decoding="async"></button>`).join("")}</div></div>`, "Wardrobe");
  } else if (view === "profiles") {
    paint(`<h3 class="pg-h">Loadout Profiles</h3><p class="pg-p">Pick one to switch the whole setup, then change anything you like.</p>
      <div class="pf">${Object.entries(PRESETS).map(([k, p]) => `<button type="button" data-preset="${k}"><span><b>${p[0]}</b><small>${p[1]}</small></span><em>${p[2].length} mods</em></button>`).join("")}</div>
      <h3 class="pg-h">Take this setup into the game</h3><p class="pg-p">The mods and settings you changed here, as one code. In Evade, open Loadout Profiles, choose Import and paste it.</p><div class="code-row"><code id="codeOut">Making your code</code><button class="sim-btn" type="button" id="copyCode">Copy code</button></div>`, "Loadout Profiles");
    makeCode().then(c => { const o = one("#codeOut"); if (o) o.textContent = c || "This browser can't make codes"; });
  } else if (view === "waypoints") {
    paint(`<h3 class="pg-h">Waypoints</h3><p class="pg-p">Saved for each server. Switch one on to see its beam behind the menu.</p>${SPOTS.map(s => `<button class="set-row" type="button" role="switch" aria-checked="${S.wp.has(s[0])}" data-wp="${s[0]}"><span><b>${s[0]}</b><small>${s[4]}</small></span><i class="sw"></i></button>`).join("")}`, "Waypoints");
  } else {
    const cur = root.dataset.theme, acc = root.style.getPropertyValue("--acc");
    paint(`<h3 class="pg-h">Theme</h3><div class="chips" role="radiogroup" aria-label="Theme" style="margin-top:10px">${THEMES.map(t => `<button type="button" role="radio" aria-checked="${t[0] === cur}" class="th" data-theme-set="${t[0]}" style="${t[2]}"><i></i>${t[1]}</button>`).join("")}</div>
      <h3 class="pg-h">Accent</h3><div class="accs" role="radiogroup" aria-label="Accent">${ACCS.map(a => `<button type="button" role="radio" aria-checked="${a[1] === acc}" aria-label="${a[0] === "Theme" ? "The theme's own colour" : a[0]}" data-acc="${a[1]}" style="--c:${a[1] || "var(--own)"}"><i></i></button>`).join("")}</div>
      <button class="set-row" type="button" role="switch" id="blurSw" aria-checked="${isOn("Menu Blur")}"><span><b>Blur the game behind the menu</b><small>Off is faster</small></span><i class="sw"></i></button>`, TITLES.settings);
  }
}
function slide() {
  const b = one('[data-view][aria-selected="true"]'), i = one(".side-ind");
  if (b && b.offsetParent) i.style.transform = phone.matches ? `translateX(${b.offsetLeft}px)` : `translateY(${b.offsetTop}px)`;
}
function theme(t) {
  root.dataset.theme = t; ink();
  one("#simTheme").textContent = (THEMES.find(x => x[0] === t) || THEMES[0])[1];
  all("[data-theme-set]").forEach(b => { const on = b.dataset.themeSet === t; b.setAttribute("aria-checked", on); if (b.closest(".sim-themes")) b.tabIndex = on ? 0 : -1; });
}
// Dark text and a dark switch knob on a bright accent, as in the client.
function ink() {
  const c = getComputedStyle(root), h = (root.style.getPropertyValue("--acc") || c.getPropertyValue("--own")).trim();
  const [r, g, b] = [1, 3, 5].map(i => { const v = parseInt(h.slice(i, i + 2), 16) / 255; return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); });
  const l = .2126 * r + .7152 * g + .0722 * b;
  root.style.setProperty("--ink", l > .3 ? "#141418" : "#fff"); root.style.setProperty("--knob", l > .45 ? "#141418" : "#fff");
}
function wear(b) {
  const id = b.dataset.wear, c = COS.find(x => x[0] === id), on = !S.look.includes(id);
  S.look = S.look.filter(x => x !== id && (COS.find(y => y[0] === x) || [])[2] !== c[2]); if (on) S.look.push(id);
  all("[data-wear]", body).forEach(x => x.setAttribute("aria-pressed", S.look.includes(x.dataset.wear)));
  const l = one(".wd-look"); one("img", l).src = thumb(id); one("b", l).textContent = c[1]; one("small", l).textContent = c[2] + ", free";
  // the 3D wardrobe further down the page puts on the same things
  window.evadeLook = S.look.slice(); dispatchEvent(new CustomEvent("evade:look", { detail: window.evadeLook }));
  say(on ? c[1] + " on" : c[1] + " off");
}
function preset(k) {
  const want = new Set(PRESETS[k][2]);
  for (const n of [...PIECES, ...Object.values(PRESETS).flatMap(p => p[2])]) S.on.set(n, want.has(n));
  S.mods.forEach(m => { if (want.has(m.name)) S.on.set(m.name, true); });
  syncHud(); syncWorld(); go("profiles"); say(PRESETS[k][0] + " loaded");
}
// The same code the client writes (config/ProfileManager.java): EVADE1: + base64url(gzip(json)), here with what was
// changed on this page. What a code doesn't mention keeps the client's fresh-install value.
async function makeCode() {
  if (!window.CompressionStream) return null;
  const config = { _format: 3 };
  for (const m of S.mods) {
    const e = {}; if (isOn(m.name) !== m.on) e.enabled = isOn(m.name);
    const v = S.vals[m.name]; if (v && Object.keys(v).length) e.settings = v;
    if (Object.keys(e).length) config[m.name] = e;
  }
  const bytes = new Uint8Array(await new Response(new Blob([JSON.stringify({ v: 2, name: "From the website", config })]).stream().pipeThrough(new CompressionStream("gzip"))).arrayBuffer());
  let s = ""; bytes.forEach(b => s += String.fromCharCode(b));
  return "EVADE1:" + btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
async function copyCode(b) {
  const c = await makeCode();
  try { await navigator.clipboard.writeText(c); say("Code copied. Paste it in Evade under Loadout Profiles, Import"); b.textContent = "Copied"; setTimeout(() => { b.textContent = "Copy code"; }, 1600); }
  catch (e) { const r = document.createRange(); r.selectNodeContents(one("#codeOut")); const s = getSelection(); s.removeAllRanges(); s.addRange(r); say("Press Ctrl+C to copy the selected code"); }
}
window.evadeSim = { code: makeCode };

// ---------------------------------------------------------------- the HUD
const START = { "FPS": [0, 0], "CPS": [.105, 0], "Coordinates": [0, .075], "Keystrokes": [0, .99], "Armor HUD": [1, .99], "Cooldowns": [1, .72], "Potion Effects": [0, .32], "Module List": [1, .13], "Clock": [1, 0], "Direction HUD": [.5, 0], "Server Address": [.5, .99], "Target HUD": [.5, .72] };
// Phones: one tidy column on the left, one on the right, for the 560 px tall stage in sim.css.
const START_P = { "FPS": [0, 0], "CPS": [.28, 0], "Coordinates": [0, .08], "Keystrokes": [0, 1], "Armor HUD": [1, 1], "Cooldowns": [1, .742], "Potion Effects": [0, .25], "Module List": [1, .1], "Clock": [1, 0], "Direction HUD": [.5, .62], "Server Address": [0, .68], "Target HUD": [.5, .57] };
const baseScale = n => phone.matches && n === "Keystrokes" ? .72 : 1;
const live = { fps: 0, low: 0, ms: 0, l: [], r: [], x: 128.5, z: -342.5, yaw: 180, keys: new Set(), cool: [["Ender Pearl", 15, 0], ["Golden Apple", 15, 6]] };
const DRAW = {
  "FPS": () => `<span data-f="fps">60 FPS</span>`,
  "CPS": () => `<span data-f="cps">0 | 0 CPS</span>`,
  "Coordinates": () => `X <span data-f="px"></span><br>Y 71.0<br>Z <span data-f="pz"></span><span class="sub" data-f="dir"></span>`,
  "Clock": () => `<span data-f="clock"></span>`,
  "Server Address": () => "play.example.net",
  "Potion Effects": () => `Speed II <small data-f="pot">1:24</small><span class="sub">Fire Resistance <span data-f="pot2">5:10</span></span>`,
  "Direction HUD": () => `<div data-f="strip">${Array.from({ length: 24 }, (_, i) => `<span>${["S", "210", "240", "W", "300", "330", "N", "30", "60", "E", "120", "150"][i % 12]}</span>`).join("")}</div>`,
  "Keystrokes": () => `<div class="ks"><i class="w" data-k="KeyW">W</i><i data-k="KeyA" style="grid-column:1/span 2">A</i><i data-k="KeyS">S</i><i data-k="KeyD">D</i><i class="m" data-k="M0"><span>LMB<br><small data-f="lc">0</small></span></i><i class="m" data-k="M2"><span>RMB<br><small data-f="rc">0</small></span></i><i class="s" data-k="Space"></i></div>`,
  "Armor HUD": () => `<div class="ar">${[["Helmet", 88], ["Chestplate", 64], ["Leggings", 91], ["Boots", 73]].map(a => `<div><span>${a[0]}</span><span>${a[1]}%</span><u style="--p:${a[1]}%"></u></div>`).join("")}</div>`,
  "Cooldowns": () => `<div class="cd">${live.cool.map((c, i) => `<div><span>${c[0]}</span><span data-f="c${i}"></span><u data-f="b${i}"></u></div>`).join("")}</div>`,
  "Target HUD": () => `<div class="tg"><i></i><b>Rival</b><em data-f="tgd">2.4 m</em><span><u class="a0"></u><u class="a1"></u><u></u><u></u></span></div>`,
  "Module List": () => `<div class="ml" data-f="list"></div>`,
};
const PLAIN = new Set(["Keystrokes", "Module List"]);
const el = {}; let F = {};
function syncHud() {
  let made = false;
  for (const n of Object.keys(DRAW)) {
    if (isOn(n) && !el[n]) {
      const d = document.createElement("div"); d.className = "hp" + (n === "Direction HUD" ? " dir" : ""); d.dataset.hud = n; d.innerHTML = DRAW[n]() + '<b class="grip"></b>';
      if (PLAIN.has(n)) d.dataset.plain = ""; hud.append(d); el[n] = d; made = true;
    } else if (!isOn(n) && el[n]) { el[n].remove(); delete el[n]; made = true; }
    const d = el[n]; if (!d) continue;
    d.style.setProperty("--o", setOf(n, "Background", "On") === false ? 0 : .62 * num(setOf(n, "Background Opacity", 100)) / 100);
    d.style.setProperty("--s", Math.max(.5, Math.min(2.5, num(setOf(n, "Scale", baseScale(n))))));
    d.style.color = setOf(n, "Text Color", "");
    if (editing) dressPiece(d);
  }
  const xh = one(".xh", hud); if (isOn("Crosshair") && !xh) { const x = document.createElement("i"); x.className = "xh"; x.style.cssText = "position:absolute;left:50%;top:50%;margin:-11px"; hud.append(x); } else if (!isOn("Crosshair") && xh) xh.remove();
  if (made) { F = {}; all("[data-f]", hud).forEach(x => { F[x.dataset.f] = x; }); }
  if (F.list) {
    const names = S.mods.filter(m => isOn(m.name) && m.slug !== "server").map(m => m.name).filter(n => n !== "Module List");
    F.list.innerHTML = names.sort((a, b) => b.length - a.length).slice(0, phone.matches ? 7 : 12).map(n => `<span>${esc(n)}</span>`).join("");
  }
  slow(); place();
}
const M = 14;
function place() {
  const W = stage.clientWidth, H = stage.clientHeight, base = phone.matches ? START_P : START;
  // read every size first, then write, so the browser lays the page out once
  const at = Object.entries(el).map(([n, d]) => {
    const s = +d.style.getPropertyValue("--s") || 1, p = S.pos[n] || base[n] || [.5, .5];
    return [d, M + p[0] * Math.max(0, W - 2 * M - d.offsetWidth * s), M + p[1] * Math.max(0, H - 2 * M - d.offsetHeight * s)];
  });
  for (const [d, x, y] of at) { d.style.setProperty("--x", x + "px"); d.style.setProperty("--y", y + "px");
  }
}
function slow() { // twice a second
  const now = performance.now();
  for (const k of ["l", "r"]) live[k] = live[k].filter(t => now - t < 1000);
  const set = (k, v) => { if (F[k] && F[k].textContent !== v) F[k].textContent = v; };
  const extra = (setOf("FPS", "Show 1% Low", false) === true && live.low ? `, ${live.low} low` : "") + (setOf("FPS", "Show Frame Time", false) === true ? `, ${live.ms.toFixed(1)} ms` : "");
  set("fps", (live.fps || 60) + " FPS" + extra); set("cps", `${live.l.length} | ${live.r.length} CPS`); set("lc", live.l.length + " CPS"); set("rc", live.r.length + " CPS");
  set("px", live.x.toFixed(1)); set("pz", live.z.toFixed(1));
  const y = (live.yaw % 360 + 360) % 360; set("dir", ["South (Z+)", "West (X-)", "North (Z-)", "East (X+)"][Math.round(y / 90) % 4]);
  set("clock", new Date().toLocaleTimeString([], { hour: "numeric", minute: "2-digit" }));
  const p = 90 - Math.floor(now / 1000) % 90, p2 = 310 - Math.floor(now / 1000) % 300, mm = s => Math.floor(s / 60) + ":" + String(s % 60).padStart(2, "0"); set("pot", mm(p)); set("pot2", mm(p2));
  live.cool.forEach((c, i) => { const left = c[1] - (now / 1000 + c[2]) % c[1]; set("c" + i, left.toFixed(1) + "s"); if (F["b" + i]) F["b" + i].style.setProperty("--p", left / c[1]); });
}
let raf = 0, last = 0, frames = [], tick = 0, aim = 180;
function loop(t) {
  raf = requestAnimationFrame(loop);
  const dt = last ? t - last : 16; last = t; if (dt < 500) frames.push(dt); if (frames.length > 600) frames.splice(0, 200);
  const run = dt / 1000 * 4.3; let moved = false;
  if (live.keys.has("KeyW")) { live.z -= run; moved = true; } if (live.keys.has("KeyS")) { live.z += run; moved = true; } if (live.keys.has("KeyA")) { live.x -= run; moved = true; } if (live.keys.has("KeyD")) { live.x += run; moved = true; }
  live.yaw += (aim - live.yaw) * (1 - Math.exp(-dt / 90));
  if (F.strip) F.strip.style.transform = `translateX(${-(((live.yaw % 360) + 360) % 360) / 30 * 44 - (((live.yaw % 360) + 360) % 360 < 90 ? 12 * 44 : 0)}px)`;
  if (t - tick > (moved ? 100 : 500)) {
    tick = t; const r = frames.slice(-90), avg = r.reduce((a, b) => a + b, 0) / (r.length || 1);
    if (avg) { live.ms = avg; live.fps = Math.round(1000 / avg); const s = [...frames].sort((a, b) => b - a); live.low = Math.round(1000 / s[Math.floor(s.length / 100)]); }
    slow();
  }
}
const io = new IntersectionObserver(es => es.forEach(e => {
  seen = e.intersectionRatio >= .4;
  if (e.isIntersecting && !raf) { last = 0; raf = requestAnimationFrame(loop); } else if (!e.isIntersecting && raf) { cancelAnimationFrame(raf); raf = 0; }
}), { threshold: [0, .4] });
let seen = false;
function syncWorld() {
  const st = root.style, g = [];
  if (isOn("Fullbright")) g.push("brightness(1.28)");
  if (isOn("Color Grading")) g.push(`saturate(${setOf("Color Grading", "Saturation %", 130) / 100}) contrast(${setOf("Color Grading", "Contrast %", 106) / 100})`);
  g.length ? st.setProperty("--grade", g.join(" ")) : st.removeProperty("--grade");
  root.classList.toggle("blur", isOn("Menu Blur"));
  one("#simMarks").innerHTML = isOn("Waypoints") ? SPOTS.filter(s => S.wp.has(s[0])).map(s => `<span class="mk" style="left:${(phone.matches ? SPOTS_P[s[0]] : s.slice(2))[0]}%;top:${(phone.matches ? SPOTS_P[s[0]] : s.slice(2))[1]}%;--c:${s[1]}">${s[0]}<small>${s[0] === "Home" ? 48 : s[0] === "Diamond cave" ? 214 : 131}m</small></span>`).join("") : "";
}

// ---------------------------------------------------------------- HUD editor: drag, snap, scale, arrow keys
let editing = false, back = null;
function dressPiece(d) { d.tabIndex = 0; d.setAttribute("role", "group"); d.setAttribute("aria-label", d.dataset.hud + ". Arrow keys move it, plus and minus scale it"); }
function edit(on) {
  editing = on; root.classList.toggle("editing", on); one("#simEdit").hidden = !on;
  if (on) { back = S.view; open(false); Object.values(el).forEach(dressPiece); one("#simRead").textContent = Object.keys(el).length ? "Drag a piece" : "Turn on a HUD mod first"; one("#editDone").focus({ preventScroll: true }); }
  else { Object.values(el).forEach(d => { d.removeAttribute("tabindex"); d.removeAttribute("role"); d.classList.remove("sel"); }); snap(); open(true); go(back === "hud" ? "mods" : back || "mods"); say("HUD layout saved"); }
}
const snap = (x, y) => { const a = one("#snapX"), b = one("#snapY"); a.hidden = x === undefined || x === null; b.hidden = y === undefined || y === null; if (!a.hidden) a.style.left = x + "px"; if (!b.hidden) b.style.top = y + "px"; };
const box = d => { const s = +d.style.getPropertyValue("--s") || 1; return { x: parseFloat(d.style.getPropertyValue("--x")), y: parseFloat(d.style.getPropertyValue("--y")), w: d.offsetWidth * s, h: d.offsetHeight * s, s }; };
function move(d, x, y, guide) {
  const W = stage.clientWidth, H = stage.clientHeight, b = box(d); let gx = null, gy = null;
  if (guide) {
    const vs = [[M, M], [W / 2, W / 2 - b.w / 2], [W - M, W - M - b.w]], hs = [[M, M], [H / 2, H / 2 - b.h / 2], [H - M, H - M - b.h]];
    for (const o of Object.values(el)) if (o !== d) { const k = box(o); vs.push([k.x, k.x], [k.x + k.w, k.x + k.w - b.w]); hs.push([k.y, k.y], [k.y + k.h, k.y + k.h - b.h], [k.y + k.h + 6, k.y + k.h + 6], [k.y - 6, k.y - 6 - b.h]); }
    const near = (list, v) => list.map(l => [Math.abs(l[1] - v), l]).filter(l => l[0] < 7).sort((a, c) => a[0] - c[0])[0];
    const nx = near(vs, x), ny = near(hs, y); if (nx) { x = nx[1][1]; gx = nx[1][0]; } if (ny) { y = ny[1][1]; gy = ny[1][0]; }
  }
  x = Math.max(M, Math.min(W - M - b.w, x)); y = Math.max(M, Math.min(H - M - b.h, y));
  S.pos[d.dataset.hud] = [(x - M) / Math.max(1, W - 2 * M - b.w), (y - M) / Math.max(1, H - 2 * M - b.h)];
  d.style.setProperty("--x", x + "px"); d.style.setProperty("--y", y + "px"); snap(gx, gy); read(d);
}
const read = d => { const b = box(d); one("#simRead").textContent = `${d.dataset.hud}  ${Math.round(b.x)}, ${Math.round(b.y)}  ${Math.round(b.s * 100)}%`; };
function scale(d, s) { s = Math.round(Math.max(.5, Math.min(2.5, s)) * 20) / 20; (S.vals[d.dataset.hud] || (S.vals[d.dataset.hud] = {})).Scale = s; d.style.setProperty("--s", s); const b = box(d); move(d, b.x, b.y); }
hud.addEventListener("pointerdown", e => {
  const d = e.target.closest(".hp"); if (!editing || !d) return;
  e.preventDefault(); d.setPointerCapture(e.pointerId); d.focus({ preventScroll: true }); all(".hp.sel", hud).forEach(x => x.classList.remove("sel")); d.classList.add("sel");
  const b = box(d), grip = !!e.target.closest(".grip"), sx = e.clientX, sy = e.clientY;
  const mv = v => grip ? scale(d, b.s * Math.max((b.w + v.clientX - sx) / b.w, (b.h + v.clientY - sy) / b.h)) : move(d, b.x + v.clientX - sx, b.y + v.clientY - sy, !v.altKey);
  const up = () => { d.removeEventListener("pointermove", mv); snap(); };
  d.addEventListener("pointermove", mv); d.addEventListener("pointerup", up, { once: true }); d.addEventListener("pointercancel", up, { once: true }); read(d);
});
hud.addEventListener("keydown", e => {
  const d = e.target.closest(".hp"); if (!editing || !d) return;
  const k = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key], b = box(d), n = e.shiftKey ? 10 : 2;
  if (k) { e.preventDefault(); move(d, b.x + k[0] * n, b.y + k[1] * n); } else if (e.key === "+" || e.key === "=") scale(d, b.s + .05); else if (e.key === "-") scale(d, b.s - .05);
});
one("#editDone").addEventListener("click", () => edit(false));
one("#editReset").addEventListener("click", () => { S.pos = {}; Object.values(S.vals).forEach(v => delete v.Scale); syncHud(); one("#simRead").textContent = "Back to the start layout"; });

// ---------------------------------------------------------------- opening, keys, clicks
function open(on) {
  S.open = on; root.dataset.open = on; one("#simToggle").setAttribute("aria-expanded", on); one("#simToggleTxt").textContent = on ? "Close the menu" : "Open the menu";
  if (on) slide();
}
const flip = () => { if (editing) edit(false); else open(!S.open); };
one("#simToggle").addEventListener("click", flip);
one("#simClose").addEventListener("click", () => { open(false); one("#simToggle").focus({ preventScroll: true }); });
one("#simSide").addEventListener("click", e => { const b = e.target.closest("[data-view]"); if (b) { q.value = ""; go(b.dataset.view); } });
one("#simSide").addEventListener("keydown", e => {
  const l = all("[data-view]"), i = l.indexOf(document.activeElement), d = { ArrowDown: 1, ArrowRight: 1, ArrowUp: -1, ArrowLeft: -1 }[e.key];
  if (i < 0 || !d) return; e.preventDefault(); const n = l[(i + d + l.length) % l.length]; if (n.dataset.view === "hud") { n.tabIndex = 0; n.focus({ preventScroll: true }); } else go(n.dataset.view, true);
});
all(".sim-themes button").forEach((b, i, l) => { b.addEventListener("click", () => theme(b.dataset.themeSet)); b.addEventListener("keydown", e => { if (/^Arrow/.test(e.key)) { e.preventDefault(); const n = l[(i + (/Right|Down/.test(e.key) ? 1 : -1) + l.length) % l.length]; theme(n.dataset.themeSet); n.focus({ preventScroll: true }); } }); });
one("#simCats").addEventListener("click", e => { const b = e.target.closest("[data-cat]"); if (b) { S.cat = b.dataset.cat; q.value = ""; drawMods(true); if (S.recentCat !== b) b.scrollIntoView({ block: "nearest", inline: "nearest" }); } });
one("#simShow").addEventListener("change", e => { S.show = e.target.value; drawMods(true); });
q.addEventListener("input", () => { if (S.view !== "mods") { const v = q.value; go("mods"); q.value = v; } S.mod = null; drawMods(); });
addEventListener("keydown", e => {
  const typing = e.target.closest && e.target.closest("input, textarea, select, dialog");
  if (e.code === "ShiftRight" && seen && !e.repeat && !(typing && typing !== q)) return flip();
  if (!root.contains(e.target)) { if (typing) return; }
  else {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "f" && S.open) { e.preventDefault(); q.focus(); q.select(); return; }
    if (e.key === "Escape") { if (editing) edit(false); else if (q.value) { q.value = ""; if (S.view === "mods") drawMods(); } else if (S.open) { open(false); one("#simToggle").focus({ preventScroll: true }); } return; }
    if (S.open && win.contains(e.target) && !typing && e.key.length === 1 && /[a-z0-9]/i.test(e.key) && !e.ctrlKey && !e.metaKey && !e.altKey) { q.focus(); return; } // just start typing
    if (typing) return;
  }
  if (!seen || e.ctrlKey || e.metaKey || e.altKey) return;
  live.keys.add(e.code); press(e.code, true);
});
addEventListener("keyup", e => { live.keys.delete(e.code); press(e.code, false); });
addEventListener("blur", () => { live.keys.clear(); all(".ks .dn", hud).forEach(x => x.classList.remove("dn")); });
const press = (k, on) => { const x = one(`.ks [data-k="${k}"]`, hud); if (x) x.classList.toggle("dn", on); };
stage.addEventListener("pointerdown", e => { const k = e.button === 2 ? "r" : "l"; live[k].push(performance.now()); press(e.button === 2 ? "M2" : "M0", true); slow(); });
for (const up of ["pointerup", "pointercancel"]) addEventListener(up, () => { press("M0", false); press("M2", false); }); // a scroll ends a touch with pointercancel
stage.addEventListener("contextmenu", e => { const c = e.target.closest(".mc"); e.preventDefault(); if (c) openMod(c.dataset.m); });
stage.addEventListener("pointermove", e => { const r = stage.getBoundingClientRect(); aim = 180 + ((e.clientX - r.left) / r.width - .5) * 130; }, { passive: true });
phone.addEventListener("change", () => { syncHud(); syncWorld(); });
new ResizeObserver(() => { place(); slide(); }).observe(stage);

// ---------------------------------------------------------------- start
fetch("/assets/sim-mods.json?v=" + (root.dataset.key || "1")).then(r => r.json()).then(d => {
  S.mods = d.map(m => ({ name: m[0], slug: m[1], desc: m[2], on: !!m[3], sets: m[4] }));
  S.mods.forEach(m => { byName.set(m.name, m); S.on.set(m.name, m.on); });
  drawMods(); syncHud(); syncWorld(); slide(); io.observe(stage);
  document.fonts && document.fonts.ready.then(() => { place(); slide(); });
}).catch(() => { slide(); });
})();
