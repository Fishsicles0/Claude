"""Minecraft 1.21.11's names -> an older version's names, for Loom's migrateMappings. Fabric's intermediary ids are the
same in every version, so this is exact: a class or member that both versions have gets the older version's name, one
the older version lacks keeps its 1.21.11 name (and then fails to compile, which is what we want to see).
Usage: make_tiny.py <1.21.11 mappings.tiny> <older mappings.tiny> <out>"""
import sys
new, old, out = sys.argv[1:4]
names = {}
for l in open(old):
    p = l.rstrip('\n').split('\t')
    if p[0] == 'c': names[p[2]] = p[3]
    elif len(p) > 5 and p[1] in 'mf': names[p[4]] = p[5]
res, n = [], 0
for l in open(new):
    p = l.rstrip('\n').split('\t')
    if p[0] == 'c' and p[2] in names:
        n += p[3] != names[p[2]]; p[3] = names[p[2]]
    elif len(p) > 5 and p[1] in 'mf' and p[4] in names and names[p[4]] != p[4]:
        n += p[5] != names[p[4]]; p[5] = names[p[4]]
    res.append('\t'.join(p))
open(out, 'w').write('\n'.join(res) + '\n')
print(n, 'names differ')
