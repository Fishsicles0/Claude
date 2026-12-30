// The FPS comparison (site-src/bench.html). Every number comes from site-src/bench.json, where only measured runs go.
(() => {
"use strict";
const root = document.querySelector("#bench"); if (!root) return;
const one = s => root.querySelector(s), D = JSON.parse(one("#benchData").textContent);
const compact = root.closest("[data-compact]"); // the home page leaves out computers nobody has measured yet
const machines = compact ? D.machines.filter(m => m.runs) : D.machines;
let m = machines[0], scene = "lobby", unit = "fps";
const btn = (k, v, label, on, off) => `<button type="button" aria-pressed="${on}" data-${k}="${v}">${label}${off ? "<small>Not measured yet</small>" : ""}</button>`;
const fmt = v => v.toFixed(1);
let raf = 0;
function draw(first) {
  const mb = one("#bMachine"); mb.hidden = machines.length < 2;
  if (first) mb.innerHTML = machines.map(x => btn("m", x.id, x.label, x === m, !x.runs)).join("");
  mb.querySelectorAll("button").forEach(b => b.setAttribute("aria-pressed", b.dataset.m === m.id));
  const rows = one("#bRows"), sc = one("#bScene");
  one(".b-foot .seg").hidden = sc.hidden = !m.runs;
  if (!m.runs) {
    rows.dataset.key = ""; rows.innerHTML = `<div class="b-none"><b>Nobody has measured a ${m.label.toLowerCase()} yet</b><p>We only print numbers from a real run. Type <span class="kbd">.bench</span> in Evade, let it finish, and post the result in our <a class="link" href="/discord">Discord</a> with your CPU and graphics card.</p></div>`;
    one("#bSpec").textContent = ""; return;
  }
  sc.innerHTML = D.scenes.filter(s => m.runs[s[0]]).map(s => btn("s", s[0], s[1], s[0] === scene)).join("");
  const run = m.runs[scene], ms = unit === "ms", list = D.clients.filter(c => run[c[0]] || !compact);
  const val = c => ms ? run[c].map(f => 1000 / f) : run[c], all = list.filter(c => run[c[0]]).flatMap(c => val(c[0])), top = Math.max(...all);
  const key = list.map(c => c[0]).join();
  if (rows.dataset.key !== key) {
    rows.dataset.key = key;
    rows.innerHTML = list.map(c => `<div class="b-row${c[0] === "evade" ? " us" : ""}" data-c="${c[0]}"><b>${c[1]}</b>${run[c[0]] ? `<div class="b-line"><div class="b-bar"><i></i></div><p><span class="mono" data-v="0">0</span><span class="u"></span></p></div><div class="b-line lo"><div class="b-bar"><i></i></div><p><span class="mono" data-v="0">0</span><span class="u"></span></p></div>` : `<p class="b-no">Not measured yet</p>`}</div>`).join("");
    void rows.offsetWidth;
  }
  const jobs = [];
  for (const c of list) {
    if (!run[c[0]]) continue;
    const r = rows.querySelector(`[data-c="${c[0]}"]`), v = val(c[0]), bars = r.querySelectorAll(".b-bar i");
    bars[0].style.transform = `scaleX(${v[0] / top})`; bars[1].style.transform = `scaleX(${v[1] / top})`;
    r.querySelectorAll(".u").forEach((u, i) => { u.textContent = i ? "slowest 1%" : ms ? "ms a frame" : "FPS average"; });
    r.querySelectorAll("[data-v]").forEach((el, i) => jobs.push([el, +el.dataset.v, v[i]]));
  }
  cancelAnimationFrame(raf);
  const end = () => jobs.forEach(j => { j[0].textContent = fmt(j[2]); j[0].dataset.v = j[2]; });
  if (matchMedia("(prefers-reduced-motion: reduce)").matches) end();
  else { const t0 = performance.now(), step = t => { const k = Math.min(1, (t - t0) / 600), e = 1 - Math.pow(2, -10 * k); if (k >= 1) return end(); jobs.forEach(j => { const v = j[1] + (j[2] - j[1]) * e; j[0].textContent = fmt(v); j[0].dataset.v = v; }); raf = requestAnimationFrame(step); }; raf = requestAnimationFrame(step); }
  const slower = run.vanilla && run.evade && run.evade[0] < run.vanilla[0];
  one("#bSpec").textContent = (slower ? "Evade is slower here, and we're working on it. " : "") + (ms ? "Shorter is better. " : "") + m.spec;
}
root.addEventListener("click", e => {
  const b = e.target.closest("button"); if (!b) return;
  if (b.dataset.m) m = machines.find(x => x.id === b.dataset.m); else if (b.dataset.s) { scene = b.dataset.s; draw(); const n = root.querySelector(`[data-s="${scene}"]`); if (n) n.focus({ preventScroll: true }); return; }
  else if (b.dataset.unit) { unit = b.dataset.unit; one("#bUnit").querySelectorAll("button").forEach(x => x.setAttribute("aria-pressed", x === b)); }
  draw();
});
const io = new IntersectionObserver(es => { if (es.some(e => e.isIntersecting)) { io.disconnect(); draw(true); } }, { threshold: .2 }); io.observe(root);
})();
