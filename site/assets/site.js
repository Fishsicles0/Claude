// Shared script for every page of evadeclient.com. Each block checks that its elements exist.
(() => {
"use strict";
const one = (s, r = document) => r.querySelector(s);
const all = (s, r = document) => Array.from(r.querySelectorAll(s));
const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

// ---------- reveal on scroll (first, so a failure further down can't leave the page hidden)
const reveal = els => {
  if (!("IntersectionObserver" in window)) { els.forEach(el => el.classList.add("in")); return; }
  const io = new IntersectionObserver(es => es.forEach(en => {
    if (en.isIntersecting) { en.target.classList.add("in"); io.unobserve(en.target); }
  }), { threshold: .08, rootMargin: "0px 0px -40px 0px" });
  els.forEach(el => io.observe(el));
};
reveal(all(".rv"));
// Show an element and everything around it that is still waiting to fade in.
const revealUp = el => { for (let e = el; e; e = e.parentElement) if (e.classList && e.classList.contains("rv")) e.classList.add("in"); };

// ---------- cards: a soft light follows the pointer (CSS reads --mx/--my); mouse only, one listener for the page
if (matchMedia("(hover: hover) and (pointer: fine)").matches) {
  addEventListener("pointermove", e => {
    const c = e.target.closest && e.target.closest(".card");
    if (!c) return;
    const r = c.getBoundingClientRect();
    c.style.setProperty("--mx", `${e.clientX - r.left}px`);
    c.style.setProperty("--my", `${e.clientY - r.top}px`);
  }, { passive: true });
}

// ---------- the main download buttons lean a few pixels towards the pointer
if (matchMedia("(hover: hover) and (pointer: fine) and (prefers-reduced-motion: no-preference)").matches) all("[data-magnet]").forEach(b => {
  b.addEventListener("pointermove", e => { const r = b.getBoundingClientRect(); b.style.translate = `${((e.clientX - r.left) / r.width - .5) * 8}px ${((e.clientY - r.top) / r.height - .5) * 6}px`; });
  b.addEventListener("pointerleave", () => { b.style.translate = ""; });
});

// ---------- side-scrolling boxes (code, card rows on phones) can be scrolled with the keyboard: Tab to them, then arrows
const scrollers = () => all("pre, .steps, .shots, .settable-wrap").forEach(el => {
  const scrolls = el.scrollWidth > el.clientWidth + 1;
  if (scrolls && !el.hasAttribute("tabindex")) el.tabIndex = 0;
  else if (!scrolls && el.tabIndex === 0 && !el.matches("a, button, input, select, textarea")) el.removeAttribute("tabindex");
});
scrollers();
let scrollersT = 0;
addEventListener("resize", () => { clearTimeout(scrollersT); scrollersT = setTimeout(scrollers, 200); }, { passive: true });

// ---------- Docs and Privacy on phones: each section folds under its heading. A link to a section, and the browser's
// own "find in page", open it. Wider screens keep the plain page.
const foldPage = matchMedia("(max-width: 760px)").matches && one("[data-page=docs] .faq-layout > .doc, [data-page=privacy] .faq-layout > .doc");
if (foldPage) {
  foldPage.classList.add("folds");
  const set = (sec, on) => { const b = one(".fold-btn", sec), f = one(".fold", sec); b.setAttribute("aria-expanded", on); if (on) f.removeAttribute("hidden"); else f.setAttribute("hidden", "until-found"); };
  all(".doc-sec", foldPage).forEach((sec, i) => {
    const h = one("h2", sec); if (!h) return;
    const f = document.createElement("div"), b = document.createElement("button");
    f.className = "fold"; f.id = "fold-" + (sec.id || i);
    while (h.nextSibling) f.append(h.nextSibling);
    b.type = "button"; b.className = "fold-btn"; b.setAttribute("aria-controls", f.id); b.append(...h.childNodes);
    h.append(b); sec.append(f); set(sec, false);
    b.addEventListener("click", () => set(sec, b.getAttribute("aria-expanded") !== "true"));
    f.addEventListener("beforematch", () => set(sec, true));
  });
  const openHash = hash => {
    const t = hash.length > 1 && document.getElementById(decodeURIComponent(hash.slice(1))), sec = t && t.closest(".folds .doc-sec");
    if (sec && one(".fold", sec)) { set(sec, true); requestAnimationFrame(() => t.scrollIntoView()); }
  };
  addEventListener("hashchange", () => openHash(location.hash));
  document.addEventListener("click", e => { const a = e.target.closest("a[href*='#']"); if (a && a.pathname === location.pathname) openHash(a.hash); });
  openHash(location.hash);
}

// ---------- section lists (Docs, FAQ, Privacy, Servers): the section you're reading is lit, and on phones its chip
// scrolls into view in the row
const secNav = one(".faq-nav");
if (secNav) {
  const links = all("a[href^='#']", secNav);
  const targets = links.map(a => document.getElementById(decodeURIComponent(a.hash.slice(1)))).filter(Boolean);
  const mark = id => links.forEach(a => {
    const on = a.hash.slice(1) === id;
    a.classList.toggle("on", on);
    if (on) { a.setAttribute("aria-current", "location"); if (secNav.scrollWidth > secNav.clientWidth) secNav.scrollTo({ left: a.offsetLeft - 18, behavior: "smooth" }); }
    else a.removeAttribute("aria-current");
  });
  // The section you're reading: the last one whose top has passed the first third of the screen.
  let raf = 0, cur = "";
  const pick = () => {
    raf = 0;
    const line = innerHeight * 0.33;
    let at = targets[0];
    for (const t of targets) { if (t.getBoundingClientRect().top <= line) at = t; else break; }
    if (at && at.id !== cur) { cur = at.id; mark(cur); }
  };
  addEventListener("scroll", () => { if (!raf) raf = requestAnimationFrame(pick); }, { passive: true });
  pick();
}

// ---------- site search: Ctrl+K / Cmd+K (or "/" where the page has no search of its own), or the magnifier in the
// menu bar. Pages, Docs sections, FAQ answers, releases and every mod with its settings, from /assets/search.json
// (written by build-pages.py from the built pages), loaded the first time search opens.
const searchBtn = one("#searchBtn");
// ---------- hold the page still behind the phone menu, the search and pop-ups; it comes back to the same place
let locks = 0, heldAt = 0;
const lockPage = on => {
  const h = document.documentElement;
  if (on) { if (locks++) return; heldAt = scrollY; h.style.setProperty("--at", -heldAt + "px"); h.classList.add("locked"); }
  else if (locks && !--locks) { h.classList.remove("locked"); h.style.removeProperty("--at"); scrollTo({ top: heldAt, behavior: "instant" }); }
};
window.evadeLock = lockPage;

let searchIndex = null, searchDlg = null;
const norm = t => String(t).toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "");
const openSearch = q => {
  if (!searchDlg) {
    searchDlg = document.createElement("dialog");
    searchDlg.className = "site-search";
    searchDlg.free = () => { if (searchDlg.held) { searchDlg.held = false; lockPage(false); const y = scrollY; requestAnimationFrame(() => scrollTo({ top: y, behavior: "instant" })); } }; // Safari nudges the page as focus goes back
    searchDlg.addEventListener("close", searchDlg.free);
    // One Escape closes it (a search field would use the first one to clear itself)
    searchDlg.addEventListener("keydown", e => { if (e.key === "Escape") { e.preventDefault(); searchDlg.close(); } });
    searchDlg.setAttribute("aria-label", "Search evadeclient.com");
    searchDlg.innerHTML = `<div class="ss-box"><label class="ss-field"><span class="sr-only">Search the site</span>
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>
      <input type="search" placeholder="Search mods, settings, docs, FAQ…" autocomplete="off" spellcheck="false" enterkeyhint="go" role="combobox" aria-expanded="true" aria-controls="ssList" aria-autocomplete="list"></label>
      <ul class="ss-list" id="ssList" role="listbox" aria-label="Results"></ul>
      <p class="ss-foot"><span><b>↑</b><b>↓</b> to move · <b>Enter</b> to open · <b>Esc</b> to close</span><span class="ss-count" aria-live="polite"></span></p></div>`;
    document.body.append(searchDlg);
    const input = one("input", searchDlg), list = one(".ss-list", searchDlg), count = one(".ss-count", searchDlg);
    let hits = [], at = 0;
    const draw = () => {
      list.innerHTML = hits.map((h, i) => `<li role="option" id="ss${i}" aria-selected="${i === at}"><a href="${esc(h.u)}"><b>${esc(h.t)}</b><small>${esc(h.p)}</small><span>${esc(h.x)}</span></a></li>`).join("")
        || `<li class="ss-none">${searchIndex ? (input.value.trim() ? "Nothing found. Try another word, or ask in the <a href='/discord'>Discord</a>." : "Type to search every page, mod and setting.") : "Loading…"}</li>`;
      input.setAttribute("aria-activedescendant", hits.length ? "ss" + at : "");
      count.textContent = input.value.trim() && searchIndex ? `${hits.length}${hits.length === 12 ? "+" : ""} result${hits.length === 1 ? "" : "s"}` : "";
      const cur = one(`#ss${at}`, list); if (cur) cur.scrollIntoView({ block: "nearest" });
    };
    const find = () => {
      const words = norm(input.value).split(/\s+/).filter(Boolean);
      at = 0;
      if (!words.length || !searchIndex) { hits = []; return draw(); }
      // Every word must match; when few do, the best partial matches follow (a typo or an extra word still finds something).
      const rank = strict => searchIndex.map(e => {
        let score = 0, missed = 0;
        for (const w of words) {
          const t = e.nt.indexOf(w);
          if (t === 0) score += 12; else if (t > 0) score += e.nt[t - 1] === " " ? 8 : 5;
          else if (e.nk.includes(w)) score += 3; else if (e.nx.includes(w)) score += 2;
          else if (strict) return null; else missed++;
        }
        if (!score) return null;
        if (e.nt === words.join(" ")) score += 20;
        return { e, score: score - missed + (e.p === "Page" ? 2 : 0) };
      }).filter(Boolean).sort((a, b) => b.score - a.score).slice(0, 12).map(h => h.e);
      hits = rank(true);
      if (hits.length < 5 && words.length > 1) hits = [...hits, ...rank(false).filter(e => !hits.includes(e))].slice(0, 12);
      draw();
    };
    input.addEventListener("input", find);
    input.addEventListener("keydown", e => {
      if (e.key === "ArrowDown" || e.key === "ArrowUp") { e.preventDefault(); if (hits.length) { at = (at + (e.key === "ArrowDown" ? 1 : -1) + hits.length) % hits.length; draw(); } }
      else if (e.key === "Enter" && hits[at]) { e.preventDefault(); searchDlg.close(); searchDlg.free(); location.href = hits[at].u; }
    });
    searchDlg.addEventListener("click", e => { if (e.target === searchDlg) searchDlg.close(); else if (e.target.closest("a")) { searchDlg.held = false; lockPage(false); searchDlg.close(); } });
    searchDlg.addEventListener("close", () => { if (searchBtn && searchBtn.offsetParent) searchBtn.focus(); });
    fetch("/assets/search.json", { cache: "no-cache" }) // revalidated each time (a 304 when unchanged): it follows the pages, not site.js
      .then(r => r.json()).then(d => { searchIndex = d.map(e => ({ ...e, nt: norm(e.t), nx: norm(e.x || ""), nk: norm(e.k || "") })); find(); })
      .catch(() => { searchIndex = []; draw(); });
    searchDlg.find = find;
  }
  if (navEl && navEl.classList.contains("open") && burger) burger.click();
  if (!searchDlg.open) { lockPage(true); searchDlg.held = true; searchDlg.showModal(); }
  const input = one("input", searchDlg);
  if (typeof q === "string") input.value = q;
  input.select();
  searchDlg.find();
};
if (searchBtn) {
  searchBtn.addEventListener("click", () => openSearch());
  // Macs use Command, not Ctrl.
  if (/Mac|iPhone|iPad/.test(navigator.platform || navigator.userAgent)) { const k = one(".nav-search-k", searchBtn); if (k) { k.textContent = "\u2318 K"; searchBtn.setAttribute("aria-label", "Search the site, \u2318 K"); } }
  // data-search-path: search for the words in the address (the 404 page: /zoom-settings -> "zoom settings")
  const pathWords = () => decodeURIComponent(location.pathname).replace(/\.html$/, "").split(/[^a-z0-9]+/i).filter(Boolean).join(" ");
  all("[data-open-search]").forEach(b => b.addEventListener("click", () => openSearch(b.hasAttribute("data-search-path") ? pathWords() : undefined)));
  addEventListener("keydown", e => {
    const typing = e.target.closest && e.target.closest("input, textarea, select, [contenteditable]");
    if ((e.key === "k" || e.key === "K") && (e.ctrlKey || e.metaKey) && !e.altKey) { e.preventDefault(); openSearch(); }
    else if (e.key === "/" && !typing && !one("#q") && !(searchDlg && searchDlg.open)) { e.preventDefault(); openSearch(); }
  });
}

// ---------- back to top: on long pages (Docs, Features, Changelog...), once you've scrolled a good way down
if (document.documentElement.scrollHeight > innerHeight * 4) {
  const up = document.createElement("button");
  up.className = "to-top"; up.type = "button";
  up.innerHTML = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 19V5m0 0-6 6m6-6 6 6"/></svg><span>Back to top</span>';
  up.addEventListener("click", () => { scrollTo({ top: 0, behavior: matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" }); const s = one(".sr-only[href='#main']"); if (s) s.focus({ preventScroll: true }); });
  // Beside the page where there is room for it; on phones, tablets and small windows it would cover text, so it waits in the footer.
  const foot = one(".foot-bottom"), room = matchMedia("(min-width: 1360px)");
  const place = () => { const inFoot = !room.matches && foot; up.classList.toggle("in-foot", !!inFoot); (inFoot ? foot : document.body).append(up); };
  place(); room.addEventListener("change", place);
  const showUp = () => up.classList.toggle("show", scrollY > innerHeight * 1.5);
  showUp();
  addEventListener("scroll", showUp, { passive: true });
}

// ---------- toast (download started, link copied...)
const toast = one("#toast"), toastText = one("#toastText");
let toastTimer;
const showToast = (htmlText, ms = 5000) => {
  if (!toast) return;
  toastText.innerHTML = htmlText;
  toast.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toast.classList.remove("show"), ms);
};

// ---------- nav: border once scrolled, mobile menu
const navEl = one("nav.top"), burger = one("#burger");
if (navEl) {
  const onScroll = () => { if (!locks) navEl.classList.toggle("scrolled", scrollY > 8); };
  onScroll();
  addEventListener("scroll", onScroll, { passive: true });
}
if (burger) {
  const close = () => { if (!navEl.classList.contains("open")) return; lockPage(false); navEl.classList.remove("open"); document.documentElement.classList.remove("menu-open"); burger.setAttribute("aria-expanded", "false"); burger.setAttribute("aria-label", "Open menu"); };
  burger.addEventListener("click", () => {
    const open = navEl.classList.toggle("open");
    lockPage(open);
    document.documentElement.classList.toggle("menu-open", open);
    burger.setAttribute("aria-expanded", open);
    burger.setAttribute("aria-label", open ? "Close menu" : "Open menu");
    // keyboard and screen-reader users land in the menu they just opened
    if (open && burger.matches(":focus-visible")) { const first = one("#mobileMenu a"); if (first) first.focus(); }
  });
  all("#mobileMenu a").forEach(a => a.addEventListener("click", close));
  addEventListener("keydown", e => { if (e.key === "Escape" && navEl.classList.contains("open")) { close(); burger.focus(); } });
  matchMedia("(min-width: 1121px)").addEventListener("change", e => { if (e.matches) close(); });
}

// ---------- deep links to a FAQ answer (/faq#update) open it, also when the hash changes on the same page
const openHash = () => {
  let id = "";
  try { id = decodeURIComponent(location.hash.slice(1)); } catch (e) { return; }
  const t = id && document.getElementById(id);
  // A link to a collapsed section, or to something inside one (/download#evade-shaders), opens it first.
  const d = t && (t.tagName === "DETAILS" ? t : t.closest("details"));
  if (!d) return;
  all("details.hl").forEach(x => x.classList.remove("hl"));
  d.open = true;
  d.classList.add("hl");
  revealUp(t);
  requestAnimationFrame(() => t.scrollIntoView({ block: "start" }));
};
openHash();
addEventListener("hashchange", openHash);

// ---------- features page: every mod, read from /assets/mods.json (generated from the client source)
const grid = one("#grid");
if (grid) {
  const q = one("#q"), empty = one("#empty"), more = one("#more");
  let filter = "all", open = false;
  const allMods = one("#allMods");
  // "better tooltips", "BetterTooltips" and "better-tooltips" all find BetterTooltips.
  const flat = s => s.toLowerCase().replace(/[\s_.\-]+/g, "");
  const inTab = m => filter === "all" || m.dataset.c === filter || (filter === "new" && m.dataset.new === "1");
  const apply = () => {
    const term = (q.value || "").trim().toLowerCase(), ft = flat(term);
    let shown = 0, elsewhere = 0;
    all(".mod", grid).forEach(m => {
      const hit = !term || m.dataset.s.includes(term) || (ft && flat(m.dataset.s).includes(ft));
      const ok = hit && inTab(m);
      m.classList.toggle("hide", !ok);
      if (ok) shown++;
      else if (hit && term) elsewhere++;
    });
    grid.classList.toggle("short", !open && !term && filter === "all"); // phones start with the first 20 (site.css)
    empty.classList.toggle("show", shown === 0);
    if (more) {
      more.hidden = !elsewhere;
      if (elsewhere) more.innerHTML = `<span>${elsewhere} more ${elsewhere === 1 ? "match" : "matches"} in other tabs.</span><button type="button" id="moreAll">Search all mods</button>`;
    }
  };
  if (allMods) allMods.addEventListener("click", () => { open = true; apply(); const next = all(".mod", grid)[20]; if (next) { next.tabIndex = next.tabIndex < 0 ? -1 : next.tabIndex; next.focus({ preventScroll: true }); } });
  const select = f => {
    filter = f;
    all(".tab").forEach(x => { const on = x.dataset.f === f; x.classList.toggle("on", on); x.setAttribute("aria-pressed", on); });
    apply();
  };
  if (more) more.addEventListener("click", e => {
    if (!e.target.closest("#moreAll")) return;
    select("all");
    history.replaceState(null, "", location.pathname);
    q.focus();
  });
  // A representative screenshot for each category, used on a module's detail hero.
  const CAT_IMG = { server: "/assets/menu-settings.webp", visuals: "/assets/hud.webp", hud: "/assets/hud-editor.webp",
    mods: "/assets/hud.webp", misc: "/assets/menu.webp" };
  const TYPE = { slider: "Number", toggle: "Toggle", mode: "Mode", color: "Colour", key: "Key", text: "Text" };
  const RANGE = st => st.type === "slider" ? `${esc(st.min)} to ${esc(st.max)}`
    : st.type === "mode" ? (st.options.length ? st.options.map(esc).join(", ") : "&mdash;")
    : st.type === "toggle" ? "On or off" : st.type === "color" ? "Any colour" : st.type === "key" ? "Any key"
    : st.type === "text" ? "Any text" + (st.hint ? `, or <span class="mono">${esc(st.hint)}</span> in chat` : "") : "&mdash;";
  let MODS = [];
  const detail = one("#detail"), listView = one("#listView");

  const openDetail = (name, push) => {
    const m = MODS.find(x => x.name === name);
    if (!m) return;
    const c = m.slug;
    const rows = m.settings.map(st => `<tr class="t-${esc(st.type)}"><th scope="row">${esc(st.name)}${st.desc ? `<small>${esc(st.desc)}</small>` : ""}</th><td>${TYPE[st.type] || esc(st.type)}</td>`
      + `<td class="def">${st.type === "color" ? `<i class="sw" style="background:${esc(st.default)}"></i>` : ""}${esc(st.default)}</td>`
      + `<td>${RANGE(st)}</td></tr>`).join("");
    detail.innerHTML = `
      <button class="detail-back" id="detailBack"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6"/></svg> All ${MODS.length} mods</button>
      <div class="detail-hero">
        <img src="${CAT_IMG[c] || "/assets/menu.webp"}" alt="" loading="lazy">
        <div class="detail-hero-in">
          <h1>${esc(m.name)}</h1>
          <p>${esc(m.desc)}</p>
        </div>
      </div>
      <div class="detail-body">
        <section class="card detail-sec">
          <h2>What does ${esc(m.name)} do?</h2>
          <p>${esc(m.desc)} It's in the <b>${esc(m.cat)}</b> category, and it's server-safe: quality of life, not a cheat.</p>
          <p class="mod-share">Its own page, to link or share: <a href="/mods/${m.name.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "")}">evadeclient.com/mods/${esc(m.name.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, ""))}</a></p>
        </section>
        <section class="card detail-sec">
          <h2>How do I turn ${esc(m.name)} on?</h2>
          <ol class="steps-num">
            <li><b>Install Evade</b> with the <a href="/download">one-click installer</a>, then start Minecraft on the Evade Client profile.</li>
            <li><b>Open the menu</b> with <span class="kbd">Right Shift</span> in game.</li>
            <li><b>Find ${esc(m.name)}</b> under <b>${esc(m.cat)}</b> (or type to search), click the card to turn it on, and open the gear for its settings &mdash; or type <span class="mono">.toggle ${esc(m.name.replace(/ /g, ""))}</span> in chat.</li>
          </ol>
        </section>
        ${m.settings.length ? `<section class="card detail-sec">
          <h2>What can you change in ${esc(m.name)}?</h2>
          <p>${esc(m.name)} has ${m.settings.length} setting${m.settings.length > 1 ? "s" : ""}. Each is adjustable in the menu; the defaults below are what a fresh install uses.</p>
          <div class="settable-wrap"><table class="settable">
            <thead><tr><th>Setting</th><th>Type</th><th>Default</th><th>Range or options</th></tr></thead>
            <tbody>${rows}</tbody>
          </table></div>
        </section>` : `<section class="card detail-sec"><h2>Settings</h2><p>${esc(m.name)} has no settings &mdash; just switch it on.</p></section>`}
      </div>`;
    listView.hidden = true;
    detail.hidden = false;
    document.title = m.name + " · Evade Client";
    scrollTo(0, 0);
    one("#detailBack").addEventListener("click", () => history.back());
    if (push) history.pushState({ m: name }, "", "#m=" + encodeURIComponent(name));
  };

  const closeDetail = () => { detail.hidden = true; listView.hidden = false; document.title = "Features · Evade Client"; };

  const route = push => {
    const h = decodeURIComponent(location.hash.slice(1));
    if (h.startsWith("m=")) openDetail(h.slice(2), false);
    else { closeDetail(); if (all(".tab").some(t => t.dataset.f === h)) select(h); else apply(); }
  };

  fetch(grid.dataset.src || "/assets/mods.json").then(r => r.json()).then(mods => {
    MODS = mods;
    // The cards are normally already in the page (built from the client source); build them if not.
    if (!one(".mod", grid)) grid.innerHTML = mods.map(m => {
      const n = m.settings.length;
      return `<div class="card mod" data-m="${esc(m.name)}" data-c="${m.slug}" data-new="${m.new ? 1 : 0}" data-s="${esc((m.name + " " + m.desc + " " + m.cat + " " + m.settings.map(x => x.name).join(" ")).toLowerCase())}">
        <h3>${esc(m.name)}${m.new ? ' <em class="new">New</em>' : ""}</h3><p>${esc(m.desc)}</p>
        <span class="mod-foot">${esc(m.cat)}, ${n ? n + " setting" + (n > 1 ? "s" : "") : "no settings"}</span></div>`;
    }).join("");
    // Make the cards keyboard-friendly.
    all(".mod", grid).forEach(card => { card.tabIndex = 0; card.setAttribute("role", "button"); });
    route(false);
  }).catch(() => {});

  grid.addEventListener("click", e => {
    if (e.target.closest(".mod-sets")) return;
    const card = e.target.closest(".mod"); if (!card || !MODS.length) return;
    openDetail(card.dataset.m, true);
  });
  grid.addEventListener("keydown", e => {
    const card = e.target.closest(".mod");
    if (card && (e.key === "Enter" || e.key === " ") && MODS.length) { e.preventDefault(); openDetail(card.dataset.m, true); }
  });
  addEventListener("popstate", () => route(false));
  all(".tab").forEach(t => t.setAttribute("aria-pressed", t.classList.contains("on")));
  one("#tabs").addEventListener("click", e => {
    const t = e.target.closest(".tab"); if (!t) return;
    select(t.dataset.f);
    history.replaceState(null, "", t.dataset.f === "all" ? location.pathname : "#" + t.dataset.f);
  });
  q.addEventListener("input", apply);
  addEventListener("keydown", e => {
    if (e.key === "/" && document.activeElement !== q && detail.hidden) { e.preventDefault(); q.focus(); }
    if (e.key === "Escape" && !detail.hidden) history.back();
  });
  grid.addEventListener("pointermove", e => {
    const m = e.target.closest(".mod"); if (!m) return;
    const r = m.getBoundingClientRect();
    m.style.setProperty("--mx", (e.clientX - r.left) + "px");
    m.style.setProperty("--my", (e.clientY - r.top) + "px");
  });
}

// ---------- showcase switcher
const showImg = one("#showImg");
if (showImg) {
  one("#showList").addEventListener("click", e => {
    const b = e.target.closest(".sw-item"); if (!b || b.classList.contains("on")) return;
    all(".sw-item").forEach(x => { x.classList.toggle("on", x === b); x.setAttribute("aria-selected", x === b); });
    showImg.style.opacity = 0;
    const next = new Image();
    next.onload = () => { showImg.src = next.src; showImg.alt = b.querySelector("h3, h4").textContent; showImg.style.opacity = 1; };
    next.src = b.dataset.img;
    // Stacked on a phone the picture sits above the list (and sticks); bring it back if it's off screen.
    const r = showImg.getBoundingClientRect(), top = (navEl ? navEl.offsetHeight : 0);
    if (r.bottom < top + 40 || r.top > innerHeight - 40) showImg.closest(".sw-view").scrollIntoView({ block: "nearest", behavior: "smooth" });
  });
}

// ---------- lightbox for gallery images
const lb = one("#lightbox");
if (lb) {
  const close = () => { lb.classList.remove("open"); lb.setAttribute("aria-hidden", "true"); };
  all("[data-full]").forEach(el => {
    el.tabIndex = 0;
    const open = () => {
      one("img", lb).src = el.dataset.full;
      one("img", lb).hidden = false;
      one("img", lb).alt = el.dataset.caption || "";
      one("figcaption", lb).textContent = el.dataset.caption || "";
      lb.classList.add("open");
      lb.setAttribute("aria-hidden", "false");
    };
    el.addEventListener("click", open);
    el.addEventListener("keydown", e => { if (e.key === "Enter") open(); });
  });
  lb.addEventListener("click", close);
  addEventListener("keydown", e => { if (e.key === "Escape") close(); });
}

// ---------- copy-to-clipboard buttons (checksums)
all("[data-copy]").forEach(b => b.addEventListener("click", () => {
  const t = one(b.dataset.copy);
  if (!t || !navigator.clipboard) return;
  navigator.clipboard.writeText(t.textContent.trim()).then(() => {
    const old = b.textContent;
    b.classList.add("copied");
    b.textContent = "Copied";
    setTimeout(() => { b.classList.remove("copied"); b.textContent = old; }, 1400);
  });
}));

// ---------- pick the right installer for this OS
const ua = navigator.userAgent;
const plat = (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || "";
const isMac = /Mac/i.test(plat) || /Macintosh/.test(ua);
const isLinux = !isMac && /Linux|X11/i.test(plat + ua) && !/Android/i.test(ua);
const isPhone = /iPhone|iPad|iPod|Android/i.test(ua) || (isMac && navigator.maxTouchPoints > 1);
const os = isPhone ? "phone" : isMac ? "mac" : isLinux ? "linux" : "windows";
document.documentElement.dataset.os = os;
const setText = (sel, val) => all(sel).forEach(e => e.textContent = val);
if (os === "mac" || os === "linux") {
  const jar = document.querySelector('a[href^="/downloads/EvadeInstaller.jar"]');
  all(".js-primary").forEach(a => a.setAttribute("href", jar ? jar.getAttribute("href") : "/downloads/EvadeInstaller.jar?v=" + Date.now()));
  setText(".js-primary-label", os === "mac" ? "Download free for macOS" : "Download free for Linux");
  setText(".js-primary-meta", "Evade Launcher · needs Java 21");
} else if (os === "phone") {
  setText(".js-primary-meta", "Evade runs on a computer: Windows, macOS or Linux");
  all(".js-meta-more").forEach(e => e.remove());
  const url = "https://evadeclient.com/download";
  const send = e => {
    if (navigator.share) {
      e.preventDefault();
      navigator.share({ title: "Evade Client", text: "Download Evade Client on your computer", url }).catch(() => {});
    } else if (navigator.clipboard && (location.pathname.startsWith("/download") || e.currentTarget.dataset.os)) {
      e.preventDefault();
      navigator.clipboard.writeText(url).then(
        () => showToast("Link copied. Open <b>evadeclient.com/download</b> on your computer."),
        () => { location.href = "/download"; });
    }
  };
  all(".js-primary").forEach(a => {
    a.removeAttribute("download");
    a.setAttribute("href", "/download");
    a.addEventListener("click", send);
  });
  setText(".js-primary-label", "Send it to your computer");
  // The per-OS installer buttons on /download: share the page rather than put an installer on the phone.
  all(".dl-os a[download]").forEach(a => {
    a.removeAttribute("download");
    const label = [...a.childNodes].reverse().find(n => n.nodeType === 3 && n.textContent.trim());
    if (label) label.textContent = "Send to my computer";
    a.dataset.os = a.closest(".dl-os").dataset.os;
    a.addEventListener("click", send);
  });
}

// ---------- download toast
all("a[download]").forEach(a => a.addEventListener("click", () => {
  const href = a.getAttribute("href");
  if (a.classList.contains("os-btn") && one("#after")) return; // /download shows its own "what's next" box (hub.js)
  showToast(/evade-client/.test(href)
    ? "Mod downloaded. Put it in your <b>mods</b> folder with Fabric API."
    : /Clips/.test(href) ? "Download started. Open it to start <b>Evade Clips</b>."
    : 'Download started. Open it and click <b>Install</b>. <a href="/guides/install-help">Won\'t open?</a>', 12000);
}));

})();
