import re,sys,math,statistics as st
from collections import defaultdict
L=open(sys.argv[1]).read().splitlines(); cur={}; agg=defaultdict(list)
for l in L:
    m=re.search(r'MARK (\S+) (\S+) sprint=(\S+)',l)
    if m: cur[m.group(1)]=(m.group(2),m.group(3)); continue
    m=re.search(r'PROBE launch t=\d+ (\S+) (SNOWBALL|ARROW) v=(\S+) playerVel=(\S+) from=\S+ yaw=(\S+) pitch=(\S+)',l)
    if m and m.group(1) in cur:
        k=cur.pop(m.group(1)); v=list(map(float,m.group(3).split(',')))
        speed=math.sqrt(sum(c*c for c in v)); yawdev=math.degrees(math.atan2(v[0],-v[2])); pitch=math.degrees(math.atan2(v[1],math.hypot(v[0],v[2])))
        agg[(m.group(1),)+k].append((speed,yawdev,pitch,float(m.group(6))))
for k,r in sorted(agg.items()):
    sp=[x[0] for x in r]; yd=[x[1] for x in r]; pd=[x[2] for x in r]
    print(k, f"n={len(r)} speed={st.mean(sp):.3f} (min {min(sp):.3f} max {max(sp):.3f}) yawSpreadSD={st.pstdev(yd):.3f} deg pitchOut={st.mean(pd):.2f} pitchSD={st.pstdev(pd):.3f} playerPitch={st.mean(x[3] for x in r):.1f}")
