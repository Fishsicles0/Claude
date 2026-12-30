// Offline tests for GET /api/skin/<name> in worker/index.js (the website's 3D wardrobe). Plain Node 22+:
//   node worker/test/skin.test.mjs
import { readFileSync, writeFileSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, dirname } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import assert from "node:assert/strict";

const here = dirname(fileURLToPath(import.meta.url));
const tmp = mkdtempSync(join(tmpdir(), "evade-skin-"));
writeFileSync(join(tmp, "index.mjs"), readFileSync(join(here, "..", "index.js"), "utf8")
  .replace('import { DurableObject } from "cloudflare:workers";', "class DurableObject {}").replace('from "./cosmetics.js"', 'from "./cosmetics.mjs"'));
writeFileSync(join(tmp, "cosmetics.mjs"), readFileSync(join(here, "..", "cosmetics.js"), "utf8"));
globalThis.WebSocketRequestResponsePair = class {};
console.error = () => {};
const worker = (await import(pathToFileURL(join(tmp, "index.mjs")).href)).default;

const png = (w, h, size = 200) => { const b = Buffer.alloc(size); b.writeUInt32BE(0x89504e47, 0); b.writeUInt32BE(0x0d0a1a0a, 4); b.writeUInt32BE(w, 16); b.writeUInt32BE(h, 20); return b; };
const TEX = "a".repeat(64);
let calls = [], web = {}, allow = true, limitKeys = [];
globalThis.fetch = async (u, init) => { calls.push([String(u), init]); for (const [k, f] of Object.entries(web)) if (String(u).startsWith(k)) return f(String(u)); throw new Error("offline"); };
const store = new Map();
globalThis.caches = { default: { match: async (k) => store.has(k.url) ? store.get(k.url).clone() : undefined, put: async (k, r) => { store.set(k.url, r); } } };
const env = { ICONS: { idFromName: () => "g", get: () => ({}) }, AUTH_RL: { limit: async ({ key }) => { limitKeys.push(key); return { success: allow }; } } };
const get = (p, init = {}) => worker.fetch(new Request("https://evadeclient.com" + p, { headers: { "cf-connecting-ip": "203.0.113.9" }, ...init }), env, { waitUntil() {} });
const found = (tex = "http://textures.minecraft.net/texture/" + TEX) => () => Response.json({ code: "player.found", data: { player: { skin_texture: tex } } });
const reset = (w) => { calls = []; web = w; store.clear(); limitKeys = []; allow = true; };
let n = 0; const test = async (name, f) => { await f(); n++; console.log("ok", name); };

await test("a player's skin, from Mojang's texture server over https, cached by lower-case name", async () => {
  reset({ "https://playerdb.co/": found(), "https://textures.minecraft.net/": () => new Response(png(64, 64)) });
  const r = await get("/api/skin/Steve_01");
  assert.equal(r.status, 200); assert.equal(r.headers.get("content-type"), "image/png"); assert.match(r.headers.get("cache-control"), /3600/); assert.equal(r.headers.get("x-content-type-options"), "nosniff");
  assert.deepEqual(calls.map((c) => c[0]), ["https://playerdb.co/api/player/minecraft/Steve_01", "https://textures.minecraft.net/texture/" + TEX]);
  assert.equal(limitKeys[0], "skin:203.0.113.9", "its own allowance, not the sign-in one");
  assert.ok(!JSON.stringify(calls).includes("203.0.113.9"), "the visitor's address isn't passed on");
  calls = []; assert.equal((await get("/api/skin/steve_01")).status, 200); assert.equal(calls.length, 0);
});
await test("an unknown name is a 404 and isn't sent to the mirrors", async () => {
  reset({ "https://playerdb.co/": () => Response.json({ code: "minecraft.invalid_username" }, { status: 400 }) });
  assert.equal((await get("/api/skin/nobody_here")).status, 404); assert.equal(calls.length, 1);
});
await test("things that aren't names never leave the worker", async () => {
  reset({});
  for (const p of ["", "a b", "..%2Fx", "way_too_long_for_a_name", "%E0%A4%A", "<x>"]) assert.equal((await get("/api/skin/" + p)).status, 400, p);
  assert.equal((await get("/api/skin/Steve", { method: "POST", body: "{}" })).status, 405); assert.equal(calls.length, 0);
});
await test("a texture address on any other server is never fetched", async () => {
  reset({ "https://playerdb.co/": found("https://evil.example/texture/" + TEX), "https://mc-heads.net/": () => new Response(png(64, 64)) });
  assert.equal((await get("/api/skin/Steve")).status, 200); assert.ok(!calls.some((c) => c[0].includes("evil")));
});
await test("lookup down: a mirror answers, kept for five minutes", async () => {
  reset({ "https://minotar.net/": () => new Response(png(64, 32)) });
  const r = await get("/api/skin/Steve"); assert.equal(r.status, 200); assert.match(r.headers.get("cache-control"), /max-age=300$/);
});
await test("only a real skin picture is passed on", async () => {
  for (const bad of [png(128, 128), png(64, 64, 70000), Buffer.from("<html>".repeat(20))]) {
    reset({ "https://playerdb.co/": found(), "https://textures.minecraft.net/": () => new Response(bad) });
    assert.equal((await get("/api/skin/Steve")).status, 502);
  }
});
await test("over the limit: 429, nothing fetched", async () => { reset({}); allow = false; assert.equal((await get("/api/skin/Steve")).status, 429); assert.equal(calls.length, 0); });
console.log(`${n} passed`);
