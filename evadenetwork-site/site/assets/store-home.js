/* Store page only: the homepage's header, menu, section reveal and sparkles switch.
   shop.js still runs the store itself (tabs, cards, cart, name, copy address). */
(()=>{
const body=document.body, root=document.documentElement;
const reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;
const $=(s,r=document)=>r.querySelector(s), $$=(s,r=document)=>[...r.querySelectorAll(s)];

/* ---------- header turns solid once you scroll ---------- */
const hdr=$('#hdr');
const onScroll=()=>hdr.classList.toggle('solid',scrollY>12||body.classList.contains('locked'));
addEventListener('scroll',onScroll,{passive:true});onScroll();

// highlight the nav link of the section on screen
const navLinks=$$('.nav a');
if('IntersectionObserver' in window){
  const io=new IntersectionObserver(es=>{for(const e of es){if(!e.isIntersecting)continue;
    navLinks.forEach(a=>a.getAttribute('href')==='#'+e.target.id?a.setAttribute('aria-current','true'):a.removeAttribute('aria-current'))}},{rootMargin:'-45% 0px -50% 0px'});
  navLinks.forEach(a=>{const h=a.getAttribute('href');const s=h.startsWith('#')&&$(h);s&&io.observe(s)});
}

/* ---------- slide-in menu below 920px ---------- */
const panel=$('#menu'), menuBtn=$('.menu-btn');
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
/* category bar: fade out once the store panel has scrolled past it */
(()=>{const bar=document.getElementById('catbar'),panel=document.getElementById('panel');if(!bar||!panel)return;
let raf=0;const check=()=>{raf=0;const b=bar.getBoundingClientRect(),p=panel.getBoundingClientRect();bar.classList.toggle('leave',p.bottom<b.bottom+40)};
addEventListener('scroll',()=>{if(!raf)raf=requestAnimationFrame(check)},{passive:true});addEventListener('resize',check);check()})();

/* Dec 19 audit: the green dot on the server address pills is live (grey while the server is offline) */
(()=>{const dots=[...document.querySelectorAll('.ipb .dot,.sf-ip .dot')];if(!dots.length)return;
fetch('/api/status').then(r=>r.json()).then(d=>{const on=!!(d&&d.online);const n=on&&d.players?d.players.online|0:0;
  dots.forEach(x=>{x.classList.toggle('off',!on);const b=x.closest('button,a');if(b)b.title=on?(n===1?'1 player online':n+' players online'):'Server offline right now'})}).catch(()=>{})})();
