// Store page extras: copy the server address.
(() => {
const toast = m => { const t = document.getElementById('toast'); t.textContent = m; t.classList.add('show'); clearTimeout(t._h); t._h = setTimeout(() => t.classList.remove('show'), 2000) };
document.getElementById('ip').addEventListener('click', () => { const ip = 'play.evadenetwork.com'; (navigator.clipboard ? navigator.clipboard.writeText(ip) : Promise.reject()).then(() => toast('Server address copied'), () => toast('Join at ' + ip)) });
})();
