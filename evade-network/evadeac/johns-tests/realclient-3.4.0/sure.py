import re,sys
for n in sys.argv[1:]:
    t={int(a):float(b) for a,b in re.findall(r'TRUE #(\d+) (-?[\d.]+)',open(f'/tmp/inst/{n}/client.log',errors='replace').read())}
    s=re.sub(r'\x1b\[[0-9;]*m','',open('/tmp/srv/evade2/server.log',errors='replace').read())
    m=[(int(a),float(r),float(c)) for a,r,c in re.findall(r'\[exact\] '+n+r' #(\d+) miss [\d.]+ reach ([\d.]+) sure ([\d.]+)',s)]
    m=[x for x in m if t.get(x[0],-1)>0]; h=[x for x in m if x[2]<9]
    e=sorted(c-t[k] for k,r,c in h)
    print(n,'hits',len(t),'judged',len(m),'on the exact spot',len(h),'| within .01:',sum(abs(x)<.01 for x in e),'error min %.3f max %.3f'%(e[0],e[-1]) if e else '','| longest true',sorted(t[k] for k,_,_ in m)[-3:],'sure',sorted(x[2] for x in h)[-3:],'old way',sorted(x[1] for x in m if x[1]<9)[-3:])
