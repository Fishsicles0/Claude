(()=>{
const body=document.body, reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;
const intro=document.querySelector('.intro'), ib=document.querySelector('.intro-e'), logo=document.querySelector('.logo');
const ready=()=>{body.classList.remove('intro-on');body.classList.add('ready')};
// Intro: big E, it shrinks away, the badge spins in, then flies up into its place on the page.
// Pages can ask for the intro only on a visitor's first load: <body data-intro-once="storage-key">.
const once=body.dataset.introOnce;let seen=false;if(once){try{seen=localStorage.getItem(once)==='1';localStorage.setItem(once,'1')}catch(e){}}
// <body data-intro-session="key">: the intro plays once per browser session (not on every reload or Back).
const ses=body.dataset.introSession;if(ses&&!seen){try{seen=sessionStorage.getItem(ses)==='1';sessionStorage.setItem(ses,'1')}catch(e){}}
if(reduce||!intro||seen){intro&&intro.remove();ready()}else{
  setTimeout(()=>{
    const a=ib.getBoundingClientRect(), b=logo.getBoundingClientRect();
    intro.classList.add('fly');
    ib.style.transform=`translate(${(b.left+b.width/2)-(a.left+a.width/2)}px,${(b.top+b.height/2)-(a.top+a.height/2)}px) scale(${b.width/a.width})`;
    body.classList.remove('intro-on');body.classList.add('ready');
    logo.style.transition='opacity .35s ease';logo.style.opacity='0';
    setTimeout(()=>{logo.style.opacity='1';logo.closest('.logo-wrap').classList.add('landed');intro.classList.add('gone');setTimeout(()=>intro.remove(),1000)},850);
  },2250);
}
// Typing line behind the headline
const lore=document.querySelector('.lore'),lt=lore&&lore.querySelector('.lt'),lines=lore?lore.dataset.lore.split('|'):[];
if(!lore){}else if(!reduce){let i=0,j=0,del=false;const tick=()=>{const s=lines[i];
  if(!del){lt.textContent=s.slice(0,++j);if(j>=s.length){del=true;return setTimeout(tick,2000)}}
  else{lt.textContent=s.slice(0,--j);if(j<=0){del=false;i=(i+1)%lines.length;return setTimeout(tick,450)}}
  setTimeout(tick,del?32:85)};setTimeout(tick,3200)}else lt.textContent=lines[0];
// Twinkling + and x sparkles
const cv=document.querySelector('.spark');if(!cv)return;const ctx=cv.getContext('2d');let W,H,sp=[];
const TOP=+cv.dataset.top||0;const mk=()=>({x:Math.random()*W,y:TOP+Math.random()*(H-TOP),s:Math.random()*4+2.5,p:Math.random()*6.28,v:Math.random()*.02+.008,k:Math.random()<.5,dy:-(Math.random()*.12+.03),r:Math.random()<.3});
const size=()=>{const d=Math.min(devicePixelRatio||1,2);W=cv.clientWidth;H=cv.clientHeight;cv.width=W*d;cv.height=H*d;ctx.setTransform(d,0,0,d,0,0);sp=Array.from({length:Math.round(Math.min(+cv.dataset.max||46,W*H/(+cv.dataset.d||16000)))},mk)};
const draw=()=>{ctx.clearRect(0,0,W,H);ctx.lineCap='round';for(const s of sp){s.p+=s.v;s.y+=s.dy;if(s.y<(TOP?TOP:-10)){Object.assign(s,mk(),{y:H+10})}
  const a=Math.max(0,Math.sin(s.p));if(a<.02)continue;ctx.globalAlpha=a*(+cv.dataset.a||.85);ctx.strokeStyle=s.r?'#ff6a77':'#f3e7e9';ctx.lineWidth=1.4;
  ctx.save();ctx.translate(s.x,s.y);if(s.k)ctx.rotate(Math.PI/4);const z=s.s*(.6+a*.4);ctx.beginPath();ctx.moveTo(-z,0);ctx.lineTo(z,0);ctx.moveTo(0,-z);ctx.lineTo(0,z);ctx.stroke();ctx.restore()}
  if(on)requestAnimationFrame(draw);else running=false};
// Only animate while the sparkles are on screen and the tab is visible.
let vis=true,on=true,running=false;const go=()=>{on=vis&&!document.hidden;if(on&&!running){running=true;requestAnimationFrame(draw)}};
if(!reduce){size();addEventListener('resize',size);running=true;draw();
  if('IntersectionObserver' in window)new IntersectionObserver(e=>{vis=e[0].isIntersecting;go()}).observe(cv);
  document.addEventListener('visibilitychange',go)}
})();
