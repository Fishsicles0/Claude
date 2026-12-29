#!/bin/bash
# highest exact reach / miss seen per player on the evade server
sed 's/\x1b\[[0-9;]*m//g' /tmp/srv/evade/server.log > /tmp/ev.log
grep -a "\[exact\]" /tmp/ev.log | python3 -I -c '
import sys,re,collections
d=collections.defaultdict(list)
for l in sys.stdin:
    m=re.search(r"\[exact\] (\S+) miss ([\d.]+) reach ([\d.]+) ping (\d+)",l)
    if m: d[m[1]].append((float(m[2]),float(m[3]),int(m[4])))
for k,v in d.items(): print(k,len(v),"reach max",max(x[1] for x in v),">3.0:",sum(x[1]>3.0 for x in v),">3.02:",sum(x[1]>3.02 for x in v),"miss max",max(x[0] for x in v),"ping",max(x[2] for x in v))'
