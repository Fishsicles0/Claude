#!/bin/bash
# crash.sh N : kill -9 in the middle of alerts, then restart on the same files
D=/tmp/srv/rel; J=/tmp/jars/ea310.jar; P=25640
echo "=== crash round $1"; /tmp/rt/srv.sh start rel $P /tmp/jars/pe.jar $J </dev/null >/dev/null 2>&1
sed 's/\x1b\[[0-9;]*m//g' $D/server.log | grep -aE "EvadeAC" | grep -aE "ERROR|WARN|SEVERE|can't|EvadeAC 3.1.0 on" | cut -c12-200
cd /tmp/bots; (timeout 20 node load.js $P 12 20 CR >/dev/null 2>&1 &); sleep 9; for i in 1 2 3; do echo "guard exempt CR001 $i" > $D/in.fifo; echo "guard wave add CR00$i test" > $D/in.fifo; done; sleep 2.$((RANDOM%9)); kill -9 $(cat $D/pid); sleep 1
find $D/plugins/EvadeAC -name '*.tmp' ; cd $D/plugins/EvadeAC; for f in *.yml staffhq/*.yml; do python3 -I -c "import yaml,sys; yaml.safe_load(open(sys.argv[1],encoding='utf8')); print('ok',sys.argv[1])" $f 2>&1 | tail -1; done; tail -c 100 $(ls -t flags/* | head -1) | tail -1
