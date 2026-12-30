import {Miniflare,Response as R} from 'miniflare';import Turn from 'node-turn';import {createRequire} from 'module';import {execSync} from 'child_process';import fs from 'fs';
const rq=createRequire(execSync('npm root -g').toString().trim()+'/');const {chromium}=rq('playwright');
const ip=execSync("hostname -I").toString().trim().split(' ')[0];console.log('relay ip',ip);
const turn=new Turn({authMech:'long-term',credentials:{u:'p'},listeningIps:[ip],relayIps:[ip],listeningPort:3479,minPort:50000,maxPort:50100});turn.start();
let mode='ok';const src=fs.readFileSync('/tmp/vt/w/worker/worker.js','utf8');
const mk=(b,port)=>new Miniflare({modules:true,script:src,port,compatibilityDate:'2025-06-01',durableObjects:{VOICE:{className:'VoiceRoom',useSQLite:true}},r2Buckets:['MEDIA'],bindings:{VOICE_SERVER_KEY:'k'.repeat(32),...b},
 outboundService:q=>q.url.includes('rtc.live')?(mode==='ok'?R.json({iceServers:[{urls:['stun:stun.cloudflare.com:3478']},{urls:[`turn:${ip}:3479?transport=udp`,'turn:x.y:53?transport=udp'],username:'u',credential:'p'}]},{status:201}):new R('no',{status:500})):new R('',{status:404})});
const ok=(n,c,x='')=>{console.log(c?'PASS':'FAIL',n,x);if(!c)process.exitCode=1};
const up=(base)=>fetch(base+'/api/voice/ws?t='+'a'.repeat(24)).then(r=>r.status);
// closed cases
for(const [n,b] of [['no switch, no key',{}],['key but switch off',{VOICE_OPEN:'0',TURN_KEY_ID:'x',TURN_KEY_TOKEN:'y'}],['switch on, no key',{VOICE_OPEN:'1'}]]){const m=mk(b,8201);await m.ready;const r=await m.dispatchFetch('http://localhost:8201/api/voice/ws?t='+'a'.repeat(24),{headers:{Upgrade:'websocket'}});ok('refused: '+n,r.status===503,r.status);const s=await (await m.dispatchFetch('http://localhost:8201/api/voice/status')).json();ok('status says closed',s.open===false&&s.server===false);await m.dispose()}
const m=mk({VOICE_OPEN:'1',TURN_KEY_ID:'x',TURN_KEY_TOKEN:'y'},8200);await m.ready;
const sr=await m.dispatchFetch('http://localhost:8200/api/voice/server',{headers:{Upgrade:'websocket',Authorization:'Bearer '+'k'.repeat(32)}});const s=sr.webSocket;s.accept();
const U=['11111111-1111-1111-1111-111111111111','22222222-2222-2222-2222-222222222222','33333333-3333-3333-3333-333333333333'],T=['A','B','C'].map(c=>c.repeat(24));
U.forEach((u,i)=>s.send(JSON.stringify({t:'token',token:T[i],u,n:'P'+i})));
const pos=setInterval(()=>s.send(JSON.stringify({t:'pos',p:U.map((u,i)=>[u,'P'+i,'hub',i*2,64,0,0])})),250);
await new Promise(r=>setTimeout(r,600));
const conn=async i=>{const r=await m.dispatchFetch('http://localhost:8200/api/voice/ws?t='+T[i],{headers:{Upgrade:'websocket'}});if(r.status!==101)return r.status;const w=r.webSocket;w.log=[];w.addEventListener('message',e=>w.log.push(JSON.parse(e.data)));w.accept();return w};
// raw handshake cleaning with a hostile / old client
const a=await conn(0),c=await conn(2);await new Promise(r=>setTimeout(r,600));
ok('only relay servers are handed out',JSON.stringify(a.log[0].ice)===JSON.stringify([{urls:[`turn:${ip}:3479?transport=udp`],username:'u',credential:'p'}]),JSON.stringify(a.log[0].ice));
const sig=d=>a.send(JSON.stringify({t:'sig',to:U[2],d}));
sig({c:{candidate:'candidate:1 1 udp 2113937151 203.0.113.9 5000 typ host',sdpMid:'0'}});
sig({c:{candidate:'candidate:1 1 udp 2113937151 203.0.113.9 5000 typ srflx raddr 10.0.0.9 rport 1 typ relay'}});
sig({c:{candidate:'candidate:1 1 udp 99 203.0.113.9 5000 typ host\r\na=x typ relay'}});
sig({c:{candidate:'candidate:1 1 udp 99 198.51.100.1 5000 typ relay raddr 203.0.113.9 rport 4444',sdpMid:'0',sdpMLineIndex:0},leak:'203.0.113.9'});
sig({sdp:{type:'offer',sdp:'v=0\r\no=- 1 2 IN IP4 203.0.113.9\r\ns=-\r\nt=0 0\r\nm=audio 5000 RTP/AVP 111\r\nc=IN IP4 203.0.113.9\r\na=rtcp:5000 IN IP4 203.0.113.9\na=candidate:1 1 udp 1 203.0.113.9 5000 typ host\r\na=candidate:2 1 udp 1 198.51.100.1 5000 typ relay raddr 203.0.113.9 rport 7\r\na=mid:0\r\n'}});
await new Promise(r=>setTimeout(r,500));const got=c.log.filter(x=>x.t==='sig');
ok('hostile handshake: 2 of 5 messages pass',got.length===2,got.length);ok('home address never reaches the other player',!JSON.stringify(got).includes('203.0.113.9')&&!JSON.stringify(got).includes('10.0.0.9'));ok('relay candidate kept',JSON.stringify(got).split('198.51.100.1').length===3);
mode='bad';ok('relay down: refused',await conn(1)===503);mode='ok';a.close();c.close();
await new Promise(r=>setTimeout(r,500));
// real page, two browsers
const b=await chromium.launch({args:['--use-fake-ui-for-media-stream','--use-fake-device-for-media-stream','--autoplay-policy=no-user-gesture-required']});const P=[];
for(const i of [0,1]){const x=await b.newContext({permissions:['microphone']});const p=await x.newPage();p.frames_=[];p.on('websocket',w=>{w.on('framereceived',f=>p.frames_.push(f.payload))});p.on('pageerror',e=>console.log('pageerror',String(e)));
 await p.addInitScript(()=>{const O=RTCPeerConnection;window.PCS=[];window.RTCPeerConnection=class extends O{constructor(c){super(c);this.cfg=c;window.PCS.push(this)}}});
 await p.goto('http://localhost:8200/voice#t='+T[i]+'&n=P'+i);await p.waitForTimeout(500);const btn=await p.$$eval('button',l=>l.filter(e=>e.offsetParent&&/join|connect|start/i.test(e.textContent)).map(e=>e.id||e.textContent.trim()));if(i==0)console.log('buttons',btn);
 await p.locator('button:visible',{hasText:/join|connect|start/i}).first().click();P.push(p)}
