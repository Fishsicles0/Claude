/* /join: is the server up right now. /events: say that times are in the visitor's time zone. */
(()=>{
const up=document.querySelector('[data-server]');
if(up)fetch('/api/status').then(r=>r.json()).then(d=>{const n=(d.players&&d.players.online)|0;
  up.textContent=d.online?(n>=5?`Server is up, ${n} playing now`:'Server is up'):"Can't reach the server right now. It may be restarting.";
  up.classList.toggle('off',!d.online);up.hidden=false}).catch(()=>{});
const tz=document.querySelector('.guide-page [data-tz]');
if(tz&&document.documentElement.classList.contains('has-times'))tz.textContent='Every event with a fixed time, on HCF and KitPvP. Times are in your time zone.';
// team page: times of point changes in the visitor's own time zone
const zone=document.querySelector('[data-zone]');
if(zone){document.querySelectorAll('.s-points time').forEach(t=>{t.textContent=new Date(t.dateTime).toLocaleString('en-US',{month:'short',day:'numeric',hour:'numeric',minute:'2-digit'})});
  zone.textContent='Times are in your time zone.'}
})();
