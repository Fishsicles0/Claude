const {chromium}=require('playwright');
(async()=>{const b=await chromium.launch();const p=await b.newPage({viewport:{width:468,height:60},deviceScaleFactor:1});
await p.goto('file://'+process.cwd()+'/banner.html');await p.evaluate(()=>document.fonts.ready);await p.waitForTimeout(300);
const el=await p.$('#b');await el.screenshot({path:'banner-468x60.png'});
const N=+process.argv[2]||0;for(let i=0;i<N;i++){const x=-120+ (i/(N-1))*720; await p.evaluate(x=>document.getElementById('b').style.setProperty('--x',x+'px'),x);await el.screenshot({path:`f${String(i).padStart(3,'0')}.png`});}
const p2=await b.newPage({viewport:{width:468,height:60},deviceScaleFactor:4});await p2.goto('file://'+process.cwd()+'/banner.html');await p2.evaluate(()=>document.fonts.ready);await p2.waitForTimeout(300);await (await p2.$('#b')).screenshot({path:'zoom.png'});
await b.close();})();
