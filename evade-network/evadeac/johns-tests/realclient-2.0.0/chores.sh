#!/bin/sh
pkill -f "rb.mode"; sleep 2
echo "fill -10 -60 21 14 -55 31 air" > /tmp/rig/in.fifo; echo "fill -10 -61 21 14 -61 31 dirt" > /tmp/rig/in.fifo
echo "fill -10 -62 21 14 -63 31 dirt" > /tmp/rig/in.fifo
/tmp/realbot/rc.sh $1 chores -Drb.chest=0,-60,24 >/dev/null
RB_PORT=25604 /tmp/realbot/rc.sh $2 chores -Drb.chest=4,-60,24 >/dev/null
sleep 35
for n in $1 $2; do
 echo "clear $n" > /tmp/rig/in.fifo; echo "gamemode survival $n" > /tmp/rig/in.fifo
 echo "item replace entity $n hotbar.0 with diamond_pickaxe" > /tmp/rig/in.fifo
 echo "item replace entity $n hotbar.1 with dirt 64" > /tmp/rig/in.fifo
 echo "item replace entity $n hotbar.2 with bread 64" > /tmp/rig/in.fifo
 echo "item replace entity $n hotbar.3 with bow" > /tmp/rig/in.fifo
 echo "item replace entity $n hotbar.4 with arrow 64" > /tmp/rig/in.fifo
 echo "effect give $n hunger 9999 40 true" > /tmp/rig/in.fifo
done
echo "tp $1 0 -60 26 0 0" > /tmp/rig/in.fifo; echo "tp $2 4 -60 26 0 0" > /tmp/rig/in.fifo
for c in "0 -60 24" "4 -60 24"; do echo "setblock $c chest" > /tmp/rig/in.fifo; done
for k in 1 2 3 4 5 6; do
  sleep 50
  for c in "0 -60 24" "4 -60 24"; do echo "setblock $c chest" > /tmp/rig/in.fifo; for sl in 0 1 2 3 4 5 6 7 8; do echo "item replace block $c container.$sl with cobblestone 16" > /tmp/rig/in.fifo; done; done
done
