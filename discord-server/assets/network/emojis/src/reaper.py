import json, sys
src=open('/tmp/emo2/v2.py').read().split("LOGOS = {")[0]
ns={}; exec(src, ns)
DEFS, CSS, text3d = ns['DEFS'], ns['CSS'], ns['text3d']
EP = ns['EP']
X = '''<defs>
<filter id="stk2" x="-30%" y="-30%" width="160%" height="160%">
 <feMorphology in="SourceAlpha" operator="dilate" radius="2.4" result="d1"/>
 <feFlood flood-color="#0a0204"/><feComposite in2="d1" operator="in" result="a"/>
 <feMorphology in="SourceAlpha" operator="dilate" radius="4.2" result="d2"/>
 <feFlood flood-color="#f2eaeb"/><feComposite in2="d2" operator="in" result="b"/>
 <feMorphology in="SourceAlpha" operator="dilate" radius="4.21" result="d3"/>
 <feFlood flood-color="#0a0204"/><feComposite in2="d3" operator="in" result="c"/>
 <feGaussianBlur in="d3" stdDeviation="3" result="bl"/><feOffset in="bl" dy="3" result="ob"/>
 <feFlood flood-color="#000" flood-opacity=".6"/><feComposite in2="ob" operator="in" result="sh"/>
 <feMerge><feMergeNode in="sh"/><feMergeNode in="c"/><feMergeNode in="b"/><feMergeNode in="a"/><feMergeNode in="SourceGraphic"/></feMerge>
</filter>
<radialGradient id="moon" cx=".42" cy=".38" r=".7"><stop offset="0" stop-color="#ff5a66"/><stop offset=".55" stop-color="#c8152a"/><stop offset="1" stop-color="#5a0710"/></radialGradient>
<linearGradient id="cloak" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#2c1014"/><stop offset=".5" stop-color="#140709"/><stop offset="1" stop-color="#060203"/></linearGradient>
<linearGradient id="cloakR" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#e8283c"/><stop offset=".55" stop-color="#9c0e1e"/><stop offset="1" stop-color="#3e040b"/></linearGradient>
<linearGradient id="blade" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#5a0710"/><stop offset=".6" stop-color="#e11d2e"/><stop offset="1" stop-color="#ff8a94"/></linearGradient>
<radialGradient id="void2" cx=".5" cy=".4" r=".65"><stop offset="0" stop-color="#1c0508"/><stop offset="1" stop-color="#020101"/></radialGradient>
<radialGradient id="aura2" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#ff2a3d" stop-opacity=".8"/><stop offset="1" stop-color="#ff2a3d" stop-opacity="0"/></radialGradient>
<filter id="eye2" x="-100%" y="-300%" width="300%" height="700%"><feGaussianBlur in="SourceGraphic" stdDeviation="2.6" result="b"/>
 <feMerge><feMergeNode in="b"/><feMergeNode in="b"/><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>
</defs>'''

def reaper(cloak="url(#cloak)", rim="#ff3346", back="moon", eye="#ffe9eb", mask="#0b0405"):
    moon = ('<circle cx="64" cy="54" r="50" fill="url(#moon)"/>'
            '<circle cx="44" cy="36" r="7" fill="#000" opacity=".12"/><circle cx="86" cy="70" r="9" fill="#000" opacity=".1"/>'
            '<circle cx="78" cy="28" r="4" fill="#000" opacity=".12"/>') if back == "moon" else \
           '<circle cx="64" cy="58" r="56" fill="url(#aura2)"/>'
    return f'''<g transform="rotate(-8 64 70)">{moon}
<!-- scythe behind -->
<path d="M112 132 L104 6" stroke="#2a0c10" stroke-width="5.5" stroke-linecap="round"/>
<path d="M104 6 C124 4 142 18 146 46 C136 30 122 20 104 18 Z" fill="url(#blade)" stroke="#0a0204" stroke-width="1.5"/>
<path d="M106 9 C124 9 136 20 142 36" fill="none" stroke="#ffd0d4" stroke-width="1.4" stroke-opacity=".85"/>
<!-- cloak / shoulders -->
<path d="M0 134 C4 110 22 96 42 92 L64 100 L86 92 C106 96 124 110 128 134 L118 128 L110 136 L100 128 L90 138 L78 130 L64 140 L50 130 L38 138 L28 128 L18 136 L10 128 Z" fill="{cloak}"/>
<path d="M0 134 C4 110 22 96 42 92" fill="none" stroke="{rim}" stroke-width="2.2" stroke-linecap="round"/>
<path d="M86 92 C106 96 124 110 128 134 L112 134 C108 116 98 104 84 98 Z" fill="#000" opacity=".35"/>
<!-- tall pointed reaper hood -->
<path d="M64 0 C76 12 92 26 100 44 C108 62 108 82 100 96 C92 108 78 114 64 116 C50 114 36 108 28 96 C20 82 20 62 28 44 C36 26 52 12 64 0 Z" fill="{cloak}"/>
<path d="M64 0 C52 12 36 26 28 44 C20 62 20 82 28 96 C24 76 26 56 36 40 C44 26 54 14 64 0 Z" fill="{rim}" opacity=".55"/>
<path d="M64 0 C76 12 92 26 100 44 C108 62 108 82 100 96 C100 74 96 54 86 38 C80 26 72 14 64 0 Z" fill="#000" opacity=".4"/>
<path d="M64 4 C66 20 66 30 64 40" stroke="#000" stroke-opacity=".45" stroke-width="2" fill="none"/>
<!-- face void -->
<path d="M64 36 C80 36 90 48 90 64 C90 82 80 96 64 98 C48 96 38 82 38 64 C38 48 48 36 64 36 Z" fill="url(#void2)"/>
<!-- ninja mask over the lower face -->
<path d="M38 74 C48 80 80 80 90 74 C88 88 78 98 64 100 C50 98 40 88 38 74 Z" fill="{mask}"/>
<path d="M39 75 C50 81 78 81 89 75" fill="none" stroke="{rim}" stroke-width="1.6" stroke-opacity=".8"/>
<!-- eyes -->
<g filter="url(#eye2)">
 <path d="M44 62 L60 66 L58 71 C51 71 46 68 44 65 Z" fill="#ff1f33"/>
 <path d="M84 62 L68 66 L70 71 C77 71 82 68 84 65 Z" fill="#ff1f33"/>
</g>
<path d="M46.5 63.2 L58.6 66.3 L57.4 69.4 C52 69.4 48.4 67.4 46.6 65.2 Z" fill="{eye}"/>
<path d="M81.5 63.2 L69.4 66.3 L70.6 69.4 C76 69.4 79.6 67.4 81.4 65.2 Z" fill="{eye}"/>
<!-- E clasp on the chest -->
<g transform="translate(55 104) scale(.28) translate(9 0) skewX(-16)" fill="#e11d2e" stroke="#0a0204" stroke-width="2"><path d="{EP}"/></g>
</g>'''

