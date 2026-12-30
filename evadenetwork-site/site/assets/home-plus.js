/* Home page upgrade (Dec 19): hero slideshow, counters, photo rail + viewer,
   copy buttons and the live player line in the join band. */
(()=>{
const $=(s,r=document)=>r.querySelector(s), $$=(s,r=document)=>[...r.querySelectorAll(s)];
const reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;

/* ---------- hero slideshow: one photo every 7 s, only while the hero is on screen ---------- */
const slides=$$('.slide'), now=$('.now-n'), bars=$$('.now-bars i'), stage=$('.stage');
const SLIDE=7000;
if(slides.length>1&&!reduce){
  let i=0,timer=null,vis=true,paused=false;
  const tall=matchMedia('(max-aspect-ratio: 3/4)').matches;
  const load=s=>{if(s.dataset.src){if(tall&&s.dataset.p){s.src=s.dataset.p}else{s.srcset=s.dataset.srcset;s.src=s.dataset.src}delete s.dataset.src;delete s.dataset.srcset}};
  const mark=()=>bars.forEach((b,k)=>{b.classList.toggle('done',k<i);b.classList.remove('on');if(k===i){void b.offsetWidth;b.classList.add('on')}});
  const show=n=>{const prev=slides[i];i=(n+slides.length)%slides.length;const next=slides[i];load(slides[(i+1)%slides.length]);
    const go=()=>{prev.classList.remove('on');prev.classList.add('off');next.classList.remove('off');void next.offsetWidth;next.classList.add('on');
      if(now){now.classList.add('swap');setTimeout(()=>{now.textContent=next.dataset.name||'';now.classList.remove('swap')},450)}mark()};
    next.complete&&next.naturalWidth?go():next.addEventListener('load',go,{once:true})};
  const tick=()=>{clearTimeout(timer);timer=setTimeout(()=>{if(vis&&!paused&&!document.hidden)show(i+1);tick()},SLIDE)};
  // Pause / play control for the rotating photos (WCAG 2.2.2), kept in the corner opposite "Now showing".
  const pp=document.createElement('button');pp.type='button';pp.className='slide-pp';pp.setAttribute('aria-label','Pause the background slideshow');pp.setAttribute('aria-pressed','false');
  pp.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path class="pp-pause" d="M7 5h3.5v14H7zM13.5 5H17v14h-3.5z"/><path class="pp-play" d="M8 5l11 7-11 7z"/></svg>';
  pp.addEventListener('click',()=>{paused=!paused;stage.classList.toggle('paused',paused);pp.setAttribute('aria-pressed',String(paused));pp.setAttribute('aria-label',paused?'Play the background slideshow':'Pause the background slideshow');if(!paused){mark();tick()}});
  stage&&stage.append(pp);
  document.documentElement.style.setProperty('--slide',SLIDE+'ms');
  // start once the page is idle, so the first photo and the intro get the bandwidth
  const start=()=>{load(slides[1]);mark();tick()};
  document.readyState==='complete'?setTimeout(start,1500):addEventListener('load',()=>setTimeout(start,1500),{once:true});
  if('IntersectionObserver' in window&&stage)new IntersectionObserver(e=>{vis=e[0].isIntersecting;$$('.slide.on').forEach(s=>s.style.animationPlayState=vis?'running':'paused')}).observe(stage);
}else if(bars[0])bars[0].classList.add('done');

/* ---------- feature numbers count up when they scroll into view ---------- */
const feats=$('.feats');
if(feats&&'IntersectionObserver' in window){
  const io=new IntersectionObserver(es=>{if(!es[0].isIntersecting)return;io.disconnect();feats.classList.add('in-view');if(reduce)return;
    $$('[data-count]',feats).forEach(b=>{const end=parseFloat(b.dataset.count),dec=(b.dataset.count.split('.')[1]||'').length;if(!end)return;
      const t0=performance.now(),dur=1100;const step=t=>{const k=Math.min(1,(t-t0)/dur),e=1-Math.pow(1-k,3);b.textContent=(end*e).toFixed(dec);if(k<1)requestAnimationFrame(step);else b.textContent=b.dataset.count};
      b.textContent=(0).toFixed(dec);requestAnimationFrame(step)})},{threshold:.25});
  io.observe(feats);
}

/* ---------- photo rail: arrows, progress bar ---------- */
const rail=$('.rail'), prog=$('.rail-prog i'), [prevB,nextB]=$$('.rail-b');
if(rail){
  const upd=()=>{const max=rail.scrollWidth-rail.clientWidth;const w=Math.max(.12,rail.clientWidth/rail.scrollWidth);
    if(prog){prog.style.setProperty('--w',(w*100)+'%');prog.style.setProperty('--x',(max>0?rail.scrollLeft/max*(1-w)*100:0)+'%')}
    if(prevB){prevB.disabled=rail.scrollLeft<8;nextB.disabled=rail.scrollLeft>max-8}};
  rail.addEventListener('scroll',upd,{passive:true});addEventListener('resize',upd);upd();
  $$('.rail-b').forEach(b=>b.addEventListener('click',()=>{const card=$('.shot',rail);const step=card?card.getBoundingClientRect().width+18:400;
    rail.scrollBy({left:step*Math.max(1,Math.floor(rail.clientWidth/step))*(+b.dataset.dir),behavior:reduce?'auto':'smooth'})}));
  // drag to scroll with a mouse
  let down=null,moved=false;
  rail.addEventListener('pointerdown',e=>{if(e.pointerType!=='mouse')return;down={x:e.clientX,l:rail.scrollLeft};moved=false});
  addEventListener('pointermove',e=>{if(!down)return;const dx=e.clientX-down.x;if(Math.abs(dx)>6){moved=true;rail.style.scrollSnapType='none';rail.scrollLeft=down.l-dx}});
  addEventListener('pointerup',()=>{if(!down)return;down=null;rail.style.scrollSnapType=''});
  rail.addEventListener('click',e=>{if(moved){e.preventDefault();e.stopPropagation();moved=false}},true);
}

/* ---------- full-screen photo viewer ---------- */
const shots=$$('.shot-b');
if(shots.length&&typeof HTMLDialogElement==='function'){
  const NS='http://www.w3.org/2000/svg';
  const ic=n=>{const s=document.createElementNS(NS,'svg');s.setAttribute('class','ic');s.setAttribute('aria-hidden','true');const u=document.createElementNS(NS,'use');u.setAttribute('href','#i-'+n);s.append(u);return s};
  const el=(t,c,a={})=>{const e=document.createElement(t);if(c)e.className=c;for(const k in a)e.setAttribute(k,a[k]);return e};
  const dlg=el('dialog','lb',{'aria-label':'Photo viewer'});
  const fig=el('figure','lb-fig'), img=el('img','lb-img',{alt:''}), cap=el('figcaption','lb-cap');
  const t=el('span','lb-t'), d=el('span','lb-d'), c=el('span','lb-c');
  const x=el('button','lb-x',{type:'button','aria-label':'Close'}), p=el('button','lb-p',{type:'button','aria-label':'Previous photo'}), n=el('button','lb-n',{type:'button','aria-label':'Next photo'});
  x.append(ic('x'));p.append(ic('arrow'));n.append(ic('arrow'));
  fig.append(img,p,n);cap.append(t,d,c);dlg.append(x,fig,cap);document.body.append(dlg);
  let cur=0,opener=null;
  const show=k=>{cur=(k+shots.length)%shots.length;const b=shots[cur];img.src=b.dataset.full;img.alt=$('img',b).alt;
    t.textContent=$('.shot-t',b).textContent;d.textContent=$('.shot-d',b).textContent;c.textContent=String(cur+1).padStart(2,'0')+' / '+String(shots.length).padStart(2,'0');
    img.style.animation='none';void img.offsetWidth;img.style.animation='';
    const nx=new Image();nx.src=shots[(cur+1)%shots.length].dataset.full};
  shots.forEach((b,k)=>b.addEventListener('click',()=>{opener=b;show(k);dlg.showModal();document.body.classList.add('lb-open')}));
  dlg.addEventListener('close',()=>{document.body.classList.remove('lb-open');opener&&opener.focus({preventScroll:true})});
  x.addEventListener('click',()=>dlg.close());p.addEventListener('click',()=>show(cur-1));n.addEventListener('click',()=>show(cur+1));
  fig.addEventListener('click',e=>{if(e.target===fig)dlg.close()});
  dlg.addEventListener('keydown',e=>{if(e.key==='ArrowRight')show(cur+1);else if(e.key==='ArrowLeft')show(cur-1)});
  let sx=null;fig.addEventListener('touchstart',e=>{sx=e.touches[0].clientX},{passive:true});
  fig.addEventListener('touchend',e=>{if(sx==null)return;const dx=e.changedTouches[0].clientX-sx;if(Math.abs(dx)>50)show(cur+(dx<0?1:-1));sx=null});
}

/* ---------- copy the server address ---------- */
let toast=null,tt=0;
const say=m=>{if(!toast){toast=document.createElement('div');toast.className='toast-c';toast.setAttribute('role','status');toast.append(document.createElement('span'));document.body.append(toast)}
  toast.firstChild.textContent=m;toast.classList.add('on');clearTimeout(tt);tt=setTimeout(()=>toast.classList.remove('on'),2600)};
$$('[data-copy]').forEach(b=>b.addEventListener('click',async()=>{const v=b.dataset.copy;
  try{await navigator.clipboard.writeText(v);const cp=b.closest('.hero')&&$('[data-copied]');if(cp)cp.hidden=false;else say('Copied. Paste it in Multiplayer.');b.classList.add('ok');setTimeout(()=>b.classList.remove('ok'),1600)}catch(e){say('Server address: '+v)}}));

/* ---------- phones can't run Java Minecraft: offer to send the address to the computer ---------- */
const sh=$('[data-share]');
if(sh&&navigator.share&&matchMedia('(pointer: coarse) and (max-width: 760px)').matches){sh.hidden=false;sh.previousElementSibling.hidden=true;
  sh.addEventListener('click',()=>navigator.share({title:'Evade Network',text:'Minecraft Java server address: play.evadenetwork.com',url:'https://evadenetwork.com/join'}).catch(()=>{}))}

/* ---------- live players in the join band ---------- */
const live=$('[data-live]');
if(live)fetch('/api/status').then(r=>r.json()).then(d=>{if(!d||!d.online)return;const n=(d.players&&d.players.online)|0;if(n<5)return;
  live.lastChild.textContent=n+' players online now';live.hidden=false}).catch(()=>{});
})();

