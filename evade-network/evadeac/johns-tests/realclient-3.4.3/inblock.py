# stuck in blocks while walking: sand on the head, stone placed on them, teleports into stone
import sys,time,random
exec(open('/tmp/rt/both.py').read().split("for a in sys.argv")[0])
z=os.path.getsize(L); R=random.Random(3)
for n in('OldA','OldB'): ctl(n,mode='circle',center='0,0,18')
for i in range(12):
    for n in('OldA','OldB'):
        c(f'tp {n} {[60,75][n=="OldB"]+R.random():.3f} 64 {[0,25][n=="OldB"]+R.random():.3f}')
    time.sleep(1.2)
    for n in('OldA','OldB'):
        b=['stone','sand','glass'][i%3]
        c(f'execute at {n} run setblock ~ ~ ~ {b} keep'); 
        if i%2: c(f'execute at {n} run setblock ~ ~1 ~ {b} keep')
    time.sleep(2)
    for n in('OldA','OldB'): c(f'execute at {n} run fill ~-4 64 ~-4 ~4 66 ~4 air replace {b}')
for n in('OldA','OldB'): ctl(n,mode='idle')
time.sleep(1); h=open(L,errors='replace'); h.seek(z); t=re.sub(r'\x1b\[[0-9;]*m','',h.read()); al={}
for x in re.finditer(r'(Old[AB]) failed (.+?) \(',t): al[x[1]+' '+x[2]]=al.get(x[1]+' '+x[2],0)+1
print('inblock',al)
