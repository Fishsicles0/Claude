import time
f=open('/tmp/srv/evade2/in.fifo','w')
def c(x): f.write(x+'\n'); f.flush()
for i in range(6):
    open('/tmp/ctl/delay','w').write(['20','400'][i%2])
    for p in('OldA','OldB'): c(f"execute in minecraft:the_nether run tp {p} 0 128 0")
    time.sleep(3)
    for p,x in(('OldA',60),('OldB',82)): c(f"execute in minecraft:overworld run tp {p} {x} -60 0")
    time.sleep(3)
    c("kill OldA"); c("kill OldB"); time.sleep(5)
open('/tmp/ctl/delay','w').write('20')
