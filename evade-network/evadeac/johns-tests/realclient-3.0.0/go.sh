#!/bin/bash
# go.sh OUT REGEX : restart the evade clients on the newest bot, then ego.sh
/tmp/rt/kc.sh CheatAE CheatBE FairE; sleep 2
exec /tmp/rt/ego.sh "$1" "$2"
