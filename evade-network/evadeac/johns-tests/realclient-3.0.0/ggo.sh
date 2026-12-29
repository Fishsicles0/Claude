#!/bin/bash
# ggo.sh OUT REGEX : Grim's clients on the newest bot, then the scenarios
/tmp/rt/kc.sh CheatAG CheatBG FairG; sleep 2
for n in CheatAG CheatBG FairG; do /tmp/rt/rc2.sh $n 25600 </dev/null; sleep 9; done
/tmp/rt/waitin.sh grim CheatAG CheatBG FairG
python3 -I /tmp/rt/run.py grim /tmp/$1.json "$2" > /tmp/$1.txt 2>&1
