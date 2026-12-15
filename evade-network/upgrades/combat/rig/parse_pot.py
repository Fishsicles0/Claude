import re,sys
from collections import defaultdict
L=open(sys.argv[1]).read().splitlines(); cur={}; agg=defaultdict(list)
for l in L:
    m=re.search(r'MARK (\S+) pitch=(\d+) sprint=(\S+)',l)
    if m: cur[m.group(1)]=[m.group(2),m.group(3),None]; continue
    m=re.search(r'PROBE launch t=\d+ (\S+) SPLASH_POTION v=(\S+) playerVel=(\S+) from=(\S+)',l)
    if m and m.group(1) in cur: cur[m.group(1)][2]=(m.group(2),m.group(4)); continue
    m=re.search(r'PROBE splash t=\d+ (\S+) at=(\S+) thrower=(\S+) intensity=(\S+)',l)
    if m and m.group(1) in cur and cur[m.group(1)][2]:
        p,s,(v,frm)=cur.pop(m.group(1)); a=list(map(float,m.group(2).split(','))); t=list(map(float,m.group(3).split(','))); f=list(map(float,frm.split(',')))
        agg[(m.group(1),p,s)].append((round(a[2]-f[2],2), round(a[2]-t[2],2), float(m.group(4)), v))
for k,v in sorted(agg.items()):
    print(k,'land ahead of throw point / of thrower now / heal intensity:',[(x[0],x[1],x[2]) for x in v],' launch v:',v[0][3])
