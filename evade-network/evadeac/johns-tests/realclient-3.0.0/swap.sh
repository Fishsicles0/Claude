#!/bin/bash
# swap.sh : new build onto the running evade server; clients come back by themselves. DEBUG=1 turns motion debug on
pkill -f "^python3 -I /tmp/rt/run.py evade"
rm -rf /tmp/srv/evade/plugins/EvadeAC
/tmp/rt/srv.sh start evade 25599 /tmp/jars/pe.jar $(ls -t /home/user/Claude/evade-network/evadeac/target/EvadeAC-3*.jar | head -1) </dev/null >/tmp/swap.log 2>&1
if [ -n "$DEBUG" ]; then sleep 2; sed -i -E "s/^    exact-buffer: ([0-9]+)/    exact-buffer: \1\n    exact-debug: true/" /tmp/srv/evade/plugins/EvadeAC/config.yml; python3 -I - <<'P'
p='/tmp/srv/evade/plugins/EvadeAC/config.yml'; s=open(p).read()
i=s.index("  motion:"); s=s[:i]+s[i:].replace("debug: false","debug: true",1); open(p,'w').write(s)
P
sed -i 's/^    quick: 8/    quick: 8\n    debug: true/' /tmp/srv/evade/plugins/EvadeAC/config.yml; /tmp/rt/c.sh evade "guard reload"; fi
for n in CheatAE CheatBE FairE; do kill -0 $(cat /tmp/inst/$n/pid) 2>/dev/null || { /tmp/rt/rc2.sh $n 25599 </dev/null; sleep 6; }; done
timeout 120 /tmp/rt/waitin.sh evade CheatAE CheatBE FairE
