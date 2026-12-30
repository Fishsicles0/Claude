# rch.py HITTER REACH SEC : HITTER keeps REACH blocks from the other one, who walks about
import sys,time,os
h,r,sec=sys.argv[1],sys.argv[2],float(sys.argv[3]); o='OldB' if h=='OldA' else 'OldA'
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{a}={b}' for a,b in k.items())); os.replace(t,f'/tmp/ctl/{n}')
c(f"tp {h} 200 64 0 0 0"); c(f"tp {o} 200 64 4 180 0"); time.sleep(1)
ctl(o,mode='circle'); ctl(h,mode='fight',reach=r,center='200,0,8'); time.sleep(sec)
ctl(h,mode='idle'); ctl(o,mode='idle')
