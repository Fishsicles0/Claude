import sys,time,threading,json,re,os,glob
exec(open('/tmp/rt/scen.py').read())
srv,out=sys.argv[1],sys.argv[2]; only=sys.argv[3] if len(sys.argv)>3 and sys.argv[3]!='-' else None
px={"evade2":"X"}.get(srv) or {'evade':'E','grim':'G'}[srv.split('-')[0]]
if len(sys.argv)>4: px=sys.argv[4]
N={'A':'CheatA'+px,'B':'CheatB'+px,'P':'Fair'+px}
lock=threading.Lock(); fifo=open(f'/tmp/srv/{srv}/in.fifo','w')
def cmd(c):
    with lock: fifo.write(c+'\n'); fifo.flush()
def ctl(n,**k):
    t=f'/tmp/ctl/{n}.t'; open(t,'w').write('\n'.join(f'{a}={b}' for a,b in k.items())); os.replace(t,f'/tmp/ctl/{n}')
def logs():
    r=[f'/tmp/srv/{srv}/server.log']
    r+=glob.glob(f'/tmp/srv/{srv}/plugins/EvadeAC/flags/*.log'); return r
def sizes(): return {f:os.path.getsize(f) for f in logs()}
def new(z):
    o=[]
    for f in logs():
        with open(f,errors='replace') as h: h.seek(z.get(f,0)); o+=[('flag' if '/flags/' in f else 'log',l.strip()) for l in h]
    return o
res=[]
def clean(l): return re.sub(r'\x1b\[[0-9;]*m','',l)
def summarize(who,lines):
    d={}
    for src,l in lines:
        l=clean(l)
        if who not in l: continue
        if src=='flag':
            m=re.match(r'\S+ (\S+) (\S+) vl=([\d.]+) (.*)',l)
            if m and m[1]==who: e=d.setdefault(m[2],{'n':0,'vl':0,'ex':m[4],'alert':False}); e['n']+=1; e['vl']=float(m[3])
        elif srv.startswith('grim'):
            m=re.search(who+r' (?:failed|flagged|.*?) ?(\w+)',l)
            if 'failed' in l:
                m=re.search(who+r' failed (.+?)(?: \(x?(\d+)\)| x(\d+))(.*)',l); k=m[1] if m else l[-80:]
                e=d.setdefault(k,{'n':0,'ex':(m[4] if m else '')[:100],'alert':False}); e['n']+=1
        elif 'failed' in l and 'EvadeAC' in l:
            m=re.search(who+r' failed (.+?) \(',l)
            if m: d.setdefault('ALERT '+m[1],{'n':0})['n']+=1
        if src=='log' and ('Kicked' in l or 'lost connection' in l or 'moved too quickly' in l or 'moved wrongly' in l): d.setdefault('SRV '+l[-60:],{'n':0})['n']+=1
    return d
import subprocess
PORT={'evade':25599,'grim':25600,'evade2':25601}[srv]
def online(n):
    last=None
    for l in open(f'/tmp/srv/{srv}/server.log',errors='replace'):
        if n+' joined the game' in l: last=True
        elif n+' left the game' in l: last=False
    return bool(last)
