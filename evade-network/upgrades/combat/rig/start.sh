#!/bin/bash
cd /tmp/rig/server
rm -f /tmp/rig/console; mkfifo /tmp/rig/console
exec 3<>/tmp/rig/console
exec java -Xmx3G -jar paper.jar --nogui <&3 > /tmp/rig/server.log 2>&1
