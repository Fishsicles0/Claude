#!/bin/bash
# setkb.sh A|B|C : write an old-player-knockback profile into the rig OCM config and reload OCM
f=/tmp/rig/server/plugins/OldCombatMechanics/config.yml
case $1 in
  A) h=0.4; v=0.4; lim=0.4; eh=0.5; ev=0.1;;
  B) h=0.35; v=0.35; lim=0.4; eh=0.425; ev=0.085;;
  C) h=0.4; v=0.36; lim=0.36; eh=0.5; ev=0.1;;
esac
python3 - "$f" $h $v $lim $eh $ev <<'PY'
import sys,re
f,h,v,lim,eh,ev=sys.argv[1:]
s=open(f).read()
for k,val in [('knockback-horizontal',h),('knockback-vertical',v),('knockback-vertical-limit',lim),('knockback-extra-horizontal',eh),('knockback-extra-vertical',ev)]:
    s=re.sub(r'(\n  %s: )[0-9.]+'%re.escape(k), r'\g<1>%s'%val, s, count=1)
open(f,'w').write(s)
PY
grep -A7 "^old-player-knockback:" $f | tr '\n' ' '; echo
/tmp/rig/cmd.sh "ocm reload"
