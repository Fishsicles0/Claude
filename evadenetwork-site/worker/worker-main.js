// Security headers on every page. The CSP only allows this site's own files, plus Minecraft heads (store name box),
// the voice WebSocket and Cloudflare Web Analytics (Cloudflare adds its beacon script to every page). Inline style attributes are allowed (the intro letters use style="--i:n").
const CSP = "default-src 'self'; script-src 'self' https://static.cloudflareinsights.com; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https://mc-heads.net; font-src 'self'; connect-src 'self' wss://evadenetwork.com https://cloudflareinsights.com; media-src 'self' blob:; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'; upgrade-insecure-requests";
const SEC = {"Strict-Transport-Security":"max-age=31536000; includeSubDomains","X-Content-Type-Options":"nosniff","Referrer-Policy":"strict-origin-when-cross-origin","X-Frame-Options":"DENY","Permissions-Policy":"camera=(), microphone=(), geolocation=()","Cross-Origin-Opener-Policy":"same-origin","Content-Security-Policy":CSP};
const cache = new Map();
function body(p){ if(!cache.has(p)){ const b=atob(FILES[p][1]); const u=new Uint8Array(b.length); for(let i=0;i<b.length;i++)u[i]=b.charCodeAt(i); cache.set(p,u);} return cache.get(p); }
// Old or duplicate addresses -> the one real address (so Google only sees one copy of each page).
const MOVED = {'/store-preview':'/store','/store-preview/':'/store','/store-preview.html':'/store','/store.html':'/store','/index':'/','/index.html':'/'};

// Big photos and video live in the R2 bucket "evade-network-media" (bound as MEDIA), not in this script.
// File names never change once uploaded (a new photo gets a new name), so they are cached for a year.
async function media(req, env, url){
  if(!env.MEDIA) return new Response('Not found', {status:404});
  const key = decodeURIComponent(url.pathname.slice('/media/'.length));
  if(!key || key.includes('..') || key.startsWith('_')) return new Response('Not found', {status:404});
  const range = req.headers.get('Range');
  const obj = await env.MEDIA.get(key, range ? {range:req.headers, onlyIf:req.headers} : {onlyIf:req.headers});
  if(!obj) return new Response('Not found', {status:404, headers:SEC});
  const h = new Headers(SEC); obj.writeHttpMetadata(h);
  h.set('ETag', obj.httpEtag); h.set('Cache-Control','public, max-age=31536000, immutable'); h.set('Accept-Ranges','bytes');
  h.set('Cross-Origin-Resource-Policy','same-origin');
  if(!('body' in obj)) return new Response(null, {status:304, headers:h});
  if(range && obj.range){ const r = obj.range, start = r.offset ?? (obj.size - r.suffix), len = r.length ?? (obj.size - start);
    h.set('Content-Range', `bytes ${start}-${start+len-1}/${obj.size}`); h.set('Content-Length', String(len));
    return new Response(req.method==='HEAD'?null:obj.body, {status:206, headers:h}); }
  h.set('Content-Length', String(obj.size));
  return new Response(req.method==='HEAD'?null:obj.body, {status:200, headers:h});
}

// Live server status, fetched by the Worker (cached 60 s at the edge) so visitors' browsers never call a third party.
async function status(req, ctx){
  const c = caches.default, key = new Request('https://evadenetwork.com/api/status');
  let r = await c.match(key);
  if(!r){
    // Two sources: one failed lookup must not tell visitors that the server is offline.
    let out = {online:false};
    const ask = async (u, pick) => { try{ const d = await (await fetch(u, {headers:{'User-Agent':'evadenetwork.com status'}, signal:AbortSignal.timeout(4000)})).json(); if(d && d.online) out = {online:true, players:{online:d.players?d.players.online|0:0, max:d.players?d.players.max|0:0}, version:pick(d)||null}; }catch(e){} };
    await ask('https://api.mcsrvstat.us/3/play.evadenetwork.com', d=>d.version);
    if(!out.online) await ask('https://api.mcstatus.io/v2/status/java/play.evadenetwork.com', d=>d.version&&d.version.name_clean);
    r = new Response(JSON.stringify(out), {headers:{'Content-Type':'application/json','Cache-Control':'public, max-age='+(out.online?60:15)}});
    ctx && ctx.waitUntil ? ctx.waitUntil(c.put(key, r.clone())) : await c.put(key, r.clone());
  }
  const h = new Headers(r.headers); h.set('Cache-Control','public, max-age=30'); return new Response(r.body, {headers:h});
}

