#!/bin/bash
# ego.sh OUT [regex] : newest build on the evade server, then the runner (RESUME/LANES/DEBUG pass through)
/tmp/rt/swap.sh; python3 -I /tmp/rt/run.py evade /tmp/$1.json "${2:--}" > /tmp/$1.txt 2>&1
