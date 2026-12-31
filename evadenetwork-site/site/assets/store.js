/* Store page. Prices, limits and balances always come from the server; nothing here decides what anything costs. */
(()=>{
const $=s=>document.getElementById(s), el=(t,p={},...k)=>{const n=document.createElement(t);for(const a in p){if(a==='class')n.className=p[a];else if(a.startsWith('on'))n.addEventListener(a.slice(2),p[a]);else if(a in n&&a!=='list')n[a]=p[a];else n.setAttribute(a,p[a])}n.append(...k.flat(9).filter(x=>x!=null&&x!==false));return n};
const ICONS='switcher,grappling-hook,anti-build-bone,ninja-star,time-warp,berserk,pocket-bard,shadow-cloak,rocket,second-chance,antidote,focus,combo,guard-shell,web-bomb,anti-trap-beacon,key,crate,kit,tag,look,cape,stone-gaze,frost-nova,power-cut,bloodlust,sunstone,adrenaline,quick-maths,pearl-lock,tracker,flash,book,bell,blood,heart,lightning,shatter,sigil,soul,tornado,feather,ender,sparks,fireworks,gem,crown,tag-goat,tag-raider,tag-clutch,tag-sweat,tag-potgod,tag-pearl,tag-nightowl,join-warzone,join-back,join-raid,join-legend,rank-outlaw,rank-warlord,rank-evader,key-common,key-rare,common-night-vision,common-hydrated,common-autosmelt,common-magnet,common-lumberjack,rare-speed-i,legendary-speed-ii,rare-fire-resistance,rare-implants,rare-scholar,rare-soft-landing,legendary-recover,rare-hellforged-i,legendary-hellforged-ii,legendary-plunder,book-common,book-rare,book-legendary'.split(','), KIND={ability:'Ability items',book:'Enchant books',key:'Keys',kit:'Kits',crate:'Crates',look:'Looks',cosmetic:'Looks',title:'Titles',tag:'Tags',trail:'Trails',cape:'Capes'};
const BY={snowball:'switcher',fishing_rod:'grappling-hook',bone:'anti-build-bone',nether_star:'ninja-star',clock:'time-warp',firework_rocket:'rocket',ender_pearl:'second-chance',ender_eye:'second-chance',cobweb:'web-bomb',beacon:'anti-trap-beacon',turtle_scute:'guard-shell',shield:'guard-shell',tripwire_hook:'key',trial_key:'key',chest:'crate',ender_chest:'crate',name_tag:'tag',enchanted_book:'book',blaze_powder:'look',cosmetic:'look',title:'tag',trail:'look'};
const ART={package:'crate','kill-firework':'fireworks','trail-hearts':'heart','trail-notes':'pocket-bard','trail-flame':'look','trail-crimson':'feather','tag-og':'crown'};
const slug=s=>String(s||'').toLowerCase().replace(/[^a-z0-9]+/g,'-').replace(/^-|-$/g,'');
const pic=i=>{const id=slug(i.id),all=[ART[id],slug(i.name),(i.kind==='book'||i.kind==='key')&&i.kind+'-'+i.rarity,id,id.replace(/^(kill|trail)-/,''),BY[String(i.icon||'').toLowerCase()],slug(i.icon),BY[i.kind],slug(i.kind),'gem'],n=all.find(x=>x&&ICONS.includes(x));return el('i',{class:'px','aria-hidden':'true',style:`--n:${ICONS.indexOf(n)};--d:-${Math.round(performance.now()%6000)}ms`})};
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
  if(!v){g.classList.remove('on');$('gc-n').textContent='HCF';$('gc-s').textContent='gift card';im.hidden=true;$('gc-w').textContent='Won in game, never sold';return}
  g.classList.add('on');$('gc-n').textContent=num(v.balance);$('gc-s').textContent='store credit';im.src=head(v.uuid,80);im.hidden=false;$('gc-w').textContent=v.name;
  $('card-hi').replaceChildren(el('b',{},v.name),`, you have ${cr(v.balance)} to spend.`,v.wins[0]?` Your last win was ${v.wins[0].why||'an event'}, for ${num(v.wins[0].amount)}.`:'')}

/* ---- items ---- */
function step(i,small){const q=bask.get(i.id)||0;return el('div',{class:'qt',role:'group','aria-label':`Amount of ${i.name}`},
  el('button',{type:'button','aria-label':`One less ${i.name}`,'data-k':'-'+i.id+(small?'b':''),onclick:()=>set(i,q-1)},'\u2212'),el('output',{},String(q)),
  el('button',{type:'button','aria-label':`One more ${i.name}`,'data-k':'+'+i.id+(small?'b':''),disabled:left(i)<1||q>63||need(i)>0,onclick:()=>set(i,q+1)},'+'))}
function set(i,q){const was=bask.get(i.id)||0;if(i.rank&&q>0)for(const id of [...bask.keys()])if(item(id)?.rank)bask.delete(id);q<1?bask.delete(i.id):bask.set(i.id,q);sure=false;req='';msg='';done='';draw();if(q>was)hop(i.id)}
/* the picture jumps once when it goes in the basket */
const calm=matchMedia('(prefers-reduced-motion:reduce)');
function hop(id){if(calm.matches)return;const b=document.querySelector(`#grid [data-k="${CSS.escape('+'+id)}"],#rank-list [data-k="${CSS.escape('+'+id)}"]`),x=b&&b.closest('.it,.rk').querySelector('.px');
  x&&x.animate([{transform:'none'},{transform:'translateY(3px) scale(1.06,.92)',offset:.18},{transform:'translateY(-14px) scale(.97,1.05)',offset:.5},{transform:'scale(1.05,.95)',offset:.8},{transform:'none'}],{duration:320,easing:'ease-out'});
  $('bar-t').animate([{transform:'scale(1.06)'},{transform:'none'}],{duration:180,easing:'ease-out'})}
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
    out.push(!p?`Up to ${i[lim]}${nm} ${per}`:n>0?`${n}${nm} left ${now}`:`No more${nm} ${now} for ${p.name}`)}
  return out}
