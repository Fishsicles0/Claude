import base64, json, sys
sys.path.insert(0, '/tmp/emo')
from make import E_PATHS, DEFS
FONT = base64.b64encode(open('/tmp/emo/font-montserrat-italic.woff2','rb').read()).decode()
CSS = ("@font-face{font-family:M;src:url(data:font/woff2;base64,%s) format('woff2');font-style:italic;font-weight:100 900}" % FONT)
X = '''<defs>
<filter id="stk" x="-25%" y="-25%" width="150%" height="150%">
 <feMorphology in="SourceAlpha" operator="dilate" radius="R1" result="d1"/>
 <feFlood flood-color="#1a0508"/><feComposite in2="d1" operator="in" result="dark"/>
 <feMorphology in="SourceAlpha" operator="dilate" radius="R2" result="d2"/>
 <feFlood flood-color="#f4eced"/><feComposite in2="d2" operator="in" result="light"/>
 <feGaussianBlur in="d2" stdDeviation="2.5" result="b"/><feOffset in="b" dy="2.5" result="ob"/>
 <feFlood flood-color="#000" flood-opacity=".55"/><feComposite in2="ob" operator="in" result="shadow"/>
 <feMerge><feMergeNode in="shadow"/><feMergeNode in="light"/><feMergeNode in="dark"/><feMergeNode in="SourceGraphic"/></feMerge>
</filter>
<linearGradient id="sv" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset=".55" stop-color="#e6e1e2"/><stop offset="1" stop-color="#a9a2a4"/></linearGradient>
<linearGradient id="bk" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3a1c20"/><stop offset="1" stop-color="#0b0708"/></linearGradient>
<linearGradient id="hi" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".55"/><stop offset=".5" stop-color="#fff" stop-opacity="0"/></linearGradient>
</defs>'''

def stk(r1, r2):
    return X.replace('id="stk"', f'id="stk{r1}{r2}".replace(".","")') if False else X.replace('R1', str(r1)).replace('R2', str(r2))

def emark(x, y, s, fill, streak_fill="#ff5b69", hi=True, body=True):
    # speed streaks drawn on top of the sticker edge with their own dark rim, so the edge doesn't grey them out
    st = '' if body else (f'<g stroke="#1a0508" stroke-width="1.1" paint-order="stroke"><path d="M0 27.5h11v3.4H0z" fill="{streak_fill}"/>'
                          f'<path d="M-7 33h15v3.4H-7z" fill="{streak_fill}"/></g>')
    if not body:
        return f'<g transform="translate({x} {y}) scale({s}) translate(9 0) skewX(-16)">{st}</g>'
    h = f'<g fill="url(#hi)">{E_PATHS}</g>' if hi else ''
    st = ''
    return f'<g transform="translate({x} {y}) scale({s}) translate(9 0) skewX(-16)"><g fill="{fill}">{E_PATHS}</g>{h}{st}</g>'

T = lambda x, y, size, txt, fill, extra='': (f'<text x="{x}" y="{y}" font-family="M" font-style="italic" font-weight="900" '
                                             f'font-size="{size}" fill="{fill}" text-anchor="middle" {extra}>{txt}</text>')

LOGOS = {
 # 1. the E mark, red, sticker edge
 "evade": f'<g filter="url(#stk)">{emark(-1, 2, 1.88, "url(#r)")}</g>{emark(-1, 2, 1.88, "url(#r)", body=False)}',
 # 2. silver E with red streaks
 "evade_silver": f'<g filter="url(#stk)">{emark(-1, 2, 1.88, "url(#sv)", "#e11d2e")}</g>{emark(-1, 2, 1.88, "url(#sv)", "#e11d2e", body=False)}',
 # 3. black E, red edge
 "evade_black": (f'<g filter="url(#gl)"><g filter="url(#stk)">{emark(-1, 2, 1.88, "url(#bk)", "#e11d2e", hi=False)}</g>{emark(-1, 2, 1.88, "url(#bk)", "#e11d2e", hi=False, body=False)}</g>'),
 # 4. wordmark like VIPERMC: EVADE + NETWORK ribbon
 "evadenetwork": ('<g filter="url(#stk)">'
                  + T(64, 66, 39, "EVADE", "url(#sv)", 'letter-spacing="-1"')
                  + '<path d="M16 74h100l-6 22H10z" fill="url(#r)"/>'
                  + T(63, 91, 16.5, "NETWORK", "#fff", 'letter-spacing="2.4"')
                  + '</g>'),
 # 5. E mark with EVADE across the front (like the VIPER head logos)
 "evade_logo": ('<g filter="url(#stk)">' + emark(6, 0, 1.55, "url(#r)") + '</g>' + emark(6, 0, 1.55, "url(#r)", body=False) +
                '<g filter="url(#stk)">' + T(64, 100, 36, "EVADE", "url(#sv)", 'letter-spacing="-1"') + '</g>'),
 # 6. same, black and white colourway
 "evade_logo_dark": ('<g filter="url(#stk)">' + emark(6, 0, 1.55, "url(#bk)", "#e11d2e", hi=False) + '</g>' + emark(6, 0, 1.55, "url(#bk)", "#e11d2e", body=False) +
                     '<g filter="url(#stk)">' + T(64, 100, 36, "EVADE", "url(#r)", 'letter-spacing="-1"') + '</g>'),
 # 7. round badge with E
 "evade_badge": ('<g filter="url(#stk)"><circle cx="64" cy="64" r="52" fill="url(#bk)"/>'
                 '<circle cx="64" cy="64" r="52" fill="url(#glow)"/><circle cx="64" cy="64" r="45" fill="none" stroke="url(#r)" stroke-width="4"/></g>'
                 + '<g filter="url(#gl)">' + emark(18, 20, 1.32, "url(#r)") + emark(18, 20, 1.32, "url(#r)", body=False) + '</g>'),
 # 8. EN monogram badge (shield) for the network
 "evade_en": ('<g filter="url(#stk)"><path d="M64 8l50 18v36c0 30-22 50-50 60C36 112 14 92 14 62V26z" fill="url(#r)"/>'
              '<path d="M64 8l50 18v36c0 30-22 50-50 60z" fill="#000" opacity=".12"/></g>'
              + T(64, 78, 44, "EN", "url(#sv)", 'letter-spacing="-2" stroke="#1a0508" stroke-width="2.5" paint-order="stroke"')),
}
out = {}
for k, v in LOGOS.items():
    defs = DEFS + stk(3, 6.5)
    sc = {"evadenetwork": .84, "evade_logo": .86, "evade_logo_dark": .86, "evade_badge": .97, "evade_en": .95}.get(k, .88)
    dx = 4 if k in ("evade", "evade_silver", "evade_black") else 0
    # v = f'<g transform="translate({64+dx} 64) scale({sc}) translate(-64 -64)">{v}</g>'
    out[k] = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="-40 -40 208 208" width="128" height="128">{defs}{v}</svg>'
json.dump({"css": CSS, "icons": out}, open(sys.argv[1], 'w'))
