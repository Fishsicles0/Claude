#!/bin/bash
# debug lines on, on the running evade server
python3 -I - <<'P'
p='/tmp/srv/evade/plugins/EvadeAC/config.yml'; s=open(p).read()
i=s.index("  motion:"); s=s[:i]+s[i:].replace("debug: false","debug: true",1)
s=s.replace("\n  aim:\n","\n  aim:\n    lock-debug: true\n",1).replace("\n  hitbox:\n","\n  hitbox:\n    exact-debug: true\n",1).replace("\n  crystalaura:\n","\n  crystalaura:\n    debug: true\n",1)
open(p,'w').write(s)
P
/tmp/rt/c.sh evade "guard reload"
