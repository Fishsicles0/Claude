
const SEC = {"Strict-Transport-Security":"max-age=31536000; includeSubDomains","X-Content-Type-Options":"nosniff","Referrer-Policy":"strict-origin-when-cross-origin","X-Frame-Options":"DENY","Permissions-Policy":"camera=(), microphone=(), geolocation=()"};
const cache = new Map();
function body(p){ if(!cache.has(p)){ const b=atob(FILES[p][1]); const u=new Uint8Array(b.length); for(let i=0;i<b.length;i++)u[i]=b.charCodeAt(i); cache.set(p,u);} return cache.get(p); }
export default { async fetch(req, env = {}){
  const url=new URL(req.url);
  // Always send people to the secure https address (and drop www).
  if((url.protocol==='http:'&&url.hostname!=='localhost')||url.hostname==='www.evadenetwork.com'){url.protocol='https:';url.hostname='evadenetwork.com';return new Response(null,{status:301,headers:{Location:url.toString(),'Strict-Transport-Security':'max-age=31536000; includeSubDomains'}});}
  if(url.pathname.startsWith('/api/store/')) return storeApi(req, env, url);
  if(url.pathname.startsWith('/api/voice/')) return voiceApi(req, env, url);
  let p=url.pathname;
  // the store lives at /store; the old preview address sends people there
  if(p==='/store-preview'||p==='/store-preview/'||p==='/store-preview.html')return Response.redirect('https://evadenetwork.com/store'+url.search+url.hash,301);
  if(p==='/store'||p==='/store/')p='/store-preview.html'; if(p==='/'||p==='/index')p='/index.html';
  if(!FILES[p]&&FILES[p+'.html'])p=p+'.html';
  const found=!!FILES[p]; if(!found)p='/404.html';
  const h=new Headers(SEC);
  // The voice page is the only page allowed to ask for the microphone.
  if(p==='/voice.html')h.set('Permissions-Policy','camera=(), microphone=(self), geolocation=()'); h.set('Content-Type',FILES[p][0]);
  // Versioned assets (?v=hash) never change, so cache them for a year. Everything else revalidates with an ETag.
  const etag='"'+FILES[p][2]+'"'; h.set('ETag',etag);
  h.set('Cache-Control', p.startsWith('/assets/')&&url.searchParams.has('v')?'public, max-age=31536000, immutable':p.startsWith('/assets/')?'public, max-age=3600':'public, max-age=0, must-revalidate');
  if(found&&req.headers.get('If-None-Match')===etag) return new Response(null,{status:304,headers:h});
  return new Response(req.method==='HEAD'?null:body(p),{status:found?200:404,headers:h});
}};
