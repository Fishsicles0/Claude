#!/bin/bash
# abmob.sh JAR : one warm server, 60 bots + 200 husks, mob tracking switched off/on in turns, 30 s each (last 10 s tick times + cpu)
N=pab; P=25653; rm -rf /tmp/srv/$N/plugins/EvadeAC; sed -i 's/max-players=60/max-players=300/' /tmp/rig/server.properties
/tmp/rt/srv.sh start $N $P /tmp/jars/pe.jar $1 </dev/null >/dev/null 2>&1; sed -i 's/max-players=300/max-players=60/' /tmp/rig/server.properties
PID=$(cat /tmp/srv/$N/pid); C(){ echo "$1" > /tmp/srv/$N/in.fifo; }; CF=/tmp/srv/$N/plugins/EvadeAC/config.yml
for x in "gamerule pvp true" "difficulty easy" "gamerule respawn_radius 24" "gamerule keep_inventory true"; do C "$x"; done
cd /tmp/bots; (node load.js $P 15 275 LA >/tmp/$N.bots 2>&1 &); (node load.js $P 15 275 LB >/tmp/$N.bots2 2>&1 &); sleep 20; C "effect give @a resistance infinite 4 true"
for i in $(seq 1 120); do C "execute at @r run summon husk ~$((i%9-4)) ~ ~$((i%7-3)) {PersistenceRequired:1b,Health:1000f,attributes:[{id:max_health,base:1000}]}"; done; sleep 65
for m in false true false true; do sed -i "/^sight:/,/^grim:/ s/^  mobs: .*/  mobs: $m/" $CF; C "guard reload"; sleep 8
c0=$(awk '{print $14+$15}' /proc/$PID/stat); sleep 26; c1=$(awk '{print $14+$15}' /proc/$PID/stat); C mspt; sleep 1
echo "node $(ps -C node -o %cpu= | head -1) mobs=$m cpu%=$(( (c1-c0)/26 )) $(sed 's/\x1b\[[0-9;]*m//g' /tmp/srv/$N/server.log | grep -A1 'tick times' | tail -1 | cut -d' ' -f3-)"; done; tail -1 /tmp/$N.bots
/tmp/rt/srv.sh stop $N $P </dev/null >/dev/null 2>&1
