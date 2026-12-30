/* Noise gate for the voice page. Its own file because the site's security rules block inline scripts. */
class G extends AudioWorkletProcessor{constructor(){super();this.open=1;this.thr=0;this.on=1;this.hold=0;this.g=0;this.n=0;this.lv=0;
 this.port.onmessage=e=>{const d=e.data;if('thr'in d)this.thr=d.thr;if('on'in d)this.on=d.on}}
 process(i,o){const a=i[0]&&i[0][0],b=o[0]&&o[0][0];if(!a||!b)return true;let s=0;for(let k=0;k<a.length;k++)s+=a[k]*a[k];const r=Math.sqrt(s/a.length);
  this.lv=Math.max(r,this.lv*.92);const loud=this.thr<=0||r>this.thr;if(loud)this.hold=sampleRate*.35;else this.hold-=a.length;
  const want=(this.on&&this.hold>0)?1:0;for(let k=0;k<a.length;k++){this.g+=(want-this.g)*.0025;b[k]=a[k]*this.g}
  for(let c=1;c<o[0].length;c++)o[0][c].set(b);
  if((this.n+=a.length)>=sampleRate/20){this.n=0;this.port.postMessage({lv:this.lv,open:want})}return true}}
registerProcessor('ev-gate',G)
