"""music.py <trailer|short_a|short_b|short_c|...>: arranges one soundtrack from synth.py, cut to the picture.
130 BPM, F minor. One beat = 27.69 frames at 60 fps. Cue times come from tools/cues.json, which the video reads too."""
import json, sys, os
from synth import *
here = os.path.dirname(__file__)
BPM = 130; B = 60 / BPM; BAR = 4 * B
CH = [[53, 56, 60, 63], [49, 56, 60, 65], [51, 55, 58, 65], [48, 55, 58, 63]]      # Fm7 Dbmaj7 Eb Cm7
ROOT = [29, 25, 27, 24]

KIT = 'garage'
PATTERN = {  # beats of the kick (even bars, odd bars) and of the clap
    'garage': (((0, 2.5), (0, 1.75, 2.5)), (1, 3)),        # two-step
    'four': (((0, 1, 2, 3), (0, 1, 2, 3)), (1, 3)),         # club, straight
    'half': (((0, 1.5), (0, .75, 2.75)), (2,)),             # slow and heavy
}
def groove(m, a, b, lvl=1., hats=True, perc=True, drop_last=False):
    """Kick and clap from PATTERN, shuffled hats on top."""
    kicks = []; bars = int(round((b - a) / BAR + .49)); sw = .16 * B / 2
    for i in range(bars):
        s = a + i * BAR
        for k in PATTERN[KIT][0][i % 2]:
            at = s + k * B
            if at < b - .02 and not (drop_last and at > b - B): m.add('drums', kick(), at, .95 * lvl); kicks.append(at)
        for k in PATTERN[KIT][1]:
            at = s + k * B
            if at < b - .02: m.add('drums', clap(), at, .8 * lvl)
        if hats:
            for q in range(16):
                at = s + q * B / 4 + (sw if q % 2 else 0)
                if at >= b - .02: break
                if q % 4 == 2: m.add('hats', hat(True, .2), at, .55 * lvl)
                elif q % 4 != 0 or q == 0: m.add('hats', hat(False, -.3 if q % 2 else .3), at, (.5 if q % 2 else .8) * lvl)
        if perc:
            for q in (3, 6, 11, 14):
                at = s + q * B / 4 + (sw if q % 2 else 0)
                if at < b - .02: m.add('hats', rim(), at, .5 * lvl)
    return kicks
def bassline(m, a, b, lvl=1.):
    i = 0
    while a + i * BAR < b - .05:
        r = ROOT[i % 4]; s = a + i * BAR
        for k, d, o in ((0, .7, 12), (.75, .4, 12), (1.5, .6, 24), (2.5, .7, 12), (3.25, .3, 19), (3.6, .35, 24)):
            at = s + k * B
            if at < b - .05: m.add('bass', bass(r + o, min(d * B, b - at)), at, .8 * lvl)
        i += 1
def chords(m, a, b, lvl=1., cut=2600):
    i = 0
    while a + i * BAR < b - .05:
        for k in (.5, 1.75, 3.0) if i % 2 == 0 else (.5, 2.0, 2.75):
            at = a + i * BAR + k * B
            if at < b - .05: m.add('music', stab(CH[i % 4], .7, cut), at, .9 * lvl)
        i += 1
def arp(m, a, b, lvl=1.):
    q = 0
    while a + q * B / 2 < b - .05:
        c = CH[int(q // 8) % 4]
        m.add('music', pluck(c[[0, 2, 3, 1, 2, 3, 1, 2][q % 8]] + 12, .5, .35 * (-1) ** q), a + q * B / 2, .55 * lvl); q += 1

CH0, ROOT0 = [c[:] for c in CH], ROOT[:]
ORDER = {'home': (0, 1, 2, 3), 'lift': (1, 2, 0, 3), 'dark': (0, 0, 1, 3)}
def build(name):
    """Cue times are frames, or beats when the cue has "unit": "beat". "key" moves it up or down in semitones."""
    global KIT, CH, ROOT
    cue = json.load(open(os.path.join(here, 'cues.json')))[name]
    if cue.get('unit') == 'beat':
        fr = lambda n: round(n * 3600 / BPM)
        cue['frames'] = fr(cue['beats'])
        cue['sections'] = [[fr(a), fr(b), k] for a, b, k in cue['sections']]
        cue['fx'] = [[fr(c[0])] + c[1:3] + ([fr(c[3])] if len(c) > 3 else []) for c in cue['fx']]
    KIT = cue.get('kit', 'garage'); o = ORDER[cue.get('order', 'home')]; up = cue.get('key', 0)
    CH = [[n + up for n in CH0[i]] for i in o]; ROOT = [ROOT0[i] + up for i in o]
    end = cue['frames'] / 60; m = Mix(end); F = lambda f: f / 60
    kicks = []
    for sec in cue['sections']:
        a, b, kind = F(sec[0]), F(sec[1]), sec[2]
        if kind == 'intro': m.add('music', pad(CH[0], b - a + .3, 600), a, .9)
        if kind in ('main', 'light'):
            L = 1 if kind == 'main' else .85
            kicks += groove(m, a, b, L, perc=kind == 'main'); bassline(m, a, b, L); chords(m, a, b, .9 * L, 2600 if kind == 'main' else 1500)
            if kind == 'main': arp(m, a, b, .8)
        if kind == 'break':
            m.add('music', pad(CH[1], (b - a) / 2 + .2, 1100), a, 1.1); m.add('music', pad(CH[2], (b - a) / 2 + .1, 1300), a + (b - a) / 2, 1.1); arp(m, a, b, .9)
        if kind == 'out':
            m.add('music', stab([n + up for n in (41, 53, 56, 60, 63, 68)], 2.6, 3000, 1.5), a, 1.3); m.add('bass', bass(29 + up, min(1.6, b - a)), a, .8); m.add('music', pad([n + up for n in CH0[0]], b - a, 800), a, .8)
    fx = {'impact': impact, 'whoosh': whoosh, 'tick': tick, 'glass': glassbreak, 'key': key, 'kick': kick, 'clap': clap}
    for i, c in enumerate(cue['fx']):
        f, k, g = F(c[0]), c[1], (c[2] if len(c) > 2 else 1.)
        if k == 'riser': d = F(c[3]); m.add('fx', riser(d), f - d, g)
        elif k == 'sub': m.add('fx', impact(1.1, 70, 30), f, g)
        elif k == 'on' or k == 'off': m.add('ui', toggle(k == 'on'), f, g)
        elif k == 'key': m.add('ui', key(i), f, g)
        elif k == 'whoosh': m.add('fx', whoosh(), f - .2, g)
        elif k == 'count':
            n = int(c[3] / 60 * 22)
            for q in range(n): m.add('ui', tick(1500 + 1900 * q / n, .5), f + (1 - (1 - q / n) ** .55) * c[3] / 60, g)
        else: m.add('fx' if k not in ('tick',) else 'ui', fx[k](), f, g)
    m.duck('bass', kicks, .8, .13); m.duck('music', kicks, .5, .16)
    if 'music' in m.b: m.b['music'] = reverb(m.b['music'], 1.3, 4600, mix=.2)[:m.n]
    m.out(os.path.join(here, '..', 'public', 'audio', name + '.wav'), {**dict(drums=.85, hats=.5, bass=.62, music=.62, fx=.62, ui=.8), **cue.get('gains', {})}, cue.get('lufs', -14))
if __name__ == '__main__':
    for n in sys.argv[1:]: build(n)
