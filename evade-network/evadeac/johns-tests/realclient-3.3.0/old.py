# old.py NAME:MODE:CHEAT:MULT:SEC[:reach] ... : older clients OldA (tested) and OldB (partner) on evade2
import sys,time,os,re,glob
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{a}={b}' for a,b in k.items())); os.replace(t,f'/tmp/ctl/{n}')
L='/tmp/srv/evade2/server.log'
def up(x): # 1.8 worlds start at y 0, so the course is built 124 blocks higher
    w=x.split(' ')
    for i in ((2,5) if w[0]=='fill' else (2,)): w[i]=str(int(w[i])+124)
    return ' '.join(w)
if '-world' in sys.argv:
    for x in ["difficulty normal","gamerule spawn_mobs false","gamerule fall_damage false","gamerule keep_inventory true","kill @e[type=!player]","forceload add -32 -32 140 72","forceload add 170 -30 230 30","time set noon"]: c(x)
    for x in ["fill -26 59 -26 26 62 26 dirt","fill -12 58 58 12 63 82 stone","fill -9 59 61 9 63 79 water","fill 150 63 -90 150 63 70 stone",*[f"setblock 150 63 {z} air" for z in range(-88,60,5)],"fill 35 63 -32 140 63 72 grass_block","fill 170 63 -30 230 63 30 grass_block"]: c(x)
    for x in open('/tmp/realbot/course.txt').read().split('\n'):
        if x.strip(): c(up(x))
    for n in ("OldA","OldB"):
        for x in ["gamemode survival {n}","effect give {n} regeneration infinite 100 true","effect give {n} resistance infinite 2 true","effect give {n} saturation infinite 0 true","clear {n}","give {n} dirt 64","item replace entity {n} hotbar.1 with diamond_pickaxe","item replace entity {n} hotbar.2 with golden_apple 64","item replace entity {n} hotbar.3 with bow","item replace entity {n} hotbar.4 with diamond_sword","give {n} arrow 64"]: c(x.format(n=n))
    sys.argv.remove('-world'); time.sleep(3)
for a in sys.argv[1:]:
    p=a.split(':'); mode,cheat,mult,sec=p[0],p[1],p[2] or '1',float(p[3])
    fight=mode in('fight',) or cheat.startswith('aura') or cheat in('hitbox','trigger')
    ctl('OldA',mode='idle'); ctl('OldB',mode='idle')
    if fight: c("tp OldA 200 64 0 0 0"); c("tp OldB 200 64 4 180 0")
    else: c("tp OldA "+("0 64 5" if mode=='walk' else "150 64 66" if mode=='bridge' else "0 63 70" if mode=='pool' else "60 64 0")+" 0 0"); c("tp OldB 210 64 10")
    time.sleep(1.5); z=os.path.getsize(L)
    if mode=='pool': mode='walk'
    x=dict(center='200,0,3' if fight else '0,70,6' if p[0]=='pool' else '0,0,18')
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
