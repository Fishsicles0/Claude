# server position AFTER its step against what the client has at the end of the same tick
import re,statistics as q
log=open('/tmp/inst/OldA/client.log',errors='replace').read()
C={}
for me,a,b,c in re.findall(r'TK me (\S+ \S+ \S+) en (\S+) (\S+) (\S+)',log): C.setdefault(me,[]).append((float(a),float(b),float(c)))
s=re.sub(r'\x1b\[[0-9;]*m','',open('/tmp/srv/evade2/server.log',errors='replace').read())
S=re.findall(r'\[st\] OldA (\d+) me (\S+ \S+ \S+) st (\d) r (\S+) (\S+) (\S+) t (\S+) (\S+) (\S+)',s)
d=lambda a,b:sum((x-y)**2 for x,y in zip(a,b))**.5
o=[];prev=0;first=[]
for n,me,st,*v in S:
    if not 1<=len(C.get(me,[]))<=2: continue   # standing still: tick can't be matched
    r=[float(x) for x in v[:3]];t=[float(x) for x in v[3:]];st=int(st)
    if st: r=[a+(b-a)/st for a,b in zip(r,t)]
    e=min(d(r,p) for p in C[me]); o.append(e)
    if e>.02 and prev<=.02: first.append((n,me,st,round(e,3)))
    prev=e
o2=sorted(o);print(len(o),'ticks; within .01:',sum(x<.01 for x in o),'median %.3f p90 %.3f p99 %.3f max %.3f'%(q.median(o),o2[int(len(o)*.9)],o2[int(len(o)*.99)],o2[-1]))
print('errors start at',len(first),first[:12])
