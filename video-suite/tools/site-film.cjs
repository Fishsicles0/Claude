// site-film.cjs <site folder> <out.mp4> [probe]: films the real website on a phone-sized screen, one exact 60 fps frame at a time.
const {chromium} = require('playwright'); const http = require('http'), fs = require('fs'), path = require('path'), {spawn} = require('child_process');
const [root, out, probe] = process.argv.slice(2);
const types = {'.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.webp': 'image/webp', '.png': 'image/png', '.json': 'application/json', '.woff2': 'font/woff2', '.mp4': 'video/mp4', '.jpg': 'image/jpeg'};
const srv = http.createServer((q, r) => { let p = path.join(root, decodeURIComponent(q.url.split('?')[0])); if (p.endsWith('/')) p += 'index.html'; if (!fs.existsSync(p) && fs.existsSync(p + '.html')) p += '.html';
  fs.readFile(p, (e, b) => { if (e) { r.writeHead(404); return r.end(); } r.writeHead(200, {'content-type': types[path.extname(p)] || 'application/octet-stream'}); r.end(b); }); }).listen(0);
(async () => {
  const b = await chromium.launch({args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader']});
  const p = await b.newPage({viewport: {width: 432, height: 768}, deviceScaleFactor: 2.5, isMobile: true, hasTouch: true, userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36'});
  await p.addInitScript(() => {            // the page's clock only moves when a frame is filmed
    let now = performance.now(), on = false; const real = {raf: window.requestAnimationFrame.bind(window), pn: performance.now.bind(performance), dn: Date.now};
    const cbs = new Map(); let id = 1e6; const base = Date.now();
    performance.now = () => on ? now : real.pn(); Date.now = () => on ? base + now : real.dn();
    window.requestAnimationFrame = f => { if (!on) return real.raf(f); cbs.set(++id, f); return id; }; const caf = window.cancelAnimationFrame.bind(window); window.cancelAnimationFrame = i => { cbs.delete(i); caf(i); };
    window.__film = () => { now = real.pn(); on = true; };
    window.__step = ms => { now += ms; const run = [...cbs.values()]; cbs.clear(); run.forEach(f => f(now)); document.getAnimations().forEach(a => { if (a.playState !== 'finished') { a.pause(); a.currentTime = (a.currentTime || 0) + ms; try { const t = a.effect.getComputedTiming(); if (a.currentTime >= t.endTime) a.finish(); } catch {} } }); };
  });
  await p.goto(`http://localhost:${srv.address().port}/`, {waitUntil: 'load'}); await p.waitForTimeout(2500);
  const Y = s => p.evaluate(s => { const e = document.querySelector(s); return e ? e.getBoundingClientRect().top + scrollY : null; }, s);
  await p.evaluate(async () => { document.documentElement.style.scrollBehavior = 'auto'; for (let y = 0; y < document.body.scrollHeight; y += 500) { scrollTo(0, y); await new Promise(r => setTimeout(r, 120)); } });
  const stage = await Y('#wdStage'), grid = await Y('#wdGrid'), sim = await Y('#simStage');
  await p.evaluate(y => scrollTo(0, y), stage - 90); await p.waitForTimeout(6000);
  if (probe) { console.log({stage, grid, sim}); console.log(await p.evaluate(() => [document.querySelector('#wdTabs').innerText.replace(/\n/g, ' | '), document.querySelector('#wdGrid').innerText.replace(/\n/g, ' | ').slice(0, 600), document.querySelector('#simBody').innerText.replace(/\n/g, ' | ').slice(0, 400)].join('\n')));
    for (const [n, y] of [['top', 0], ['sim', sim - 90], ['stage', stage - 90], ['grid', grid - 400]]) { await p.evaluate(y => scrollTo(0, y), y); await p.waitForTimeout(900); await p.screenshot({path: `${out}-${n}.png`}); } await b.close(); process.exit(0); }
  const ff = spawn('ffmpeg', ['-loglevel', 'error', '-y', '-f', 'image2pipe', '-framerate', '60', '-c:v', 'mjpeg', '-i', '-', '-c:v', 'libx264', '-preset', 'fast', '-crf', '12', '-g', '30', '-pix_fmt', 'yuv420p', '-vf', 'scale=out_color_matrix=bt709:out_range=tv', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', out], {stdio: ['pipe', 'inherit', 'inherit']});
  const plan = JSON.parse(fs.readFileSync(path.join(__dirname, 'site-plan.json')));   // [{frames, to?: selector, off?: px, tap?: selector}]
  const cdp = await p.context().newCDPSession(p);
  await p.evaluate(() => scrollTo(0, 0)); await p.waitForTimeout(500); await p.evaluate(() => __film());
  let y = 0, n = 0; const marks = [];
  for (const s of plan) {
    const y0 = y, y1 = s.to ? Math.max(0, (await Y(s.to)) + (s.off || 0)) : y;
    if (s.tap) { marks.push({frame: n, tap: s.tap}); await p.evaluate(q => { const [sel, i] = q.split('@'); document.querySelectorAll(sel)[+(i || 0)].click(); }, s.tap); }
    for (let i = 1; i <= s.frames; i++, n++) {
      const k = i / s.frames, e = s.to ? (k < .5 ? 4 * k ** 3 : 1 - (-2 * k + 2) ** 3 / 2) : 0; y = y0 + (y1 - y0) * e;
      await p.evaluate(y => { scrollTo(0, y); __step(1000 / 60); }, y);
      const {data} = await cdp.send('Page.captureScreenshot', {format: 'jpeg', quality: 96}); if (!ff.stdin.write(Buffer.from(data, 'base64'))) await new Promise(r => ff.stdin.once('drain', r));
    }
  }
  ff.stdin.end(); await new Promise(r => ff.on('close', r)); fs.writeFileSync(out + '.json', JSON.stringify({frames: n, marks})); console.log(n, 'frames', JSON.stringify(marks)); await b.close(); process.exit(0);
})();
