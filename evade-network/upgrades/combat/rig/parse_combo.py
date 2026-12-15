import re,sys,statistics as st
from collections import defaultdict
L=open(sys.argv[1]).read().splitlines(); on=False; eng=0; per=defaultdict(lambda: defaultdict(int)); ping=defaultdict(list)
for l in L:
    if 'FIGHTSTART' in l: on=True; continue
    if 'FIGHTEND' in l: on=False
    if 'ENGAGE' in l: eng+=1; continue
    m=re.search(r'PROBE tick (\S+) t=\d+ ping=(\d+)',l)
    if m: ping[m.group(1)].append(int(m.group(2))); continue
    m=re.search(r'PROBE hit t=\d+ (\S+)->(\S+) cancelled=false',l)
    if m and on and eng>0: per[m.group(1)][eng]+=1
for a,d in sorted(per.items()):
    v=[d.get(e,0) for e in range(1,eng)]
    print(f"{a}: ping~{int(st.median(ping[a]))} engagements={len(v)} hitsPerEngagement mean={st.mean(v):.2f} min={min(v)} max={max(v)}")