/* ---------- trailer band: teaser reel + running REC timecode while it is on screen ---------- */
(()=>{const band=document.querySelector('.trailer-band');if(!band)return;
const imgs=[...band.querySelectorAll('.reel-imgs .trailer-art')],cap=band.querySelector('.reel-n'),tc=band.querySelector('[data-tc]');
const reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;
let vis=false,i=0,t0=0,acc=0,raf=0,timer=0;
const tallT=matchMedia('(max-width: 600px) and (orientation: portrait)').matches;
const load=s=>{if(s&&s.dataset.src){if(tallT&&s.dataset.p){s.src=s.dataset.p}else{s.srcset=s.dataset.srcset;s.src=s.dataset.src}delete s.dataset.src;delete s.dataset.srcset}};
const next=()=>{const a=imgs[i];i=(i+1)%imgs.length;const b=imgs[i];load(imgs[(i+1)%imgs.length]);
  const go=()=>{a.classList.remove('on');void b.offsetWidth;b.classList.add('on');if(cap){cap.classList.add('swap');setTimeout(()=>{cap.textContent=b.dataset.name;cap.classList.remove('swap')},400)}};
  b.complete&&b.naturalWidth?go():b.addEventListener('load',go,{once:true})};
const pad=n=>String(n).padStart(2,'0');
const tick=t=>{if(!vis)return;const ms=acc+(t-t0);const f=Math.floor(ms/1000*24)%24,s=Math.floor(ms/1000);
  if(tc)tc.textContent=`${pad(Math.floor(s/3600))}:${pad(Math.floor(s/60)%60)}:${pad(s%60)}:${pad(f)}`;raf=requestAnimationFrame(tick)};
const start=()=>{if(vis)return;vis=true;t0=performance.now();raf=requestAnimationFrame(tick);if(!reduce&&imgs.length>1){load(imgs[1]);clearInterval(timer);timer=setInterval(next,5500)}};
const stop=()=>{if(!vis)return;vis=false;acc+=performance.now()-t0;cancelAnimationFrame(raf);clearInterval(timer)};
if('IntersectionObserver' in window)new IntersectionObserver(e=>e[0].isIntersecting?start():stop(),{threshold:.2}).observe(band);

})();
/* ---------- Dec 20 (website audit): hero copy button first, and empty sections merged into one ---------- */
(()=>{const $=(s,r=document)=>r.querySelector(s), $$=(s,r=document)=>[...r.querySelectorAll(s)];
const addr=$('.stage .addr'),btns=$('.stage .btns');if(addr&&btns)btns.before(addr);
const lists=['news','patchNotes','events'].map(k=>$(`[data-list=${k}]`));
if(lists.every(l=>l&&l.querySelector('.card.empty'))){
  const duo=$('.duo');if(duo)duo.hidden=true;
  const nk=$('#news .kick');if(nk)nk.lastChild.textContent='News & events';
  const e=$('#news .card.empty');if(e){$('.empty-t',e).textContent='Nothing posted yet';$('.empty-d',e).textContent='News, patch notes and event times go up here and in the Discord first. The public beta is open now, so jump in.'}
  $$('a[href="#patch-notes"],a[href="#events"]').forEach(a=>{const li=a.closest('.panel-links li');if(li)li.hidden=true;else if(a.closest('.nav'))a.hidden=true;else a.setAttribute('href','#news')});
  $$('.panel-links li:not([hidden]) .n').forEach((n,k)=>n.textContent=String(k+1).padStart(2,'0'));
  if(/^#(events|patch-notes)$/.test(location.hash)){const n=$('#news');if(n)setTimeout(()=>n.scrollIntoView(),50)}
  $$('main .kick .idx').filter(x=>!x.closest('[hidden]')).forEach((x,k)=>x.textContent=String(k+1).padStart(2,'0'));
}
})();
