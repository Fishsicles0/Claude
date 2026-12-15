import re,sys,statistics as st
from collections import defaultdict
L=open(sys.argv[1]).read().splitlines()
on=False; hits=defaultdict(list); vel=defaultdict(list); ping=defaultdict(list); pos={}
seq=[]
for l in L:
    if 'FIGHTSTART' in l: on=True; continue
    if 'FIGHTEND' in l: on=False; continue
    if not on: continue
    m=re.search(r'PROBE hit t=(\d+) (\S+)->(\S+) cancelled=false',l)
    if m: t=int(m.group(1)); hits[m.group(2)].append(t); seq.append((t,m.group(2),m.group(3))); continue
    m=re.search(r'PROBE vel t=(\d+) (\S+) cancelled=\S+ v=(\S+)',l)
    if m: x,y,z=map(float,m.group(3).split(',')); vel[m.group(2)].append(((x*x+z*z)**.5,y)); continue
    m=re.search(r'PROBE tick (\S+) t=(\d+) ping=(\d+) .*pos=(\S+) ',l)
    if m: ping[m.group(1)].append(int(m.group(3))); pos[(m.group(1),int(m.group(2)))]=tuple(map(float,m.group(4).split(',')))
# combos: per pair, runs of consecutive hits by the same attacker
pairs=defaultdict(list)
for t,a,v in seq: pairs[tuple(sorted((a,v)))].append((t,a,v))
for k,s in pairs.items():
    runs=defaultdict(list); cur=None; n=0
    for t,a,v in s:
        if a==cur: n+=1
        else:
            if cur: runs[cur].append(n)
            cur=a; n=1
    if cur: runs[cur].append(n)
    out=[]
    for p in k:
        # reach at hit time from server positions
        reach=[]
        for t,a,v in s:
            if a==p and (a,t) in pos and (v,t) in pos:
                A=pos[(a,t)]; V=pos[(v,t)]; reach.append(((A[0]-V[0])**2+(A[2]-V[2])**2)**.5)
        r=runs.get(p,[0]); hv=[x[0] for x in vel.get(k[1] if p==k[0] else k[0],[])]
        out.append(f"{p}: ping~{int(st.median(ping[p])) if ping[p] else '?'} hits={len(hits[p])} maxCombo={max(r)} meanCombo={st.mean(r):.2f} combos3+={sum(1 for x in r if x>=3)} reachMed={st.median(reach) if reach else 0:.2f} kbGivenH={st.mean(hv) if hv else 0:.3f}")
    print(' | '.join(out))
