/* Home page only. soon.js still runs the intro, the typing line and the
   sparkles; this file adds the header, menu, sections and content.
   Content comes from window.EVADE_HOME in content.js. */
(()=>{
const C=window.EVADE_HOME||{}, body=document.body, root=document.documentElement;
const reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;
const $=(s,r=document)=>r.querySelector(s), $$=(s,r=document)=>[...r.querySelectorAll(s)];
const discord=(C.links&&C.links.discord)||'https://discord.gg/KPJ3TwpQdm';

// tiny element builder: text is always set as text, never as HTML
const h=(tag,attrs,...kids)=>{const e=document.createElement(tag);for(const k in attrs||{}){const v=attrs[k];if(v==null||v===false)continue;
  if(k==='class')e.className=v;else if(k==='text')e.textContent=v;else e.setAttribute(k,v===true?'':v)}
  for(const k of kids.flat())if(k!=null&&k!==false)e.append(k.nodeType?k:document.createTextNode(k));return e};
const NS='http://www.w3.org/2000/svg';
const icon=(n,cls='ic')=>{const s=document.createElementNS(NS,'svg');s.setAttribute('class',cls);s.setAttribute('aria-hidden','true');
  const u=document.createElementNS(NS,'use');u.setAttribute('href','#i-'+n);s.append(u);return s};
const isExt=u=>/^https?:/i.test(u||'');
const linkAttrs=u=>isExt(u)?{href:u,rel:'noopener'}:{href:u};
// "2026-12-18" is read as a local date, so it never shows as the day before
const toDate=s=>s?new Date(/^\d{4}-\d{2}-\d{2}$/.test(s)?s+'T12:00:00':s):null;
const fmtDay=d=>d.toLocaleDateString('en-US',{month:'short',day:'numeric',year:'numeric'});
const fmtTime=d=>d.toLocaleTimeString([], {hour:'numeric',minute:'2-digit'});

/* ---------- header turns solid once you scroll ---------- */
const hdr=$('#hdr');
const onScroll=()=>hdr.classList.toggle('solid',scrollY>12||body.classList.contains('locked'));
addEventListener('scroll',onScroll,{passive:true});onScroll();

// highlight the nav link of the section on screen
const navLinks=$$('.nav a[href^="#"]');
if('IntersectionObserver' in window){
  const io=new IntersectionObserver(es=>{for(const e of es){if(!e.isIntersecting)continue;
    navLinks.forEach(a=>a.getAttribute('href')==='#'+e.target.id?a.setAttribute('aria-current','true'):a.removeAttribute('aria-current'))}},{rootMargin:'-45% 0px -50% 0px'});
  navLinks.forEach(a=>{const s=$(a.getAttribute('href'));s&&io.observe(s)});
}

/* ---------- slide-in menu below 920px ---------- */
const panel=$('#panel'), menuBtn=$('.menu-btn');
let lastFocus=null;
const focusables=()=>$$('a[href],button:not([disabled])',panel).filter(e=>e.offsetParent!==null);
const openMenu=()=>{lastFocus=document.activeElement;panel.hidden=false;body.classList.add('locked');onScroll();
  menuBtn.setAttribute('aria-expanded','true');menuBtn.setAttribute('aria-label','Close menu');
  requestAnimationFrame(()=>requestAnimationFrame(()=>panel.classList.add('open')));
  setTimeout(()=>{const f=$('.panel-links a',panel);f&&f.focus({preventScroll:true})},reduce?0:60)};
const closeMenu=(restore=true)=>{if(panel.hidden)return;panel.classList.remove('open');body.classList.remove('locked');onScroll();
  menuBtn.setAttribute('aria-expanded','false');menuBtn.setAttribute('aria-label','Open menu');
  setTimeout(()=>{if(!panel.classList.contains('open'))panel.hidden=true},reduce?0:450);
  if(restore&&lastFocus)lastFocus.focus({preventScroll:true})};
menuBtn.addEventListener('click',()=>panel.hidden?openMenu():closeMenu());
panel.addEventListener('click',e=>{
  if(e.target.closest('[data-close]'))return closeMenu();
  const a=e.target.closest('a');if(a)closeMenu(false)});   // choosing a link closes the menu, then the link is followed
panel.addEventListener('keydown',e=>{
  if(e.key==='Escape'){e.preventDefault();return closeMenu()}
  if(e.key!=='Tab')return;const f=focusables();if(!f.length)return;
  const first=f[0],last=f[f.length-1];
  if(e.shiftKey&&document.activeElement===first){e.preventDefault();last.focus()}
  else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first.focus()}});
matchMedia('(min-width:920px)').addEventListener('change',m=>{if(m.matches)closeMenu(false)});

/* ---------- sections fade up as they scroll into view ---------- */
if(!reduce&&'IntersectionObserver' in window){
  root.classList.add('rv');
  const io=new IntersectionObserver(es=>es.forEach(e=>{if(e.isIntersecting){e.target.classList.add('in');io.unobserve(e.target)}}),{rootMargin:'0px 0px -12% 0px',threshold:.01});
  $$('.reveal').forEach(s=>io.observe(s));
  // a jump link (#ladder) shows its section at once, even before the observer fires
  const show=()=>{const t=location.hash&&document.getElementById(location.hash.slice(1));t&&t.classList.contains('reveal')&&t.classList.add('in')};
  addEventListener('hashchange',show);show();
}

/* ---------- empty state builder ---------- */
const empty=(ic,title,desc,linkText)=>h('div',{class:'card empty'},icon(ic,'ic empty-ic'),h('p',{class:'empty-t',text:title}),h('p',{class:'empty-d',text:desc}),
  h('a',{class:'link',...linkAttrs(discord)},linkText+' ',icon('arrow')));

/* ---------- news ---------- */
const news=(C.news||[]).filter(p=>p&&p.title);
if(news.length){
  const box=$('[data-list=news]');box.textContent='';
  const post=(p,feat)=>{
    const d=toDate(p.date);
    const top=h('div',{class:'post-top'},p.tag&&h('span',{class:'tag',text:p.tag}),d&&h('time',{class:'meta',datetime:p.date,text:fmtDay(d)}));
    const inner=[top,h('h3',{text:p.title}),p.summary&&h('p',{text:p.summary}),p.link&&h('span',{class:'go'},'Read more ',icon('arrow'))];
    const tag=p.link?'a':'article', attrs={class:'card post'+(feat?' feat':''),...(p.link?linkAttrs(p.link):{})};
    return feat?h(tag,attrs,p.image&&h('img',{src:p.image,alt:'',loading:'lazy',decoding:'async'}),h('div',{class:'post-in'},...inner)):h(tag,attrs,...inner)};
  box.append(post(news[0],true));
  if(news.length>1)box.append(h('div',{class:'side'},news.slice(1,4).map(p=>post(p,false))));
  else box.style.gridTemplateColumns='1fr';
}

/* ---------- patch notes ---------- */
const notes=(C.patchNotes||[]).filter(n=>n&&n.version).slice(0,5);
if(notes.length){
  const box=$('[data-list=patchNotes]');box.textContent='';
  notes.forEach(n=>{const d=toDate(n.date);
    box.append(h('article',{class:'card note'},
      h('div',{class:'note-top'},n.mode&&h('span',{class:'tag',text:n.mode}),h('h3',{text:n.version}),d&&h('time',{class:'meta',datetime:n.date,text:fmtDay(d)})),
      (n.changes||[]).length&&h('ul',{},n.changes.map(c=>h('li',{text:c})))))});
}

/* ---------- events (past ones hide themselves) ---------- */
const now=Date.now();
const events=(C.events||[]).filter(e=>e&&e.name&&e.start&&toDate(e.start).getTime()>now-3*36e5).sort((a,b)=>toDate(a.start)-toDate(b.start)).slice(0,5);
if(events.length){
  const box=$('[data-list=events]');box.textContent='';
  events.forEach(e=>{const d=toDate(e.start);
    box.append(h('article',{class:'card ev'},
      h('div',{class:'ev-d','aria-hidden':'true'},h('b',{text:String(d.getDate())}),h('small',{text:d.toLocaleDateString('en-US',{month:'short'})})),
      h('div',{},h('div',{class:'meta'},e.mode&&h('span',{class:'tag dim',text:e.mode}),h('time',{class:'when',datetime:e.start},icon('clock'),fmtDay(d)+', '+fmtTime(d))),
        h('h3',{text:e.name}),e.detail&&h('p',{text:e.detail}))))});
}

/* ---------- trailer ---------- */
if(C.trailerUrl){
  const w=$('[data-trailer]');w.textContent='';
  w.append(h('a',{class:'play',...linkAttrs(C.trailerUrl),'aria-label':'Watch the Evade Network trailer'},icon('play')),h('p',{class:'play-t',text:'Watch the trailer'}));
}

/* ---------- the ladder ---------- */
const boards=C.leaderboards||{}, size=Math.max(3,Math.min(50,+C.ladderSize||10));
const tabs=$$('.tab'), filters=$('[data-filters]'), rowsEl=$('[data-rows]'), note=$('[data-note]'), board=$('#board');
let mode='hcf', stat=null;
const statsOf=m=>(boards[m]&&boards[m].stats)||[];
const renderRows=()=>{
  const st=statsOf(mode).find(s=>s.id===stat)||statsOf(mode)[0]||{label:'Kills',rows:[]};
  const rows=(st.rows||[]).filter(r=>r&&r.name).slice(0,size);
  $('[data-stat-name]').textContent=st.label;$('[data-stat-col]').textContent=st.label;
  $('[data-caption]').textContent=`${(boards[mode]&&boards[mode].label)||mode} leaderboard, ranked by ${st.label.toLowerCase()}`;
  const pod=$('[data-podium]');
  if(pod)[0,1,2].forEach(i=>{const li=$('.pod-'+(i+1),pod),r=rows[i];const pl=$('.pod-pl',li),vl=$('.pod-vl',li);pl.textContent='';
    if(r){pl.textContent=r.name;vl.textContent=String(r.value??'')}else{pl.append(h('span',{class:'bar'}),h('span',{class:'sr',text:'Open spot'}));vl.textContent='\u2013'}});
  rowsEl.textContent='';
  for(let i=pod?3:0;i<size;i++){const r=rows[i];
    rowsEl.append(r?h('tr',{},h('td',{class:'rk',text:String(i+1)}),h('td',{class:'pl',text:r.name}),h('td',{class:'vl',text:String(r.value??'')}))
      :h('tr',{class:'ph'},h('td',{class:'rk',text:String(i+1)}),h('td',{class:'pl'},h('span',{class:'bar'}),h('span',{class:'sr',text:'Open spot'})),h('td',{class:'vl',text:'\u2013'})))}
  note.hidden=rows.length>0;board.classList.toggle('no-rows',!rows.length)};
const renderFilters=()=>{
  filters.textContent='';
  statsOf(mode).forEach(s=>{const b=h('button',{class:'chip',type:'button','aria-pressed':String(s.id===stat)},h('span',{text:s.label}));
    b.addEventListener('click',()=>{stat=s.id;$$('.chip',filters).forEach(c=>c.setAttribute('aria-pressed',String(c===b)));renderRows()});filters.append(b)})};
const setMode=(m,focus)=>{if(!board||!boards[m])return;mode=m;stat=(statsOf(m)[0]||{}).id;
  tabs.forEach(t=>{const on=t.dataset.mode===m;t.setAttribute('aria-selected',String(on));t.tabIndex=on?0:-1;if(on){board.setAttribute('aria-labelledby',t.id);focus&&t.focus()}});
  renderFilters();renderRows()};
tabs.forEach((t,i)=>{t.addEventListener('click',()=>setMode(t.dataset.mode));
  t.addEventListener('keydown',e=>{const k=e.key;let j=null;
    if(k==='ArrowRight')j=(i+1)%tabs.length;else if(k==='ArrowLeft')j=(i-1+tabs.length)%tabs.length;else if(k==='Home')j=0;else if(k==='End')j=tabs.length-1;
    if(j!=null){e.preventDefault();setMode(tabs[j].dataset.mode,true)}})});
setMode('hcf');
// mode cards open their mode's leaderboard
$$('.mode[data-mode]').forEach(a=>a.addEventListener('click',()=>setMode(a.dataset.mode)));

/* ---------- launch countdown (off while launchDate is null) ---------- */
const launch=toDate(C.launchDate);
const soon=$('.soon');
if(launch&&!isNaN(launch)&&soon){
  const cells=['Days','Hours','Minutes','Seconds'].map(l=>{const b=h('b',{text:'00'});return [h('span',{class:'cd'},b,h('small',{text:l})),b]});
  const when=h('p',{class:'cd-when',text:fmtDay(launch)+', '+fmtTime(launch)});
  const tick=()=>{let s=Math.max(0,Math.floor((launch-Date.now())/1000));
    if(s<=0){soon.className='soon';soon.textContent='';soon.append(h('b',{class:'w1','data-t':"We're",text:"We're"}),h('b',{class:'w2','data-t':'live',text:'live'}));soon.setAttribute('aria-label',"We're live");when.remove();return false}
    const v=[Math.floor(s/86400),Math.floor(s/3600)%24,Math.floor(s/60)%60,s%60];
    cells.forEach(([,b],i)=>b.textContent=String(v[i]).padStart(2,'0'));return true};
  soon.className='soon count';soon.removeAttribute('role');soon.setAttribute('aria-label','Launches '+fmtDay(launch)+' at '+fmtTime(launch));
  soon.textContent='';cells.forEach(([c])=>soon.append(c));soon.after(when);
  if(tick()){const t=setInterval(()=>{if(!tick())clearInterval(t)},1000)}
}

/* ---------- tap-to-copy server address + live player count (off while showAddress is false) ---------- */
const S=C.server||{}, addr=$('.addr');
if(S.showAddress&&S.address&&addr){
  const on=h('span',{class:'addr-on',hidden:true},h('i'),h('span',{}));
  const msg=h('span',{class:'addr-msg','aria-live':'polite'});
  const btn=h('button',{class:'addr-btn',type:'button','aria-label':'Copy server address '+S.address},h('span',{},icon('copy'),S.address));
  btn.addEventListener('click',async()=>{try{await navigator.clipboard.writeText(S.address);msg.textContent='Copied. Paste it in Multiplayer.'}
    catch(e){msg.textContent='Server address: '+S.address}setTimeout(()=>msg.textContent='',3000)});
  addr.append(btn,h('div',{},on),msg);addr.hidden=false;
  if(S.playerCountApi)fetch(S.playerCountApi.replace('{address}',encodeURIComponent(S.address))).then(r=>r.json()).then(d=>{
    if(d&&d.online&&d.players&&d.players.online>=5){on.lastChild.textContent=d.players.online+' online';on.hidden=false}}).catch(()=>{});
}

/* ---------- sparkles switch (remembered on this device) ---------- */
const sw=$('#sparkles'), cv=$('.stage .spark');
if(sw&&cv){
  if(reduce){sw.checked=false;sw.disabled=true;sw.closest('.switch').title='Sparkles are off because your device asks for reduced motion'}
  else{let off=false;try{off=localStorage.getItem('evn-sparkles')==='0'}catch(e){}
    const apply=()=>{cv.style.display=sw.checked?'':'none'};   // soon.js stops drawing when the canvas is hidden
    sw.checked=!off;apply();
    sw.addEventListener('change',()=>{apply();if(sw.checked)dispatchEvent(new Event('resize'));try{localStorage.setItem('evn-sparkles',sw.checked?'1':'0')}catch(e){}})}
}
})();
