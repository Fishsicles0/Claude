# snapm.py SRV CHEATER VICTIM SEC : snap aura with the victim brought back beside the cheater every 4 s
import sys,time,re,os
S,A,B,T=sys.argv[1:5]; L=f'/tmp/srv/{S}/server.log'; f=open(f'/tmp/srv/{S}/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
def ctl(n,t): open(f'/tmp/ctl/{n}.t','w').write(t); os.replace(f'/tmp/ctl/{n}.t',f'/tmp/ctl/{n}')
y={'evade':-60}.get(S,64); c(f"tp {A} 200 {y} 0 0 0"); time.sleep(1); z=os.path.getsize(L)
ctl(A,'mode=walk\ncheat=aurasnap\nmult=3\ncenter=200,0,3'); ctl(B,'mode=idle')
for i in range(int(T)//4): c(f"execute at {A} run tp {B} ~1.5 ~ ~1.2"); time.sleep(4)
ctl(A,'mode=idle'); h=open(L,errors='replace'); h.seek(z); t=re.sub(r'\x1b\[[0-9;]*m','',h.read())
s=[x for x in re.findall(r'\[snap\] '+A+r' hit 2 ago.*? off ([\d.]+) ([\d.]+) (\w+)',t) if float(x[1])>25]
print('snaps over 25 degrees',len(s),'recognised',sum(x[2]=='true' for x in s)); print(re.findall(A+r' failed (?:\w| )+\([\d.]+',t))
