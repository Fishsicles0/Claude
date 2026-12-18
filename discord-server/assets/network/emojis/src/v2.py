import base64, json, sys
FONT = base64.b64encode(open('/tmp/emo/font-montserrat-italic.woff2','rb').read()).decode()
CSS = "@font-face{font-family:M;src:url(data:font/woff2;base64,%s) format('woff2');font-style:italic;font-weight:100 900}" % FONT
EP = ('M14 10h9v44h-9z M25 10h29l-4 9H25z M25 45h25l-4 9H25z M29 27.5h21l-3.5 9H29z')
DEFS = '''<defs>
<linearGradient id="red" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ff7480"/><stop offset=".42" stop-color="#ee2236"/><stop offset="1" stop-color="#a50d1d"/></linearGradient>
<linearGradient id="sil" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset=".5" stop-color="#eae6e7"/><stop offset=".52" stop-color="#cfc8ca"/><stop offset="1" stop-color="#f4f0f1"/></linearGradient>
<linearGradient id="blk2" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5a3036"/><stop offset=".5" stop-color="#2a1316"/><stop offset="1" stop-color="#120809"/></linearGradient>
<linearGradient id="blk" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3b2226"/><stop offset="1" stop-color="#0d0809"/></linearGradient>
<linearGradient id="gloss" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".6"/><stop offset=".45" stop-color="#fff" stop-opacity=".08"/><stop offset=".46" stop-color="#fff" stop-opacity="0"/></linearGradient>
<radialGradient id="aura" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#ff2a3d" stop-opacity=".9"/><stop offset=".6" stop-color="#e11d2e" stop-opacity=".35"/><stop offset="1" stop-color="#e11d2e" stop-opacity="0"/></radialGradient>
<radialGradient id="disc" cx=".5" cy=".38" r=".7"><stop offset="0" stop-color="#4a1018"/><stop offset=".7" stop-color="#140809"/><stop offset="1" stop-color="#070405"/></radialGradient>
<filter id="stk" x="-30%" y="-30%" width="160%" height="160%">
 <feMorphology in="SourceAlpha" operator="dilate" radius="2.6" result="d1"/>
 <feFlood flood-color="#14040a"/><feComposite in2="d1" operator="in" result="dark"/>
 <feMorphology in="SourceAlpha" operator="dilate" radius="5.4" result="d2"/>
 <feFlood flood-color="#ffffff"/><feComposite in2="d2" operator="in" result="light"/>
 <feMorphology in="SourceAlpha" operator="dilate" radius="7" result="d3"/>
 <feFlood flood-color="#14040a"/><feComposite in2="d3" operator="in" result="rim"/>
 <feGaussianBlur in="d3" stdDeviation="2.5" result="b"/><feOffset in="b" dy="3" result="ob"/>
 <feFlood flood-color="#000" flood-opacity=".6"/><feComposite in2="ob" operator="in" result="shadow"/>
 <feMerge><feMergeNode in="shadow"/><feMergeNode in="rim"/><feMergeNode in="light"/><feMergeNode in="dark"/><feMergeNode in="SourceGraphic"/></feMerge>
</filter>
<filter id="glow" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur in="SourceAlpha" stdDeviation="6" result="g"/>
 <feFlood flood-color="#ff1f33" flood-opacity=".95"/><feComposite in2="g" operator="in" result="gg"/>
 <feMerge><feMergeNode in="gg"/><feMergeNode in="gg"/><feMergeNode in="SourceGraphic"/></feMerge></filter>
</defs>'''

def e3d(face, depth="#6a0712", side="#3a040a", n=7, step=.55, gloss=True, rim=None):
    """The slanted E, extruded down-right for a 3D block look, with a glossy top half."""
    layers = ''.join(f'<path d="{EP}" fill="{side if i < n-2 else depth}" transform="translate({(n-i)*step} {(n-i)*step})"/>' for i in range(n))
    g = f'<path d="{EP}" fill="url(#gloss)"/>' if gloss else ''
    r = f'<path d="{EP}" fill="none" stroke="{rim}" stroke-width="1.6"/>' if rim else ''
    return f'{layers}<path d="{EP}" fill="{face}"/>{g}{r}'

