# old.py NAME:MODE:CHEAT:MULT:SEC[:reach] ... : older clients OldA (tested) and OldB (partner) on evade2
import sys,time,os,re,glob
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{a}={b}' for a,b in k.items())); os.replace(t,f'/tmp/ctl/{n}')
L='/tmp/srv/evade2/server.log'
if '-world' in sys.argv:
    for x in ["difficulty normal","gamerule spawn_mobs false","gamerule fall_damage false","gamerule keep_inventory true","kill @e[type=!player]","forceload add -32 -32 140 72","forceload add 170 -30 230 30","time set noon"]: c(x)
    for x in open('/tmp/realbot/course.txt').read().split('\n'):
        if x.strip(): c(x)
    for n in ("OldA","OldB"):
        for x in ["gamemode survival {n}","effect give {n} regeneration infinite 100 true","effect give {n} resistance infinite 2 true","effect give {n} saturation infinite 0 true","give {n} diamond_sword"]: c(x.format(n=n))
    sys.argv.remove('-world'); time.sleep(3)
for a in sys.argv[1:]:
    p=a.split(':'); mode,cheat,mult,sec=p[0],p[1],p[2] or '1',float(p[3])
    fight=mode in('fight',) or cheat.startswith('aura') or cheat in('hitbox','trigger')
    ctl('OldA',mode='idle'); ctl('OldB',mode='idle')
    if fight: c("tp OldA 200 -60 0 0 0"); c("tp OldB 200 -60 4 180 0")
    else: c("tp OldA "+("0 -60 5" if mode=='walk' else "60 -60 0")+" 0 0"); c("tp OldB 210 -60 10")
    time.sleep(1.5); z=os.path.getsize(L)
    x=dict(center='200,0,3' if fight else '0,0,18')
    if len(p)>4 and p[4]: x['reach']=p[4]
    if len(p)>5: x['click']=p[5]
    ctl('OldA',mode=mode,cheat=cheat,mult=mult,**x)
    if fight: ctl('OldB',mode='idle' if len(p)>4 and p[4] else 'fight',center='200,0,3')
    time.sleep(sec)
    h=open(L,errors='replace'); h.seek(z); t=re.sub(r'\x1b\[[0-9;]*m','',h.read())
    al={}
    for m in re.finditer(r'(Old[AB]) failed (.+?) \(',t): al[m[1]+' '+m[2]]=al.get(m[1]+' '+m[2],0)+1
    print(a,'|',al,flush=True)
ctl('OldA',mode='idle'); ctl('OldB',mode='idle')
