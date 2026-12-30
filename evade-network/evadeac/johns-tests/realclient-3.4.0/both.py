# both.py MODE:CHEAT:MULT:SEC ... : OldA and OldB do the same test at the same time, well apart (y 64 course)
import sys,time,os,re
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{a}={b}' for a,b in k.items())); os.replace(t,f'/tmp/ctl/{n}')
L='/tmp/srv/evade2/server.log'
P={'walk':("0 64 5","0 64 26"),'bridge':("150 64 66","150 64 36"),'pool':("0 63 70","-3 63 66"),'edges':("103 65 -12","96 65 -20")}
for a in sys.argv[1:]:
    p=a.split(':'); m=p[0]
    for n in('OldA','OldB'): ctl(n,mode='idle')
    q=("200 64 0 0 0","200 64 4 180 0") if m=='fight' else P.get(m,("60 64 0","75 64 25")); [c(f"tp {n} {x}") for n,x in zip(('OldA','OldB'),q)]
    time.sleep(1.5); z=os.path.getsize(L)
    mode={'pool':'walk','edges':'circle'}.get(m,m); ce={'fight':'200,0,3','pool':'0,70,6'}.get(m,'0,0,18')
    for n in('OldA','OldB'): ctl(n,mode=mode,cheat=p[1],mult=p[2] or 1,center=ce,reach=p[4] if len(p)>4 else 0,click=p[5] if len(p)>5 else 'human')
    time.sleep(float(p[3])); h=open(L,errors='replace'); h.seek(z); t=re.sub(r'\x1b\[[0-9;]*m','',h.read()); al={}
    for x in re.finditer(r'(Old[AB]) failed (.+?) \(',t): al[x[1]+' '+x[2]]=al.get(x[1]+' '+x[2],0)+1
    print(a,'|',al,flush=True)
for n in('OldA','OldB'): ctl(n,mode='idle')
