import re,sys
# pair each MARK with the next hit on that victim and the first velocity event of the victim after it
lines=open(sys.argv[1]).read().splitlines()
marks={}
out=[]
pending={}
for l in lines:
    m=re.search(r'MARK (\S+) (\S+) (\S+) (\d)',l)
    if m: pending[m.group(1)]={'w':m.group(2),'ph':m.group(3)}; continue
    m=re.search(r'PROBE hit t=\d+ \S+->(\S+) cancelled=(\S+) raw=(\S+) final=(\S+) blockingMod=(\S+) victimBlocking=(\S+) victimOff=(\S+)',l)
    if m and m.group(1) in pending and 'hit' not in pending[m.group(1)]:
        pending[m.group(1)]['hit']=(m.group(2),m.group(4),m.group(6),m.group(7)); continue
    m=re.search(r'PROBE vel t=\d+ (\S+) cancelled=\S+ v=(\S+)',l)
    if m and m.group(1) in pending and 'hit' in pending[m.group(1)] and 'v' not in pending[m.group(1)]:
        x,y,z=map(float,m.group(2).split(',')); pending[m.group(1)]['v']=(round((x*x+z*z)**.5,3),round(y,3))
        p=pending.pop(m.group(1)); out.append((m.group(1),p['w'],p['ph'],p['hit'],p['v']))
from collections import defaultdict
agg=defaultdict(list)
for o in out: agg[(o[0],o[1],o[2])].append(o)
for k,v in sorted(agg.items()):
    print(k, 'n=%d'%len(v), 'final=',[x[3][1] for x in v], 'cancel=',set(x[3][0] for x in v), 'blocking=',set(x[3][2] for x in v),'off=',set(x[3][3] for x in v), 'kb(h,v)=',[x[4] for x in v])
