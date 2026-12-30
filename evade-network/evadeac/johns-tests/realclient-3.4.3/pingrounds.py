# constant fake ping (600 ms on every answer), no teleport during the round: how long until the alert?
import sys
exec(open('/tmp/rt/both.py').read().split("for a in sys.argv")[0])
for n,x in(('OldA',60),('OldB',75)): c(f'tp {n} {x} 64 0')
time.sleep(3); z=os.path.getsize(L); t0=time.time(); seen={'OldA':[],'OldB':[]}
for n in seen: ctl(n,mode='circle',cheat='pingspoof',mult=1,center='0,0,18')
while time.time()-t0<float(sys.argv[1]):
    time.sleep(1); h=open(L,errors='replace'); h.seek(z); t=re.sub(r'\x1b\[[0-9;]*m','',h.read()); z=os.path.getsize(L)
    for x in re.finditer(r'(Old[AB]) failed (.+?) \(',t): seen[x[1]].append((round(time.time()-t0),x[2]))
print(seen)
for n in seen: ctl(n,mode='idle')
