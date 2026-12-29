#!/bin/bash
# x.sh OUT REGEX : newest build on a second server, for quick tests next to a full run
rm -rf /tmp/srv/evade2/plugins/EvadeAC
/tmp/rt/srv.sh start evade2 25601 /tmp/jars/pe.jar /home/user/Claude/evade-network/evadeac/target/EvadeAC-3.0.0.jar </dev/null >/tmp/x.log 2>&1
sed 's#/srv/evade/#/srv/evade2/#g;s#c.sh evade #c.sh evade2 #' /tmp/rt/dbg.sh > /tmp/rt/dbg2.sh; chmod +x /tmp/rt/dbg2.sh; /tmp/rt/dbg2.sh
for n in CheatAX CheatBX FairX; do printf 'mode=idle\n' > /tmp/ctl/$n; kill -0 $(cat /tmp/inst/$n/pid 2>/dev/null) 2>/dev/null || { /tmp/rt/rc2.sh $n 25601 </dev/null; sleep 9; }; done
timeout 200 /tmp/rt/waitin.sh evade2 CheatAX CheatBX FairX
python3 -I /tmp/rt/run.py evade2 /tmp/$1.json "$2" > /tmp/$1.txt 2>&1
