/* Event times, shared by the home page and the HCF guide.
   Every time below is server time (US Eastern) and matches EvadeHCF's config.yml.
   Change a time here when the server's config changes. Pages show them in the visitor's own time zone.
   Only events that start by themselves belong here; staff-started events have no set time.
   day: 0 is Sunday; a list means several days a week. */
(()=>{
const TZ='America/New_York';
const at=(...h)=>h.map(x=>x.split(':').map(Number));
const every2h=first=>Array.from({length:12},(_,i)=>[first+i*2,30]);
const EVENTS=[
  {id:'koth',     name:'KOTH',                mode:'HCF',    times:at('2:00','8:00','14:00','20:00'), need:'two teams out on the map'},
  {id:'gates',    name:'Gates of Hell',       mode:'HCF',    times:at('19:00')},
  {id:'stairway', name:'Stairway to Heaven',  mode:'HCF',    times:every2h(0), need:'1 player on HCF', auto:true},
  {id:'core',     name:'Destroy the Core',    mode:'HCF',    times:every2h(1), need:'1 player on HCF', auto:true},
  {id:'citadel',  name:'Citadel',             mode:'HCF',    day:6, times:at('18:00')},
  {id:'conquest', name:'Conquest',            mode:'HCF',    day:0, times:at('18:00')},
  {id:'teams',    name:'Faction Tournament',  mode:'HCF',    day:5, times:at('21:00'), need:'4 teams'},
  {id:'sg',       name:'Survival Games',      mode:'HCF',    times:at('13:00'), need:'2 players'},
  {id:'skydrops', name:'Skydrops',            mode:'HCF',    times:at('16:00'), need:'1 player on HCF'},
  {id:'spleef',   name:'Spleef',              mode:'HCF',    times:at('17:00'), need:'2 players'},
  {id:'treasure', name:'Treasure Hunt',       mode:'HCF',    times:at('17:10'), need:'1 player on HCF'},
  {id:'oitc',     name:'One in the Chamber',  mode:'HCF',    times:at('23:00'), need:'2 players'},
  {id:'egghunt',  name:'Egg Hunt',            mode:'HCF',    day:[2,4], times:at('18:00'), need:'1 player on HCF'},
  {id:'killconfirmed',name:'Kill Confirmed',  mode:'HCF',    day:5, times:at('18:00'), need:'two teams out on the map'},
  {id:'boss',     name:'Warzone Boss',        mode:'HCF',    day:[1,4], times:at('22:00'), need:'1 player on HCF'},
  {id:'totem',    name:'Totem',               mode:'HCF',    day:2, times:at('22:00'), need:'1 player on HCF'},
  {id:'king',     name:'Kill the King',       mode:'HCF',    day:3, times:at('22:00'), need:'two teams out on the map'},
  {id:'hotzone',  name:'Hot Zone',            mode:'HCF',    day:5, times:at('22:00'), need:'two teams out on the map'},
  {id:'feast',    name:'Feast',               mode:'HCF',    day:6, times:at('22:00'), need:'two teams out on the map'},
  {id:'payload',  name:'Payload',             mode:'HCF',    day:0, times:at('22:00'), need:'two teams out on the map'},
  {id:'dragon',   name:'Dragon Fight',        mode:'HCF',    day:0, times:at('15:00'), need:'1 player on HCF'},
  {id:'golden',   name:'Golden Hour',         mode:'KitPvP', times:at('20:00')},
  {id:'cup',      name:'Practice Cup',        mode:'KitPvP', times:at('21:00'), need:'4 players'}
];
const f=new Intl.DateTimeFormat('en-US',{timeZone:TZ,hourCycle:'h23',year:'numeric',month:'numeric',day:'numeric',hour:'numeric',minute:'numeric'});
const parts=d=>{const o={};for(const p of f.formatToParts(d))o[p.type]=+p.value;return o};
// a wall-clock time in New York -> the real moment, daylight saving included
const moment=(y,m,d,h,min)=>{const want=Date.UTC(y,m-1,d,h,min);let t=want;
  for(let i=0;i<2;i++){const p=parts(new Date(t));t+=want-Date.UTC(p.year,p.month-1,p.day,p.hour,p.minute)}return new Date(t)};
// the server restarts at 17:13 UTC, and automatic events don't start in the 45 minutes before that
const nearRestart=t=>{const m=t.getUTCHours()*60+t.getUTCMinutes(),r=17*60+13;return m<=r&&r-m<=45};
const next=(e,now=new Date())=>{const p=parts(now);
  for(let i=0;i<9;i++){const day=new Date(Date.UTC(p.year,p.month-1,p.day+i));
    if(e.day!=null&&![].concat(e.day).includes(day.getUTCDay()))continue;
    for(const [h,m] of e.times){const t=moment(day.getUTCFullYear(),day.getUTCMonth()+1,day.getUTCDate(),h,m);
      if(t>now&&!(e.auto&&nearRestart(t)))return t}}
  return null};
const until=(t,now=new Date())=>{const m=Math.max(1,Math.ceil((t-now)/6e4)),d=Math.floor(m/1440),h=Math.floor(m/60)%24;
  return d?`in ${d} day${d>1?'s':''}${h?` ${h} h`:''}`:h?`in ${h} h${h<6&&m%60?` ${m%60} min`:''}`:`in ${m} min`};
const when=(t,now=new Date())=>{const a=new Date(now),day=x=>new Date(x.getFullYear(),x.getMonth(),x.getDate()).getTime();
  const diff=Math.round((day(t)-day(a))/864e5),time=t.toLocaleTimeString([],{hour:'numeric',minute:'2-digit'});
  return (diff===0?'Today':diff===1?'Tomorrow':t.toLocaleDateString('en-US',{weekday:'long'}))+', '+time};
window.EVADE_SCHEDULE={EVENTS,next,until,when};
/* ---------- first screen: the next event that starts whatever the player count is ---------- */
const nx=document.querySelector('[data-next-event]');
if(nx){const put=()=>{const now=new Date(),a=EVENTS.filter(e=>!e.need).map(e=>[next(e,now),e]).filter(x=>x[0]).sort((x,y)=>x[0]-y[0])[0];
  if(!a)return;nx.children[1].textContent=a[1].name;nx.children[2].textContent=when(a[0],now)+', '+until(a[0],now);nx.hidden=false};put();setInterval(put,30000)}


/* ---------- fill any [data-event] row: its next time and how long until then ---------- */
const rows=[...document.querySelectorAll('[data-event]')];
if(rows.length){
  const fill=()=>{const now=new Date(),seen=[];
    for(const r of rows){const e=EVENTS.find(x=>x.id===r.dataset.event),t=e&&next(e,now);if(!t)continue;
      const w=r.querySelector('[data-when]'),u=r.querySelector('[data-until]');
      if(w){w.textContent=when(t,now);w.setAttribute('datetime',t.toISOString())}
      if(u)u.textContent=until(t,now);seen.push([t,r])}
    // soonest first, and the first one is marked
    seen.sort((a,b)=>a[0]-b[0]);const box=rows[0].parentNode;
    if(seen.some(([,r],i)=>box.children[i]!==r))seen.forEach(([,r])=>box.append(r));
    seen.forEach(([,r],i)=>r.classList.toggle('is-next',i===0))};
  document.documentElement.classList.add('has-times');fill();setInterval(fill,30000);
  // a long list shows the next eight, and a button opens the rest
  const list=rows[0].parentNode;
  if(list.hasAttribute('data-fold')&&rows.length>8){list.classList.add('cut');const b=document.createElement('button'),s=document.createElement('span');
    b.type='button';b.className='ghost-btn ev-more';s.textContent=`Show all ${rows.length} events`;b.append(s);list.after(b);
    b.addEventListener('click',()=>{list.classList.remove('cut');b.remove();const l=list.children[8].querySelector('a');if(l)l.focus({preventScroll:true})})}
}
/* ---------- the week: mark today (by server time) ---------- */
const wk=document.querySelector('[data-week]');
if(wk){const p=parts(new Date()),d=new Date(Date.UTC(p.year,p.month-1,p.day)).getUTCDay(),r=wk.querySelector(`[data-day="${d}"]`);if(r)r.classList.add('today')}
})();
