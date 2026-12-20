/* Shared bits for pages other than the home page: copy buttons with a toast,
   and (only where <body data-site-menu> is set) the header + slide-in menu. */
(()=>{
const $=(s,r=document)=>r.querySelector(s), $$=(s,r=document)=>[...r.querySelectorAll(s)], body=document.body;
let toast=null,tt=0;
const say=m=>{if(!toast){toast=document.createElement('div');toast.className='toast-c';toast.setAttribute('role','status');toast.append(document.createElement('span'));body.append(toast)}
  toast.firstChild.textContent=m;toast.classList.add('on');clearTimeout(tt);tt=setTimeout(()=>toast.classList.remove('on'),2600)};
$$('[data-copy]').forEach(b=>b.addEventListener('click',async()=>{const v=b.dataset.copy;
  try{await navigator.clipboard.writeText(v);say('Copied. Paste it in Multiplayer.')}catch(e){say('Server address: '+v)}}));
if(!('siteMenu' in body.dataset))return;
const hdr=$('#hdr'), panel=$('#panel'), btn=$('.menu-btn');
const onScroll=()=>hdr&&hdr.classList.toggle('solid',scrollY>12||body.classList.contains('locked'));
addEventListener('scroll',onScroll,{passive:true});onScroll();
if(!panel||!btn)return;
let last=null;
const open=()=>{last=document.activeElement;panel.hidden=false;body.classList.add('locked');onScroll();btn.setAttribute('aria-expanded','true');btn.setAttribute('aria-label','Close menu');
  requestAnimationFrame(()=>requestAnimationFrame(()=>panel.classList.add('open')));setTimeout(()=>{const f=$('.panel-links a',panel);f&&f.focus({preventScroll:true})},60)};
const close=(restore=true)=>{if(panel.hidden)return;panel.classList.remove('open');body.classList.remove('locked');onScroll();btn.setAttribute('aria-expanded','false');btn.setAttribute('aria-label','Open menu');
  setTimeout(()=>{if(!panel.classList.contains('open'))panel.hidden=true},450);if(restore&&last)last.focus({preventScroll:true})};
btn.addEventListener('click',()=>panel.hidden?open():close());
panel.addEventListener('click',e=>{if(e.target.closest('[data-close]'))return close();if(e.target.closest('a'))close(false)});
panel.addEventListener('keydown',e=>{if(e.key==='Escape'){e.preventDefault();return close()}
  if(e.key!=='Tab')return;const f=$$('a[href],button:not([disabled])',panel).filter(x=>x.offsetParent!==null);if(!f.length)return;
  if(e.shiftKey&&document.activeElement===f[0]){e.preventDefault();f[f.length-1].focus()}else if(!e.shiftKey&&document.activeElement===f[f.length-1]){e.preventDefault();f[0].focus()}});
})();
/* Dec 20: the "On this page" list starts folded on phones so the policy text is the first thing you see. */
if(matchMedia('(max-width:620px)').matches)document.querySelectorAll('details.toc').forEach(d=>d.open=false);
