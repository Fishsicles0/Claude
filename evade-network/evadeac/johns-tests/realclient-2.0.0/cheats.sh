#!/bin/sh
# fair walker + each cheat in turn on the course; results in cheats.out
RBARGS="-Drb.center=0,0,18" /tmp/rig/cycle.sh "Real1:walk" >/dev/null
sleep 25; echo "tp Real1 0 -60 0" > /tmp/rig/in.fifo
for c in speed:1.03 speed:1.1 airspeed:1.1 glide:1 fly:1 highjump:1.2 airjump:1 spider:1 strafe:1 fastfall:1; do
  n=C${c%%:*}${c##*:}; n=$(echo $n | tr -d '.')
  /tmp/realbot/rc.sh $n walk -Drb.center=0,0,18 -Drb.cheat=${c%%:*} -Drb.mult=${c##*:} >/dev/null
  sleep 30; echo "tp $n 0 -60 5" > /tmp/rig/in.fifo; sleep 90
  echo "guard motion $n" > /tmp/rig/in.fifo; sleep 2
  kill $(cat /tmp/realbot/inst/$n/pid); sleep 5
done
echo "guard motion Real1" > /tmp/rig/in.fifo; sleep 2
grep "GUARD" /tmp/rig/server.log | grep -v "Use " > /tmp/rig/cheats.out
echo DONE >> /tmp/rig/cheats.out
