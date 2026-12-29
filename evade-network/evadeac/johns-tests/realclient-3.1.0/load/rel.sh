#!/bin/bash
# rel.sh : reliability of config handling on its own server (port 25640): each case starts the server and prints what EvadeAC said
J=/home/user/Claude/evade-network/evadeac/target/EvadeAC-3.1.0.jar; D=/tmp/srv/rel; P=25640; mkdir -p $D/plugins
say(){ sed 's/\x1b\[[0-9;]*m//g' $D/server.log | grep -aE "EvadeAC|Exception|Could not|at com.evaderaid" | grep -av "Loading\|Enabling\|Disabling" | cut -c12-260 | head -${1:-8}; }
go(){ echo "=== $1"; shift; /tmp/rt/srv.sh start rel $P "$@" </dev/null >/dev/null 2>&1; }
case $1 in
 nope) rm -rf $D/plugins/EvadeAC; go "without packetevents" $J; say 8; echo "guard status" > $D/in.fifo; sleep 1; sed 's/\x1b\[[0-9;]*m//g' $D/server.log | tail -6 | cut -c1-220;;
 bad) rm -rf $D/plugins/EvadeAC; mkdir -p $D/plugins/EvadeAC/staffhq; printf 'checks:\n  reach: [broken\n   : : x' > $D/plugins/EvadeAC/config.yml; printf '{{{' > $D/plugins/EvadeAC/evadeac.yml; head -c 3000 /dev/urandom > $D/plugins/EvadeAC/evadeac-cases.yml; head -c 3000 /dev/urandom > $D/plugins/EvadeAC/staffhq/staff.yml; head -c 3000 /dev/urandom > $D/plugins/EvadeAC/wave.yml; go "every config file broken" /tmp/jars/pe.jar $J; say 14; ls $D/plugins/EvadeAC;;
 up) rm -rf $D/plugins/EvadeAC; go "3.0.0 first" /tmp/jars/pe.jar /mnt/project-files/evade-upgrades/staff/release-3.0.0/EvadeAC-3.0.0.jar; sed -i 's/action: alert/action: kick/; s/max-cps: .*/max-cps: 31/' $D/plugins/EvadeAC/config.yml; python3 -I - <<'P'
import re; p='/tmp/srv/rel/plugins/EvadeAC/config.yml'; s=open(p).read(); s=re.sub(r'(  reach:\n    enabled: )true',r'\1false',s,1); open(p,'w').write(s)
P
 cp $D/plugins/EvadeAC/config.yml /tmp/rel.before; go "then 3.1.0" /tmp/jars/pe.jar $J; say 8; diff /tmp/rel.before $D/plugins/EvadeAC/config.yml | grep '^[<>]' | grep -v '^[<>] *#' | head -60;;
esac
[ -n "$KEEP" ] || /tmp/rt/srv.sh stop rel $P </dev/null >/dev/null 2>&1