await new Promise(r=>setTimeout(r,9000));
for(const p of P){console.log((await p.locator('main').innerText()).slice(0,300).replace(/\n/g,' / '),p.frames_.slice(0,3).join(' ').slice(0,500))}
for(const p of P){const o=await p.evaluate(async()=>{const l=[];for(const pc of PCS){const s=[...(await pc.getStats()).values()];const t=s.find(x=>x.type==='transport');const pr=t&&s.find(x=>x.id===t.selectedCandidatePairId);const g=id=>{const c=s.find(x=>x.id===id);return c&&c.candidateType};l.push({st:pc.connectionState,pol:pc.getConfiguration().iceTransportPolicy,loc:pr&&g(pr.localCandidateId),rem:pr&&g(pr.remoteCandidateId),all:s.filter(x=>/candidate$/.test(x.type)).map(c=>c.candidateType),bytes:(s.find(x=>x.type==='inbound-rtp')||{}).bytesReceived})}return l});
 const z=o.find(x=>x.st==='connected');ok('page: connected by relay both ways',!!z&&z.loc==='relay'&&['relay','prflx'].includes(z.rem)&&z.bytes>0,JSON.stringify(o));
 const sg=p.frames_.filter(f=>String(f).includes('"sig"')).join();ok('page: only relay candidates in handshakes',sg.length>0&&!/typ (host|srflx|prflx)/.test(sg),(sg.match(/typ \w+[^"]*/g)||[]).slice(0,2).join(' | '))}
await b.close();clearInterval(pos);await m.dispose();turn.stop();process.exit()
