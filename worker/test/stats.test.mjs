// Offline tests for the anonymous counts in worker/index.js: downloads under /downloads/, Evade Launcher starts and
// players per day (EvadeIcons stats table), and GET /api/stats. Plain Node 22+ (node:sqlite stands in for the DO):
//   node worker/test/stats.test.mjs
import { DatabaseSync } from "node:sqlite";
import { readFileSync, writeFileSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, dirname } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import assert from "node:assert/strict";

const here = dirname(fileURLToPath(import.meta.url));
const src = readFileSync(join(here, "..", "index.js"), "utf8")
  .replace('import { DurableObject } from "cloudflare:workers";',
    "class DurableObject { constructor(ctx, env) { this.ctx = ctx; this.env = env; } }");
const tmp = mkdtempSync(join(tmpdir(), "evade-stats-"));
writeFileSync(join(tmp, "index.mjs"), src.replace('from "./cosmetics.js"', 'from "./cosmetics.mjs"'));
writeFileSync(join(tmp, "cosmetics.mjs"), readFileSync(join(here, "..", "cosmetics.js"), "utf8"));
globalThis.WebSocketRequestResponsePair = class {};
const worker = await import(pathToFileURL(join(tmp, "index.mjs")).href);
const { EvadeIcons } = worker;

let now = Date.parse("2026-12-21T10:00:00Z");
Date.now = () => now;

function fakeSql() {
  const db = new DatabaseSync(":memory:");
  return {
    exec(q, ...binds) {
      const parts = q.split(";").map((s) => s.trim()).filter(Boolean);
      let rows = [];
      if (parts.length > 1) db.exec(q);
      else {
        const st = db.prepare(q);
        if (/^\s*(select|with)\b/i.test(q) || /\breturning\b/i.test(q)) rows = st.all(...binds).map((r) => ({ ...r }));
        else st.run(...binds);
      }
      return { toArray: () => rows, one: () => rows[0] };
    },
  };
}

