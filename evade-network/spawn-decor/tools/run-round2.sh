#!/bin/sh
# usage: run-round2.sh SRC_DIR OUT_DIR   (SRC_DIR holds live2-*.schem fresh saves that already include round-1 decor)
S=$1; O=$2; T=$(dirname "$0"); mkdir -p "$O"
python3 $T/round2.py $S/live2-hub.schem hub $O/r2-hub --origin -110 40 -110 --keep "139,45,104;139,45,116;140,45,110;110,44,110" --allow-grass --floor 41 --floor-above 30 --eaves --eave-above 90 --weather 0.07
python3 $T/round2.py $S/live2-hcf-spawn.schem hcf $O/r2-hcf --origin -115 60 -115 --keep "75,25,150" --eaves --weather 0.06
python3 $T/round2.py $S/live2-kitpvp-island.schem kitpvp $O/r2-kitpvp --origin -80 120 -80 --floor-above 10 --eaves --weather 0.06
python3 $T/round2.py $S/live2-agora.schem agora $O/r2-agora --origin -60 30 -40 --ymax 70 --eaves --weather 0.06
