const mineflayer = require('/tmp/rig/bots/node_modules/mineflayer'); const V=require('/tmp/rig/bots/node_modules/vec3');
const fs=require('fs'); const sleep=ms=>new Promise(r=>setTimeout(r,ms)); const con=c=>fs.writeFileSync('/tmp/rig/console',c+'\n',{flag:'a'});
const boosted = process.argv[2]==='boost';
(async()=>{ const n=(boosted?'Wb':'Wc')+(Date.now()%10000);
 const b=mineflayer.createBot({host:'127.0.0.1',port:25565,username:n,version:'1.21.11',auth:'offline'});
 await new Promise(r=>b.once('spawn',r)); await sleep(1500); b.chat('/hcf join'); await sleep(2500); b.chat('/pvp enable'); await sleep(800); con('gamemode survival '+n);
 b.chat('/f create W'+n.slice(1,7)); await sleep(1500);
 if (boosted) { con(`execute in minecraft:the_nether run tp ${n} 0.5 70 140.5`); await sleep(2500); con('koth start Nether 1'); await sleep(78000); }
 const Z = boosted?160:170;
 con(`execute in minecraft:the_nether run tp ${n} 11.5 72 ${Z-1.5}`); await sleep(3000);
 con(`execute in minecraft:the_nether run kill @e[type=item,distance=..30,x=11,y=71,z=${Z}]`);
 con(`execute in minecraft:the_nether run fill 9 70 ${Z-4} 13 70 ${Z+1} glass`); con(`execute in minecraft:the_nether run fill 9 71 ${Z-4} 13 74 ${Z+1} air`);
 con(`execute in minecraft:the_nether run fill 10 70 ${Z} 12 70 ${Z} soul_sand`); con(`execute in minecraft:the_nether run tp ${n} 11.5 71 ${Z-1.5}`); await sleep(1500);
 let tot=[];
 for (let round=0; round<4; round++){
  con(`execute in minecraft:the_nether run fill 10 71 ${Z} 12 71 ${Z} nether_wart[age=3]`); await sleep(800);
  for (const x of [10,11,12]) { const bl=b.blockAt(new V(x,71,Z)); if (bl&&bl.name==='nether_wart') { try{await b.dig(bl,true);}catch(e){} } await sleep(300); }
 }
 await sleep(1500);
 let wart=0, stacks=[]; for (const e of Object.values(b.entities)) { if (e.name!=='item') continue; const it=e.getDroppedItem&&e.getDroppedItem(); if (it&&it.name==='nether_wart'&&e.position.distanceTo(b.entity.position)<6){wart+=it.count; stacks.push(it.count);} }
 console.log(boosted?'boosted':'control', '12 plants ->', wart, 'stacks', stacks.join(',')); process.exit(0);})();
