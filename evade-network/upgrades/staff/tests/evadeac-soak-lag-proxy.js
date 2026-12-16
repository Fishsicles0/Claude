// node lag.js <port> <oneWayMs> <jitterMs>: delays both ways, keeps byte order, adds jitter.
const net=require('net'); const [port,delay,jit]=[+process.argv[2],+process.argv[3],+(process.argv[4]||0)];
function pipe(src,dst){ const q=[]; let timer=null, last=0;
  const flush=()=>{ timer=null; const now=Date.now(); while(q.length&&q[0].t<=now) dst.write(q.shift().d); if(q.length) timer=setTimeout(flush,q[0].t-now); };
  src.on('data',d=>{ const t=Math.max(last, Date.now()+delay+Math.random()*jit); last=t; q.push({t,d}); if(!timer) timer=setTimeout(flush,Math.max(0,q[0].t-Date.now())); });
  src.on('close',()=>setTimeout(()=>dst.destroy(),delay+jit+5)); src.on('error',()=>{}); }
net.createServer(c=>{ const s=net.connect(25565,'127.0.0.1'); pipe(c,s); pipe(s,c); s.on('error',()=>c.destroy()); c.on('error',()=>s.destroy()); }).listen(port,()=>console.log('lag',port,delay,jit));