const TIER=[['legendary','Legendary'],['rare','Rare'],['common','Common'],['','Other items']];
function card(i,skip){const q=bask.get(i.id)||0,n=!q&&!has(i)&&cat.open?need(i):0,nm=i.kind==='book'?i.name.replace(/^(common|rare|legendary) /i,''):i.name;
  return el('li',{class:'card it'},el('div',{class:'it-p'},pic(i)),el('div',{class:'it-t'},el('h4',{},(i.qty>1?i.qty+' x ':'')+nm),...(i.text||'').split('\n').filter(Boolean).map((t,n)=>el('p',{class:n?'it-m':''},t)),limits(i).filter(l=>!skip.includes(l)).map(l=>el('p',{class:'it-l'},l)),n>0&&el('p',{class:'it-l it-n'},`You need ${num(n)} more credit`)),
    el('div',{class:'it-b'},el('span',{class:'it-c'},num(i.price),el('small',{},' credit')),q?step(i):el('button',{type:'button',class:'add','data-k':'+'+i.id,disabled:left(i)<1||n>0||!cat.open,'aria-label':`Add ${i.name}`,onclick:()=>set(i,1)},el('span',{},'Add'))))}
/* how a rank looks in game: colors and lines as EvadeHCF writes them */
const G=[['#FFD23B','#FF5E3B'],['#55FFFF','#4F8CFF'],['#D0FF5A','#35C46A'],['#FF9AE8','#A874FF'],['#FF5B4A','#FFC04A'],['#FFFFFF','#7FC4FF']],mix=(a,b,t)=>'#'+[1,3,5].map(i=>Math.round(parseInt(a.slice(i,i+2),16)*(1-t)+parseInt(b.slice(i,i+2),16)*t).toString(16).padStart(2,'0')).join('');
const tx=(t,c,b)=>el(b?'b':'span',{style:'color:'+c},t), fade=n=>[...n].map((c,i)=>tx(c,mix(G[0][0],G[0][1],n.length>1?i/(n.length-1):0)));
const LOOK={'rank-outlaw':{pick:['#FFB347','#FF7A9C','#7CC8FF','#7DF0B4','#C9A0FF','#F0DCA0'],lines:n=>[['In chat',tx('[OUTLAW]','#FFAA00',1),' <',tx(n,'#FFB347'),'> gg']]},
  'rank-warlord':{pick:G,lines:n=>[['In chat',tx('[WARLORD]','#FF55FF',1),' <',fade(n),'> gg'],['When you join',tx('[WARLORD]','#FF55FF',1),` ${n} `,tx('is back for more','#AAAAAA')]]},
  'rank-evader':{lines:n=>[['In chat',tx('[','#FFE27A',1),tx('E','#FF9A4D',1),tx('VADER]','#FF4A4A',1),' <',fade(n),'> gg'],['On Tab',fade(n),' ',el('b',{class:'tabtag'},[...'[EVADER]'].map((c,i)=>el('i',{style:`--i:${i}`},c)))],['Your death message',tx(`Alex was sent home by ${n} using Diamond Sword.`,'#FFFFFF')]]}};
function look(i){const L=LOOK[i.id];if(!L)return null;const n=view?view.name:'Steve';
  return el('div',{class:'mc'},L.lines(n).map(([t,...k])=>[el('small',{},t),el('p',{},...k)]),L.pick&&[el('small',{},L.pick[0].map?'Name gradients to pick from':'Name colors to pick from'),el('div',{class:'picks','aria-hidden':'true'},L.pick.map(c=>el('i',{style:'background:'+(c.map?`linear-gradient(90deg,${c})`:c)})))])}
function drawRanks(){const R=cat.items.filter(i=>i.rank).sort((a,b)=>a.rank-b.rank),o=own(),p=who();$('ranks').hidden=!R.length;
  $('rank-list').replaceChildren(...R.map((i,n)=>{const prev=R[n-1],has=o&&o.rank>=i.rank,up=o&&!has,inB=bask.has(i.id),miss=!has&&!inB&&cat.open?need(i):0;
    return el('li',{class:`card rk rk-${n+1}`},el('div',{class:'rk-t'},pic(i),el('h3',{},i.name)),look(i),
      el('p',{class:'rk-i'},prev?`Everything in ${prev.name}, plus:`:'What you get:'),el('ul',{},i.perks.map(t=>el('li',{},t))),
      el('div',{class:'rk-b'},has?el('p',{class:'rk-h'},o.id===i.id?`${p.name} has this rank`:`Included in ${o.name}`):[el('p',{class:'rk-c'},num(cost(i)),el('small',{},' credit')),
        el('p',{class:'rk-u'},up?`Upgrade from ${o.name}. The full price is ${num(i.price)}.`:prev?`Upgrade from ${prev.name}: ${num(i.price-prev.price)}`:'You can upgrade later and pay the difference'),miss>0&&el('p',{class:'rk-n'},`You need ${num(miss)} more credit`)],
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
