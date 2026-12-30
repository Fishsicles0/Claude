# both2.py CHEATA CHEATB SEC TPSEC : both walk (A on the changing line, B direct), teleported every TPSEC
import time,os,sys
a,b,sec,tp=sys.argv[1],sys.argv[2],float(sys.argv[3]),float(sys.argv[4]); a='' if a=='-' else a; b='' if b=='-' else b
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{x}={y}' for x,y in k.items())); os.replace(t,f'/tmp/ctl/{n}')
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
c("fill 45 -60 -25 95 -50 25 air"); c("tp OldA 60 -60 0 0 0"); c("tp OldB 82 -60 10 180 0"); time.sleep(3)
ctl('OldA',mode='circle',cheat=a,mult=1); ctl('OldB',mode='circle',cheat=b,mult=1); time.sleep(4)
t=time.time()
while time.time()-t<sec:
    time.sleep(tp); c("tp OldA 60 -60 0"); c("tp OldB 82 -60 10")
ctl('OldA',mode='idle'); ctl('OldB',mode='idle'); time.sleep(3)
