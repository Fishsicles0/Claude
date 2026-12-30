# die while running, sprinting, sneaking or sideways, and stand still / walk on after the respawn
import sys
exec(open('/tmp/rt/both.py').read().split("for a in sys.argv")[0])
z=os.path.getsize(L)
def both(x): [c(x.format(n=n,x=v)) for n,v in(('OldA',60),('OldB',75))]
for i,m in enumerate(['side','sneakfwd','fwd','back','side','sneakfwd']):
    both('tp {n} {x} 64 0 0 0')
    for n in('OldA','OldB'): ctl(n,mode=m)
    time.sleep(1.5); both('kill {n}'); time.sleep(.6)
    for n in('OldA','OldB'): ctl(n,mode=['idle','walk'][i//2%2])
    time.sleep(5.5)
time.sleep(.5); h=open(L,errors='replace'); h.seek(z); t=re.sub(r'\x1b\[[0-9;]*m','',h.read()); al={}
for x in re.finditer(r'(Old[AB]) failed (.+?) \(',t): al[x[1]+' '+x[2]]=al.get(x[1]+' '+x[2],0)+1
print('diekeys',al, len(re.findall('was killed|fell out|died|OldA.*kill',t)))
for l in [l for l in t.split('\n') if '[motion] Old' in l][:6]: print(l[:300])
for n in('OldA','OldB'): ctl(n,mode='idle')
