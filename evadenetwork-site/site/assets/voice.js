/* evadenetwork.com/voice: proximity voice chat in the browser.
   The game server tells the room where everyone is; this page talks straight to the browsers of the
   players near you (WebRTC, peer to peer) and makes closer players louder, in 3D if you like.
   Everything that has to keep working while this tab is in the background (mic gate, positions,
   volumes) runs on WebSocket messages and in an AudioWorklet, never on timers. */
(()=>{
const $=(s,r=document)=>r.querySelector(s), $$=(s,r=document)=>[...r.querySelectorAll(s)];
const body=document.body, reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;
const NS='http://www.w3.org/2000/svg';
const icon=n=>{const s=document.createElementNS(NS,'svg');s.setAttribute('class','ic');s.setAttribute('aria-hidden','true');const u=document.createElementNS(NS,'use');u.setAttribute('href','#i-'+n);s.append(u);return s};
const h=(tag,attrs,...kids)=>{const e=document.createElement(tag);for(const k in attrs||{}){const v=attrs[k];if(v==null||v===false)continue;
  if(k==='class')e.className=v;else if(k==='text')e.textContent=v;else e.setAttribute(k,v===true?'':v)}
  for(const k of kids.flat())if(k!=null&&k!==false)e.append(k.nodeType?k:document.createTextNode(k));return e};

/* ---------- header + menu (same as the home page) ---------- */
const hdr=$('#hdr');const onScroll=()=>hdr&&hdr.classList.toggle('solid',scrollY>12||body.classList.contains('locked'));
addEventListener('scroll',onScroll,{passive:true});onScroll();
const panel=$('#panel'),menuBtn=$('.menu-btn');
if(panel&&menuBtn){
  const openMenu=()=>{panel.hidden=false;body.classList.add('locked');onScroll();menuBtn.setAttribute('aria-expanded','true');requestAnimationFrame(()=>requestAnimationFrame(()=>panel.classList.add('open')));setTimeout(()=>{const f=$('.panel-links a',panel);f&&f.focus({preventScroll:true})},60)};
  const closeMenu=()=>{if(panel.hidden)return;panel.classList.remove('open');body.classList.remove('locked');onScroll();menuBtn.setAttribute('aria-expanded','false');setTimeout(()=>{if(!panel.classList.contains('open'))panel.hidden=true},450);menuBtn.focus({preventScroll:true})};
  menuBtn.addEventListener('click',()=>panel.hidden?openMenu():closeMenu());
  panel.addEventListener('click',e=>{if(e.target.closest('[data-close]'))closeMenu();else if(e.target.closest('a'))closeMenu()});
  panel.addEventListener('keydown',e=>{if(e.key==='Escape'){e.preventDefault();closeMenu()}});
}

/* ---------- waveform either side of the E ---------- */
const HS=[6,17,10,26,34,13,28,44,21,30,55,32,28,61,83,42,27,64,100,54,78,34,18,40,16];
const waves=$$('[data-wave]');
waves.forEach(w=>HS.forEach((v,i)=>{const b=document.createElement('i');b.style.setProperty('--h',v);b.style.setProperty('--d',(-(i*.37)%2.8).toFixed(2)+'s');w.append(b)}));

/* ---------- copy /voice ---------- */
const copyBtn=$('#copy-cmd'),copyStatus=$('#copy-status');let copyT;
copyBtn&&copyBtn.addEventListener('click',async()=>{clearTimeout(copyT);const u=$('use',copyBtn);
  try{await navigator.clipboard.writeText('/voice');u.setAttribute('href','#i-check');copyStatus.textContent='Copied. Paste it in game chat.'}
  catch(e){getSelection().selectAllChildren($('code',copyBtn));copyStatus.textContent='Copy the selected command and paste it in game.'}
  copyT=setTimeout(()=>{u.setAttribute('href','#i-copy');copyStatus.textContent=''},2800)});

/* ---------- settings ---------- */
const SKEY='ev-voice-set', TKEY='ev-voice-link';
const S=Object.assign({mic:'',out:'',micVol:100,outVol:100,gate:15,ptt:false,pttKey:'KeyV',pttName:'V',spatial:true,ns:true,vols:{},mutes:{}},(()=>{try{return JSON.parse(localStorage.getItem(SKEY))||{}}catch(e){return{}}})());
const save=()=>{try{localStorage.setItem(SKEY,JSON.stringify(S))}catch(e){}};

/* ---------- views ---------- */
const views=$$('[data-view]');
const show=v=>views.forEach(s=>s.hidden=s.dataset.view!==v);
const err=(t,d,retry=true)=>{$('[data-err-t]').textContent=t;$('[data-err-d]').textContent=d||'';$('#retry').hidden=!retry;show('err');setWave(false)};

// The link from /voice: evadenetwork.com/voice#t=<token>&n=<name>. It never reaches a server log (it is after #).
let link=null;
(()=>{const q=new URLSearchParams(location.hash.slice(1));const t=q.get('t');
  if(t&&/^[A-Za-z0-9_-]{20,64}$/.test(t)){link={t,n:(q.get('n')||'').replace(/[^A-Za-z0-9_]/g,'').slice(0,16),exp:Date.now()+864e5};try{localStorage.setItem(TKEY,JSON.stringify(link))}catch(e){}
    history.replaceState(null,'',location.pathname+location.search)}
  else{try{const o=JSON.parse(localStorage.getItem(TKEY));if(o&&o.t&&o.exp>Date.now())link=o}catch(e){}}})();
addEventListener('hashchange',()=>{if(/(^|[#&])t=/.test(location.hash))location.reload()});
const forget=()=>{link=null;try{localStorage.removeItem(TKEY)}catch(e){}};

const face=(uuid,name)=>{const id=(uuid||'').replace(/-/g,'');return id?`https://mc-heads.net/avatar/${id}/64`:(name?`https://mc-heads.net/avatar/${encodeURIComponent(name)}/64`:'')};
const letter=n=>'data:image/svg+xml,'+encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8 8"><rect width="8" height="8" fill="#2a1a1d"/><text x="4" y="6" font-family="Arial" font-weight="700" font-size="5.5" fill="#ff4a57" text-anchor="middle">${(n||'?')[0].toUpperCase()}</text></svg>`);
const setFace=(img,uuid,name)=>{img.onerror=()=>{img.onerror=null;img.src=letter(name)};img.src=face(uuid,name)||letter(name)};
const setMe=(uuid,name)=>{$$('[data-me-name]').forEach(e=>e.textContent=name||'Player');$$('[data-me-face]').forEach(i=>setFace(i,uuid,name))};

if(!link)show('join');
else{setMe('',link.n);show('ready');
  if(!window.RTCPeerConnection||!navigator.mediaDevices||!navigator.mediaDevices.getUserMedia||!window.AudioWorkletNode)
    err('This browser can’t do voice','Open this page in Chrome, Edge, Firefox or Safari (a recent version).',false)}

/* ---------- audio engine ---------- */
let ac=null,mic=null,micSrc=null,micGain=null,gate=null,dest=null,master=null,meterLevel=0,ws=null,me=null,ice=[],RANGE=48,LINK=56;
let muted=false,deaf=false,pttDown=false,ingame=false,serverOn=true,closing=false,retries=0;
const peers=new Map();      // uuid -> peer
const nearRows=new Map();   // uuid -> latest row from the room
const WORKLET=`class G extends AudioWorkletProcessor{constructor(){super();this.open=1;this.thr=0;this.on=1;this.hold=0;this.g=0;this.n=0;this.lv=0;
 this.port.onmessage=e=>{const d=e.data;if('thr'in d)this.thr=d.thr;if('on'in d)this.on=d.on}}
 process(i,o){const a=i[0]&&i[0][0],b=o[0]&&o[0][0];if(!a||!b)return true;let s=0;for(let k=0;k<a.length;k++)s+=a[k]*a[k];const r=Math.sqrt(s/a.length);
  this.lv=Math.max(r,this.lv*.92);const loud=this.thr<=0||r>this.thr;if(loud)this.hold=sampleRate*.35;else this.hold-=a.length;
  const want=(this.on&&this.hold>0)?1:0;for(let k=0;k<a.length;k++){this.g+=(want-this.g)*.0025;b[k]=a[k]*this.g}
  for(let c=1;c<o[0].length;c++)o[0][c].set(b);
  if((this.n+=a.length)>=sampleRate/20){this.n=0;this.port.postMessage({lv:this.lv,open:want})}return true}}
registerProcessor('ev-gate',G)`;

const gateThr=()=>S.gate<=0?0:Math.pow(10,(-70+S.gate)/20);
const sending=()=>!muted&&!deaf&&(!S.ptt||pttDown);
const pushGate=()=>{if(gate)gate.port.postMessage({thr:gateThr(),on:sending()?1:0})};

async function openMic(){
  const c={echoCancellation:true,noiseSuppression:S.ns,autoGainControl:true,channelCount:1};
  if(S.mic)c.deviceId={exact:S.mic};
  let s;try{s=await navigator.mediaDevices.getUserMedia({audio:c})}
  catch(e){if(S.mic&&e.name==='OverconstrainedError'){S.mic='';save();return openMic()}throw e}
  if(mic)mic.getTracks().forEach(t=>t.stop());mic=s;
  if(micSrc)micSrc.disconnect();micSrc=ac.createMediaStreamSource(s);micSrc.connect(micGain);
}
async function startAudio(){
  ac=new (window.AudioContext||window.webkitAudioContext)({latencyHint:'interactive'});
  await ac.audioWorklet.addModule(URL.createObjectURL(new Blob([WORKLET],{type:'text/javascript'})));
  micGain=ac.createGain();micGain.gain.value=S.micVol/100;
  gate=new AudioWorkletNode(ac,'ev-gate',{numberOfInputs:1,numberOfOutputs:1,outputChannelCount:[1]});
  gate.port.onmessage=e=>{meterLevel=e.data.lv;talkingMe=!!e.data.open&&e.data.lv>Math.max(gateThr(),.006)};
  dest=ac.createMediaStreamDestination();micGain.connect(gate).connect(dest);
  master=ac.createGain();master.gain.value=S.outVol/100;master.connect(ac.destination);
  await openMic();pushGate();
  if(S.out&&ac.setSinkId)ac.setSinkId(S.out).catch(()=>{S.out='';save()});
  if(ac.state!=='running')await ac.resume().catch(()=>{});
}
let talkingMe=false;
const sendTrack=()=>dest.stream.getAudioTracks()[0];

/* ---------- room connection ---------- */
function connect(){
  const proto=location.protocol==='https:'?'wss:':'ws:';
  const w=new WebSocket(`${proto}//${location.host}/api/voice/ws?t=${encodeURIComponent(link.t)}`);ws=w;let hello=false;
  setWhere('Connecting','warn');
  w.onmessage=e=>{let m;try{m=JSON.parse(e.data)}catch(x){return}
    if(m.t==='hello'){hello=true;retries=0;me=m.me;ice=m.ice||ice;RANGE=m.range||48;LINK=m.link||RANGE+8;serverOn=m.server;setMe(me.u,me.n);
      if(link&&m.exp){link.exp=m.exp;try{localStorage.setItem(TKEY,JSON.stringify(link))}catch(x){}}
      sendState();setWhere(serverOn?'Waiting for the game':'Server offline','warn');renderList();return}
    if(m.t==='pos')return onPos(m);
    if(m.t==='ctl')return onCtl(m);
    if(m.t==='sig')return onSig(m.from,m.d);
    if(m.t==='server'){serverOn=m.online;if(!serverOn){ingame=false;dropAll();setWhere('Server offline','warn');renderList()}return}
    if(m.t==='replaced'){closing=true;dropAll();err('Opened in another tab','Voice moved to your other tab or device. Use that one, or reconnect here.');return}
    if(m.t==='kicked'){closing=true;dropAll();err('Removed from voice',m.why||'A staff member removed you from voice chat.',false);return}
  };
  w.onclose=e=>{if(ws!==w)return;dropAll();if(closing)return;
    if(!hello&&++retries>=2){fetch('/api/voice/status').then(r=>r.json()).then(s=>{
        if(s&&s.error)err('Voice chat is not on yet','The server hasn’t switched voice chat on. Check back soon.',false);
        else{forget();err('This voice link has run out','Type /voice in game to get a new link. Links last 24 hours.',false)}})
      .catch(()=>err('Can’t reach voice chat','Check your internet and try again.'));return}
    setWhere('Reconnecting','warn');setTimeout(connect,Math.min(1000*2**retries,15000))};
}
const sendWs=o=>{if(ws&&ws.readyState===1)ws.send(JSON.stringify(o))};
const sendState=()=>sendWs({t:'state',m:muted||deaf,d:deaf,v:S.vols,x:Object.keys(S.mutes)});
// keep the connection alive when the server is quiet (answered by Cloudflare without waking the room)
setInterval(()=>{if(ws&&ws.readyState===1)ws.send('ping')},30000);

/* ---------- positions: who is near, how loud, which way ---------- */
let lastYaw=0;
function onPos(m){
  const was=ingame;ingame=!!m.ingame;
  if(!ingame){dropAll();nearRows.clear();setWhere(serverOn?'Not in game: join play.evadenetwork.com':'Server offline','warn');renderList();return}
  setWhere(prettyWorld(m.w),'on');lastYaw=m.yaw||0;
  if(ac){const r=lastYaw*Math.PI/180,l=ac.listener,t=ac.currentTime;
    if(l.forwardX){l.forwardX.setTargetAtTime(-Math.sin(r),t,.05);l.forwardY.setTargetAtTime(0,t,.05);l.forwardZ.setTargetAtTime(Math.cos(r),t,.05);l.upX.value=0;l.upY.value=1;l.upZ.value=0}
    else l.setOrientation(-Math.sin(r),0,Math.cos(r),0,1,0)}
  const now=Date.now();nearRows.clear();
  for(const r of m.near||[]){const [u,n,dx,dy,dz,inv,pm,pd]=r;const row={u,n,dx,dy,dz,d:Math.hypot(dx,dy,dz),inv:!!inv,m:!!pm,deaf:!!pd};nearRows.set(u,row);
    if(row.inv&&row.d<=LINK){const p=ensurePeer(u,n);p.seen=now;p.row=row;place(p)}}
  for(const [u,p] of peers)if(now-p.seen>4000)dropPeer(u);
  if(!was)renderList();else scheduleList();
}
const prettyWorld=w=>{w=(w||'').toLowerCase();if(/kit/.test(w))return'In game · KitPvP';if(/hub|lobby/.test(w))return'In game · Hub';if(/nether/.test(w))return'In game · HCF Nether';if(/end/.test(w))return'In game · HCF End';if(/hcf|world|faction/.test(w))return'In game · HCF';return'In game'};
function vol(p){if(!p.row)return 0;const d=p.row.d;if(d>RANGE)return 0;const f=d<=4?1:Math.pow(Math.max(0,1-(d-4)/(RANGE-4)),1.4);
  return f*((S.vols[p.u]??100)/100)*(S.mutes[p.u]?0:1)}
function place(p){if(!p.gain||!ac)return;const t=ac.currentTime,r=p.row;
  p.gain.gain.setTargetAtTime(vol(p),t,.08);
  const [x,y,z]=S.spatial&&r?[r.dx,r.dy,r.dz]:[0,0,-1];
  if(p.pan.positionX){p.pan.positionX.setTargetAtTime(x,t,.08);p.pan.positionY.setTargetAtTime(y,t,.08);p.pan.positionZ.setTargetAtTime(z,t,.08)}else p.pan.setPosition(x,y,z)}

/* ---------- peers (WebRTC) ---------- */
function ensurePeer(u,n,answering){
  let p=peers.get(u);if(p&&p.pc&&!['failed','closed'].includes(p.pc.connectionState))return p;
  if(p&&p.retryAt>Date.now())return p;
  if(p)dropPeer(u,true);
  p={u,n,seen:Date.now(),row:null,pending:[],state:'connecting'};peers.set(u,p);
  const pc=new RTCPeerConnection({iceServers:ice,bundlePolicy:'max-bundle'});p.pc=pc;
  pc.addTrack(sendTrack(),dest.stream);
  pc.onicecandidate=e=>{if(e.candidate)sendWs({t:'sig',to:u,d:{c:e.candidate.toJSON()}})};
  pc.onconnectionstatechange=()=>{p.state=pc.connectionState;if(pc.connectionState==='failed'){p.retryAt=Date.now()+3000;try{pc.close()}catch(e){}}scheduleList()};
  pc.ontrack=e=>attach(p,e.streams[0]||new MediaStream([e.track]));
  if(!answering&&me&&me.u<u)offer(p);   // the lower id calls, the other answers
  return p;
}
const tuneOpus=sdp=>{const m=sdp.match(/a=rtpmap:(\d+) opus\/48000/i);if(!m)return sdp;const pt=m[1];
  return sdp.replace(new RegExp('a=fmtp:'+pt+' ([^\\r\\n]*)'),(l,p)=>'a=fmtp:'+pt+' '+p.split(';').filter(x=>x&&!/^(usedtx|maxaveragebitrate|stereo|useinbandfec)=/.test(x)).concat(['useinbandfec=1','usedtx=1','maxaveragebitrate=40000','stereo=0']).join(';'))};
async function offer(p){try{const o=await p.pc.createOffer();o.sdp=tuneOpus(o.sdp);await p.pc.setLocalDescription(o);sendWs({t:'sig',to:p.u,d:{sdp:p.pc.localDescription.toJSON()}})}catch(e){}}
async function onSig(from,d){
  if(!d||!dest)return;
  if(d.sdp&&d.sdp.type==='offer'){ // a fresh call from them always starts a fresh connection here
    const row=nearRows.get(from);const old=peers.get(from);if(old)dropPeer(from,true);
    const p=ensurePeer(from,row?row.n:(old&&old.n)||'Player',true);p.row=row||null;
    try{await p.pc.setRemoteDescription(d.sdp);const a=await p.pc.createAnswer();a.sdp=tuneOpus(a.sdp);await p.pc.setLocalDescription(a);
      sendWs({t:'sig',to:from,d:{sdp:p.pc.localDescription.toJSON()}});for(const c of p.pending.splice(0))await p.pc.addIceCandidate(c).catch(()=>{})}catch(e){}
    return}
  const p=peers.get(from);if(!p||!p.pc)return;
  if(d.sdp&&d.sdp.type==='answer'){try{await p.pc.setRemoteDescription(d.sdp);for(const c of p.pending.splice(0))await p.pc.addIceCandidate(c).catch(()=>{})}catch(e){}return}
  if(d.c){if(p.pc.remoteDescription)p.pc.addIceCandidate(d.c).catch(()=>{});else p.pending.push(d.c)}
}
function attach(p,stream){
  if(p.src)return;
  // Chrome only plays WebRTC audio through WebAudio when the stream is also on a (muted) media element.
  p.el=new Audio();p.el.muted=true;p.el.srcObject=stream;p.el.play().catch(()=>{});
  p.src=ac.createMediaStreamSource(stream);p.an=ac.createAnalyser();p.an.fftSize=512;p.buf=new Float32Array(512);
  p.gain=ac.createGain();p.gain.gain.value=0;
  p.pan=new PannerNode(ac,{panningModel:'HRTF',distanceModel:'inverse',refDistance:1,rolloffFactor:0});
  p.src.connect(p.an);p.src.connect(p.gain).connect(p.pan).connect(master);place(p);
}
function dropPeer(u,keep){const p=peers.get(u);if(!p)return;try{p.pc&&p.pc.close()}catch(e){}
  try{p.src&&p.src.disconnect();p.pan&&p.pan.disconnect()}catch(e){}if(p.el){p.el.srcObject=null}
  if(!keep)peers.delete(u);else{p.pc=null;p.src=null;p.gain=null}}
function dropAll(){for(const u of [...peers.keys()])dropPeer(u)}

/* ---------- the in-game /voice menu controls this tab ---------- */
function onCtl(m){
  if(m.a==='mute')return setMute(!!m.v);
  if(m.a==='deaf')return setDeaf(!!m.v);
  if(!m.p)return;
  if(m.a==='vol'){if(m.v===100)delete S.vols[m.p];else S.vols[m.p]=m.v}
  if(m.a==='pmute'){if(m.v)S.mutes[m.p]=true;else delete S.mutes[m.p]}
  save();const p=peers.get(m.p);p&&place(p);
  const r=rows.get(m.p);if(r){r.sl.value=S.vols[m.p]??100;r.mb.setAttribute('aria-pressed',S.mutes[m.p]?'true':'false');r.mb.replaceChildren(icon(S.mutes[m.p]?'headoff':'vol'))}
  sendState();scheduleList()}

/* ---------- the list ---------- */
const list=$('[data-list]'),empty=$('[data-empty]'),count=$('[data-count]');const rows=new Map();
let listT=0;const scheduleList=()=>{if(!listT)listT=setTimeout(()=>{listT=0;renderList()},250)};
function rowEl(u){let r=rows.get(u);if(r)return r;
  const img=h('img',{class:'vc-face',alt:'',width:40,height:40,loading:'lazy'});const ring=h('span',{class:'vc-ring'},img);
  const n=h('span',{class:'vc-p-n'}),s=h('span',{class:'vc-p-s'});
  const sl=h('input',{type:'range',min:0,max:200,value:S.vols[u]??100,'aria-label':'Volume'});
  const mb=h('button',{class:'vc-pm',type:'button','aria-pressed':S.mutes[u]?'true':'false',title:'Mute this player'},icon(S.mutes[u]?'headoff':'vol'));
  sl.addEventListener('input',()=>{S.vols[u]=+sl.value;if(+sl.value===100)delete S.vols[u];save();const p=peers.get(u);p&&place(p)});sl.addEventListener('change',sendState);
  mb.addEventListener('click',()=>{if(S.mutes[u])delete S.mutes[u];else S.mutes[u]=true;save();mb.setAttribute('aria-pressed',S.mutes[u]?'true':'false');mb.replaceChildren(icon(S.mutes[u]?'headoff':'vol'));const p=peers.get(u);p&&place(p);sendState();scheduleList()});
  const li=h('li',{class:'vc-p'},ring,h('div',{class:'vc-p-t'},n,s),sl,mb);
  r={li,img,ring,n,s,sl,mb,u,face:false};rows.set(u,r);return r}
function renderList(){
  const shown=[...nearRows.values()].sort((a,b)=>(b.inv-a.inv)||(a.d-b.d));
  const keep=new Set(shown.map(r=>r.u));for(const [u,r] of rows)if(!keep.has(u)){r.li.remove();rows.delete(u)}
  shown.forEach((row,i)=>{const r=rowEl(row.u);if(!r.face){setFace(r.img,row.u,row.n);r.face=true}r.n.textContent=row.n;
    const p=peers.get(row.u);const st=[];st.push(h('span',{text:Math.round(row.d)+' m'}));
    if(!row.inv)st.push(h('span',{text:'Not in voice'}));
    else if(row.d>RANGE)st.push(h('span',{text:'Too far'}));
    else if(!p||!p.src||p.state==='connecting'||p.state==='new')st.push(h('span',{class:'bad',text:'Connecting'}));
    else if(p.state==='failed'||p.state==='disconnected')st.push(h('span',{class:'bad',text:'Can’t connect'}));
    if(row.inv&&row.deaf)st.push(h('span',{class:'red',text:'Deafened'}));else if(row.inv&&row.m)st.push(h('span',{class:'red',text:'Muted'}));
    if(S.mutes[row.u])st.push(h('span',{class:'red',text:'Muted by you'}));
    r.s.replaceChildren(...st);r.li.classList.toggle('novoice',!row.inv);
    if(list.children[i]!==r.li)list.insertBefore(r.li,list.children[i]||null)});
  count.textContent=String(shown.filter(r=>r.inv&&r.d<=RANGE).length);
  empty.hidden=shown.length>0;
  if(!shown.length){$('[data-empty-t]').textContent=ingame?'Nobody nearby yet':(serverOn?'Join the game to talk':'Server is offline');
    $('[data-empty-d]').textContent=ingame?`Players within ${RANGE} blocks show up here. Anyone else who typed /voice can hear you.`:'Log in to play.evadenetwork.com with the account you typed /voice on. This page connects by itself.'}
}
const whereEl=$('[data-where]');
const setWhere=(t,cls)=>{if(!whereEl)return;whereEl.className='vc-where '+(cls||'');$('span',whereEl).textContent=t};

/* ---------- live meters (only drawn while the tab is visible) ---------- */
const meter=$('[data-meter]'),meRing=$('[data-me-ring]');
let waveLive=false;const setWave=on=>{waveLive=on;waves.forEach(w=>w.classList.toggle('live',on))};
function frame(){
  if(ac){const lv=Math.min(1,Math.sqrt(meterLevel)*2.2);meter.style.width=(lv*100).toFixed(1)+'%';
    meRing.classList.toggle('talk',talkingMe&&sending());meRing.classList.toggle('off',muted||deaf);
    if(waveLive&&!reduce)waves.forEach((w,wi)=>{const bars=w.children;for(let i=0;i<bars.length;i++){const base=HS[i]/100;bars[i].style.height=Math.max(6,(base*.35+lv*base*.9+.04)*100).toFixed(0)+'%'}});
    for(const [u,p] of peers){if(!p.an)continue;p.an.getFloatTimeDomainData(p.buf);let s=0;for(let i=0;i<p.buf.length;i++)s+=p.buf[i]*p.buf[i];
      const talk=Math.sqrt(s/p.buf.length)>.012&&vol(p)>0;const r=rows.get(u);if(r&&r.talk!==talk){r.talk=talk;r.li.classList.toggle('talking',talk);r.ring.classList.toggle('talk',talk)}}}
  requestAnimationFrame(frame)}

/* ---------- controls ---------- */
const muteBtn=$('#mute'),deafBtn=$('#deaf');
const paintBtns=()=>{muteBtn.setAttribute('aria-pressed',String(muted||deaf));muteBtn.replaceChildren(icon(muted||deaf?'micoff':'mic'),h('span',{text:muted||deaf?'Unmute':'Mute'}));
  deafBtn.setAttribute('aria-pressed',String(deaf));deafBtn.replaceChildren(icon(deaf?'headoff':'head'),h('span',{text:deaf?'Undeafen':'Deafen'}))};
const setMute=v=>{muted=v;if(!v&&deaf)deaf=false;applyDeaf();pushGate();paintBtns();sendState()};
const setDeaf=v=>{deaf=v;applyDeaf();pushGate();paintBtns();sendState()};
const applyDeaf=()=>{if(master)master.gain.setTargetAtTime(deaf?0:S.outVol/100,ac.currentTime,.03)};
muteBtn.addEventListener('click',()=>setMute(!(muted||deaf)));
deafBtn.addEventListener('click',()=>setDeaf(!deaf));
const gear=$('#gear'),set=$('#settings');
gear.addEventListener('click',()=>{set.hidden=!set.hidden;gear.setAttribute('aria-expanded',String(!set.hidden));if(!set.hidden)fillDevices()});
const bindRange=(id,key,fmt,on)=>{const i=$('#'+id),o=$('#'+id+'-o');i.value=S[key];o.textContent=fmt(S[key]);i.addEventListener('input',()=>{S[key]=+i.value;o.textContent=fmt(S[key]);save();on()})};
bindRange('mic-vol','micVol',v=>v+'%',()=>micGain&&micGain.gain.setTargetAtTime(S.micVol/100,ac.currentTime,.03));
bindRange('out-vol','outVol',v=>v+'%',applyDeaf);
bindRange('gate','gate',v=>v<=0?'Off':(-70+v)+' dB',pushGate);
const pttBox=$('#ptt'),pttBind=$('#ptt-bind'),pttKey=$('#ptt-key');let binding=false;
pttBox.checked=S.ptt;pttBind.hidden=!S.ptt;pttKey.textContent=S.pttName;
pttBox.addEventListener('change',()=>{S.ptt=pttBox.checked;pttBind.hidden=!S.ptt;save();pushGate()});
pttBind.addEventListener('click',()=>{binding=true;pttKey.textContent='…';pttBind.textContent='Press a key'});
const sp=$('#spatial');sp.checked=S.spatial;sp.addEventListener('change',()=>{S.spatial=sp.checked;save();peers.forEach(place)});
const nsBox=$('#ns');nsBox.checked=S.ns;nsBox.addEventListener('change',async()=>{S.ns=nsBox.checked;save();if(ac)try{await openMic()}catch(e){}});
const typing=e=>/^(INPUT|SELECT|TEXTAREA)$/.test(e.target.tagName)&&e.target.type!=='checkbox'&&e.target.type!=='range';
addEventListener('keydown',e=>{
  if(binding){e.preventDefault();binding=false;S.pttKey=e.code;S.pttName=e.key.length===1?e.key.toUpperCase():e.code.replace(/^Key|^Digit/,'');save();pttKey.textContent=S.pttName;pttBind.textContent='Change key';return}
  if(!ac||typing(e)||e.ctrlKey||e.metaKey||e.altKey)return;
  if(S.ptt&&e.code===S.pttKey){if(!pttDown){pttDown=true;pushGate()}e.preventDefault();return}
  if(e.code==='KeyM'){setMute(!(muted||deaf))}else if(e.code==='KeyD'){setDeaf(!deaf)}});
addEventListener('keyup',e=>{if(S.ptt&&e.code===S.pttKey&&pttDown){pttDown=false;pushGate()}});
addEventListener('blur',()=>{if(pttDown){pttDown=false;pushGate()}});

async function fillDevices(){
  const ds=await navigator.mediaDevices.enumerateDevices().catch(()=>[]);
  const fill=(sel,kind,cur)=>{sel.replaceChildren(h('option',{value:'',text:'System default'}),...ds.filter(d=>d.kind===kind&&d.deviceId&&d.deviceId!=='default').map((d,i)=>h('option',{value:d.deviceId,text:d.label||(kind==='audioinput'?'Microphone ':'Speakers ')+(i+1)})));sel.value=cur;if(sel.value!==cur)sel.value=''};
  fill($('#mic-sel'),'audioinput',S.mic);
  if(ac&&ac.setSinkId)fill($('#out-sel'),'audiooutput',S.out);else $('[data-out-row]').hidden=true}
$('#mic-sel').addEventListener('change',async e=>{S.mic=e.target.value;save();try{await openMic()}catch(x){}});
$('#out-sel').addEventListener('change',e=>{S.out=e.target.value;save();if(ac&&ac.setSinkId)ac.setSinkId(S.out).catch(()=>{})});
navigator.mediaDevices&&navigator.mediaDevices.addEventListener&&navigator.mediaDevices.addEventListener('devicechange',()=>{if(!set.hidden)fillDevices()});

$('#leave').addEventListener('click',()=>{closing=true;try{ws&&ws.close()}catch(e){}dropAll();if(mic)mic.getTracks().forEach(t=>t.stop());if(ac)ac.close();ac=null;
  forget();location.href='/voice'});
$('#retry').addEventListener('click',()=>location.reload());

// local testing only
if(location.hostname==='localhost')window.__evVoice={peers,nearRows,get ac(){return ac},get muted(){return muted}};

/* ---------- join ---------- */
$('#go').addEventListener('click',async()=>{
  const b=$('#go');b.disabled=true;$('[data-ready-note]').textContent='Waiting for your microphone…';
  try{await startAudio()}catch(e){b.disabled=false;
    if(e&&(e.name==='NotAllowedError'||e.name==='SecurityError'))err('Microphone blocked','Click the lock or mic icon next to the address bar, allow the microphone, then try again.');
    else if(e&&e.name==='NotFoundError')err('No microphone found','Plug in a microphone or headset, then try again.');
    else err('Can’t start your microphone',String(e&&e.message||e));
    return}
  show('room');setWave(true);paintBtns();renderList();requestAnimationFrame(frame);connect();
});
})();
