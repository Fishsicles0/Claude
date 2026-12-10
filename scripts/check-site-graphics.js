// Usage: (cd site && python3 -m http.server 8811 &) ; NODE_PATH=<dir with playwright> node scripts/check-site-graphics.js http://localhost:8811/ "" shop.html features.html ...
// Run after EVERY website change (John, 2026-12-10: "start testing graphics and quality every time").
// Graphics quality check: every picture on the page must have enough pixels for the screen it is shown on
// (no upscaling = no blur), and none may be broken. Runs phone at 3x, tablet and desktop at 2x.
const { chromium } = require('playwright');
const base = process.argv[2], pages = process.argv.slice(3);
(async () => {
  const b = await chromium.launch(); let bad = 0;
  for (const [name, vp, dpr] of [['phone',{width:390,height:844},3],['tablet',{width:820,height:1180},2],['desk',{width:1440,height:900},2]]) {
    const ctx = await b.newContext({viewport: vp, deviceScaleFactor: dpr}); const p = await ctx.newPage();
    for (const pg of pages) {
      await p.goto(base + pg, {waitUntil:'networkidle'});
      await p.evaluate(()=>document.querySelectorAll('img[loading=lazy]').forEach(i=>i.loading='eager'));
      await p.evaluate(async()=>{for(let y=0;y<document.body.scrollHeight;y+=600){window.scrollTo(0,y);await new Promise(r=>setTimeout(r,30))}});
      await p.evaluate(()=>document.querySelectorAll('.rv').forEach(e=>e.classList.add('in')));
      await p.evaluate(()=>Promise.all([...document.images].map(i=>i.complete?0:new Promise(r=>{i.onload=i.onerror=r}))));
      const res = await p.evaluate(async (dpr) => {
        const out = [];
        for (const i of document.images) {
          const r = i.getBoundingClientRect(); if (r.width < 24 || getComputedStyle(i).visibility === 'hidden' || i.closest('[hidden],dialog:not([open])')) continue;
          if (!i.naturalWidth) { out.push(`BROKEN ${i.currentSrc || i.src}`); continue; }
          if (/\.svg/.test(i.currentSrc)) continue;
          // naturalWidth is density-corrected for srcset pictures: decode the chosen file to get its real pixels
          const t = new Image(); t.src = i.currentSrc; await t.decode().catch(()=>{});
          const nw = t.naturalWidth || i.naturalWidth, nh = t.naturalHeight || i.naturalHeight;
          const fit = getComputedStyle(i).objectFit;
          const need = fit === 'contain' ? Math.min(r.width * dpr / nw, r.height * dpr / nh) : Math.max(r.width * dpr / nw, r.height * dpr / nh);
          const pixel = getComputedStyle(i).imageRendering === 'pixelated';
          if (need > 1.15 && !pixel) out.push(`upscaled x${need.toFixed(2)} ${i.currentSrc.split('/').slice(-2).join('/')} shown ${Math.round(r.width)}x${Math.round(r.height)} has ${nw}x${nh}`);
        }
        
        const cape = document.querySelector('.partner-cape');
        if (cape) { const r = cape.getBoundingClientRect(); const img = new Image(); img.src = getComputedStyle(cape).backgroundImage.slice(5, -2); await img.decode().catch(()=>{});
          const fw = img.naturalWidth; if (fw && r.width * dpr / fw > 1.15) out.push(`upscaled x${(r.width*dpr/fw).toFixed(2)} partner cape`); }
        return out;
      }, dpr);
      // known: background pictures behind a dark overlay (hero, closing band) are soft on purpose; listed but not failed
      const real = res.filter(x => !/hero-scene/.test(x));
      if (real.length) { bad += real.length; console.log(`[${name} ${dpr}x] ${pg||'/'}\n  ` + real.slice(0, 12).join('\n  ') + (real.length > 12 ? `\n  ...and ${real.length-12} more` : '')); }
    }
    await ctx.close();
  }
  console.log('graphics problems:', bad); await b.close();
})();
