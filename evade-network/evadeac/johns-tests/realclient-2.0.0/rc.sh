#!/bin/sh
# rc.sh NAME MODE [more -D props...]  -> real client in its own game dir on its own X display
N=$1; M=$2; shift 2
D=/tmp/realbot/inst/$N; mkdir -p $D
cat > $D/options.txt <<O
renderDistance:4
simulationDistance:5
maxFps:30
graphicsMode:0
renderClouds:"false"
particles:2
mouseSensitivity:0.5
pauseOnLostFocus:false
narrator:0
onboardAccessibility:false
tutorialStep:none
soundCategory_master:0.0
O
DISP=$(( 50 + $(echo $N | cksum | cut -c1-2) % 40 ))
Xvfb :$DISP -screen 0 854x480x24 >/dev/null 2>&1 &
sleep 1
cd $D
DISPLAY=:$DISP LIBGL_ALWAYS_SOFTWARE=1 nohup java -Xmx1500M -Xss4M -XX:+UseSerialGC -Dfabric.dli.config=/tmp/realbot/.gradle/loom-cache/launch.cfg -Dfabric.dli.env=client -Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotClient -Drb.mode=$M "$@" -cp "$(cat /tmp/realbot/cp.txt)" net.fabricmc.devlaunchinjector.Main --username $N --gameDir $D --quickPlayMultiplayer 127.0.0.1:${RB_PORT:-25599} > $D/client.log 2>&1 &
echo $! > $D/pid
echo "started $N on :$DISP pid $(cat $D/pid)"
