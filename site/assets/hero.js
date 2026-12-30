// The photos behind the home page title: one fades into the next every 7 seconds. Stops when you press pause, when the
// title is off screen, and never starts for people who asked for less motion or less data.
(() => {
"use strict";
const bg = document.querySelector(".hero-bg"), names = ["stage-agora", "stage-end"], pics = bg ? [bg.querySelector("picture")] : [], btn = document.getElementById("heroPause");
const calm = matchMedia("(prefers-reduced-motion: reduce)").matches || (navigator.connection && navigator.connection.saveData);
if (!btn || !bg || calm) return;
let at = 0, seen = true, paused = false, busy = false;
const load = i => {
  if (!pics[i]) {
    const p = document.createElement("picture"), n = `/assets/${names[i - 1]}`;
    p.innerHTML = `<source media="(max-width: 760px)" srcset="${n}-phone.webp"><img alt="" sizes="100vw" srcset="${n}-1280.webp 1280w, ${n}-1920.webp 1920w">`;
    bg.append(pics[i] = p);
  }
  return pics[i].querySelector("img").decode();
};
const next = () => {
  if (paused || !seen || busy || document.hidden) return;
  const n = (at + 1) % (names.length + 1);
  busy = true;
  load(n).then(() => { if (paused) return; pics[at].classList.remove("on"); pics[n].classList.add("on"); at = n; }).catch(() => {}).finally(() => { busy = false; });
};
const set = p => { paused = p; btn.setAttribute("aria-pressed", String(p)); btn.lastElementChild.textContent = p ? "Play photos" : "Pause photos"; };
btn.addEventListener("click", () => set(!paused));
new IntersectionObserver(es => { seen = es[0].isIntersecting; }).observe(document.getElementById("hero"));
addEventListener("load", () => { btn.hidden = false; setInterval(next, 7000); });
})();
