#!/bin/sh
# stop the rig server (if up), swap in the given jar, start again
J=$1
if pgrep -f "paper.jar" >/dev/null; then echo stop > /tmp/rig/in.fifo; sleep 8; fi
pkill -f "tail -f /tmp/rig/in.fifo"; pkill -f paper.jar; sleep 2
rm -f /tmp/rig/plugins/EvadeAC-*.jar; cp $J /tmp/rig/plugins/
rm -f /tmp/rig/world*/session.lock
cd /tmp/rig && nohup sh -c 'tail -f /tmp/rig/in.fifo | java -Xmx2G -jar paper.jar --nogui > /tmp/rig/server.log 2>&1' >/dev/null 2>&1 &
for i in $(seq 1 60); do sleep 2; grep -q "Done (" /tmp/rig/server.log 2>/dev/null && break; done
grep -n "Config moved\|EvadeAC 2\|EvadeAC 1\|ERROR" /tmp/rig/server.log | head
