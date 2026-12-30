import sys,time,os
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{a}={b}' for a,b in k.items())); os.replace(t,f'/tmp/ctl/{n}')
sec=int(sys.argv[1]); mode=sys.argv[2] if len(sys.argv)>2 else 'circle'
t0=time.time(); i=0
while time.time()-t0<sec:
    ctl('OldA',mode='idle'); ctl('OldB',mode='idle'); c("tp OldA 103 65 -12 %d 0"%(i*50)); c("tp OldB 96 65 -20 %d 0"%(i*70)); time.sleep(1); i+=1
    ctl('OldA',mode=mode); ctl('OldB',mode=mode); time.sleep(14)
ctl('OldA',mode='idle'); ctl('OldB',mode='idle')
