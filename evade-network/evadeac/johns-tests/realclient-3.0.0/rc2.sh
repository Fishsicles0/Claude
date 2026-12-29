#!/bin/bash
# rc.sh NAME PORT [props]  -> real client driven by /tmp/ctl/NAME
N=$1; P=$2; shift 2; mkdir -p /tmp/ctl; [ -f /tmp/ctl/$N ] || echo "mode=idle" > /tmp/ctl/$N
D=/tmp/inst/$N; mkdir -p $D
printf 'renderDistance:4\nsimulationDistance:5\nmaxFps:40\ngraphicsMode:0\nrenderClouds:"false"\nparticles:2\nmouseSensitivity:0.5\npauseOnLostFocus:false\nnarrator:0\nonboardAccessibility:false\ntutorialStep:none\nsoundCategory_master:0.0\n' > $D/options.txt
I=$(( 60 + $(echo $N | cksum | cut -c1-4) % 900 ))
Xvfb :$I -screen 0 320x240x24 >/dev/null 2>&1 & echo $! > $D/xpid
sleep 1; cd $D
DISPLAY=:$I LIBGL_ALWAYS_SOFTWARE=1 LP_NUM_THREADS=1 nohup java -Xmx1100M -Xss4M -XX:+UseSerialGC -Dfabric.dli.config=/tmp/realbot2/.gradle/loom-cache/launch.cfg -Dfabric.dli.env=client -Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotClient -Drb.ctl=/tmp/ctl/$N -Drb.port=$P "$@" -cp "$(cat /tmp/realbot2/cp.txt)" net.fabricmc.devlaunchinjector.Main --username $N --gameDir $D --width 320 --height 240 --quickPlayMultiplayer 127.0.0.1:$P > $D/client.log 2>&1 &
echo $! > $D/pid
