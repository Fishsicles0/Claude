# fair 1.8 player hit once a second everywhere, also in a tight box and under a ceiling
import subprocess,sys,time,threading
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
stop=False
def hits():
    while not stop:
        c("execute at OldA run tp OldB ^ ^ ^2.5"); c("damage OldA 1 minecraft:player_attack by OldB"); time.sleep(1.1)
c("fill 80 64 -4 84 68 0 air"); c("fill 81 64 -3 83 66 -1 stone"); c("fill 82 64 -2 82 65 -2 air") # closed box 1x1x2
threading.Thread(target=hits,daemon=True).start()
subprocess.run(['python3','-I','/tmp/rt/old.py']+sys.argv[1:])
def st(n):
    return open('/tmp/srv/evade2/server.log',errors='replace').read().count('OldA')
for nm,pos,s in [('box 1x1x2','82.5 64 -1.5',14),('open idle','60 64 0',14)]:
    import re; L=open('/tmp/srv/evade2/server.log',errors='replace'); L.seek(0,2)
    e=time.time()+s
    while time.time()<e:
        if nm!='open idle' or e-time.time()>s-1: c("tp OldA "+pos) if time.time()>e-s and e-time.time()>s-.6 else None
        time.sleep(.5)
    print(nm,'|',re.findall(r'OldA\S* failed [^(]+',re.sub(r'\x1b\[[0-9;]*m','',L.read())),flush=True)
stop=True
