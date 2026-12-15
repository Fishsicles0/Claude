#!/bin/bash
# run_ab.sh PROFILE TAG : one 60 s round of 4 parallel 1v1s (20v20, 80v80, 150v150, 20v150) on knockback profile PROFILE
cd /tmp/rig/bots
/tmp/rig/setkb.sh $1 >/dev/null; sleep 3
L=$(wc -l < /tmp/rig/server.log)
P=$1$2
PAIRS="${P}a20:25600,${P}b20:25600;${P}a80:25635,${P}b80:25635;${P}a150:25665,${P}b150:25665;${P}m20:25600,${P}m150:25665" DUR=60000 timeout 150 node t_fight.js > /tmp/rig/ab_$P.out 2>&1
tail -n +$L /tmp/rig/server.log > /tmp/rig/ab_$P.log
echo "== profile $1 round $2"; python3 parse_fight.py /tmp/rig/ab_$P.log
