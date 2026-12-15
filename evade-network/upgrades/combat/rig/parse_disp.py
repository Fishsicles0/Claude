import re,sys
# for each MARK victim weapon phase: victim horizontal displacement 10 ticks after the hit tick (from PROBE tick lines)
L=open(sys.argv[1]).read().splitlines()
pos={}  # (name,tick)->(x,y,z)
hits=[]; cur={}
for l in L:
    m=re.search(r'PROBE tick (\S+) t=(\d+) .*pos=(\S+) ',l)
    if m: pos[(m.group(1),int(m.group(2)))]=tuple(map(float,m.group(3).split(','))); continue
    m=re.search(r'MARK (\S+) (\S+) (\S+) (\d)',l)
    if m: cur[m.group(1)]=(m.group(2),m.group(3)); continue
    m=re.search(r'PROBE hit t=(\d+) \S+->(\S+) .*final=(\S+) .*victimBlocking=(\S+)',l)
    if m and m.group(2) in cur: hits.append((m.group(2),)+cur.pop(m.group(2))+(int(m.group(1)),m.group(3),m.group(4)))
from collections import defaultdict
agg=defaultdict(list)
for n,w,ph,t,fin,bl in hits:
    a=pos.get((n,t)); b=pos.get((n,t+10)); 
    if a and b: agg[(n,w,ph)].append((fin,bl,round(((b[0]-a[0])**2+(b[2]-a[2])**2)**.5,2),round(max(pos.get((n,t+k),a)[1] for k in range(12))-a[1],2)))
for k,v in sorted(agg.items()): print(k, v)
