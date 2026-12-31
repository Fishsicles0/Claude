// /download: one card, a tab for each system, opened on the visitor's own. /changelog: search, tags and folded lists.
(() => {
"use strict";
const one = (s, r = document) => r.querySelector(s), all = (s, r = document) => [...r.querySelectorAll(s)];
const root = document.documentElement;

const tabs = all(".dl-tabs [role=tab]");
if (tabs.length) {
  const pick = (id, focus) => {
    root.dataset.tab = id;
    tabs.forEach(t => {
      const on = t.id === "tab-" + id;
      t.setAttribute("aria-selected", on); t.tabIndex = on ? 0 : -1; if (on && focus) t.focus();
    });
    all(".dl-os").forEach(p => p.classList.toggle("on", p.dataset.os === id));
  };
  const mine = root.dataset.os;
  pick(mine === "mac" || mine === "linux" ? mine : "windows");
  tabs.forEach((t, i) => {
    t.addEventListener("click", () => pick(t.id.slice(4)));
    t.addEventListener("keydown", e => {
      const to = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: tabs.length - 1 }[e.key];
      if (to === undefined) return;
      e.preventDefault(); pick(tabs[(to + tabs.length) % tabs.length].id.slice(4), true);
    });
  });
  // Once a download starts: what the visitor may meet next on that system.
  const after = one("#after");
  if (after) all(".dl-os .os-btn").forEach(b => b.addEventListener("click", () => {
    const os = b.closest(".dl-os").dataset.os;
    all("[data-for]", after).forEach(li => { li.hidden = !li.dataset.for.split(" ").includes(os); });
    after.hidden = false;
    after.scrollIntoView({ block: "nearest", behavior: matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" });
  }));
}

const form = one("#logFind"); if (!form) return;
const q = one("#logQ"), count = one("#logCount"), none = one("#logNone"), rels = all("article.rel");
// The newest three releases are open (a long one shows its first eight changes); the others show their summary with the list one click away.
rels.slice(3).forEach(a => {
  const ul = one(":scope > ul", a); if (!ul) return;
  const d = document.createElement("details"), n = ul.children.length; d.className = "rel-more";
  d.innerHTML = `<summary>${n === 1 ? "Show the change" : "Show all " + n + " changes"}</summary>`;
  ul.replaceWith(d); d.append(ul);
});
rels.slice(0, 3).forEach(a => {
  const ul = one(":scope > ul", a), rest = ul ? [...ul.children].slice(8) : []; if (rest.length < 3) return;
  const d = document.createElement("details"), more = document.createElement("ul"); d.className = "rel-more";
  d.innerHTML = `<summary>Show ${rest.length} more changes</summary>`;
  more.append(...rest); d.append(more); ul.after(d);
});
const fold = a => one(":scope > details", a);
const openHash = () => { const a = location.hash.length > 1 && document.getElementById(location.hash.slice(1)); if (a && fold(a)) { fold(a).open = true; a.scrollIntoView({ behavior: "instant" }); } };
const data = rels.map(a => ({ a, head: (one("h2", a).textContent + " " + (one(".rel-sum", a) || a).textContent).toLowerCase(), items: all("li", a).map(li => ({ li, t: one(".tag", li).dataset.t, text: one(".li-t", li).textContent.toLowerCase() })) }));
let tag = "", was = false;
function run() {
  const words = q.value.toLowerCase().trim().split(/\s+/).filter(Boolean), active = !!(words.length || tag);
  let n = 0, r = 0; const hits = [];
  for (const d of data) {
    const inHead = words.length && words.every(w => d.head.includes(w)); let here = 0;
    for (const i of d.items) {
      const ok = (!tag || i.t === tag) && (inHead || words.every(w => i.text.includes(w)));
      i.li.hidden = !ok; if (ok) { here++; if (words.length) hits.push(one(".li-t", i.li)); }
    }
    d.a.hidden = !here; if (here) { n += here; r++; }
    if (words.length && here) hits.push(one(".rel-sum", d.a));
    const f = fold(d.a); if (f && (active || was)) { f.open = active && here > 0; }
  }
  was = active;
  count.textContent = active && n ? `${n} ${n === 1 ? "change" : "changes"} in ${r} ${r === 1 ? "release" : "releases"}` : "";
  none.hidden = n > 0; if (!n) one("b", none).textContent = words.length ? `Nothing matches "${q.value.trim()}"` : "Nothing here yet";
  if (window.Highlight && CSS.highlights) {
    const ranges = [];
    for (const el of hits) if (el) {
      const w = document.createTreeWalker(el, NodeFilter.SHOW_TEXT); let t;
      while ((t = w.nextNode())) { const low = t.data.toLowerCase(); for (const x of words) for (let p = low.indexOf(x); p >= 0; p = low.indexOf(x, p + x.length)) { const g = new Range(); g.setStart(t, p); g.setEnd(t, p + x.length); ranges.push(g); } }
    }
    ranges.length ? CSS.highlights.set("evade-find", new Highlight(...ranges)) : CSS.highlights.delete("evade-find");
  }
  const u = new URL(location.href); q.value.trim() ? u.searchParams.set("q", q.value.trim()) : u.searchParams.delete("q");
  if (u.href !== location.href) history.replaceState(null, "", u);
}
// After a filter the list can be far shorter than the scroll position: bring its start back under the bar.
const settle = () => { const log = one(".log"), y = log.getBoundingClientRect().top; if (y < 0) scrollTo({ top: scrollY + form.parentElement.getBoundingClientRect().top - 80, behavior: "instant" }); };
let wait; q.addEventListener("input", () => { clearTimeout(wait); wait = setTimeout(() => { run(); settle(); }, 90); });
const setTag = t => { tag = t; all(".lf-tags button").forEach(b => b.setAttribute("aria-pressed", b.dataset.t === t)); };
form.addEventListener("submit", e => { e.preventDefault(); clearTimeout(wait); run(); settle(); });
one(".lf-tags").addEventListener("click", e => { const b = e.target.closest("button"); if (b) { setTag(b.dataset.t); run(); settle(); } });
one("#logClear").addEventListener("click", () => { q.value = ""; setTag(""); run(); q.focus(); });
one("#logJump").addEventListener("change", e => { const id = e.target.value; if (!id) return; q.value = ""; setTag(""); run(); if (location.hash === "#" + id) openHash(); else location.hash = id; e.target.value = ""; });
addEventListener("hashchange", openHash);
const start = new URLSearchParams(location.search).get("q"); if (start) { q.value = start; run(); } else openHash();
})();
