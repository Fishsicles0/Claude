#!/bin/bash
# churn.sh JAR : new players join, fight and leave, round after round; is anything of them kept?
D=/tmp/srv/rel; rm -rf $D/plugins/EvadeAC; sed -i 's/max-players=60/max-players=300/' /tmp/rig/server.properties
/tmp/rt/srv.sh start rel 25640 /tmp/jars/pe.jar $1 </dev/null >/dev/null 2>&1; sed -i 's/max-players=300/max-players=60/' /tmp/rig/server.properties; P=$(cat $D/pid); cd /tmp/bots
for r in $(seq 1 14); do node load.js 25640 40 16 R${r}_ >/dev/null 2>&1; [ $((r%4)) = 2 ] && { sleep 75; jcmd $P GC.run >/dev/null 2>&1; echo "round $r players so far $((r*40)) heap $(jcmd $P GC.heap_info 2>/dev/null | grep -oE 'used [0-9]+K' | head -1)"; jcmd $P GC.class_histogram 2>/dev/null | grep -E "com.evaderaid.guard.(PData|Sight\\\$V|Motion\\\$S|Rules\\\$S|Proto\\\$S|Acts\\\$A|CombatAI\\\$State)\b" | awk '{printf "%s=%s ",$4,$2}'; echo; }; done
grep -ac "Exception" $D/server.log; /tmp/rt/srv.sh stop rel 25640 </dev/null >/dev/null 2>&1; echo ALLDONE
