#!/bin/bash
# srv.sh start|stop NAME PORT [jar...]   server dirs /tmp/srv/NAME
A=$1; N=$2; P=$3; shift 3
D=/tmp/srv/$N
stop(){ if [ -f $D/pid ] && kill -0 $(cat $D/pid) 2>/dev/null; then echo stop > $D/in.fifo & sleep 7; kill $(cat $D/pid) 2>/dev/null; fi; [ -f $D/tpid ] && kill $(cat $D/tpid) 2>/dev/null; rm -f $D/pid $D/tpid; }
stop
[ $A = stop ] && exit 0
mkdir -p $D/plugins; cp -n /tmp/rig/paper.jar /tmp/rig/eula.txt $D/
sed "s/server-port=.*/server-port=$P/" /tmp/rig/server.properties > $D/server.properties
grep -q "^gamemode" $D/server.properties; echo "motd=rig" >> $D/server.properties
rm -f $D/plugins/*.jar; for j in "$@"; do cp $j $D/plugins/; done
rm -f $D/world*/session.lock $D/in.fifo; mkfifo $D/in.fifo
cd $D
tail -f /dev/null > $D/in.fifo & echo $! > $D/tpid
nohup java -Xmx2G -jar paper.jar --nogui < $D/in.fifo > $D/server.log 2>&1 &
echo $! > $D/pid
for i in $(seq 1 90); do sleep 2; grep -q "Done (" $D/server.log && break; done
grep -E "Done \(|ERROR|Enabling (EvadeAC|Grim|packetevents)" $D/server.log | head
