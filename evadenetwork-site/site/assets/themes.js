// Design switcher: ?d=N picks one of 25 looks. Shows a small picker so designs can be compared.
(() => {
const NAMES = ['Crimson Core', 'Obsidian Glass', 'Pixel Arcade', 'Neon Night', 'Brutalist', 'Netherite', 'Blood Moon', 'Clean Light', 'Inventory', 'Esports', 'Minimal Mono', 'Lava Flow', 'Frost', 'Royal', 'Terminal', 'Sunset Shader', 'Magazine', 'Compact List', 'Holo', 'Comic', 'Ender', 'Carbon', 'Gold Rush', 'CRT', 'Aurora', 'Evade Final'];
const q = new URLSearchParams(location.search), hd = (location.hash.match(/^#d(\d+)$/) || [])[1];
if (hd) document.documentElement.dataset.d = hd;
if (!q.has('d') && !hd && !document.documentElement.dataset.art) return;
const el = document.createElement('div'); el.className = 'dsw';
el.innerHTML = '<button type="button" aria-label="Previous design">&#8249;</button><span></span><button type="button" aria-label="Next design">&#8250;</button>';
const set = n => { n = (n + 25) % 26 + 1; document.documentElement.dataset.d = n; el.querySelector('span').innerHTML = `<b>${n}</b>/26 ${NAMES[n - 1]}`; try { history.replaceState(null, '', location.protocol.startsWith('http') && !document.documentElement.dataset.art ? '?d=' + n : '#d' + n) } catch (e) {} };
const jump = k => { const n = ((+document.documentElement.dataset.d - 1 + k) % 26 + 26) % 26 + 1;
  if (document.documentElement.dataset.art) { location.hash = 'd' + n; location.reload() } else location.search = '?d=' + n };
el.children[0].onclick = () => jump(-1); el.children[2].onclick = () => jump(1);
document.body.appendChild(el); set(+(document.documentElement.dataset.d || 1));
window.EVADE_DESIGNS = NAMES;
})();
