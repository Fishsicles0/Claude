import time,os
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{x}={y}' for x,y in k.items())); os.replace(t,f'/tmp/ctl/{n}')
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()

for a,b in(('speed','glide'),('airspeed','highjump')):
    for p in('OldA','OldB'): c(f"execute in minecraft:the_nether run tp {p} 0 100 0")
    time.sleep(3)
    for p,x in(('OldA',60),('OldB',82)): c(f"execute in minecraft:overworld run tp {p} {x} 64 0")
    time.sleep(1)
    ctl('OldA',mode='circle',cheat=a,mult=1.3); ctl('OldB',mode='circle',cheat=b,mult=1.3); time.sleep(12)
    ctl('OldA',mode='idle'); ctl('OldB',mode='idle'); time.sleep(2)