def streaks(c1, c2):
    return '<g stroke="#14040a" stroke-width="1.6" paint-order="stroke" stroke-linejoin="round">' + (f'<path d="M-2 26.5h13l-1 4H-3z" fill="{c1}"/><path d="M-12 33h21l-1 4h-21z" fill="{c2}"/>'
            f'<path d="M-6 39.5h13l-1 3.4H-7z" fill="{c2}"/>') + '</g>'

def mark(x, y, s, body):
    return f'<g transform="translate({x} {y}) scale({s}) translate(9 0) skewX(-14)">{body}</g>'

def text3d(x, y, size, txt, face, depth="#6a0712", side="#3a040a", n=6, step=.7, ls=0, gloss=True):
    t = lambda fill, dx, dy: (f'<text x="{x+dx}" y="{y+dy}" font-family="M" font-style="italic" font-weight="900" '
                              f'font-size="{size}" letter-spacing="{ls}" text-anchor="middle" fill="{fill}">{txt}</text>')
    layers = ''.join(t(side if i < n-2 else depth, (n-i)*step, (n-i)*step) for i in range(n))
    return layers + t(face, 0, 0) + (t("url(#gloss)", 0, 0) if gloss else '')

STK = lambda inner: f'<g filter="url(#stk)">{inner}</g>'

LOGOS = {
 "evade": STK(mark(8, 4, 1.62, e3d("url(#red)"))) + mark(8, 4, 1.62, streaks("#ffffff", "#ff4757")),
 "evade_white": STK(mark(8, 4, 1.62, e3d("url(#sil)", depth="#8f0b18", side="#4a0510"))) + mark(8, 4, 1.62, streaks("#ff3346", "#e11d2e")),
 "evade_dark": ('<circle cx="64" cy="64" r="56" fill="url(#aura)" opacity=".55"/>'
                + STK(mark(8, 4, 1.62, e3d("url(#blk2)", depth="#e11d2e", side="#8f0b18", rim="#ff5a68")))) + mark(8, 4, 1.62, streaks("#ff3346", "#e11d2e")),
 "evade_neon": ('<circle cx="64" cy="64" r="60" fill="url(#aura)"/>'
                + f'<g filter="url(#glow)">' + mark(8, 4, 1.62, streaks("#ffd0d4", "#ff3346")
                + f'<path d="{EP}" fill="#ff2a3d" stroke="#ff8a94" stroke-width="2.2" stroke-linejoin="round"/>'
                + f'<path d="{EP}" fill="none" stroke="#fff" stroke-width=".9" stroke-linejoin="round"/>') + '</g>'),
 "evade_text": STK(text3d(60, 78, 34, "EVADE", "url(#sil)", depth="#a50d1d", side="#5a0710", ls=-1)),
 "evade_network": STK(text3d(60, 62, 34, "EVADE", "url(#red)", ls=-1)
                      + '<path d="M14 72h100l-6 24H8z" fill="#14040a"/><path d="M16 74h96l-5 20H11z" fill="url(#blk)"/>'
                      + '<text x="60" y="89.5" font-family="M" font-style="italic" font-weight="900" font-size="15" letter-spacing="3" text-anchor="middle" fill="#fff">NETWORK</text>'),
 "evade_badge": (STK('<circle cx="64" cy="64" r="50" fill="url(#disc)"/>'
                     '<circle cx="64" cy="64" r="50" fill="none" stroke="url(#red)" stroke-width="7"/>'
                     '<circle cx="64" cy="64" r="41" fill="none" stroke="#e11d2e" stroke-width="1.5" stroke-dasharray="4 5" opacity=".8"/>'
                     '<path d="M10 64h14M104 64h14" stroke="url(#red)" stroke-width="7"/>')
                 + STK(mark(19, 18, 1.3, e3d("url(#red)")))) + mark(19, 18, 1.3, streaks("#ffffff", "#ff4757")),
 "evade_crest": (STK('<path d="M30 14h86l-18 100H12z" fill="url(#red)"/><path d="M30 14h86l-3 16H27z" fill="#fff" opacity=".22"/>'
                     '<path d="M38 24h66l-14 80H24z" fill="url(#blk)"/>')
                 + mark(26, 24, 1.15, streaks("#ffffff", "#ff4757") + e3d("url(#sil)", depth="#8f0b18", side="#4a0510"))),
}
out = {k: f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="-40 -40 208 208" width="128" height="128">{DEFS}{v}</svg>' for k, v in LOGOS.items()}
json.dump({"css": CSS, "icons": out}, open(sys.argv[1], 'w'))
