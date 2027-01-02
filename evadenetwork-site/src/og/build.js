// Preview pictures (1200x630) for links on Discord, X and search. NODE_PATH=$(npm root -g) node src/og/build.js [names]. PHOTOS=<folder> uses pictures that are not online yet.
const {chromium}=require('playwright'),fs=require('fs'),path=require('path');const root=path.join(__dirname,'../../site');
const font=n=>'data:font/woff2;base64,'+fs.readFileSync(root+'/assets/'+n).toString('base64');
const mark=fs.readFileSync(root+'/index.html','utf8').match(/<svg class="emark".*?<\/svg>/s)[0];
const P={'home-2':['Old-school HCF.','No pay-to-win.','Factions, KitPvP and 1.8 duels. Free to join on Java.','hcf-spawn-5-aerial','60% 60%'],
 hcf:['HCF','guide.','Your first hour, raids, events and all 16 enchants.','events-1-citadel','50% 50%'],
 kitpvp:['KitPvP','and duels.','Free kits, 10 new arenas and 1.8 combat.','kitpvp-5-agora-arena','50% 45%'],
 'leaderboards-2':['Leader','boards.','The best players and teams on HCF, KitPvP and duels.','kitpvp-5-agora-arena','50% 45%'],
 join:['Join','Evade.','Free on Minecraft Java 1.8 and newer.','hub-2-island','50% 40%'],
 'what-is-hcf-2':['What is','HCF?','Hardcore Factions, explained for new players.','hcf-spawn-5-aerial','60% 60%'],
 events:['Event','times.','KOTH, Citadel, Golden Hour and cups, in your time zone.','events-1-citadel','50% 50%'],
 'store-2':['Evade','store.','Spend the gift card code you won in HCF.','hcf-spawn-6-plaza','50% 50%'],
 updates:['Patch','log.','What changed in HCF, KitPvP and the Hub.','hub-2-island','50% 40%']};
(async()=>{const b=await chromium.launch();for(const [k,[a,r,t,img,pos]] of Object.entries(P)){if(process.argv[2]&&!process.argv.slice(2).includes(k))continue;
 const pic='data:image/webp;base64,'+(process.env.PHOTOS?fs.readFileSync(`${process.env.PHOTOS}/${img}-1920.webp`):Buffer.from(await (await fetch(`https://evadenetwork.com/media/photos/${img}-1920.webp`)).arrayBuffer())).toString('base64');
 const p=await b.newPage({viewport:{width:1200,height:630}});
 await p.setContent(`<style>@font-face{font-family:M;src:url(${font('font-montserrat-italic.woff2')});font-style:italic;font-weight:100 900}@font-face{font-family:M;src:url(${font('font-montserrat.woff2')});font-weight:100 900}
 *{margin:0;box-sizing:border-box}body{width:1200px;height:630px;position:relative;overflow:hidden;background:#0b0708;color:#f5eff0;font-family:M}
 .p{position:absolute;inset:0;background:url(${pic}) ${pos}/cover}.s{position:absolute;inset:0;background:linear-gradient(90deg,rgba(11,7,8,.94) 0,rgba(11,7,8,.86) 44%,rgba(11,7,8,.1) 80%),linear-gradient(0deg,rgba(11,7,8,.6),transparent 45%)}
 .c{position:absolute;left:72px;top:0;bottom:0;display:flex;flex-direction:column;justify-content:center}.emark{width:104px;height:84px;margin:0 0 22px -4px}
 h1{font:italic 900 ${k==='home-2'?82:112}px/1 M;letter-spacing:-.045em;text-transform:uppercase}h1 span{display:block;padding:0 .1em .06em 0;margin-left:0}h1 .r{background:linear-gradient(180deg,#f02a3c,#c5182a);-webkit-background-clip:text;color:transparent}
 p{font:600 29px/1.35 M;max-width:600px;text-wrap:balance;margin-top:20px}.ip{align-self:flex-start;margin-top:30px;padding:15px 34px;font:800 27px M;background:linear-gradient(180deg,#e11d2e,#a90f1f);clip-path:polygon(14px 0,100% 0,calc(100% - 14px) 100%,0 100%)}</style>
 <div class="p"></div><div class="s"></div><div class="c">${mark}<h1><span>${a}</span><span class="r">${r}</span></h1><p>${t}</p><div class="ip">play.evadenetwork.com</div></div>`);
 await p.evaluate(()=>document.fonts.ready);await p.waitForTimeout(300);await p.screenshot({path:`${root}/assets/og-${k}.jpg`,type:'jpeg',quality:86});await p.close()}await b.close()})();
