# mkcard.py EVADE.json[,..] GRIM.json[,..] : markdown table of every scenario on both anti-cheats (later files win)
import json,sys
def load(a):
    d={}
    for f in a.split(','):
        for r in json.load(open(f)): d[r['name']]=r
    return d
E,G=load(sys.argv[1]),load(sys.argv[2])
def ev(r): return sorted(k[6:] for k in r['who'] if k.startswith('ALERT')) if r else None
def gr(r): return [f"{k} x{v['n']}" for k,v in sorted(r['who'].items(),key=lambda x:-x[1]['n']) if not k.startswith('SRV')] if r else None
def cell(a): return 'not run' if a is None else ', '.join(a[:3]) if a else '**missed**'
fair=[n for n in E if 'FAIR' in n]; ch=[n for n in E if 'FAIR' not in n]
print(f"| Cheat | EvadeAC | Grim |\n|---|---|---|")
for n in ch: print(f"| {n} | {cell(ev(E[n]))} | {cell(gr(G.get(n)))} |")
e=sum(bool(ev(E[n])) for n in ch); both=[n for n in ch if n in G]
print(f"\nEvadeAC {e}/{len(ch)}; Grim {sum(bool(gr(G[n])) for n in both)}/{len(both)}")
print('EvadeAC missed:',[n for n in ch if not ev(E[n])]); print('Grim missed:',[n for n in both if not gr(G[n])])
print('Fair: EvadeAC alerts',[ (n,ev(E[n])) for n in fair if ev(E[n])],'of',len(fair)); print('Fair: Grim flags',[(n,gr(G[n])) for n in fair if n in G and gr(G[n])])
