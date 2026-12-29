#!/bin/bash
# waitin.sh SRV names... : wait until all are online
S=$1; shift
for i in $(seq 1 60); do ok=1; for n in "$@"; do L=$(grep -E "$n (joined|left) the game|^.*$n\[/" /tmp/srv/$S/server.log | tail -1); echo "$L" | grep -q "joined\|\[/" || ok=0; ps -p $(cat /tmp/inst/$n/pid) >/dev/null || ok=0; done; [ $ok = 1 ] && { sleep 5; exit 0; }; sleep 2; done; echo TIMEOUT
