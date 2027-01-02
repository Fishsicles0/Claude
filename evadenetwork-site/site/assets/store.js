/* Store page. Prices, limits and balances always come from the server; nothing here decides what anything costs. */
(()=>{
const $=s=>document.getElementById(s), el=(t,p={},...k)=>{const n=document.createElement(t);for(const a in p){if(a==='class')n.className=p[a];else if(a.startsWith('on'))n.addEventListener(a.slice(2),p[a]);else if(a in n&&a!=='list')n[a]=p[a];else n.setAttribute(a,p[a])}n.append(...k.flat(9).filter(x=>x!=null&&x!==false));return n};
const ICONS='switcher,grappling-hook,anti-build-bone,ninja-star,time-warp,berserk,pocket-bard,shadow-cloak,rocket,second-chance,antidote,focus,combo,guard-shell,web-bomb,anti-trap-beacon,key,crate,kit,tag,look,cape,stone-gaze,frost-nova,power-cut,bloodlust,sunstone,adrenaline,quick-maths,pearl-lock,tracker,flash,book,bell,blood,heart,lightning,shatter,sigil,soul,tornado,feather,ender,sparks,fireworks,gem,crown,tag-goat,tag-raider,tag-clutch,tag-sweat,tag-potgod,tag-pearl,tag-nightowl,join-warzone,join-back,join-raid,join-legend,rank-outlaw,rank-warlord,rank-evader,key-common,key-rare,common-night-vision,common-hydrated,common-autosmelt,common-magnet,common-lumberjack,rare-speed-i,legendary-speed-ii,rare-fire-resistance,rare-implants,rare-scholar,rare-soft-landing,legendary-recover,rare-hellforged-i,legendary-hellforged-ii,legendary-plunder,book-common,book-rare,book-legendary,trail-snow,trail-bubbles,trail-gold,trail-ink,kill-frost,kill-confetti,kill-goldrush,kill-shadow'.split(','), KIND={ability:'Ability items',book:'Enchant books',key:'Keys',kit:'Kits',crate:'Crates',look:'Looks',cosmetic:'Looks',title:'Titles',tag:'Tags',trail:'Trails',cape:'Capes'};
const BY={snowball:'switcher',fishing_rod:'grappling-hook',bone:'anti-build-bone',nether_star:'ninja-star',clock:'time-warp',firework_rocket:'rocket',ender_pearl:'second-chance',ender_eye:'second-chance',cobweb:'web-bomb',beacon:'anti-trap-beacon',turtle_scute:'guard-shell',shield:'guard-shell',tripwire_hook:'key',trial_key:'key',chest:'crate',ender_chest:'crate',name_tag:'tag',enchanted_book:'book',blaze_powder:'look',cosmetic:'look',title:'tag',trail:'look'};
const ART={package:'crate','kill-firework':'fireworks','trail-hearts':'heart','trail-notes':'pocket-bard','trail-flame':'look','trail-crimson':'feather','tag-og':'crown'};
const RANKPIC=['','rank-outlaw','rank-warlord','rank-evader'];
const slug=s=>String(s||'').toLowerCase().replace(/[^a-z0-9]+/g,'-').replace(/^-|-$/g,'');
const pic=i=>{const id=slug(i.id),all=[ART[id],slug(i.name),(i.kind==='book'||i.kind==='key')&&i.kind+'-'+i.rarity,id,i.rank&&RANKPIC[i.rank],id.replace(/^(kill|trail)-/,''),BY[String(i.icon||'').toLowerCase()],slug(i.icon),BY[i.kind],slug(i.kind),'gem'],n=all.find(x=>x&&ICONS.includes(x)),at=ICONS.indexOf(n);return el('i',{class:'px','aria-hidden':'true',style:`--c:${at%10};--r:${Math.floor(at/10)};--d:-${Math.round(performance.now()%6000)}ms`})};
const head=(u,s)=>`https://mc-heads.net/avatar/${encodeURIComponent(u)}/${s}`, num=n=>Number(n).toLocaleString('en-US'), cr=n=>num(n)+' credit';
let cat={open:false,items:[],wins:[]}, view=null, code='', to='', kind='', sure=false, busy=false, req='', msg='', done='', loaded=false, seen=false, all=new Set(), first=true;const mq=matchMedia('(min-width:760px)');let wide=mq.matches;mq.addEventListener('change',()=>{wide=mq.matches;draw()});
const bask=new Map(), item=id=>cat.items.find(i=>i.id===id), who=()=>view&&(view.to.find(p=>p.uuid===to)||view.to[0]);
/* a rank costs the difference to the best one the player has; the server works it out again */
const own=()=>{const p=who();return p?cat.items.filter(i=>i.rank&&p.has.includes(i.id)).sort((a,b)=>b.rank-a.rank)[0]:null}, cost=i=>{const o=i.rank&&own();return o&&o.rank<i.rank?Math.max(1,i.price-o.price):i.price};
const total=()=>[...bask].reduce((s,[id,q])=>s+(item(id)?cost(item(id))*q:0),0), count=()=>[...bask.values()].reduce((a,b)=>a+b,0);
const uid=()=>crypto.randomUUID?crypto.randomUUID():[...crypto.getRandomValues(new Uint8Array(16))].map(b=>b.toString(16).padStart(2,'0')).join('');
/* how many more of this item the chosen player can still get: the smallest of its limits */
const soon=i=>i.opensAt>Date.now(), sum=f=>[...bask].reduce((s,[id,q])=>{const o=item(id);return s+(o&&f(o)?q:0)},0);
const day=i=>i.dayLimit?i.dayLimit-((who()?.used||{})[i.group]||0)-sum(o=>o.dayLimit&&o.group===i.group):64;
const map=i=>i.mapLimit?i.mapLimit-((who()?.usedMap||{})[i.mapGroup]||0)-sum(o=>o.mapLimit&&o.mapGroup===i.mapGroup):64;
const left=i=>{const p=who(),q=bask.get(i.id)||0;return Math.min(soon(i)?-q:64-q,i.once?(p&&(p.has.includes(i.id)||i.rank&&own()?.rank>=i.rank)?0:1)-q:64,day(i),map(i))};
const api=async(p,b)=>{try{const r=await fetch('/api/gift/'+p,b?{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(b)}:{cache:'no-store'});return{s:r.status,j:await r.json()}}catch(e){return{s:0,j:{error:"We couldn't reach the store. Check your connection and try again."}}}};

/* ---- code field ---- */
const inp=$('code'), clean=v=>{v=String(v).toUpperCase().trim().replace(/^EVADE[\s-]+/,'').replace(/[^A-Z0-9]/g,'');return v.length>20&&v.startsWith('EVADE')?v.slice(5):v}, group=v=>(v.slice(0,20).match(/.{1,5}/g)||[]).join('-');
const say=(t,bad)=>{$('code-msg').textContent=t;$('code-msg').previousElementSibling.previousElementSibling.classList.toggle('bad',!!bad);inp.setAttribute('aria-invalid',bad?'true':'false')};
inp.addEventListener('input',()=>{const end=inp.selectionStart===inp.value.length,before=clean(inp.value.slice(0,inp.selectionStart)).length,v=group(clean(inp.value));inp.value=v;
  const pos=end?v.length:Math.min(v.length,before+Math.max(0,Math.ceil(before/5)-1));inp.setSelectionRange(pos,pos);say('')});
$('code-form').addEventListener('submit',async e=>{e.preventDefault();if(busy)return;const c=clean(inp.value);
  if(!c)return say('Type in the code from your gift card.',1),inp.focus();
  if(/[IO01]/.test(c))return say('Check your code. Codes never use the letters I and O or the numbers 0 and 1.',1),inp.focus();
  if(c.length!==20)return say(`A code has 20 letters and numbers after EVADE. This one has ${c.length}.`,1),inp.focus();
  open(c)});
async function open(c,quiet){busy=true;const b=$('code-form').querySelector('.sbtn'),t=b.firstChild;b.disabled=true;t.textContent='Opening your card';
  const r=await api('card',{code:c});busy=false;b.disabled=false;t.textContent='Open my card';
  if(r.s!==200){if(quiet)save('');say(r.j.error||'Something went wrong. Try again.',1);if(!quiet)inp.focus();return}
  code=c;save(c);inp.value='';say('');to=(r.j.to.find(p=>p.uuid===r.j.uuid)||r.j.to[0]||{}).uuid;show(r.j);trim();draw();if(!quiet){$('card-hi').focus({preventScroll:true});scrollTo({top:0,behavior:'instant'})}poll()}
const save=c=>{try{c?sessionStorage.setItem('evade-card',c):sessionStorage.removeItem('evade-card')}catch(e){}};
$('card-close').addEventListener('click',()=>{code='';view=null;to='';msg='';done='';sure=false;save('');show(null);draw();inp.focus()});

function show(v){view=v;const g=$('gc'),im=$('gc-h');$('code-form').hidden=!!v;$('card-open').hidden=!v;
  if(!v){roll.at=0;cancelAnimationFrame(roll.f);g.classList.remove('on');$('gc-n').textContent='HCF';$('gc-s').textContent='gift card';im.hidden=true;$('gc-w').textContent='Won in game, never sold';return}
  g.classList.add('on');roll(v.balance);$('gc-s').textContent='store credit';im.src=head(v.uuid,80);im.hidden=false;$('gc-w').textContent=v.name;
  $('card-hi').replaceChildren(el('b',{},v.name),`, you have ${cr(v.balance)} to spend.`,v.wins[0]?` Your last win was ${v.wins[0].why||'an event'}, for ${num(v.wins[0].amount)}.`:'')}

/* ---- items ---- */
function step(i,small){const q=bask.get(i.id)||0;return el('div',{class:'qt',role:'group','aria-label':`Amount of ${i.name}`},
  el('button',{type:'button','aria-label':`One less ${i.name}`,'data-k':'-'+i.id+(small?'b':''),onclick:()=>set(i,q-1)},'\u2212'),el('output',{},String(q)),
  el('button',{type:'button','aria-label':`One more ${i.name}`,'data-k':'+'+i.id+(small?'b':''),disabled:left(i)<1||q>63||need(i)>0,onclick:()=>set(i,q+1)},'+'))}
function set(i,q){const was=bask.get(i.id)||0;if(i.rank&&q>0)for(const id of [...bask.keys()])if(item(id)?.rank)bask.delete(id);q<1?bask.delete(i.id):bask.set(i.id,q);sure=false;req='';msg='';done='';draw();if(q>was)hop(i.id)}
/* the picture jumps once when it goes in the basket */
const calm=matchMedia('(prefers-reduced-motion:reduce)');
function hop(id){if(calm.matches)return;const b=document.querySelector(`#grid [data-k="${CSS.escape('+'+id)}"],#rank-list [data-k="${CSS.escape('+'+id)}"]`),x=b&&b.closest('.it,.rk').querySelector('.px,.em');fly(x);
  x&&x.animate([{transform:'none'},{transform:'translateY(3px) scale(1.06,.92)',offset:.18},{transform:'translateY(-14px) scale(.97,1.05)',offset:.5},{transform:'scale(1.05,.95)',offset:.8},{transform:'none'}],{duration:320,easing:'ease-out'});
  $('bar-t').animate([{transform:'scale(1.06)'},{transform:'none'}],{duration:180,easing:'ease-out'})}
/* and a copy of it flies to the basket, or to the red bar on a phone, which answers with a small bump */
function fly(x){if(!x)return;const to=$('bar').hidden?$('basket-h'):$('bar-t'),a=x.getBoundingClientRect(),z=to.getBoundingClientRect();if(!a.width||z.bottom<0||z.top>innerHeight+90)return;
  const c=x.cloneNode(),dx=z.left+Math.min(z.width,80)/2-a.left-a.width/2,dy=Math.min(z.top+z.height/2,innerHeight-28)-a.top-a.height/2;c.className+=' flyer';c.style.cssText+=`;left:${a.left}px;top:${a.top}px;width:${a.width}px;height:${a.height}px;--s:${a.width}px`;document.body.append(c);
  c.animate([{transform:'none',opacity:1},{transform:`translate(${dx*.45}px,${dy*.45-70}px) scale(.8) rotate(-8deg)`,opacity:1,offset:.45},{transform:`translate(${dx}px,${dy}px) scale(.18) rotate(6deg)`,opacity:.5}],{duration:520,easing:'cubic-bezier(.45,.05,.55,.95)'}).finished.finally(()=>c.remove())}
/* credit counts up when a card is opened, and down after buying */
function roll(n){const b=$('gc-n'),from=roll.at??0;roll.at=n;cancelAnimationFrame(roll.f);if(calm.matches||from===n){b.textContent=num(n);return}const t0=performance.now();(function go(t){const k=Math.min(1,Math.max(0,(t-t0)/700)),e=1-(1-k)**3;b.textContent=num(Math.round(from+(n-from)*e));if(k<1)roll.f=requestAnimationFrame(go)})(t0)}
/* between two maps only looks are on sale */
const gear=()=>cat.items.some(i=>i.kind!=='look'&&!i.rank);
/* drop what the chosen player can't get (already owned, over the daily limit, gone from the store) */
function trim(){let cut=[],gone=false;for(const [id,q] of [...bask]){const i=item(id);if(!i){bask.delete(id);gone=true;continue}const over=-left(i);if(over>0){q-over>0?bask.set(id,q-over):bask.delete(id);cut.push(i.name)}}if(gone){req='';sure=false;msg='Something in your basket is no longer on sale, so we took it out.'+(cat.map&&!gear()?' It will be sold again when the next map starts.':'')}if(cut.length){req='';sure=false;msg=`We took ${cut.join(', ')} down to what ${who().name} can still get.`}}
/* what a shared limit counts, in words: "ability items", "legendary enchant books" */
const shares=(i,lim,grp)=>{const g=cat.items.filter(o=>o[lim]&&o[grp]===i[grp]);if(g.length<2)return'';const one=k=>g.every(o=>o[k]===i[k]);return one('kind')?` ${one('rarity')&&i.rarity&&cat.items.some(o=>o.kind===i.kind&&o.rarity!==i.rarity)?i.rarity+' ':''}${(KIND[i.kind]||i.kind).toLowerCase()}`:' of these items'};
const has=i=>i.once&&who()?.has.includes(i.id);
/* credit still missing for one more of this, after what is in the basket */
const need=i=>view?Math.max(0,cost(i)-(view.balance-total())):0;
function limits(i){const p=who(),out=[];if(i.once)out.push(has(i)?`${p.name} already has this`:'You can get this once');
  if(soon(i))out.push(`Opens ${when(i.opensAt)}`);
  for(const [lim,grp,n,per,now] of [['mapLimit','mapGroup',map(i),'per map','this map'],['dayLimit','group',day(i),'a day','today']])if(i[lim]){const nm=shares(i,lim,grp);
    out.push(!p?`Up to ${i[lim]}${i[lim]===1&&!/^ of/.test(nm)?nm.replace(/s$/,''):nm} ${per}`:n>0?`${n}${nm} left ${now}`:`No more${nm} ${now} for ${p.name}`)}
  return out}
const TIER=[['legendary','Legendary'],['rare','Rare'],['common','Common'],['','Other items']];
function card(i,skip){const q=bask.get(i.id)||0,n=!q&&!has(i)&&cat.open?need(i):0,nm=i.kind==='book'?i.name.replace(/^(common|rare|legendary) /i,''):i.name;
  return el('li',{class:'card it'},el('div',{class:'it-p'},pic(i)),el('div',{class:'it-t'},el('h4',{},(i.qty>1?i.qty+' x ':'')+nm),...(i.text||'').split('\n').filter(Boolean).map((t,n)=>el('p',{class:n?'it-m':''},t)),limits(i).filter(l=>!skip.includes(l)).map(l=>el('p',{class:'it-l'},l)),n>0&&el('p',{class:'it-l it-n'},`You need ${num(n)} more credit`)),
    el('div',{class:'it-b'},el('span',{class:'it-c'},num(i.price),el('small',{},' credit')),q?step(i):el('button',{type:'button',class:'add','data-k':'+'+i.id,disabled:left(i)<1||n>0||!cat.open,'aria-label':`Add ${i.name}`,onclick:()=>set(i,1)},el('span',{},'Add'))))}
/* how a rank looks in game: colors and lines as EvadeHCF writes them. The server's list can send its own `look`; these are the ones of 2.6.0. */
const LOOKS={1:{tagColors:['#3F8CFF','#7CC8FF'],hues:[['Azure','#4D9DFF'],['Rose','#FF7A9C'],['Sky','#7CC8FF'],['Mint','#7DF0B4'],['Lilac','#C9A0FF'],['Cream','#FFF3C4']],pets:['Fox','Cat','Wolf','Rabbit','Allay','Bee']},
  2:{tagColors:['#FF55FF','#B86BFF'],hues:[['Orchid','#FF9AE8','#A874FF'],['Dusk','#7A8BFF','#FF8AD0'],['Lagoon','#55FFFF','#4F8CFF'],['Venom','#D0FF5A','#35C46A'],['Ruby','#FF4D5E','#FFB3C8'],['Ice','#FFFFFF','#7FC4FF']],join:40},
  3:{tagColors:['#FF4A4A'],shine:['#FFE27A','#FF9A4D'],kill:30}};
const mix=(a,b,t)=>'#'+[1,3,5].map(i=>Math.round(parseInt(a.slice(i,i+2),16)*(1-t)+parseInt(b.slice(i,i+2),16)*t).toString(16).padStart(2,'0')).join('');
const along=(c,f)=>{if(c.length<2)return c[0];const p=Math.min(1,Math.max(0,f))*(c.length-1),s=Math.min(c.length-2,Math.floor(p));return mix(c[s],c[s+1],p-s)};
/* too dark to read on a dark screen: lifted in steps, like the game does */
const lum=c=>[1,3,5].reduce((s,i,k)=>{const v=parseInt(c.slice(i,i+2),16)/255;return s+[.2126,.7152,.0722][k]*(v<=.03928?v/12.92:((v+.055)/1.055)**2.4)},0);
const readable=c=>{let o=c;for(let k=1;lum(o)<.155&&k<51;k++)o=mix(c,'#FFFFFF',k*.02);return o};
/* a piece of text in its look: {c: colors, move, back, bold, light}. step = null is chat, which never moves. */
function paint(s,o,step){let c=o.c.map(readable);const ch=[...s],n=ch.length,mv=step==null?'Still':o.move||'Still';if(o.back)c=[...c].reverse();
  const two=c.length>1?c:[c[0],mix(c[0],'#FFFFFF',.55)],loop=f=>along([...two,two[0]],((f%1)+1)%1),L=o.light||['#FFF6D8'],at=step==null?-9:step%(n+6)-3;
  return ch.map((x,i)=>{let k=mv==='Flow'?loop((o.back?-1:1)*i/Math.max(n,8)*.8-step/16):mv==='Pulse'?loop(step/16):along(c,n>1?i/(n-1):0);
    if(mv==='Shine'){const d=Math.abs(i-(o.back?n-1-at:at));if(d<2)k=L[1]?L[d]:mix(k,L[0],d?.4:.85)}
    return x==='❖'?el('i',{class:'dm',style:'color:'+k}):el(o.bold?'b':'span',{style:'color:'+k},x)})}
const white=(s,c)=>el('span',{style:'color:'+(c||'#fff')},s);
/* what a rank can use: its own and what the ranks below it have */
const ranks=()=>cat.items.filter(i=>i.rank).sort((a,b)=>a.rank-b.rank), lookOf=i=>({...LOOKS[i.rank],tag:`[${String(i.name).toUpperCase()}]`,...i.look});
const frame=t=>`«❖ ${t} ❖»`;
function looks(r){const out={hues:[],pets:[],ready:[]};for(const i of ranks())if(i.rank<=r){const L=lookOf(i);for(const k in L)if(/^(hues|pets|ready)$/.test(k))out[k].push(...L[k]);else out[k]=L[k];out.first=L.hues?.[0].slice(1)||out.first}
  /* since 2.9.0 the top rank has a frame round its tag, red with a white-hot middle */
  if(out.gradient){out.tag=frame('EVADER');if(out.tagColors.length<2)out.tagColors=['#FF2E43','#FFE3E8','#FF2E43']}
  out.first=out.gradient?['#FF4A4A',out.tagFollows?'#FFC2CC':'#FFE27A']:out.first||['#FFFFFF'];return out}
/* the color of a card. Orange is only the old Raider tag, until the server is on 2.6.0. */
const accent=L=>L.tagColors[0].toUpperCase()==='#FFAA00'?'#3F8CFF':L.tagColors[0];
const PETS=['Fox','Cat','Wolf','Rabbit','Allay','Bee'];
const T={rank:0,name:'',skin:null,hue:{},part:{name:{c:['#FF4A4A','#FFE27A'],move:'Flow'},tag:{c:['#FF4A4A'],move:'Shine',bold:true}},tag:'',join:'is back for more',kill:'was sent home by',pet:'Fox',tab:'name',step:0,like:true,own:false};let now=null;
const tryName=()=>T.name||(view?view.name:'Steve');
const nameLook=L=>L.gradient?(T.own?T.part.name:{...T.part.name,c:L.first}):{c:L.hues.find(h=>h[0]===T.hue[T.rank])?.slice(1)||L.first};
/* since 2.6.0 the tag takes the colors a player picks for the name; before a pick it keeps the colors of the rank */
const listed=(L,c)=>L.ready.some(([,...x])=>hexes(x)===hexes(c));
const tagLook=L=>{const plain={c:L.tagColors,bold:true,move:L.shine?'Shine':'Still',light:L.shine};if(!L.tagFollows)return L.gradient?T.part.tag:plain;
  if(!L.gradient)return T.hue[T.rank]?{...plain,c:nameLook(L).c}:plain;if(!T.like)return T.part.tag;
  return T.own?{...T.part.name,bold:T.part.tag.bold,move:listed(L,T.part.name.c)?'Shine':T.part.name.move}:{...plain,bold:T.part.tag.bold}};
const tagText=L=>L.tagText&&T.tag?frame(T.tag):L.tag;
/* a still picture first; the moving one (from storage) takes its place once it is loaded and near the screen */
function alive(im,f){if(calm.matches)return;new IntersectionObserver((e,o)=>{if(!e.some(x=>x.isIntersecting))return;o.disconnect();const m=new Image;m.src=`/media/store/${f}.avif`;m.decode().then(()=>{if(im.dataset.f===f)im.src=m.src},()=>{})},{rootMargin:'80px'}).observe(im)}
const pop=n=>{if(!calm.matches&&n.animate)n.animate([{transform:'translateY(10px) scale(.72)',opacity:0},{transform:'translateY(-7px) scale(1.06)',opacity:1,offset:.6},{transform:'none'}],{duration:300,easing:'cubic-bezier(.2,.8,.3,1)'})};
function paintTry(){const L=now;if(!L)return;const n=tryName(),t=()=>paint(tagText(L),tagLook(L)),nm=nameLook(L);
  $('try-lines').replaceChildren(...[
    L.join&&el('p',{},t(),white(` ${n} `),white(T.join||'is back for more','#AAAAAA')),
    el('p',{},white('Alex'),white(' » ','#555555'),white('nice colors')),
    el('p',{},t(),' ',paint(n,nm),white(' » ','#555555'),white('thanks, won it at KOTH')),
    L.kill&&el('p',{},white('Alex ','#FF5555'),white((T.kill||'was sent home by')+' ','#AAAAAA'),white(n,'#FF5555'),white('.','#AAAAAA'))].filter(Boolean));
  
  const pn=L.pets.includes(T.pet)?T.pet:L.pets[0],pet=$('try-pet'),off=!pn||T.pet==='none',file='pet-'+(PETS.includes(pn)?pn:'Fox').toLowerCase();if(!off&&pet.dataset.f!==file){pet.dataset.f=file;pet.src=`/assets/${file}-still.webp`;pop(pet);alive(pet,file)}pet.hidden=off;pet.classList.toggle('fly',/allay|bee/i.test(pn||''));paintTab()}
function paintTab(){const L=now;if(!L)return;const n=tryName(),mv=[...document.querySelectorAll('.mv')];
  const line=()=>[L.gradient||L.tagFollows?paint(n,nameLook(L),T.step):white(n),' ',paint(tagText(L),tagLook(L),T.step)];$('try-tab').replaceChildren(...line().flat());if(!wide)$('try-mini').replaceChildren(...(T.live&&L.gradient?line().flat():[...paint(tagText(L),tagLook(L)),' ',...paint(n,nameLook(L))]));mv.forEach(m=>m.replaceChildren(...paint(m.dataset.t,JSON.parse(m.dataset.o),T.step)))}
/* the moving colors run only while somebody can see them, at the pace of the game */
let onScreen=false;new IntersectionObserver(e=>{onScreen=e[0].isIntersecting}).observe($('ranks'));
setInterval(()=>{if(onScreen&&!document.hidden&&!calm.matches&&now&&(now.shine||now.moves)){T.step++;paintTab()}},500);
function skin(){const s=T.name||(view?view.uuid:'');if(T.skin===s)return;T.skin=s;$('try-skin').src=s?`https://mc-heads.net/body/${encodeURIComponent(s)}/200`:'/assets/rank-player.webp';$('try-head').src=s?head(s,32):'/assets/rank-head.png'}
function field(id,label,val,max,bad,hint,on){const i=el('input',{id,type:'text',value:val,maxLength:max,autocomplete:'off',spellcheck:false});if(hint)i.setAttribute('aria-describedby',id+'-h');
  i.addEventListener('input',()=>{const v=i.value.replace(bad,'');if(v!==i.value)i.value=v;on(v.trim())});return el('div',{class:'tf'},el('label',{htmlFor:id},label),i,hint&&el('p',{class:'th',id:id+'-h'},hint))}
const grad=c=>c.length>1?`linear-gradient(90deg,${c})`:c[0], W=/[^A-Za-z0-9 ,.!?'\-]/g;
const redo=f=>()=>{f();drawTry()}, pick=(k,on,f,cls,...kids)=>el('button',{type:'button',class:cls,'aria-pressed':String(!!on),'data-k':k,onclick:redo(f)},...kids);
const hexes=c=>c.join().toUpperCase();
function editor(L,which){const o=T.part[which],nm=which==='name',set=()=>{if(nm)T.own=true;const b=document.querySelector('.ed-b');if(b)b.style.background=grad(o.c);paintTry()};
  if(nm&&!T.own)o.c=[...L.first];
  const sel=L.ready.find(([,...c])=>hexes(c)===hexes(o.c));
  return [L.ready.length&&el('fieldset',{class:'rd'},el('legend',{},'Ready-made ',el('small',{},sel?sel[0]:'or mix your own')),L.ready.map(([n,...c])=>pick('r'+n,sel&&sel[0]===n,()=>{o.c=[...c];if(nm)T.own=true;T.live=false},'',el('i',{style:'background:'+grad(c)}),el('span',{class:'sr'},n)))),
    el('fieldset',{class:'own'},el('legend',{},`Your own colors `,el('small',{},`1 to ${L.gradient}`)),el('i',{class:'ed-b','aria-hidden':'true',style:'background:'+grad(o.c)}),o.c.map((x,i)=>el('input',{type:'color',value:x.toLowerCase(),'aria-label':`Color ${i+1}`,'data-k':'c'+i,oninput:e=>{o.c[i]=e.target.value;set()},onchange:redo(()=>{})})),
      o.c.length<L.gradient&&el('button',{type:'button',class:'ab','aria-label':'Add a color','data-k':'c+',onclick:redo(()=>{o.c.push(mix(o.c[o.c.length-1],'#FFFFFF',.5));if(nm)T.own=true})},'+'),o.c.length>1&&el('button',{type:'button',class:'ab','aria-label':'Take the last color away','data-k':'c-',onclick:redo(()=>{o.c.pop();if(nm)T.own=true})},'\u2212')),
    L.moves&&el('fieldset',{class:'seg'},el('legend',{},'On Tab the colors '),[['Still','Stay'],['Flow','Flow'],['Pulse','Pulse'],['Shine','Shine']].map(([m,n])=>pick('m'+m,(o.move||'Still')===m,()=>{o.move=m;T.live=true},'',n))),
    el('div',{class:'sws'},pick('bold',o.bold,()=>{o.bold=!o.bold},'tg','Bold'),pick('back',o.back,()=>{o.back=!o.back},'tg','Turn around'))]}
function drawTry(){const R=ranks();if(!R.length)return;if(!R.some(i=>i.rank===T.rank))T.rank=R[R.length-1].rank;const L=now=looks(T.rank),own=L.gradient;
  const a=document.activeElement,k=a&&$('try').contains(a)&&a.dataset.k,tabs=[['name',own?'Name':'Name color',1],['tag','Tag',L.tagText||own],['words','Messages',L.join],['hub','Hub',L.pets.length]].filter(t=>t[2]);if(!tabs.some(t=>t[0]===T.tab))T.tab='name';
  $('try').style.setProperty('--k',accent(L));
  if(!$('try-name'))$('try-who').append(field('try-name','Your Minecraft name',T.name,16,/[^A-Za-z0-9_]/g,'',v=>{T.name=v;paintTry();drawNames();clearTimeout(skin.t);skin.t=setTimeout(()=>{if(v.length>2||!v)skin()},700)}));$('try-name').placeholder=view?view.name:'Steve';
  $('try-ranks').replaceChildren(...R.map(i=>pick('t'+i.id,i.rank===T.rank,()=>{T.rank=i.rank},'',el('span',{},i.name))));
  $('try-tabs').hidden=tabs.length<2;$('try-tabs').replaceChildren(...tabs.map(([t,n])=>pick('v'+t,t===T.tab,()=>{T.tab=t},'',n)));
  const out=[];
  if(T.tab==='name')out.push(...(own?editor(L,'name'):[el('fieldset',{class:'sw-l'},el('legend',{},'Pick a color'),L.hues.map(([n,...c])=>pick('h'+n,hexes(c)===hexes(nameLook(L).c),()=>{T.hue[T.rank]=n},'sw-c',el('i',{'aria-hidden':'true',style:'background:'+grad(c)}),n)))]));
  if(T.tab==='tag')out.push(L.tagText&&field('try-tag','Text in your tag',T.tag,L.tagText,/[^A-Za-z0-9 !?+'\-]/g,`2 to ${L.tagText} letters. Leave it empty for EVADER. Names of staff and other ranks don't work.`,v=>{T.tag=v.toUpperCase();paintTry()}),...(own?[L.tagFollows&&el('div',{class:'sws'},pick('like',T.like,()=>{T.like=!T.like},'tg','Same colors as my name'),T.like&&pick('bold',T.part.tag.bold,()=>{T.part.tag.bold=!T.part.tag.bold},'tg','Bold')),...(L.tagFollows&&T.like?[]:editor(L,'tag'))]:[]));
  if(T.tab==='words')out.push(field('try-join','When you join',T.join,L.join,W,`Comes after your name. Up to ${L.join} letters.`,v=>{T.join=v;paintTry()}),L.kill&&field('try-kill','When you kill someone',T.kill,L.kill,W,`Stands between the two names. Up to ${L.kill} letters.`,v=>{T.kill=v;paintTry()}));
  if(T.tab==='hub'){const p=L.pets.includes(T.pet)||T.pet==='none'?T.pet:L.pets[0];
    out.push(el('fieldset',{class:'pt-l'},el('legend',{},'A pet that follows you'),L.pets.map(n=>pick('p'+n,n===p,()=>{T.pet=p===n?'none':n},'',el('i',{class:'pt','aria-hidden':'true',style:'--n:'+Math.max(0,PETS.indexOf(n))}),n))))}
  $('try-in').replaceChildren(...out.filter(Boolean));if(k&&!document.contains(a))key(k);skin();paintTry()}
/* the name on the three cards follows the one typed in the preview */
function drawNames(){document.querySelectorAll('.rk .mc-n').forEach(s=>s.replaceChildren(...paint(tryName(),{c:JSON.parse(s.dataset.c)})))}
function look(i){const L=looks(i.rank);return el('p',{class:'mc'},paint(L.tag,{c:L.tagColors,bold:true}),' ',el('span',{class:'mc-n','data-c':JSON.stringify(L.first)},paint(tryName(),{c:L.first})),white(' » ','#555555'),white('gg'))}
const mv=(t,o)=>el('span',{class:'mv','data-t':t,'data-o':JSON.stringify(o)},paint(t,o,T.step));
/* a row of pictures on each card: what this rank adds */
function extras(i){const L=lookOf(i),rows=[];
  if(L.hues)rows.push(el('div',{class:'picks'},L.hues.map(([,...c])=>el('i',{style:'background:'+grad(c)}))));
  if(L.pets)rows.push(el('div',{class:'x-p'},L.pets.map(n=>el('i',{class:'pt',style:'--n:'+Math.max(0,PETS.indexOf(n))}))));
  if(L.gradient&&L.ready)rows.push(el('div',{class:'x-m'},[['CHAMP',5,'Flow'],['YOUR TEXT',9,'Flow'],['GG',1,'Shine']].slice(1,2).map(([t,n,m])=>mv(`«❖ ${t} ❖»`,{c:L.ready[n%L.ready.length].slice(1),move:m,bold:1})),mv('Any color',{c:L.ready[L.ready.length-1].slice(1),move:'Flow',bold:1})),el('div',{class:'picks'},L.ready.slice(0,6).map(([,...c])=>el('i',{style:'background:'+grad(c)}))));
  if(L.join){const k=cat.items.filter(o=>/^kill-/.test(o.id)).slice(0,4);if(k.length)rows.push(el('div',{class:'x-p'},k.map(pic)))}
  if(!L.gradient&&L.kill)rows.push(el('p',{class:'x-k'},white('Alex ','#FF5555'),white('was sent home by ','#AAAAAA'),white('you','#FF5555')));
  return el('div',{class:'rk-x','aria-hidden':'true'},rows)}
/* the 3D emblem: a sharp still first, the moving one only while the card is on screen. One picture per rank, kept between redraws. */
const EMB={};
function emblem(i){if(EMB[i.id])return EMB[i.id];if(!/^rank-(outlaw|warlord|evader)$/.test(i.id))return EMB[i.id]=pic(i);const f='rank-'+i.rank,im=el('img',{class:'em',src:`/assets/${f}-still.webp`,alt:'',width:288,height:288,decoding:'async'});
  im.dataset.f=f;alive(im,f);return EMB[i.id]=im}
function drawRanks(){const R=ranks(),o=own(),p=who();$('ranks').hidden=!R.length;if(R.length&&(!now||drawRanks.v!==view||drawRanks.c!==cat)){drawRanks.v=view;drawRanks.c=cat;drawTry()}
  $('rank-list').replaceChildren(...R.map((i,n)=>{const prev=R[n-1],has=o&&o.rank>=i.rank,up=o&&!has,inB=bask.has(i.id),miss=!has&&!inB&&cat.open?need(i):0;
    return el('li',{class:`card rk rk-${n+1}`,style:'--k:'+accent(lookOf(i))},el('div',{class:'rk-s','aria-hidden':'true'},emblem(i)),el('div',{class:'rk-t'},el('h3',{},i.name),el('button',{class:'rk-try',type:'button','data-k':'try'+i.id,'aria-label':`Try ${i.name} in the preview`,onclick:()=>{T.rank=i.rank;drawTry();$('try').scrollIntoView({behavior:calm.matches?'auto':'smooth',block:'start'})}},'Try it on')),look(i),
      el('p',{class:'rk-i'},prev?`Everything in ${prev.name}, plus:`:'What you get:'),el('div',{class:'rk-m'},el('ul',{},i.perks.filter(t=>!/\bwings\b/i.test(t)).map(t=>el('li',{},t))),extras(i)),
      el('div',{class:'rk-b'},has?el('p',{class:'rk-h'},o.id===i.id?`${p.name} has this rank`:`Included in ${o.name}`):[el('p',{class:'rk-c'},num(cost(i)),el('small',{},' credit')),
        el('p',{class:'rk-u'},up?`Upgrade from ${o.name}. The full price is ${num(i.price)}.`:prev?`Upgrade from ${prev.name}: ${num(i.price-prev.price)}`:'Upgrade later for the difference'),miss>0&&el('p',{class:'rk-n'},`You need ${num(miss)} more credit`)],
      !has&&(inB?el('div',{class:'rk-in'},el('a',{class:'sbtn',href:'#basket','data-k':'+'+i.id},el('span',{},'See basket')),el('button',{class:'quiet',type:'button','data-k':'-'+i.id,onclick:()=>set(i,0)},'Take it out')):
        el('button',{class:n===R.length-1?'sbtn':'ghost-btn',type:'button','data-k':'+'+i.id,disabled:!cat.open||soon(i)||miss>0,onclick:()=>set(i,1)},el('span',{},up?`Upgrade to ${i.name}`:`Get ${i.name}`)))))}))}
function drawItems(){const things=cat.items.filter(i=>!i.rank),kinds=[...new Set(things.map(i=>KIND[i.kind]||i.kind))],k=$('kinds');k.hidden=kinds.length<2;if(first&&kinds.length){first=false;if(things.length>30)kind=kinds[0]}if(kind&&!kinds.includes(kind))kind='';
  k.replaceChildren(...[...kinds,''].map(n=>el('button',{type:'button','aria-pressed':String(kind===n),'data-k':'k'+n,onclick:()=>{kind=n;all.clear();draw()}},el('span',{},n?n[0].toUpperCase()+n.slice(1):'Everything'))));
  const list=things.filter(i=>!kind||(KIND[i.kind]||i.kind)===kind),G=TIER.map(([t,n])=>[t,n,list.filter(i=>(i.rarity||'')===t).sort((a,b)=>things.findIndex(o=>o.kind===a.kind)-things.findIndex(o=>o.kind===b.kind)||b.price-a.price)]).filter(g=>g[2].length);
  /* a line that is the same on every card is said once, above them */
  const every=list.length>2?limits(list.find(i=>!has(i))||list[0]).filter(l=>list.every(i=>has(i)&&l.startsWith('You can get')||limits(i).includes(l))):[],lim=$('kind-note');
  lim.hidden=!every.length;lim.textContent=every.map(l=>l==='You can get this once'?'You can get each of these once, and you keep it.':l+'.').join(' ');
  $('grid').replaceChildren(...G.map(([t,n,L])=>{const cut=!wide&&list.length>10&&!all.has(t)&&L.length>(t==='legendary'?8:5)?(t==='legendary'?6:4):L.length;
    return el('section',{class:'rg'+(t?' r-'+t:''),'aria-label':n},t||G.length>1?el('h3',{class:'rg-h'},n,el('small',{},L.length===1?'1 item':L.length+' items')):el('h3',{class:'sr'},kind||'All items'),el('ul',{class:'st-grid'},L.slice(0,cut).map(i=>card(i,every))),
      cut<L.length&&el('button',{class:'ghost-btn st-more',type:'button',onclick:()=>{all.add(t);draw();const b=document.querySelector(`.rg${t?'.r-'+t:':not([class*=r-])'} li:nth-child(${cut+1}) button`);b&&b.focus({preventScroll:true})}},el('span',{},`Show all ${L.length}${t?' '+t:''}`)))}));
  const e=$('grid-empty');e.hidden=!!list.length;if(loaded&&!list.length)e.textContent='There are no items here yet.'}

/* ---- basket ---- */
function drawBasket(){const b=$('basket-in'),n=count(),t=total(),out=[];
  if(done)out.push(el('p',{class:'done'},done));
  if(!n){out.push(el('p',{},view?'Add items and they show up here.':'Add items to see what they cost together. You need a gift card code to buy.'))}
  else{
    out.push(el('ul',{class:'bl'},[...bask].map(([id])=>{const i=item(id);return el('li',{},pic(i),el('div',{},el('b',{},(i.qty>1?i.qty+' x ':'')+i.name),el('small',{},num(cost(i))+(i.rank?own()?' to upgrade':' credit':' each'))),step(i,1))})));
    if(view&&view.to.length>1)out.push(el('fieldset',{class:'who'},el('legend',{},'Who gets it?'),view.to.map(p=>el('label',{},el('input',{type:'radio',name:'who',value:p.uuid,checked:p.uuid===who().uuid,'data-k':'w'+p.uuid,onchange:()=>{to=p.uuid;req='';sure=false;msg='';trim();draw()}}),el('img',{src:head(p.uuid,48),alt:'',width:24,height:24}),p.name))));
    const low=view&&view.balance<t;
    out.push(el('dl',{class:'sum'},el('dt',{},'Total'),el('dd',{},cr(t)),view&&el('dt',{},'Left after this'),view&&el('dd',{class:low?'low':''},low?`${num(t-view.balance)} short`:cr(view.balance-t))));
    if(!view)out.push(el('button',{class:'sbtn',type:'button','data-k':'enter',onclick:()=>{scrollTo({top:0,behavior:'instant'});inp.focus()}},el('span',{},'Enter your code')));
    else if(sure)out.push(el('div',{class:'sure',tabIndex:-1,id:'sure'},el('p',{},`Send ${n} ${n===1?'item':'items'} to ${who().name} for ${cr(t)}? You can't undo this.`),
      el('button',{class:'sbtn',type:'button','data-k':'yes',disabled:busy,onclick:buy},el('span',{},busy?'Buying':'Yes, buy')),!busy&&el('button',{class:'quiet',type:'button','data-k':'no',onclick:()=>{sure=false;draw();key('buy')}},'Go back')));
    else out.push(el('button',{class:'sbtn',type:'button','data-k':'buy',disabled:low||!cat.open,onclick:()=>{sure=true;msg='';draw();$('sure').focus()}},el('span',{},!cat.open?'Buying is paused':low?'Not enough credit':`Buy for ${cr(t)}`)));
  }
  out.push(el('p',{class:'st-msg',role:'alert'},msg));b.replaceChildren(...out);
  $('bar').hidden=!n||seen;document.body.classList.toggle('st-has',!!n);$('bar-t').textContent=`${n} ${n===1?'item':'items'}, ${cr(t)}`}
async function buy(){if(busy)return;busy=true;req=req||uid();const p=who();draw();
  const r=await api('buy',{code,req,items:[...bask].map(([id,qty])=>({id,qty,to:p.uuid}))});busy=false;
  if(r.s===200){bask.clear();req='';sure=false;msg='';done=`Bought. It's on its way to ${p.name}.`;show(r.j);draw();$('basket-h').focus({preventScroll:true});poll();return}
  /* no answer: the same press can be sent again and is only paid once */
  if(r.s===0||r.s>=500&&r.s!==503){msg="We didn't get an answer. Press Yes again: you won't pay twice.";draw();return}
  req='';sure=false;msg=r.j.error||'Something went wrong. Try again.';const v=await api('card',{code});if(v.s===200)show(v.j);draw()}

/* ---- orders, wins, the paused line ---- */
const when=t=>new Date(t).toLocaleString('en-US',{month:'short',day:'numeric',hour:'numeric',minute:'2-digit'});
function drawRest(){const O=view?view.orders:[];$('orders').hidden=!O.length;
  $('order-list').replaceChildren(...O.map(o=>el('li',{},el('b',{},o.items.map(i=>`${i.qty*(i.gives||1)} x ${i.name}`).join(', ')),el('span',{class:'os'+(o.state===1?' ok':o.state===2?' back':'')},['On its way','Delivered','Credit returned'][o.state]),
    el('small',{},`For ${o.name}, ${cr(o.total)}, ${when(o.at)}.`+(o.state===2&&o.why?' '+o.why:'')))));
  const W=cat.wins||[];$('wins').hidden=!W.length;$('wins-b').replaceChildren(...W.map(w=>el('tr',{},el('th',{scope:'row'},w.name),el('td',{class:'num'},num(w.amount)))));
  const n=$('shop-note');const rest=cat.map&&cat.open&&cat.items.length&&!gear();n.hidden=!loaded||cat.open&&!rest;for(const n of document.querySelectorAll('[data-map]'))n.hidden=(n.dataset.map==='1')!==!!cat.map;n.textContent=rest?'The map is over. Looks are still on sale. Everything else is sold again when the next map starts.':cat.items.length?'The game server is offline, so buying is paused. Your credit is safe.':"The store isn't open yet. If you've won a code, keep it safe. It will work here once the store opens."}
const key=k=>{const n=document.querySelector(`[data-k="${CSS.escape(k)}"]`);if(n&&!n.disabled)n.focus({preventScroll:true});return n&&!n.disabled};
function draw(){const a=document.activeElement,k=a&&a.dataset&&a.dataset.k;drawRanks();drawItems();drawBasket();drawRest();if(k&&!key(k)&&document.activeElement===document.body){const id=k.slice(1).replace(/b$/,'');key('+'+id)||key('-'+id)||$('basket-h').focus({preventScroll:true})}}

new IntersectionObserver(e=>{seen=e[0].isIntersecting;$('bar').hidden=seen||!count()},{rootMargin:'0px 0px -30%'}).observe($('basket'));
let timer=0;function poll(){clearTimeout(timer);const wait=view&&view.orders.some(o=>o.state===0)?10e3:cat.open?0:30e3;if(wait)timer=setTimeout(async()=>{if(document.hidden||busy||sure)return poll();
  if(!cat.open)await load();if(code){const c=code,r=await api('card',{code:c});if(r.s===200&&c===code&&!busy){const was=JSON.stringify(view);show(r.j);if(JSON.stringify(view)!==was)draw()}}poll()},wait)}
async function load(){const r=await api('catalog');loaded=true;if(r.s===200){cat={...r.j,items:r.j.items||[]};trim();draw()}else if(!cat.items.length){$('grid-empty').textContent=r.s===503?'There are no items here yet.':r.j.error;drawRest()}}

/* a link from the game can carry the code after the #; take it out of the address right away */
const link=/^#EVADE-[A-Z0-9-]{20,}$/i.test(location.hash)?clean(decodeURIComponent(location.hash.slice(1))):'';if(link)history.replaceState(null,'',location.pathname);
let kept='';try{kept=sessionStorage.getItem('evade-card')||''}catch(e){}
load().then(()=>{if(link){inp.value=group(link);open(link,true)}else if(kept)open(kept,true);poll()});
})();
