// EvadeAC 1.4.0 bot tests: hits blocked on the spot. node ac14.js <scenario>
const mf=require('/tmp/rig/node_modules/mineflayer'); const fs=require('fs'); const sleep=ms=>new Promise(r=>setTimeout(r,ms));
const {Vec3}=require('/tmp/rig/node_modules/vec3');
const con=c=>fs.appendFileSync('/tmp/rig/server/console.in',c+'\n'); const Y=-60;
const tp=(n,x,z,yaw=0,pitch=0,y=Y)=>con(`execute in minecraft:guardtest run tp ${n} ${x} ${y} ${z} ${yaw} ${pitch}`);
function mk(n,ver='1.21.11'){return new Promise(r=>{const b=mf.createBot({host:'127.0.0.1',port:25565,username:n,version:ver});b.once('spawn',()=>r(b));b.on('kicked',x=>console.log(n,'KICK',JSON.stringify(x).slice(0,160)));b.on('error',e=>console.log(n,'ERR',e.message));});}
const prep=n=>{con('pardon '+n); con('guard unfreeze '+n); con('gamemode survival '+n); con('clear '+n); con('effect clear '+n); con(`effect give ${n} minecraft:resistance infinite 255 true`); con(`effect give ${n} minecraft:regeneration infinite 255 true`); con(`effect give ${n} minecraft:saturation infinite 255 true`);};
const S=process.argv[2];
const say=t=>con('say ==== '+t);
// count hurt animations the attacker sees on its victim
function counter(b,vic){ b.landed=0; b.on('entityHurt',e=>{ if(e.username===vic) b.landed++; }); }
function lookAtPoint(b,p){ return b.lookAt(p,true); }
(async()=>{
 con('difficulty peaceful'); con('time set day');
 if(S==='post'||S==='post18'){ const ver=S==='post18'?'1.8.9':'1.21.11';
  const names=['PostBot'+(S==='post18'?'8':''),'LegitHit'+(S==='post18'?'8':''),'PVic1','PVic2']; const B={};
  for(const n of names){B[n]=await mk(n,n.startsWith('PVic')?'1.21.11':ver); prep(n); await sleep(300);} await sleep(1500);
  const [cheat,legit]=names; tp('PVic1',5000,2.5,180); tp(cheat,5000,0,0,10); tp('PVic2',5020,2.5,180); tp(legit,5020,0,0,10); await sleep(2000);
  const C=B[cheat], L=B[legit]; counter(C,'PVic1'); counter(L,'PVic2');
  // cheat: rotate, send movement, THEN attack (kill aura order). 1.21.2+: before tick_end; 1.8: right after the flying packet
  let pending=null; const w=C._client.write.bind(C._client);
  C._client.write=(name,data)=>{ if(name==='tick_end'&&pending){ const e=pending; pending=null; C.attack(e); } return w(name,data); };
  let k=0, sent={c:0,l:0};
  C.on('physicsTick',()=>{ if(++k%10) return; const e=C.players.PVic1&&C.players.PVic1.entity; if(!e) return; if(ver!=='1.8.9') C.lookAt(e.position.offset((Math.random()-0.5)*0.2,1.3+Math.random()*0.3,0),true); sent.c++;
    if(ver==='1.8.9') setImmediate(()=>C.attack(e)); else pending=e; });
  let j=0; L.on('physicsTick',()=>{ if(++j%10) return; const e=L.players.PVic2&&L.players.PVic2.entity; if(!e) return; if(ver!=='1.8.9') L.lookAt(e.position.offset((Math.random()-0.5)*0.2,1.3+Math.random()*0.3,0),true); L.attack(e); sent.l++; });
  await sleep(20000);
  console.log(cheat,'attacks',sent.c,'landed',C.landed,'|',legit,'attacks',sent.l,'landed',L.landed);
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
 if(S==='reach'||S==='aim'||S==='hitbox'){
  const names=[{reach:'ReachBot',aim:'NoLookBot',hitbox:'HitBoxBot'}[S],'FairHit','RVic1','RVic2']; const B={};
  for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  const [cheat,legit]=names; const dz={reach:+(process.env.RZ||4.25),aim:2.6,hitbox:3.0}[S];
  tp('RVic1',5100,dz,180); tp(cheat,5100,0,0); tp('RVic2',5120,2.9,180); tp(legit,5120,0,0); await sleep(2000);
  const C=B[cheat], L=B[legit]; counter(C,'RVic1'); counter(L,'RVic2'); let sent={c:0,l:0};
  let k=0; C.on('physicsTick',()=>{ if(++k%10) return; const e=C.players.RVic1&&C.players.RVic1.entity; if(!e) return;
    if(S==='aim') C.look(Math.PI/2,0,true);               // looking 90° away
    else if(S==='hitbox') C.lookAt(e.position.offset(0.62,1.0,0),true); // just outside the real box
    else C.lookAt(e.position.offset(0,1.5,0),true);
    C.attack(e); sent.c++; });
  let j=0; L.on('physicsTick',()=>{ if(++j%10) return; const e=L.players.RVic2&&L.players.RVic2.entity; if(!e) return; L.lookAt(e.position.offset((Math.random()-0.5)*0.4,1.0+Math.random()*0.6,0),true); L.attack(e); sent.l++; });
  await sleep(20000);
  console.log(cheat,'attacks',sent.c,'landed',C.landed,'|',legit,'attacks',sent.l,'landed',L.landed);
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
 if(S==='jumpreset'){
  const names=['JumpReset','NoJump','JAtk1','JAtk2']; const B={};
  for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  tp('JumpReset',5200,2.5,180); tp('JAtk1',5200,0,0); tp('NoJump',5220,2.5,180); tp('JAtk2',5220,0,0); await sleep(2000);
  const J=B.JumpReset; J.on('entityHurt',e=>{ if(e===J.entity){ J.setControlState('jump',true); setTimeout(()=>J.setControlState('jump',false),60);} });
  let jumps={JumpReset:0,NoJump:0}; for(const n of ['JumpReset','NoJump']) B[n].on('entityHurt',e=>{ if(e===B[n].entity) jumps[n]++; });
  const hit=(a,v)=>{ let k=0; B[a].on('physicsTick',()=>{ if(++k%20) return; const e=B[a].players[v]&&B[a].players[v].entity; if(!e) return; B[a].lookAt(e.position.offset(0,1.5,0),true); B[a].attack(e); if(k%200===0){ tp(v,a==='JAtk1'?5200:5220,2.5,180); } }); };
  hit('JAtk1','JumpReset'); hit('JAtk2','NoJump');
  await sleep(32000); console.log('hurt seen', JSON.stringify(jumps));
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
 if(S==='wtap'){ // both sprint after a runner and hit it every 12 ticks. WTapBot: sprint off 1 tick after every hit, for 1 tick. HandTap: human timing.
  const names=['WTapBot','HandTap','WRun1','WRun2']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  const run=async(atk,vic,bx,bot)=>{ const a=B[atk], v=B[vic]; let k=0, hits=0, plan=null;
    a.on('physicsTick',()=>{ k++;
      if(plan){ plan.t--; if(plan.t===0&&plan.s==='off'){ a.setControlState('sprint',false); plan={s:'on',t:plan.len}; } else if(plan.t===0&&plan.s==='on'){ a.setControlState('sprint',true); plan=null; } }
      if(k%12===0&&!plan){ const t=a.players[vic]&&a.players[vic].entity; if(t&&t.position.distanceTo(a.entity.position)<3.4){ a.attack(t); hits++;
        if(bot) plan={s:'off',t:1,len:1}; else if(Math.random()<0.6) plan={s:'off',t:1+Math.floor(Math.random()*3),len:2+Math.floor(Math.random()*4)}; } } });
    for(let r=0;r<6;r++){ a.clearControlStates(); v.clearControlStates(); tp(vic,bx,3,0); tp(atk,bx,0,0); await sleep(1200); v.look(Math.PI,0,true); a.look(Math.PI,0,true);
      v.setControlState('forward',true); v.setControlState('sprint',true); a.setControlState('forward',true); a.setControlState('sprint',true); await sleep(5000); }
    a.clearControlStates(); v.clearControlStates(); console.log(atk,'hits',hits); };
  await Promise.all([run('WTapBot','WRun1',5300,true), run('HandTap','WRun2',5320,false)]);
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
 if(S==='autopot'){
  const names=['AutoPotBot','HandPot']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  for(const n of names){ con(`item replace entity ${n} hotbar.0 with minecraft:iron_sword`); }
  const pot=n=>con(`item replace entity ${n} hotbar.1 with minecraft:splash_potion[potion_contents={potion:"minecraft:healing"}]`);
  tp('AutoPotBot',5400,0,0); tp('HandPot',5420,0,0); await sleep(2000);
  const tk=(b,n)=>new Promise(r=>{let i=0; const f=()=>{ if(++i>=n){ b.removeListener('physicsTick',f); r(); } }; b.on('physicsTick',f);});
  const auto=async b=>{ for(let i=0;i<6;i++){ pot(b.username); await sleep(400); await tk(b,1); b.setQuickBarSlot(1); await b.look(0,-Math.PI/2,true); b.activateItem(); await tk(b,1); await b.look(0,0,true); b.setQuickBarSlot(0); await sleep(2500); } };
  const hand=async b=>{ for(let i=0;i<6;i++){ pot(b.username); await sleep(400); await tk(b,1); b.setQuickBarSlot(1); await tk(b,3); for(const p of [-0.5,-1.0,-1.5]){ await b.look(0,p,true); await tk(b,1);} b.activateItem(); await tk(b,4); for(const p of [-1.0,-0.4,0]){ await b.look(0,p,true); await tk(b,1);} await tk(b,2); b.setQuickBarSlot(0); await sleep(2200); } };
  await Promise.all([auto(B.AutoPotBot), hand(B.HandPot)]);
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
 if(S==='flick'){ // live Dec 16 false Aim/HitBox: a real player flicks onto the target and clicks in the same tick.
  // The attack packet goes out BEFORE the movement packet that carries the new aim, so at the hit the server still has the old aim.
  const names=['FlickLegit','FVic']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  tp('FVic',5500,2.6,180); tp('FlickLegit',5500,0,0); await sleep(2000);
  const A=B.FlickLegit; counter(A,'FVic'); let k=0, sent=0, away=true;
  A.on('physicsTick',()=>{ k++; const e=A.players.FVic&&A.players.FVic.entity; if(!e) return;
    if(k%10===5){ A.look(Math.PI+(Math.random()<0.5?-1:1)*(0.7+Math.random()*0.35),0,true); } // look 40-60 degrees off
    if(k%10===0){ A.lookAt(e.position.offset((Math.random()-0.5)*0.5,1.0+Math.random()*0.7,0),true); A.attack(e); sent++; } });
  await sleep(25000); console.log('FlickLegit attacks',sent,'landed',A.landed);
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
 if(S==='spin'){ // live Dec 16 false Ghost: a fighter faces away, then spins back and clicks what is under the new crosshair (the ghost can be there)
  const names=['SpinLegit','SVic']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  tp('SVic',5600,2.4,180); tp('SpinLegit',5600,0,0); await sleep(2000); con('guard ghost SpinLegit');
  const A=B.SpinLegit; let k=0, sent=0, ghostHits=0;
  A.on('physicsTick',()=>{ k++; const e=A.players.SVic&&A.players.SVic.entity; if(!e) return;
    if(k%12===3) A.look(0+(Math.random()-0.5)*1.2,0,true); // turn round (away from the victim)
    if(k%12===0){ A.lookAt(e.position.offset(0,1.2,0),true); const t=A.entityAtCursor(3.5)||e; if(t!==e) ghostHits++; A.attack(t); sent++; } });
  const g=setInterval(()=>con('guard ghost SpinLegit'),5000);
  await sleep(30000); clearInterval(g); console.log('SpinLegit attacks',sent,'of them on something other than SVic',ghostHits);
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
 if(S==='superkb'){ // SuperKB: sprint packets right before every hit. KbLegit: same hits, sprint changes sent with the movement (vanilla)
  const names=['SuperKB','KbLegit','KVic1','KVic2']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  require('/tmp/rig/soak/vanilla-order.js')(B.KbLegit);
  tp('KVic1',5800,2.6,180); tp('SuperKB',5800,0,0); tp('KVic2',5820,2.6,180); tp('KbLegit',5820,0,0); await sleep(2000);
  const C=B.SuperKB, L=B.KbLegit; counter(C,'KVic1'); counter(L,'KVic2'); let sent={c:0,l:0};
  let k=0; C.on('physicsTick',()=>{ if(++k%10) return; const e=C.players.KVic1&&C.players.KVic1.entity; if(!e) return; C.lookAt(e.position.offset((Math.random()-0.5)*0.2,1.3,0),true);
    C._client.write('entity_action',{entityId:C.entity.id,actionId:'stop_sprinting',jumpBoost:0}); C._client.write('entity_action',{entityId:C.entity.id,actionId:'start_sprinting',jumpBoost:0}); C.attack(e); sent.c++; });
  let j=0; L.on('physicsTick',()=>{ if(++j%10) return; const e=L.players.KVic2&&L.players.KVic2.entity; if(!e) return; L.lookAt(e.position.offset((Math.random()-0.5)*0.2,1.3,0),true);
    L.attack(e); L.setControlState('sprint',false); L.setControlState('sprint',true); sent.l++; });
  await sleep(20000); console.log('SuperKB attacks',sent.c,'landed',C.landed,'| KbLegit attacks',sent.l,'landed',L.landed);
  for(const n of names) con('guard unfreeze '+n); await sleep(500); process.exit(0);
 }
})();