const icons = new EvadeIcons({ storage: { sql: fakeSql() } }, {});
const files = new Set(["Evade-Installer.exe", "EvadeInstaller.jar", "Evade Shaders v2.1.zip"]);
const served = [];
const env = {
  ICONS: { idFromName: () => "g", get: () => icons },
  ASSETS: { fetch: async (req) => {
    const name = decodeURIComponent(new URL(req.url).pathname.replace(/^\/downloads\//, ""));
    served.push(name);
    if (!files.has(name)) return new Response("nope", { status: 404 });
    const r = req.headers.get("range");
    return new Response("bytes", { status: r ? 206 : 200 });
  } },
};
const waits = [];
const ctx = { waitUntil: (p) => waits.push(p) };
const BROWSER = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";
const get = async (path, ua, extra = {}) => {
  if (ua === BROWSER) extra = { "sec-fetch-site": "same-origin", ...extra }; // what real browsers send
  const r = await worker.default.fetch(new Request("https://evadeclient.com" + path, { headers: { "user-agent": ua, ...extra } }), env, ctx);
  await Promise.all(waits.splice(0));
  return r;
};
const call = async (path, init) => (await worker.default.fetch(new Request("https://evadeclient.com" + path, init), env, ctx)).json();

let pass = 0;
const t = async (name, fn) => { await fn(); pass++; console.log("ok -", name); };

await t("a browser download counts as a site download and the file is still served", async () => {
  const r = await get("/downloads/Evade-Installer.exe?v=9eae4527a4", BROWSER);
  assert.equal(r.status, 200);
  assert.equal(await r.text(), "bytes");
  const s = await call("/api/stats");
  assert.equal(s.days[0].date, "2026-12-21");
  assert.equal(s.days[0].siteDownloads, 1);
  assert.equal(s.days[0].downloads, 1);
  assert.deepEqual(s.days[0].files["Evade-Installer.exe"], { site: 1, launcher: 0, other: 0 });
});

await t("a scanner with a browser's name but no Sec-Fetch-Site counts as other", async () => {
  const before = (await call("/api/stats")).days[0].siteDownloads;
  await get("/downloads/Evade%20Shaders%20v2.1.zip", BROWSER.replace("131.0", "129.0"));
  await get("/downloads/Evade%20Shaders%20v2.1.zip", BROWSER.replace("131.0", "130.0"));
  const d = (await call("/api/stats")).days[0];
  assert.equal(d.siteDownloads, before);
  assert.equal(d.files["Evade Shaders v2.1.zip"].other, 2);
});

await t("launcher, script, bot and headless fetches are told apart; only site + launcher are in downloads", async () => {
  await get("/downloads/EvadeInstaller.jar", "Java-http-client/21.0.5");
  await get("/downloads/EvadeInstaller.jar", "curl/8.5.0");
  await get("/downloads/EvadeInstaller.jar", "python-requests/2.31");
  await get("/downloads/EvadeInstaller.jar", "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)");
  await get("/downloads/EvadeInstaller.jar", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 HeadlessChrome/131.0 Safari/537.36");
  await get("/downloads/EvadeInstaller.jar", "");
  const d = (await call("/api/stats")).days[0];
  assert.deepEqual(d.files["EvadeInstaller.jar"], { site: 0, launcher: 1, other: 5 });
  assert.equal(d.downloads, 2);
  assert.equal(d.siteDownloads, 1);
});

await t("missing files, HEAD and resumed (mid-file) ranges don't count; a ranged read from byte 0 does", async () => {
  assert.equal((await get("/downloads/nope.exe", BROWSER)).status, 404);
  await worker.default.fetch(new Request("https://evadeclient.com/downloads/Evade-Installer.exe", { method: "HEAD", headers: { "user-agent": BROWSER } }), env, ctx);
  await get("/downloads/Evade-Installer.exe", BROWSER, { range: "bytes=5000-" });
  await get("/downloads/Evade%20Shaders%20v2.1.zip", BROWSER, { range: "bytes=0-" });
  const d = (await call("/api/stats")).days[0];
  assert.equal(d.files["nope.exe"], undefined);
  assert.equal(d.files["Evade-Installer.exe"].site, 1);
  assert.equal(d.files["Evade Shaders v2.1.zip"].site, 1);
});

await t("launcher starts count per day and need a version", async () => {
  assert.equal((await call("/api/stats/launch", { method: "POST", body: JSON.stringify({ v: "2.16.2" }) })).ok, true);
  assert.equal((await call("/api/stats/launch", { method: "POST", body: JSON.stringify({ v: "2.16.2" }) })).ok, true);
  assert.equal((await call("/api/stats/launch", { method: "POST", body: JSON.stringify({ v: "<script>" }) })).error, "bad request");
  assert.equal((await call("/api/stats")).days[0].launcherStarts, 2);
});

await t("a player counts once per UTC day, however often they check in", async () => {
  const a = "a".repeat(32), b = "b".repeat(32);
  icons.seen(a); now += 4 * 60000; icons.seen(a); icons.seen(b); now += 60000; icons.seen(a);
  let s = await call("/api/stats");
  assert.equal(s.days[0].players, 2);
  assert.equal(s.playingNow, 2);
  assert.equal(s.playersLast7Days, 2);
  now = Date.parse("2026-12-22T00:05:00Z"); // next UTC day
  icons.seen(a);
  s = await call("/api/stats?days=2");
  assert.equal(s.days.length, 2);
  assert.equal(s.days[0].date, "2026-12-22");
  assert.equal(s.days[0].players, 1);
  assert.equal(s.days[1].players, 2);
  assert.equal(s.playingNow, 1);
  assert.equal(s.allTime.since, "2026-12-21");
  assert.equal(s.allTime.siteDownloads, 2);
  assert.equal(s.allTime.launcherStarts, 2);
});

await t("stats hold totals only: no uuid, IP or user agent anywhere in the table", async () => {
  const rows = icons.sql.exec("SELECT day, k, n FROM stats").toArray();
  for (const r of rows) assert.match(r.k, /^(launch|players|dl:[^:]+:(site|launcher|other))$/, r.k);
  assert.ok(!JSON.stringify(rows).includes("a".repeat(32)));
});

await t("other site paths are untouched by the counter", async () => {
  served.length = 0;
  const r = await worker.default.fetch(new Request("https://evadeclient.com/api/nope"), env, ctx);
  assert.equal(r.status, 404);
  assert.equal(served.length, 0);
});

console.log(`\n${pass} passed`);
