"""Translates Yarn names (1.21.11) to Mojang names via the shared official names. Usage:
   yarn2moj.py <yarn tiny> <mojang tiny> 'Lowner;name(desc)'   or   yarn2moj.py ... owner 'name(desc)'"""
import sys, re
def load(p):
    cls, meth, fld = {}, {}, {}
    cur = None
    for line in open(p):
        parts = line.rstrip('\n').split('\t')
        if parts[0] == 'c': cur = parts[1]; cls[parts[1]] = parts[3]
        elif len(parts) > 1 and parts[0] == '' and parts[1] == 'm': meth[(cur, parts[3], parts[2])] = parts[5]
        elif len(parts) > 1 and parts[0] == '' and parts[1] == 'f': fld[(cur, parts[3])] = parts[5]
    return cls, meth, fld
yc, ym, yf = load(sys.argv[1]); mc, mm, mf = load(sys.argv[2])
yinv = {v: k for k, v in yc.items()}
def cdesc(d, m):  # official desc -> named desc
    return re.sub(r'L([^;]+);', lambda g: 'L' + m.get(g.group(1), g.group(1)) + ';', d)
def odesc(d):  # yarn desc -> official desc
    return re.sub(r'L([^;]+);', lambda g: 'L' + yinv.get(g.group(1), g.group(1)) + ';', d)
# reverse lookup yarn (owner,name,desc) -> official
yrev = {}
for (o, n, d), named in ym.items(): yrev.setdefault((yc.get(o, o), named), []).append((o, n, d))
yfrev = {}
for (o, n), named in yf.items(): yfrev.setdefault((yc.get(o, o), named), []).append((o, n))
def supers(o): return [o]
def tr(owner_y, spec):
    oo = yinv.get(owner_y, owner_y)
    if ':' in spec:
        n = spec.split(':')[0]
        for (o, on) in yfrev.get((owner_y, n), []): return mc.get(o, o), mf.get((o, on), n) + ':' + cdesc(odesc(spec.split(':',1)[1]), mc)
        return None
    n, d = (spec.split('(', 1)[0], '(' + spec.split('(', 1)[1]) if '(' in spec else (spec, None)
    hits = []
    for (o, on, od) in yrev.get((owner_y, n), []):
        if d is None or odesc(d) == od: hits.append((mc.get(o, o), mm.get((o, on, od), n) + (cdesc(od, mc) if d else '')))
    return hits
a = sys.argv[3:]
if len(a) == 1:
    s = a[0]; owner = s[1:s.index(';')]; print(tr(owner, s[s.index(';') + 1:]))
else: print(tr(a[0], a[1]))
