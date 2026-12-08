#!/usr/bin/env python3
"""Rebuild Evade's menu translations (src/main/resources/assets/evade/evade_lang/<lang>.json).

The JSON files are the source of truth. The hand-made label tables in scripts/i18n/labels/*.tsv (one line per
English text: English, es, pt, de, fr, pl, ru, tab-separated) are applied on top, so a fix in a .tsv wins over
whatever the JSON had. Long descriptions were first drafted with an offline translation model: correct them in the
JSON directly, or add a line to a .tsv.

Run from the repository root:  python3 scripts/i18n/build-lang.py
"""
import glob, json, pathlib, re

LANGS = ['es', 'pt', 'de', 'fr', 'pl', 'ru']
ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / 'src/main/resources/assets/evade/evade_lang'


def display(s):
    return s.replace('Color', 'Colour').replace('color', 'colour')


def sentence(s):
    """"Hide Server Address" -> "Hide server address": the menus show some labels in sentence case."""
    words = []
    for i, w in enumerate(s.split(' ')):
        keep = i == 0 or (len(w) > 1 and w == w.upper()) or any(c.isdigit() for c in w) or (len(w) > 1 and w[1].isupper())
        words.append(w if keep else w.lower())
    return display(' '.join(words))


tables = {l: json.loads((OUT / f'{l}.json').read_text(encoding='utf-8')) if (OUT / f'{l}.json').exists() else {} for l in LANGS}
for f in sorted(glob.glob(str(ROOT / 'scripts/i18n/labels/*.tsv'))):
    for n, line in enumerate(open(f, encoding='utf-8'), 1):
        line = line.rstrip('\n')
        if not line.strip():
            continue
        parts = line.split('\t')
        if len(parts) != 7:
            raise SystemExit(f'{f}:{n}: expected 7 tab-separated columns, found {len(parts)}')
        en, vals = parts[0], parts[1:]
        for l, v in zip(LANGS, vals):
            if v:
                for key in {en, sentence(en), display(en)}:
                    tables[l][key] = v
                if len(en) < 40 and not en.endswith('%'):
                    tables[l][en + ' %'] = v + ' %'   # percent settings show as "Name %"

bad = [(l, k, v) for l in LANGS for k, v in tables[l].items() for ph in re.findall(r'\{\d\}', k) if ph not in v]
for l, k, v in bad:
    print(f'{l}: "{k}" -> "{v}" lost a {{n}} placeholder')
if bad:
    raise SystemExit(1)
for l in LANGS:
    (OUT / f'{l}.json').write_text(json.dumps(dict(sorted(tables[l].items())), ensure_ascii=False, indent=0) + '\n', encoding='utf-8')
    print(l, len(tables[l]))
