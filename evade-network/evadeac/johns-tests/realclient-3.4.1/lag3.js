// lag3.js LISTEN TARGET FILE : one-way delay in ms read from FILE while running; one ordered queue per direction
const net=require('net'),fs=require('fs');const [,,L,T,F]=process.argv;let d=0;setInterval(()=>{try{d=+fs.readFileSync(F,'utf8')||0}catch(e){}},50);
function pipe(src,dst,up){const q=[];let timer=null,last=0;const flush=()=>{timer=null;const n=Date.now();while(q.length&&q[0].t<=n)dst.write(q.shift().d);if(q.length)timer=setTimeout(flush,q[0].t-n)};
src.on('data',c=>{const n=Date.now(),t=Math.max(last,n+(up&&process.argv[5]?20:d));last=t;q.push({t,d:c});if(!timer)timer=setTimeout(flush,t-n)});src.on('close',()=>setTimeout(()=>dst.destroy(),d+50));src.on('error',()=>{})}
net.createServer(c=>{c.setNoDelay(true);const s=net.connect(+T,'127.0.0.1');s.setNoDelay(true);pipe(c,s,1);pipe(s,c);s.on('error',()=>c.destroy());c.on('error',()=>s.destroy())}).listen(+L);
