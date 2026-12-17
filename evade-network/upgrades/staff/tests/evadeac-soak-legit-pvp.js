// Legit PvP soak: pairs of bots fight like people for N seconds. node soak.js <seconds>
const mf=require('/tmp/rig/node_modules/mineflayer'); const fs=require('fs'); const sleep=ms=>new Promise(r=>setTimeout(r,ms));
const {Vec3}=require('/tmp/rig/node_modules/vec3');
const con=c=>fs.appendFileSync('/tmp/rig/server/console.in',c+'\n'); const Y=-60; const SECS=+(process.argv[2]||180); const HCF=process.argv[3]==='hcf';
const tp=(n,x,z,yaw=0)=>con(`execute in minecraft:guardtest run tp ${n} ${x} ${Y} ${z} ${yaw} 0`);
const R=(a,b)=>a+Math.random()*(b-a);
function mk(n,ver,port){return new Promise(r=>{const b=mf.createBot({host:'127.0.0.1',port,username:n,version:ver});
  b.once('spawn',()=>{ if(ver!=='1.8.9') require('./vanilla-order.js')(b); r(b); }); b.on('kicked',x=>console.log(n,'KICK',JSON.stringify(x).slice(0,120))); b.on('error',e=>console.log(n,'ERR',e.message));
  if(ver!=='1.8.9') b._client.on('entity_velocity',p=>{ if(b.entity&&p.entityId===b.entity.id&&p.velocity) setImmediate(()=>{ b.entity.velocity=new Vec3(p.velocity.x,p.velocity.y,p.velocity.z); }); });
});}
const prep=n=>{con('gamemode survival '+n); con('clear '+n); con('effect clear '+n); con(`effect give ${n} minecraft:resistance infinite 255 true`); con(`effect give ${n} minecraft:regeneration infinite 255 true`); con(`effect give ${n} minecraft:saturation infinite 255 true`); con(`item replace entity ${n} hotbar.0 with minecraft:diamond_sword`);
  if(HCF){ con(`item replace entity ${n} hotbar.1 with minecraft:ender_pearl 16`); con(`item replace entity ${n} hotbar.2 with minecraft:golden_apple 64`); con(`item replace entity ${n} hotbar.3 with minecraft:fishing_rod`); } };
