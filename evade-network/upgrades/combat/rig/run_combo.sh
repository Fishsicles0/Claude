#!/bin/bash
# run_combo.sh PROFILE ROLE TAG : attacker 'a' chases victim 'b' (ROLE passive|flee) for 40 s; pings 20/80/150 for both, plus 20 attacker vs 150 victim and 150 attacker vs 20 victim
cd /tmp/rig/bots
/tmp/rig/setkb.sh $1 >/dev/null; sleep 3
L=$(wc -l < /tmp/rig/server.log)
P=c$1$3
PAIRS="${P}a20:25600,${P}b20:25600;${P}a80:25635,${P}b80:25635;${P}a150:25665,${P}b150:25665;${P}x20:25600,${P}y150:25665" ROLE=$2 RESET=5000 DUR=60000 timeout 120 node t_fight.js > /tmp/rig/combo_$P$2.out 2>&1
tail -n +$L /tmp/rig/server.log > /tmp/rig/combo_$P$2.log
echo "== profile $1 victim=$2 round $3"; python3 parse_fight.py /tmp/rig/combo_$P$2.log
