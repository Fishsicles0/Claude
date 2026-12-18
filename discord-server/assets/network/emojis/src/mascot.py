import base64, json, sys
sys.path.insert(0,'/tmp/emo2')
import importlib.util
spec=importlib.util.spec_from_file_location('v2','/tmp/emo2/v2.py'); 
src=open('/tmp/emo2/v2.py').read().split("LOGOS = {")[0]
ns={}; exec(src, ns)
DEFS, CSS, text3d, STK = ns['DEFS'], ns['CSS'], ns['text3d'], ns['STK']
EXTRA = '''<defs>
<linearGradient id="hood" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#3a1418"/><stop offset=".55" stop-color="#1a0a0c"/><stop offset="1" stop-color="#0a0405"/></linearGradient>
<linearGradient id="hoodW" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset=".6" stop-color="#d8d2d3"/><stop offset="1" stop-color="#9c9496"/></linearGradient>
<linearGradient id="hoodR" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ff5a68"/><stop offset=".55" stop-color="#c8152a"/><stop offset="1" stop-color="#6a0712"/></linearGradient>
<linearGradient id="wrap" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ff4a5a"/><stop offset=".6" stop-color="#d0142a"/><stop offset="1" stop-color="#7a0814"/></linearGradient>
<linearGradient id="wrapK" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3a1418"/><stop offset="1" stop-color="#0d0607"/></linearGradient>
<radialGradient id="void" cx=".5" cy=".35" r=".7"><stop offset="0" stop-color="#2a0a0e"/><stop offset="1" stop-color="#050203"/></radialGradient>
<filter id="eye" x="-80%" y="-200%" width="260%" height="500%"><feGaussianBlur in="SourceGraphic" stdDeviation="2.4" result="b"/>
 <feMerge><feMergeNode in="b"/><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>
</defs>'''

def ninja(hood="url(#hood)", rim="#7a2a30", wrap="url(#wrap)", eye="#ffffff", eyeglow="#ff2238", tails="url(#wrap)", emblem="#ffffff", body="url(#hood)"):
    return f'''<g transform="rotate(-6 64 64)">
<!-- shoulders / cloak -->
<path d="M2 132 C6 112 22 100 40 96 L64 104 L88 96 C106 100 122 112 126 132 Z" fill="{body}"/>
<path d="M40 96 L64 104 L88 96 L82 132 H46 Z" fill="#000" opacity=".35"/>
<path d="M2 132 C6 112 22 100 40 96" fill="none" stroke="{rim}" stroke-width="2.6" stroke-linecap="round"/>
<!-- headband tails whipping back -->
<path d="M98 40 C114 30 124 20 132 4 C132 22 124 36 106 48 Z" fill="{tails}"/>
<path d="M102 48 C118 46 130 40 140 28 C136 46 122 56 104 56 Z" fill="{tails}" opacity=".85"/>
<!-- hood: angular, peak swept back -->
<path d="M48 10 C62 2 80 -2 104 -6 C96 2 94 8 98 14 C110 26 116 42 115 60 C114 78 106 94 92 104 L64 112 L36 104 C22 94 14 78 13 60 C12 38 26 20 48 10 Z" fill="{hood}"/>
<path d="M48 10 C62 2 80 -2 104 -6 C96 2 94 8 98 14 C86 8 70 8 56 14 C40 22 28 36 22 54 C18 40 30 20 48 10 Z" fill="#fff" opacity=".08"/>
<path d="M26 34 C34 20 46 12 62 7" fill="none" stroke="{rim}" stroke-width="2.6" stroke-linecap="round"/>
<!-- inner hood rim (fabric thickness) -->
<path d="M26 60 C28 40 44 28 64 28 C84 28 100 40 102 60 L102 80 C94 92 34 92 26 80 Z" fill="#000" opacity=".55"/>
<path d="M30 60 C32 43 46 32 64 32 C82 32 96 43 98 60 L98 79 C88 89 40 89 30 79 Z" fill="url(#void)"/>
<!-- headband -->
<path d="M28 48 C44 39 84 39 100 48 L99 57 C84 49 44 49 29 57 Z" fill="{wrap}"/>
<g transform="translate(56.5 41.5) scale(.23) translate(9 0) skewX(-16)" fill="{emblem}"><path d="M14 10h9v44h-9z M25 10h29l-4 9H25z M25 45h25l-4 9H25z M29 27.5h21l-3.5 9H29z"/></g>
<!-- eyes: sharp, angry -->
<g filter="url(#eye)">
 <path d="M34 60 L60 66 L57 72 C47 72 39 68 35 64 Z" fill="{eyeglow}"/>
 <path d="M94 60 L68 66 L71 72 C81 72 89 68 93 64 Z" fill="{eyeglow}"/>
</g>
<path d="M37 61.5 L58 66.4 L56 70 C49 70 42 67.5 38 64.5 Z" fill="{eye}"/>
<path d="M91 61.5 L70 66.4 L72 70 C79 70 86 67.5 90 64.5 Z" fill="{eye}"/>
<path d="M34 57 L60 64" stroke="#050203" stroke-width="3" stroke-linecap="round"/><path d="M94 57 L68 64" stroke="#050203" stroke-width="3" stroke-linecap="round"/>
<!-- face wrap, pointed at the chin -->
<path d="M26 74 C42 84 86 84 102 74 L101 86 C94 100 80 110 64 114 C48 110 34 100 27 86 Z" fill="{wrap}"/>
<path d="M30 80 C46 88 82 88 98 80" fill="none" stroke="#000" stroke-opacity=".3" stroke-width="2"/>
<path d="M40 96 C52 101 76 101 88 96" fill="none" stroke="#000" stroke-opacity=".28" stroke-width="2"/>
<path d="M31 78 C40 84 52 86 62 86" fill="none" stroke="#fff" stroke-opacity=".4" stroke-width="2.2" stroke-linecap="round"/>
</g>'''

