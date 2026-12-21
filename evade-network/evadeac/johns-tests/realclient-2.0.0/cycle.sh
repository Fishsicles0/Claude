#!/bin/sh
# restart rig with the new jar and relaunch the listed real clients: cycle.sh "Real1:walk Real2:fight"
pkill -f "rb.mode"; sleep 1
/tmp/rig/restart.sh /home/user/Claude/evade-network/evadeac/target/EvadeAC-2.0.0.jar
echo "difficulty peaceful" > /tmp/rig/in.fifo
for c in $1; do /tmp/realbot/rc.sh ${c%%:*} ${c##*:} $RBARGS; done
