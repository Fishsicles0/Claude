#!/bin/sh
# fight.sh A_ARGS B_ARGS SECONDS : two real clients fight at 0 30 ; A direct, B via RB_PORT_B
pkill -f "rb.mode"; sleep 2
/tmp/realbot/rc.sh $1 fight $3 >/dev/null
RB_PORT=${RB_PORT_B:-25599} /tmp/realbot/rc.sh $2 fight $4 >/dev/null
sleep 35
for n in $1 $2; do echo "give $n diamond_sword" > /tmp/rig/in.fifo; echo "gamemode survival $n" > /tmp/rig/in.fifo; done
echo "tp $1 0 -60 26" > /tmp/rig/in.fifo; echo "tp $2 3 -60 26" > /tmp/rig/in.fifo
echo "spawnpoint $1 0 -60 26" > /tmp/rig/in.fifo; echo "spawnpoint $2 3 -60 26" > /tmp/rig/in.fifo
sleep ${SECS:-300}
echo "guard motion" > /tmp/rig/in.fifo; sleep 2