def ensure(n):
    if online(n): return
    for k in range(2):
        subprocess.run(['/tmp/rt/kc.sh',n]); time.sleep(1); subprocess.run(['/tmp/rt/rc2.sh',n,str(PORT)],stdin=subprocess.DEVNULL,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        t=time.time()
        while time.time()-t<150 and not online(n): time.sleep(2)
        if online(n):
            time.sleep(5)
            for c in ["effect give {n} regeneration infinite 100 true","effect give {n} resistance infinite 2 true","gamemode survival {n}","effect give {n} saturation infinite 0 true"]: cmd(c.format(n=n))
            return
    print('!! could not bring back',n,flush=True)
skip=set()
if os.environ.get('RESUME'):
    res=json.load(open(out)); skip={r['name'] for r in res}
def lane(L):
    n=N[L]
    for x in S:
        if x['lane']!=L or (only and not re.search(only,x['name'])) or x['name'] in skip: continue
        ctl(n,mode='idle'); ensure(n); time.sleep(.5)
        if L=='B': ensure(N['P'])
        if L=='A':
            for c in A0: cmd(c.format(n=n))
            cmd(f'effect give {n} resistance infinite 2 true')
            cmd('kill @e[type=armor_stand]')
        else:
            for c in ["clear {n}","item replace entity {n} weapon.offhand with air","tp {n} 200 -60 0 0 0"]: cmd(c.format(n=n))
            cmd(f"tp {N['P']} 200 -60 4 180 0")
        time.sleep(.8)
        for c in x['setup']: cmd(c.format(n=n))
        time.sleep(1.4); z=sizes()
        ctl(n,mode=x['mode'],cheat=x['cheat'],mult=x['mult'],**x['x'])
        if L=='B': ctl(N['P'],mode=x['x'].get('partner','fight'),center='200,0,3')
        t=time.time(); k=t
        while time.time()-t<x['sec']:
            time.sleep(.25)
            if x['every'] and time.time()-k>=x['every'][0]:
                k=time.time()
                for c in x['every'][1]: cmd(c.format(n=n))
        ln=new(z); d=summarize(n,ln); f=summarize(N['P'],ln) if L=='B' else {}
        with lock:
            res.append(dict(name=x['name'],lane=L,who=d,partner=f)); json.dump(res,open(out,'w'),indent=1)
        print(x['name'],'|',{a:(b['n'] if b['n']>1 or a.startswith('ALERT') else 1) for a,b in d.items()},'| partner',{a:b['n'] for a,b in f.items()} if f else '',flush=True)
    ctl(n,mode='idle')
def world():
    for c in ["difficulty normal","gamerule spawn_mobs false","gamerule doMobSpawning false","gamerule fall_damage false","gamerule fallDamage false","gamerule keep_inventory true","gamerule keepInventory true","time set noon","kill @e[type=!player]","worldborder set 100000"]: cmd(c)
    for c in open('/tmp/realbot/course.txt').read().split('\n'):
        if c.strip(): cmd(c)
    for x0,z0,x1,z1 in [(-32,-32,140,72),(170,-30,230,30)]: cmd(f'forceload add {x0} {z0} {x1} {z1}')
    time.sleep(2)
    for c in ["fill 40 -60 -40 90 -58 -40 stone","fill 60 -60 40 66 -40 40 stone","fill 64 -60 39 64 -40 39 ladder[facing=north]",
      "fill 79 -60 3 81 -60 12 stone","fill 83 -60 3 85 -59 12 stone","fill 96 -60 -6 104 -58 30 cobweb","fill 112 -61 -20 128 -63 30 water","fill 62 -60 40 58 -58 40 stone","setblock 60 -43 0 stone","fill 56 -50 -6 64 -50 -1 stone","fill 55 -51 20 65 -51 30 stone","fill 55 -53 20 65 -53 30 stone","fill 180 -61 -20 220 -61 20 grass_block"]: cmd(c)
    for n in N.values():
        for c in ["effect give {n} regeneration infinite 100 true","effect give {n} resistance infinite 2 true","gamemode survival {n}","effect give {n} saturation infinite 0 true"]: cmd(c.format(n=n))
    cmd(f"give {N['P']} diamond_sword"); cmd(f"spawnpoint {N['B']} 200 -60 0"); cmd(f"spawnpoint {N['P']} 200 -60 4"); cmd(f"spawnpoint {N['A']} 60 -60 0")
world(); time.sleep(2); ctl(N['P'],mode='fight')
T=[threading.Thread(target=lane,args=(l,)) for l in os.environ.get('LANES','AB')]
[t.start() for t in T]; [t.join() for t in T]
ctl(N['P'],mode='idle'); print('DONE')
