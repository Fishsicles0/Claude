# worlds2.sh VA VB : world changes and deaths on a line that jumps between 20 and 400 ms, three rounds
bash /tmp/rt/duop.sh $1 25613 $2 25613 | tail -1; for n in OldA OldB; do echo "mode=walk" > /tmp/ctl/$n; done
for i in 1 2 3; do python3 -I /tmp/rt/worlds.py; done
echo "== $1 $2"; sed 's/\x1b\[[0-9;]*m//g' /tmp/srv/evade2/server.log | grep -a "failed\|\[motion\] Old" | cut -c1-330; for n in OldA OldB; do bash /tmp/rt/mj.sh $n 0 | cut -c1-200; done
