// stills.mjs <composition> <frame,frame,...> <out dir> : renders a few frames to look at
import {bundle} from '@remotion/bundler';
import {renderStill, selectComposition, openBrowser} from '@remotion/renderer';
import {enableTailwind} from '@remotion/tailwind-v4';
import path from 'path';
const [id, frames, out] = process.argv.slice(2);
const browserExecutable = process.env.CHROME || null;
const serveUrl = await bundle({entryPoint: path.resolve('src/index.ts'), webpackOverride: enableTailwind});
const browser = await openBrowser('chrome', {browserExecutable});
const composition = await selectComposition({serveUrl, id, puppeteerInstance: browser, browserExecutable});
for (const f of frames.split(',').map(Number)) await renderStill({composition, serveUrl, frame: f, output: `${out}/${id}-${String(f).padStart(4, '0')}.png`, puppeteerInstance: browser, browserExecutable});
await browser.close({silent: true}); process.exit(0);