def S(inner): return STK(inner)
def place(inner, x, y, s): return f'<g transform="translate({x} {y}) scale({s})">{inner}</g>'
WORD = lambda y, face, size=33: text3d(64, y, size, "EVADE", face, depth="#8f0b18", side="#4a0510", ls=-1)

LOGOS = {
 "evade_ninja": S(ninja()),
 "evade_ninja_dark": S(ninja(hood="url(#hood)", wrap="url(#wrapK)", tails="url(#wrapK)", emblem="#e11d2e", rim="#e11d2e")),
 "evade_ninja_white": S(ninja(hood="url(#hoodW)", body="url(#hoodW)", rim="#ffffff", eye="#ffffff")),
 "evade_ninja_red": S(ninja(hood="url(#hoodR)", body="url(#hoodR)", rim="#ff8a94", wrap="url(#wrapK)", tails="url(#wrapK)", emblem="#e11d2e")),
 "evade_logo": S(place(ninja(), 14, -4, .78)) + S(WORD(110, "url(#sil)")),
 "evade_logo_red": S(place(ninja(hood="url(#hood)", wrap="url(#wrapK)", tails="url(#wrapK)", emblem="#e11d2e", rim="#e11d2e"), 14, -4, .78)) + S(WORD(110, "url(#red)")),
 "evade_network": S(place(ninja(), 22, -8, .66)) + S(WORD(92, "url(#sil)", 31)
                   + '<path d="M18 98h96l-5 18H13z" fill="#14040a"/><path d="M20 100h92l-4 14H16z" fill="url(#red)"/>'
                   + '<text x="63" y="111.5" font-family="M" font-style="italic" font-weight="900" font-size="11.5" letter-spacing="3" text-anchor="middle" fill="#fff">NETWORK</text>'),
}
out = {k: f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="-40 -40 208 208" width="128" height="128">{DEFS}{EXTRA}{v}</svg>' for k, v in LOGOS.items()}
json.dump({"css": CSS, "icons": out}, open(sys.argv[1], 'w'))
