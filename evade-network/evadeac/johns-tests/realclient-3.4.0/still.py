import sys,time,os
r,sec=sys.argv[1],float(sys.argv[2])
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{a}={b}' for a,b in k.items())); os.replace(t,f'/tmp/ctl/{n}')
ctl('OldB',mode='idle'); ctl('OldA',mode='idle')
c("attribute OldB minecraft:knockback_resistance base set 1"); c("tp OldA 200 64 0 0 0"); c("tp OldB 200 64 4 180 0"); time.sleep(2)
ctl('OldA',mode='fight',reach=r,center='200,0,3'); time.sleep(sec); ctl('OldA',mode='idle')
c("attribute OldB minecraft:knockback_resistance base set 0")