export default { async fetch(req, env = {}, ctx){
  const url=new URL(req.url);
  // Always send people to the secure https address (and drop www).
  if((url.protocol==='http:'&&url.hostname!=='localhost')||url.hostname==='www.evadenetwork.com'){url.protocol='https:';url.hostname='evadenetwork.com';return new Response(null,{status:301,headers:{Location:url.toString(),'Strict-Transport-Security':'max-age=31536000; includeSubDomains'}});}
  if(url.pathname.startsWith('/api/store/')) return storeApi(req, env, url);
  if(url.pathname.startsWith('/api/voice/')) return voiceApi(req, env, url);
  if(url.pathname==='/api/status') return status(req, ctx);
  if(url.pathname==='/api/stats/server') return statsPost(req, env);
  if(url.pathname.startsWith('/media/')) return media(req, env, url);
  let p=url.pathname;
  // Pages and files are read-only: anything but GET/HEAD gets 405.
  if(req.method!=='GET'&&req.method!=='HEAD') return new Response('Method not allowed',{status:405,headers:{...SEC,Allow:'GET, HEAD'}});
  const sp=await statsRoute(req, env, url, ctx); if(sp) return sp;
  if(p.startsWith('/_')) p='/nope';
  if(MOVED[p]) return new Response(null,{status:301,headers:{Location:MOVED[p]+url.search,...SEC}});
  if(p.endsWith('.html')&&p!=='/404.html'&&FILES[p]) return new Response(null,{status:301,headers:{Location:p.slice(0,-5)+url.search,...SEC}});
  if(p==='/404.html') p='/nope';
  if(p.length>1&&p.endsWith('/')&&FILES[p.slice(0,-1)+'.html']) return new Response(null,{status:301,headers:{Location:p.slice(0,-1)+url.search}});
  if(p==='/store')p='/store-preview.html'; if(p==='/')p='/index.html';
  if(!FILES[p]&&FILES[p+'.html'])p=p+'.html';
  const found=!!FILES[p]; if(!found)p='/404.html';
  const h=new Headers(SEC);
  // The voice page is the only page allowed to ask for the microphone.
  if(p==='/voice.html')h.set('Permissions-Policy','camera=(), microphone=(self), geolocation=()'); h.set('Content-Type',FILES[p][0]);
  // Versioned assets (?v=hash) never change, so cache them for a year. Everything else revalidates with an ETag.
  // Links to the leaderboards (data-stats) and their sitemap line appear only while the server sends numbers.
  const isHtml=p.endsWith('.html'), live=(isHtml||p==='/sitemap.xml')&&statsLive(await loadStats(env));
  const etag='"'+FILES[p][2]+(live?'-s':'')+'"'; h.set('ETag',etag);
  h.set('Cache-Control', (p.startsWith('/assets/')&&url.searchParams.has('v'))||p.endsWith('.woff2')||p.startsWith('/assets/b-')?'public, max-age=31536000, immutable':p.startsWith('/assets/')?'public, max-age=86400, stale-while-revalidate=604800':'public, max-age=0, must-revalidate');
  // Cloudflare turns ETags into weak ones (W/"...") when it compresses, so compare without the W/.
  const inm=(req.headers.get('If-None-Match')||'').split(',').map(t=>t.trim().replace(/^W\//,''));
  if(found&&inm.includes(etag)) return new Response(null,{status:304,headers:h});
  let out=body(p);
  if(isHtml) out=statsLinks(new TextDecoder().decode(out),live);
  else if(live) out=new TextDecoder().decode(out).replace('</urlset>','<url><loc>https://evadenetwork.com/leaderboards</loc></url>\n</urlset>');
  return new Response(req.method==='HEAD'?null:out,{status:found?200:404,headers:h});
}};