S = lambda inner: f'<g filter="url(#stk2)">{inner}</g>'
import re
P = lambda inner, x, y, s: f'<g transform="translate({x} {y}) scale({s})">{re.sub(r"<!-- E clasp.*?</g>", "", inner, flags=re.S)}</g>'
def W(y, face, size=33, depth="#e11d2e", side="#7a0814"):
    sw = (f'<path d="M6 {y+4} C40 {y+16} 90 {y+12} 126 {y-6} C110 {y+14} 70 {y+22} 20 {y+14} Z" fill="url(#red)"/>')
    return sw + f'<g transform="rotate(-6 64 {y})">' + text3d(64, y, size, "EVADE", face, depth=depth, side=side, ls=-1) + '</g>'

def head(cloak="url(#cloak)", rim="#ff3346", mask="#0b0405", eye="#ffe9eb", back=True):
    # reaper head lunging forward, scythe behind, no shoulders
    r = reaper(cloak=cloak, rim=rim, back="none", eye=eye, mask=mask)
    r = re.sub(r"<!-- E clasp.*?</g>", "", r, flags=re.S)
    r = re.sub(r"<!-- cloak / shoulders -->.*?<!-- tall", "<!-- tall", r, flags=re.S)
    r = r.replace('<circle cx="64" cy="58" r="56" fill="url(#aura2)"/>', '')
    return r.replace('rotate(-8 64 70)', 'rotate(-16 64 70)')
def banner(y, fill="url(#red)", edge="#0a0204"):
    return (f'<path d="M-30 {y+10} C6 {y-6} 70 {y-14} 156 {y-34} L138 {y+10} C96 {y+22} 46 {y+28} 4 {y+22} C-10 {y+20} -22 {y+16} -30 {y+10} Z" fill="{edge}"/>'
            f'<path d="M-23 {y+10} C8 {y-2} 70 {y-10} 150 {y-29} L135 {y+6} C94 {y+18} 46 {y+24} 4 {y+18} C-6 {y+16} -16 {y+14} -23 {y+10} Z" fill="{fill}"/>'
            f'<path d="M-23 {y+10} C8 {y-2} 70 {y-10} 150 {y-29}" fill="none" stroke="#ff8a94" stroke-width="1.4" stroke-opacity=".7"/>')
def V(hd, face="url(#sil)", depth="#e11d2e", side="#7a0814", bfill="url(#red)", net=True):
    t = f'<g transform="rotate(-9 64 96) skewX(-4)">' + text3d(61, 106, 47, "EVADE", face, depth=depth, side=side, ls=-1.5) + '</g>'
    n = ('<g transform="rotate(-9 64 116)"><text x="68" y="121" font-family="M" font-style="italic" font-weight="900" font-size="9.5" '
         'letter-spacing="5" text-anchor="middle" fill="#fff">NETWORK</text></g>') if net else ''
    return S(f'<g transform="translate(8 -36) scale(.96)">{hd}</g>' + banner(100, bfill) + t + n)
E3 = ns['e3d']; MARK = ns['mark']; STREAKS = ns['streaks']

LOGOS = {
 "evade_reaper": S(reaper()),
 "evade_reaper_dark": S(reaper(back="aura")),
 "evade_reaper_red": S(reaper(cloak="url(#cloakR)", rim="#ff8a94", back="aura", mask="#14040a")),
 "evade_reaper_glow": S(reaper(back="moon", cloak="url(#cloak)", rim="#ff3346", eye="#ffffff")).replace('fill="url(#moon)"', 'fill="#0d0405" stroke="#e11d2e" stroke-width="3"'),
 "evade_logo": V(head(), net=False),
 "evade_logo_red": V(head(cloak="url(#cloakR)", rim="#ff8a94", mask="#14040a"), face="url(#red)", depth="#3a040a", side="#1a0205", bfill="#0d0405", net=False),
 "evade_network": V(head()),
 "evade": S(MARK(8, 4, 1.62, E3("url(#red)"))) + MARK(8, 4, 1.62, STREAKS("#ff8a94", "#ff4757")),
}
out = {k: f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="-40 -40 208 208" width="128" height="128">{DEFS}{X}{v}</svg>' for k, v in LOGOS.items()}
json.dump({"css": CSS, "icons": out}, open(sys.argv[1], 'w'))