const effects=(n,lvl)=>{ if(lvl.speed) con(`effect give ${n} minecraft:speed infinite ${lvl.speed-1} true`); if(lvl.jump) con(`effect give ${n} minecraft:jump_boost infinite ${lvl.jump-1} true`); };
const wrap=a=>{while(a>Math.PI)a-=2*Math.PI; while(a<-Math.PI)a+=2*Math.PI; return a;};
function fighter(b,foeName,legacy){
  let k=0, strafe='left', strafeUntil=0, nextClick=0, lastAir=-99, tap=0, jumpT=0, flickT=0, aimErr=[0,0];
  let lastPos=null; setImmediate(()=>b.on('physicsTick',()=>{ lastPos=b.entity.position.clone(); }));
  const st={hits:0,air:0,pearl:0,gap:0,block:0,rod:0}; let busy=0, nextAct=R(60,160);
  const act=async()=>{ const r=Math.random(); busy=1; for(const c of ['forward','sprint','back','left','right','jump']) b.setControlState(c,false); /* using an item slows to 20%: mineflayer doesn't, so stop */
    try{ if(r<0.25){ b.setQuickBarSlot(1); await sleep(100); b.activateItem(); st.pearl++; await sleep(150); }
      else if(r<0.5){ b.setQuickBarSlot(2); await sleep(100); b.activateItem(); await sleep(1700); b.deactivateItem(); st.gap++; }
      else if(r<0.8){ b.activateItem(); await sleep(R(200,600)); b.deactivateItem(); st.block++; }
      else { b.setQuickBarSlot(3); await sleep(100); b.activateItem(); await sleep(R(400,900)); b.activateItem(); st.rod++; await sleep(100); } }
    catch(e){} b.setQuickBarSlot(0); busy=0; };
  b.on('physicsTick',()=>{ k++; const foe=b.players[foeName]&&b.players[foeName].entity; if(!foe) return;
    if(busy){ for(const c of ['forward','sprint','back','left','right','jump']) b.setControlState(c,false); return; }
    const me=b.entity.position, d=foe.position.distanceTo(me);
    // aim: smooth tracking with human error, sometimes a fast flick
    if(!legacy){ const tgt=foe.position.offset(aimErr[0],1.0+aimErr[1],0); const dv=tgt.minus(me.offset(0,1.62,0));
      const yaw=Math.atan2(-dv.x,-dv.z), pitch=Math.atan2(dv.y,Math.hypot(dv.x,dv.z));
      const f=(k>flickT&&Math.random()<0.03)? (flickT=k+20, 1.0) : R(0.35,0.75);
      if(Math.random()<0.1) aimErr=[R(-0.25,0.25),R(0,0.7)];
      b.look(b.entity.yaw+wrap(yaw-b.entity.yaw)*f+R(-0.03,0.03), Math.max(-Math.PI/2,Math.min(Math.PI/2,b.entity.pitch+(pitch-b.entity.pitch)*f+R(-0.02,0.02))), true); } /* the game clamps pitch to +-90 */
    // move: chase, strafe, sometimes back off, random jumps
    b.setControlState('forward', d>2.2 && tap<=0); b.setControlState('back', d<1.2);
    b.setControlState('sprint', d>2.2 && tap<=0);
    if(k>strafeUntil){ strafe=Math.random()<0.5?'left':'right'; strafeUntil=k+R(8,30); }
    b.setControlState('left',strafe==='left'&&d<4); b.setControlState('right',strafe==='right'&&d<4);
    if(k>jumpT&&Math.random()<0.05){ b.setControlState('jump',true); jumpT=k+R(10,30); } else b.setControlState('jump',false);
    if(tap>0) tap--;
    // clicks: 7-12 CPS with jitter; only hit what's under the crosshair, air-swing respects the 10-tick miss cooldown
    if(HCF && !legacy && k>nextAct && !busy){ nextAct=k+R(60,160); act(); }
    if(busy) return;
    if(k>=nextClick && k-lastAir>=10){ // vanilla: nothing can be clicked for 10 ticks after an air swing
      nextClick=k+Math.max(1,Math.round(20/R(7,12)));
      const t=legacy?(d<3.0?foe:null):b.entityAtCursor(3.0);
      if(t){ b.attack(t); st.hits++; if(!legacy&&b.getControlState('sprint')&&lastPos){ const p=b.entity.position; b.entity.position=new Vec3(lastPos.x+(p.x-lastPos.x)*0.6,p.y,lastPos.z+(p.z-lastPos.z)*0.6); b.entity.velocity.x*=0.6; b.entity.velocity.z*=0.6; b.setControlState('sprint',false); } /* vanilla sprint-hit slowdown */ if(Math.random()<0.4) tap=Math.round(R(2,6)); }
      else { b.swingArm(); lastAir=k; st.air++; } }
  });
  return st;
}
(async()=>{
 con('difficulty peaceful'); con('time set day');
 const pairs=[ // name A, name B, version, proxy port, arena x
  ['SoakA1','SoakA2','1.21.11',25601,6000], ['SoakB1','SoakB2','1.21.11',25602,6040],
  ['SoakC1','SoakC2','1.21.11',25603,6080], ['SoakD1','SoakD2','1.8.9',25604,6120]];
 const FX={SoakB1:{speed:2},SoakB2:{speed:2},SoakC1:{speed:2,jump:2},SoakC2:{speed:2,jump:2},SoakD1:{speed:2},SoakD2:{speed:2}};
 const B={};
 for(const [a,b,v,p] of pairs) for(const n of [a,b]){ B[n]=await mk(n,v,p); prep(n); if(HCF&&FX[n]) effects(n,FX[n]); await sleep(400); }
 await sleep(1500); const S={};
 const place=()=>{ for(const [a,b,v,p,x] of pairs){ tp(a,x,0,0); tp(b,x,3,180); } };
 place(); await sleep(2500);
 for(const [a,b,v] of pairs){ S[a]=fighter(B[a],b,v==='1.8.9'); S[b]=fighter(B[b],a,v==='1.8.9'); }
 const t0=Date.now(); while(Date.now()-t0<SECS*1000){ await sleep(20000); place(); }
 for(const n in B) B[n].clearControlStates();
 console.log(JSON.stringify(S)); await sleep(500); process.exit(0);
})();
