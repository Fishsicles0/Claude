#!/bin/bash
# perf2.sh NAME PORT jars.. : 60 bots, 100 s warm up, then 60 s measured
N=$1; P=$2; shift 2; rm -rf /tmp/srv/$N/plugins/EvadeAC; sed -i 's/max-players=60/max-players=300/' /tmp/rig/server.properties
/tmp/rt/srv.sh start $N $P "$@" </dev/null >/tmp/$N.log 2>&1; sed -i 's/max-players=300/max-players=60/' /tmp/rig/server.properties
PID=$(cat /tmp/srv/$N/pid); C(){ echo "$1" > /tmp/srv/$N/in.fifo; }; C "gamerule pvp true"; C "gamerule respawn_radius 24"; C "gamerule keep_inventory true"
cd /tmp/bots; (node load.js $P 60 175 >/tmp/$N.bots 2>&1 &) ; sleep 20; C "effect give @a resistance infinite 4 true"; sleep 80; c0=$(awk '{print $14+$15}' /proc/$PID/stat); sleep 60; c1=$(awk '{print $14+$15}' /proc/$PID/stat); C mspt; sleep 1
echo "$N cpu%=$(( (c1-c0)/60 )) $(sed 's/\x1b\[[0-9;]*m//g' /tmp/srv/$N/server.log | grep -A1 'tick times' | tail -1) $(tail -1 /tmp/$N.bots)"; /tmp/rt/srv.sh stop $N $P </dev/null >/dev/null 2>&1
