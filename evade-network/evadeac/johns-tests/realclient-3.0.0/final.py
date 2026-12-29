# final.py : EvadeAC (final run, later files win) against Grim (caught in either of two full runs counts)
import json,sys
def L(f):
    try: return {r['name']:r for r in json.load(open(f))}
    except Exception: return {}
E=L('/tmp/res-evade-final.json'); E.update(L('/tmp/res-evade-finalB.json'))
G1,G2=L('/tmp/res-grim-full.json'),L('/tmp/res-grim-full2.json')
# reruns of tests whose setup was wrong: only the rerun counts, on both sides
ER,GR=L('/tmp/res-evade-re.json'),L('/tmp/res-grim-re.json'); E.update(ER); E.update(L('/tmp/res-evade-re2.json'))
for n in GR:
    if 'FAIR' in n: G1[n+'#']=GR[n]
    else: G1[n]=GR[n]; G2.pop(n,None)
def merge(rs,side):
    d={}
    for r in rs:
        for k,v in (r or {}).get(side,{}).items() if isinstance((r or {}).get(side),dict) else []: d[k]=max(d.get(k,0),v['n'])
    return d
def ev(n): return sorted((k[6:] for k in E[n]['who'] if k.startswith('ALERT')))
def gr(n): return [k for k,_ in sorted(merge([G1.get(n),G2.get(n),G1.get(n+'#')],'who').items(),key=lambda x:-x[1]) if not k.startswith('SRV') and k!='TimerLimit' and k!='TickTimer']
def kicked(n): return any(k.startswith('SRV') and 'lost connection' in k or 'Invalid' in k or 'Hacking' in k for k in E[n]['who'])
G=set(G1)|set(G2); ch=[n for n in E if 'FAIR' not in n]; fair=[n for n in E if 'FAIR' in n]
c=lambda a:', '.join(a[:3]) or '**nothing**'
print('| Test | EvadeAC 3.0.0 | Grim 2.3.75 |\n|---|---|---|')
for n in ch: print(f'| {n} | {c(ev(n))} | {c(gr(n)) if n in G else "not run"} |')
for n in fair: print(f'| {n} | {c(ev(n)) if ev(n) else "quiet"} | {c(gr(n)) if gr(n) else ("quiet" if n in G else "not run")} |')
print(f'\nCHEATS {len(ch)}: EvadeAC {sum(bool(ev(n)) for n in ch)}, Grim {sum(bool(gr(n)) for n in ch)}')
print('EvadeAC missed',[(n,'server kicked' if kicked(n) else '') for n in ch if not ev(n)]); print('Grim missed',[n for n in ch if not gr(n)])
print('FAIR',len(fair),'EvadeAC alerts',[(n,ev(n)) for n in fair if ev(n)],'Grim',[(n,gr(n)) for n in fair if gr(n)])
