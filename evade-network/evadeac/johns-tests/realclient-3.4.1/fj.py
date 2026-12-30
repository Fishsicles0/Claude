# fj.py D1,D2.. SEC TPSEC MODE : both fair, line changes, teleports
import time,os,sys
seq=[int(x) for x in sys.argv[1].split(',')]; sec=float(sys.argv[2]); tp=float(sys.argv[3]); m=sys.argv[4]
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{x}={y}' for x,y in k.items())); os.replace(t,f'/tmp/ctl/{n}')
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
c("fill 45 -60 -25 95 -50 25 air"); c("tp OldA 60 -60 0 0 0"); c("tp OldB 82 -60 10 180 0"); time.sleep(3)
for n in('OldA','OldB'): ctl(n,mode=m,cheat='',mult=1)
time.sleep(4)
for d in seq:
    open('/tmp/ctl/delay','w').write(str(d)); t=time.time(); print(d,time.strftime('%H:%M:%S'),flush=True); k=t
    while time.time()-t<sec:
        time.sleep(.2)
        if tp and time.time()-k>tp: k=time.time(); c("tp OldA 60 -60 0"); c("tp OldB 82 -60 10")
open('/tmp/ctl/delay','w').write('20')
for n in('OldA','OldB'): ctl(n,mode='idle')
