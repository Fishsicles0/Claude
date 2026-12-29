#!/bin/bash
# soak.sh OUT : fair players only, on bad internet. FairE 40-65 ms each way with stalls, CheatBE 110-150 ms with stalls, CheatAE direct (chores).
pkill -f "^python3 -I /tmp/rt/run.py evade"; pkill -f "^node /tmp/rt/lag.js"
/tmp/rt/kc.sh CheatAE CheatBE FairE; sleep 2
setsid nohup node /tmp/rt/lag.js 25611 25599 40 25 350 >/dev/null 2>&1 </dev/null &
setsid nohup node /tmp/rt/lag.js 25612 25599 110 40 ${SPIKE:-500} >/dev/null 2>&1 </dev/null &
rm -rf /tmp/srv/evade/plugins/EvadeAC
/tmp/rt/srv.sh start evade 25599 /tmp/jars/pe.jar $(ls -t /home/user/Claude/evade-network/evadeac/target/EvadeAC-3*.jar | head -1) </dev/null >/tmp/swap.log 2>&1
/tmp/rt/rc2.sh FairE 25611 </dev/null; sleep 9; /tmp/rt/rc2.sh CheatBE 25612 </dev/null; sleep 9; /tmp/rt/rc2.sh CheatAE ${APORT:-25599} </dev/null
timeout 150 /tmp/rt/waitin.sh evade CheatAE CheatBE FairE
python3 -I /tmp/rt/run.py evade /tmp/$1.json "${2:-^(LONG FAIR|FAIR)}" > /tmp/$1.txt 2>&1
