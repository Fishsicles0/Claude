"""Builds mc26.tiny: Minecraft 1.21.11's intermediary names mapped to what each class and member is called in 26.3,
for Loom's migrateMappings (Mercury) to rewrite the shared sources into 26.3 names. Inputs: Loom's Mojang-names
mappings for 1.21.11, classes.txt ("old new" per line), and member renames ("owner old new desc-in-new-names") from
members.txt and extract.txt (made with scripts/mixincheck/ApiDiff.java and checked by hand)."""
import sys, re, collections, os
here = os.path.dirname(os.path.abspath(__file__))
src, out = sys.argv[1], sys.argv[2]
moves = {}
for l in open(os.path.join(here, 'classes.txt')):
    p = l.split()
    if len(p) == 2: moves[p[0]] = p[1]
def mv(c):
    if c in moves: return moves[c]
    if '$' in c:
        outer, rest = c.split('$', 1)
        if outer in moves: return moves[outer] + '$' + rest
    return c
lines = open(src).read().split('\n')
cls_named = {}  # official -> named
cur = None
for l in lines:
    p = l.split('\t')
    if p[0] == 'c': cls_named[p[1]] = p[3]
def desc_named(d):
    return re.sub(r'L([^;]+);', lambda g: 'L' + mv(cls_named.get(g.group(1), g.group(1))) + ';', d)
props = collections.defaultdict(collections.Counter)
wanted = collections.defaultdict(list)
for f in ('members.txt', 'extract.txt'):
    for l in open(os.path.join(here, f)):
        p = l.split()
        if len(p) == 4: wanted[(p[0], p[1])].append((p[3], p[2]))
for l in lines:
    p = l.split('\t')
    if p[0] == 'c': cur = p[3]
    elif len(p) > 5 and p[1] == 'm':
        key = (cur, p[5])
        if key in wanted:
            d = desc_named(p[2])
            for (wd, new) in wanted[key]:
                if wd == d: props[p[4]][new] += 1
rename = {k: v.most_common(1)[0][0] for k, v in props.items()}
res = []
for l in lines:
    p = l.split('\t')
    if p[0] == 'c': p[3] = mv(p[3])
    elif len(p) > 5 and p[1] == 'm' and p[4] in rename: p[5] = rename[p[4]]
    res.append('\t'.join(p))
open(out, 'w').write('\n'.join(res))
print(len(rename), 'methods renamed;', sum(1 for l in res if l.startswith('c\t')), 'classes')
