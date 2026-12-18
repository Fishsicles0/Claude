const {chromium}=require('playwright');const fs=require('fs');
(async()=>{const d=JSON.parse(fs.readFileSync(process.argv[2]));const b=await chromium.launch();
const p=await b.newPage({viewport:{width:128,height:128},deviceScaleFactor:4});
fs.mkdirSync('/tmp/emo/logo',{recursive:true});
for(const [k,svg] of Object.entries(d.icons)){await p.setContent(`<html><head><style>${d.css}html,body{margin:0;background:transparent}</style></head><body>${svg}</body></html>`);
await p.evaluate(async()=>{await document.fonts.load('italic 900 40px M');await document.fonts.ready});
await p.screenshot({path:`/tmp/emo/logo/${k}@4x.png`,omitBackground:true,clip:{x:0,y:0,width:128,height:128}});}
await b.close();})();
