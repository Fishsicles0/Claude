import re,sys,statistics as st
from collections import defaultdict
# per victim: horizontal travel 10 ticks after each landed hit, peak height, airtime (ticks until on ground again)
L=open(sys.argv[1]).read().splitlines(); pos={}; hits=[]; on=False
for l in L:
    if 'FIGHTSTART' in l: on=True
    if 'FIGHTEND' in l: on=False
    m=re.search(r'PROBE tick (\S+) t=(\d+) ping=\d+ .*pos=(\S+) vel=\S+ ground=(\S+)',l)
    if m: pos[(m.group(1),int(m.group(2)))]=(tuple(map(float,m.group(3).split(','))),m.group(4)=='true'); continue
    m=re.search(r'PROBE hit t=(\d+) (\S+)->(\S+) cancelled=false',l)
    if m and on: hits.append((int(m.group(1)),m.group(2),m.group(3)))
res=defaultdict(list)
for t,a,v in hits:
    if (v,t) not in pos: continue
    p0=pos[(v,t)][0]; air=None; peak=0
    for k in range(1,40):
        q=pos.get((v,t+k))
        if not q: continue
        peak=max(peak,q[0][1]-p0[1])
        if q[1] and k>2: air=k; break
    p10=pos.get((v,t+10))
    if p10: res[v].append((((p10[0][0]-p0[0])**2+(p10[0][2]-p0[2])**2)**.5, peak, air or 40))
for v,r in sorted(res.items()):
    print(f"{v}: n={len(r)} travel10={st.mean(x[0] for x in r):.2f} peak={st.mean(x[1] for x in r):.2f} airticks={st.mean(x[2] for x in r):.1f}")
