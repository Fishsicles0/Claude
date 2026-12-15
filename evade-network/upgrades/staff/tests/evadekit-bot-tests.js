// EvadeAC 1.2.0 "EvadeKit pack" bot tests. node kit.js <scenario>
const mf=require('/tmp/rig/node_modules/mineflayer'); const fs=require('fs'); const sleep=ms=>new Promise(r=>setTimeout(r,ms));
const {Vec3}=require('/tmp/rig/node_modules/vec3');
const con=c=>fs.appendFileSync('/tmp/rig/server/console.in',c+'\n'); const Y=-60;
const tp=(n,x,z,yaw=0,pitch=0,y=Y)=>con(`execute in minecraft:guardtest run tp ${n} ${x} ${y} ${z} ${yaw} ${pitch}`);
const W='execute in minecraft:guardtest run ';
function mk(n){return new Promise(r=>{const b=mf.createBot({host:'127.0.0.1',port:25565,username:n,version:'1.21.11'});b.once('spawn',()=>r(b));b.on('kicked',x=>console.log(n,'KICK',JSON.stringify(x).slice(0,160)));b.on('error',e=>console.log(n,'ERR',e.message));});}
const prep=n=>{con('pardon '+n); con('guard unfreeze '+n); con('gamemode survival '+n); con('clear '+n); con('effect clear '+n); con(`effect give ${n} minecraft:resistance infinite 255 true`); con(`effect give ${n} minecraft:regeneration infinite 255 true`); con(`effect give ${n} minecraft:saturation infinite 255 true`);};
const done=async(names)=>{ for(const n of names) con('guard unfreeze '+n); await sleep(600); for(const n of names) con('pardon '+n); };
const S=process.argv[2];
(async()=>{
 con('difficulty peaceful'); con('time set day');
 if(S==='keepsprint'){ // two attackers sprint after a runner and hit it every 10 ticks. Legit slows itself like the game does.
  const names=['KeepSprint','SprintLegit','RunnerA','RunnerB']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  tp('RunnerA',4000,3,0); tp('KeepSprint',4000,0,0); tp('RunnerB',4020,3,0); tp('SprintLegit',4020,0,0); await sleep(1500);
  const run=async(atk,vic,legit)=>{ const a=B[atk], v=B[vic]; let k=0; let prev=a.entity.position.clone();
    a.on('physicsTick',()=>{ k++; const pos=a.entity.position; if(k%10===0){ const t=a.nearestEntity(e=>e.username===vic); if(k%40===0) console.log(atk,'dist',t&&t.position.distanceTo(pos).toFixed(2),'speed',Math.hypot(pos.x-prev.x,pos.z-prev.z).toFixed(3)); if(t&&t.position.distanceTo(pos)<3.4){ a.attack(t); a.hits=(a.hits||0)+1;
        if(legit){ const dx=pos.x-prev.x, dz=pos.z-prev.z; a.entity.position=new Vec3(prev.x+dx*0.7,pos.y,prev.z+dz*0.7); a.entity.velocity.x*=0.6; a.entity.velocity.z*=0.6; v.slow=true; } } }
      prev=a.entity.position.clone(); });
    let vprev=v.entity.position.clone(); v.on('physicsTick',()=>{ const p2=v.entity.position; if(v.slow){ v.slow=false; v.entity.position=new Vec3(vprev.x+(p2.x-vprev.x)*0.7,p2.y,vprev.z+(p2.z-vprev.z)*0.7); v.entity.velocity.x*=0.6; v.entity.velocity.z*=0.6; } vprev=v.entity.position.clone(); });
    v.look(Math.PI,0,true); a.look(Math.PI,0,true); for(let r=0;r<4;r++){ a.clearControlStates(); v.clearControlStates(); const bx=atk==='KeepSprint'?4000:4020; tp(vic,bx,3,0); tp(atk,bx,0,0); await sleep(1200); v.look(Math.PI,0,true); a.look(Math.PI,0,true);
    v.setControlState('forward',true); v.setControlState('sprint',true); a.setControlState('forward',true); a.setControlState('sprint',true);
    await sleep(4500); } a.clearControlStates(); v.clearControlStates(); console.log(atk,'hits',a.hits); };
  await Promise.all([run('KeepSprint','RunnerA',false), run('SprintLegit','RunnerB',true)]);
  await done(names); process.exit(0);
 }
 if(S==='omni'){ // sprint backwards vs. sprint forward / diagonal
  const names=['OmniSprint','SprintFwd']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  tp('OmniSprint',4100,0,0); tp('SprintFwd',4120,0,0); await sleep(1500);
  const o=B.OmniSprint, f=B.SprintFwd; o.look(0,0,true); f.look(0,0,true);
  o.setControlState('back',true); o.setControlState('sprint',true);
  f.setControlState('forward',true); f.setControlState('sprint',true);
  await sleep(4000); f.setControlState('left',true); await sleep(4000); o.clearControlStates(); f.clearControlStates();
  await done(names); process.exit(0);
 }
 if(S==='web'){ // cobweb corridor: one bot's game "doesn't see" the webs (no-web hack), one walks through normally
  const names=['NoWeb','WebLegit']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1000);
  for(const x of [4200,4220]){ con(W+`fill ${x} ${Y} 2 ${x} ${Y+1} 30 minecraft:cobweb`); }
  tp('NoWeb',4200,0,0); tp('WebLegit',4220,0,0); await sleep(2000);
  const n=B.NoWeb; for(let z=2;z<=30;z++) for(const y of [Y,Y+1]) n.world.setBlockStateId(new Vec3(4200,y,z),0);
  for(const b of [n,B.WebLegit]){ b.look(Math.PI,0,true); b.setControlState('forward',true); }
  await sleep(9000); n.clearControlStates(); B.WebLegit.clearControlStates();
  console.log('NoWeb z', n.entity.position.z.toFixed(1), 'WebLegit z', B.WebLegit.entity.position.z.toFixed(1));
  for(const x of [4200,4220]) con(W+`fill ${x} ${Y} 2 ${x} ${Y+1} 30 minecraft:air`);
  await done(names); process.exit(0);
 }
 if(S==='noclose'){ // server closes their chest (chest removed); the cheat bot keeps the screen and closes it later
  const names=['NoClose','CloseLegit']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1000);
  tp('NoClose',4300,0,0); tp('CloseLegit',4320,0,0); await sleep(1500);
  for(let round=0;round<3;round++){
   con(W+`setblock 4300 ${Y} 2 minecraft:chest`); con(W+`setblock 4320 ${Y} 2 minecraft:chest`); await sleep(800);
   const ids={};
   for(const n of names){ const b=B[n]; const x=n==='NoClose'?4300:4320; try{ const w=await b.openContainer(b.blockAt(new Vec3(x,Y,2))); ids[n]=w.id; }catch(e){ console.log(n,'open fail',e.message); } }
   console.log('round',round,'window ids',JSON.stringify(ids));
   await sleep(500); con(W+`setblock 4300 ${Y} 2 minecraft:air`); con(W+`setblock 4320 ${Y} 2 minecraft:air`); await sleep(1500);
   if(ids.NoClose!=null) B.NoClose._client.write('close_window',{windowId:ids.NoClose});
   await sleep(1500);
  }
  await done(names); process.exit(0);
 }
 if(S==='dig'){ // right-click while holding a break on obsidian vs. stop breaking first
  const names=['DigPlace','DigLegit']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); con(`give ${n} minecraft:dirt 64`); await sleep(300);} await sleep(1000);
  tp('DigPlace',4400,0,0,30); tp('DigLegit',4420,0,0,30); con(W+`setblock 4400 ${Y} 1 minecraft:obsidian`); con(W+`setblock 4420 ${Y} 1 minecraft:obsidian`); await sleep(2000);
  const run=async(n,x,legit)=>{ const b=B[n]; const ob=b.blockAt(new Vec3(x,Y,1)); const ground=b.blockAt(new Vec3(x+1,Y-1,0));
    for(let r=0;r<10;r++){ b.dig(ob,true).catch(()=>{}); await sleep(700);
      if(legit){ b.stopDigging(); await sleep(150); }
      try{ await b.activateBlock(ground); }catch(e){}
      await sleep(400); if(!legit) b.stopDigging(); await sleep(400); } };
  await Promise.all([run('DigPlace',4400,false), run('DigLegit',4420,true)]);
  con(W+`setblock 4400 ${Y} 1 minecraft:air`); con(W+`setblock 4420 ${Y} 1 minecraft:air`);
  await done(names); process.exit(0);
 }
 if(S==='fakelag'){ // two fights; one bot holds its movement packets 400 ms at a time
  const names=['FakeLag','LagLegit','DummyA','DummyB']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  tp('DummyA',4500,1.6,180); tp('FakeLag',4500,0,0); tp('DummyB',4520,1.6,180); tp('LagLegit',4520,0,0); await sleep(1500);
  const L=B.FakeLag; const w=L._client.write.bind(L._client); let hold=false, q=[];
  L._client.write=(name,params)=>{ if(hold&&/^(position|position_look|look|flying)$/.test(name)){ q.push([name,params]); return; } w(name,params); };
  const fight=async(a,v)=>{ const A=B[a]; const t0=Date.now(); A.setControlState('jump',true); while(Date.now()-t0<16000){ const t=A.nearestEntity(e=>e.username===v); if(t){ await A.lookAt(t.position.offset(0,1.5,0),true); A.attack(t); } await sleep(1000);} A.clearControlStates(); };
  const lagger=(async()=>{ const t0=Date.now(); while(Date.now()-t0<16000){ hold=true; await sleep(400); hold=false; const qq=q; q=[]; for(const [n,p] of qq) w(n,p); await sleep(900);} })();
  await Promise.all([fight('FakeLag','DummyA'), fight('LagLegit','DummyB'), lagger]);
  await done(names); process.exit(0);
 }

 if(S==='miss'){ // AirClicker = Poseidon Left Clicker off target (9 CPS at the air). AirHuman clicks the air like the game allows,
  // hits a dummy at 12 CPS (hits have no cooldown), mines, and right-clicks blocks during the cooldown.
  const names=['AirClicker','AirHuman','MissDummy']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} con('give AirHuman minecraft:dirt 64'); await sleep(1200);
  tp('AirClicker',4600,0,0); tp('AirHuman',4620,0,0); tp('MissDummy',4620,2.2,180); await sleep(1500);
  const A=B.AirClicker, H=B.AirHuman; await A.look(0,0,true);
  const air=(async()=>{ const t0=Date.now(); while(Date.now()-t0<15000){ A.swingArm(); await sleep(90+Math.random()*35); } })();
  const human=(async()=>{ const t0=Date.now(); const d=()=>H.nearestEntity(e=>e.username==='MissDummy');
    while(Date.now()-t0<15000){
      // 1) swing at the air, then wait the 10-tick cooldown out
      await H.look(Math.PI/2,0,true); await sleep(100); H.swingArm(); await sleep(560+Math.random()*200);
      // 2) right-click a block during the cooldown (allowed), then wait
      H.swingArm(); await sleep(120); try{ await H.activateBlock(H.blockAt(H.entity.position.offset(1,-1,0))); }catch(e){} await sleep(600);
      // 3) hit the dummy fast (no cooldown on hits)
      const t=d(); if(t){ await H.lookAt(t.position.offset(0,1.5,0),true); for(let i=0;i<10;i++){ H.attack(t); await sleep(80+Math.random()*30);} }
      await sleep(600);
      // 4) mine a block, then swing at the air right after it breaks (dig swing cooldown, allowed)
      const below=H.blockAt(H.entity.position.offset(0,-1,1)); if(below&&below.name!=='air'){ try{ await H.dig(below,true);}catch(e){} H.swingArm(); }
      await sleep(700);
    } })();
  await Promise.all([air,human]); con(W+'fill 4615 -61 -5 4625 -61 5 minecraft:stone replace minecraft:air');
  await done(names); process.exit(0);
 }
 if(S==='stickyaim'){ // Poseidon-style aim assist: sticky, eased, mouse-quantised, closest-by-angle in a 90° view, 4.5 blocks.
  const names=['StickyAim','HandAim2','AimVictim','AimVictim2']; const B={}; for(const n of names){B[n]=await mk(n); prep(n); await sleep(300);} await sleep(1500);
  const angTo=(b,pos)=>{const d=pos.minus(b.entity.position.offset(0,1.62,0)); return {yaw:Math.atan2(-d.x,-d.z), pitch:Math.atan2(d.y,Math.hypot(d.x,d.z))};};
  const wrap=a=>{while(a>Math.PI)a-=2*Math.PI; while(a<-Math.PI)a+=2*Math.PI; return a;};
  const STEP=0.15*0.6*0.6*0.6*8*Math.PI/180*0.9; // one mouse count at ~50% sensitivity
  async function fight(b,vic,assist,secs){ const t0=Date.now(); let n=0, locked=null, lureTicks=0;
    const pos=()=>b.entity.position; 
    while(Date.now()-t0<secs*1000){
      let tgt=null;
      if(assist){ const valid=e=>{ if(!e||e===b.entity||e.type!=='player') return false; const dd=e.position.distanceTo(pos()); if(dd>4.5) return false; const a=angTo(b,e.position.offset(0,1.3,0)); return Math.abs(wrap(a.yaw-b.entity.yaw))<Math.PI/4; };
        if(locked&&valid(b.entities[locked.id])) tgt=locked; else { let best=9; for(const e of Object.values(b.entities)){ if(!valid(e)) continue; const off=Math.abs(wrap(angTo(b,e.position.offset(0,1.3,0)).yaw-b.entity.yaw)); if(off<best){best=off;tgt=e;} } locked=tgt; } }
      else { const e=b.nearestEntity(x=>x.username===vic); if(e&&e.position.distanceTo(pos())<8) tgt=e; }
      if(tgt){ if(tgt.username!==vic) lureTicks++; const a=angTo(b,tgt.position.offset(0,1.3,0)); const dy=wrap(a.yaw-b.entity.yaw), dp=a.pitch-b.entity.pitch;
        const k=assist?(0.18+Math.random()*0.1):(0.15+Math.random()*0.4); let my=dy*k+(Math.random()-0.5)*0.01, mp=dp*k*0.6;
        if(assist){ my=Math.round(my/STEP)*STEP; mp=Math.round(mp/STEP)*STEP; }
        await b.look(b.entity.yaw+my,b.entity.pitch+mp,true); }
      if(++n%3===0){ const e=b.entityAtCursor(3.5); if(e&&e.username===vic) b.attack(e); }
      await sleep(50); }
    console.log(b.username,'ticks aimed at something that was not the real player:',lureTicks); }
  // the victim backs off out of reach every few seconds, the way fights go
  const mover=(v,x)=>{ let t=0; return setInterval(()=>{ t++; const far=(t%60)>=30; tp(v,x,far?6.5:3.0,180); },100); };
  tp('StickyAim',4700,0,0); tp('HandAim2',4720,0,0); await sleep(1500);
  const m1=mover('AimVictim',4700), m2=mover('AimVictim2',4720);
  await Promise.all([fight(B.StickyAim,'AimVictim',true,45), fight(B.HandAim2,'AimVictim2',false,45)]);
  clearInterval(m1); clearInterval(m2); await done(names); process.exit(0);
 }
 if(S==='brand'){ // both say "vanilla"; one also registers Fabric mod channels
  const s=mf.createBot({host:'127.0.0.1',port:25565,username:'BrandSpoof',version:'1.21.11'});
  s._client.on('login',()=>{ setTimeout(()=>{ try{ s._client.write('custom_payload',{channel:'minecraft:register',data:Buffer.from('fabric:registry/sync\u0000fabric-screen-handler-api-v1:open_screen\u0000c:version')}); }catch(e){console.log('reg fail',e.message);} },500); });
  await new Promise(r=>s.once('spawn',r)); const l=await mk('BrandLegit'); prep('BrandSpoof'); prep('BrandLegit');
  await sleep(9000); await done(['BrandSpoof','BrandLegit']); process.exit(0);
 }
})();
