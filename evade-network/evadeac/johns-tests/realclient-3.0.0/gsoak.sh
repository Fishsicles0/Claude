#!/bin/bash
# gsoak.sh OUT : the same bad-internet fair run on Grim
/tmp/rt/kc.sh CheatAG CheatBG FairG; sleep 2
setsid nohup node /tmp/rt/lag.js 25613 25600 40 25 350 >/dev/null 2>&1 </dev/null &
setsid nohup node /tmp/rt/lag.js 25614 25600 110 40 500 >/dev/null 2>&1 </dev/null &
/tmp/rt/rc2.sh FairG 25613 </dev/null; sleep 9; /tmp/rt/rc2.sh CheatBG 25614 </dev/null; sleep 9; /tmp/rt/rc2.sh CheatAG ${APORT:-25600} </dev/null
timeout 150 /tmp/rt/waitin.sh grim CheatAG CheatBG FairG
python3 -I /tmp/rt/run.py grim /tmp/$1.json '^(LONG FAIR|FAIR)' > /tmp/$1.txt 2>&1
