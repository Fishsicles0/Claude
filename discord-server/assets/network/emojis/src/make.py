# Evade Network emoji set: each icon is an SVG in a 128x128 box, rendered at 4x and downsampled.
E_PATHS = ('<path d="M14 10h9v44h-9z"/><path d="M25 10h29l-4 9H25z"/><path d="M25 45h25l-4 9H25z"/>'
           '<path d="M29 27.5h21l-3.5 9H29z"/>')
STREAKS = '<path d="M1 28.5h10v2.5H1z" fill="#ff5b69" opacity=".8"/><path d="M-5 33h14v2.5H-5z" fill="#ff5b69" opacity=".5"/>'
DEFS = '''<defs>
<linearGradient id="r" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ff6b78"/><stop offset=".5" stop-color="#e11d2e"/><stop offset="1" stop-color="#8f0b18"/></linearGradient>
<linearGradient id="rv" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ff6b78"/><stop offset=".55" stop-color="#e11d2e"/><stop offset="1" stop-color="#9a0c1a"/></linearGradient>
<linearGradient id="dk" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2a1416"/><stop offset="1" stop-color="#0b0708"/></linearGradient>
<linearGradient id="st" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset="1" stop-color="#d9d4d5"/></linearGradient>
<radialGradient id="glow" cx=".5" cy=".45" r=".6"><stop offset="0" stop-color="#e11d2e" stop-opacity=".55"/><stop offset="1" stop-color="#e11d2e" stop-opacity="0"/></radialGradient>
<filter id="sh" x="-20%" y="-20%" width="140%" height="140%"><feDropShadow dx="0" dy="2" stdDeviation="2.2" flood-color="#000" flood-opacity=".55"/></filter>
<filter id="gl" x="-30%" y="-30%" width="160%" height="160%"><feDropShadow dx="0" dy="0" stdDeviation="4" flood-color="#ff2a3d" flood-opacity=".75"/></filter>
</defs>'''

def E(x, y, s, fill="url(#r)", streaks=True):
    return (f'<g transform="translate({x} {y}) scale({s}) translate(9 0) skewX(-16)" fill="{fill}">{E_PATHS}'
            f'{STREAKS if streaks else ""}</g>')

ICONS = {
 # Brand
 "evade": f'<g filter="url(#gl)">{E(-4,0,2.0)}</g>',
 "evade_badge": ('<rect x="6" y="6" width="116" height="116" rx="28" fill="url(#dk)" stroke="#e11d2e" stroke-width="4"/>'
                 '<rect x="6" y="6" width="116" height="116" rx="28" fill="url(#glow)"/>'
                 f'<g filter="url(#gl)">{E(14,17,1.45)}</g>'),
 "evade_round": ('<circle cx="64" cy="64" r="58" fill="url(#dk)" stroke="#e11d2e" stroke-width="4"/><circle cx="64" cy="64" r="58" fill="url(#glow)"/>'
                 f'<g filter="url(#gl)">{E(17,19,1.38)}</g>'),
 "evade_white": f'<g filter="url(#sh)">{E(-4,0,2.0,fill="url(#st)")}</g>',
 "evade_text": ('<g filter="url(#sh)" font-family="M" font-style="italic" font-weight="900" text-anchor="middle">'
                '<text x="64" y="70" font-size="40" fill="url(#st)" letter-spacing="1">EVADE</text>'
                '<text x="66" y="96" font-size="17.5" fill="#ff3b4b" letter-spacing="3.2">NETWORK</text>'
                '<rect x="18" y="76" width="92" height="3.2" rx="1.6" fill="#e11d2e"/></g>'),
 # Status
 "online": ('<circle cx="64" cy="64" r="44" fill="url(#glow)"/><circle cx="64" cy="64" r="30" fill="url(#r)" filter="url(#gl)"/>'
            '<circle cx="56" cy="55" r="9" fill="#fff" opacity=".35"/>'),
 "offline": '<circle cx="64" cy="64" r="30" fill="#2b2d31" stroke="#5c5f66" stroke-width="5"/>',
 "check": ('<circle cx="64" cy="64" r="54" fill="url(#r)" filter="url(#sh)"/>'
           '<path d="M38 66l17 17 35-38" fill="none" stroke="#fff" stroke-width="13" stroke-linecap="round" stroke-linejoin="round"/>'),
 "cross": ('<circle cx="64" cy="64" r="54" fill="url(#dk)" stroke="#e11d2e" stroke-width="5" filter="url(#sh)"/>'
           '<path d="M44 44l40 40M84 44l-40 40" stroke="#ff3b4b" stroke-width="13" stroke-linecap="round"/>'),
 "arrow": ('<g filter="url(#sh)"><path d="M18 52h56V30l40 34-40 34V76H18z" fill="url(#r)" stroke="#5a0710" stroke-width="2" stroke-linejoin="round"/>'
           '<path d="M24 58h56" stroke="#fff" stroke-width="4" opacity=".25" stroke-linecap="round"/></g>'),
 "link": ('<g filter="url(#sh)" fill="none" stroke-linecap="round">'
          '<path d="M64 64c-10-14-20-22-31-22a22 22 0 0 0 0 44c11 0 21-8 31-22s20-22 31-22a22 22 0 0 1 0 44c-11 0-21-8-31-22" stroke="#5a0710" stroke-width="17"/>'
          '<path d="M64 64c-10-14-20-22-31-22a22 22 0 0 0 0 44c11 0 21-8 31-22s20-22 31-22a22 22 0 0 1 0 44c-11 0-21-8-31-22" stroke="url(#r)" stroke-width="12"/>'
          '</g><path d="M112 70l6-14 6 14z" fill="#e11d2e" transform="rotate(25 118 63)"/>'),
 # Gems / currency
 "gem": ('<g filter="url(#sh)"><path d="M64 6l42 24v68l-42 24-42-24V30z" fill="#8f0b18"/>'
         '<path d="M64 6l42 24-42 24-42-24z" fill="#ff6b78"/><path d="M22 30l42 24v68l-42-24z" fill="#c8192a"/>'
         '<path d="M106 30v68l-42 24V54z" fill="#a10f1e"/><path d="M64 22l20 11-20 11-20-11z" fill="#fff" opacity=".35"/></g>'),
 "gem_outline": ('<g filter="url(#gl)"><path d="M64 8l44 25v62l-44 25-44-25V33z" fill="none" stroke="url(#r)" stroke-width="11" stroke-linejoin="round"/>'
                 '<path d="M64 38l20 11.5v29L64 90 44 78.5v-29z" fill="url(#r)"/></g>'),
 "coin": ('<g filter="url(#sh)"><circle cx="64" cy="64" r="56" fill="#8f0b18"/><circle cx="64" cy="60" r="56" fill="url(#r)"/>'
          '<circle cx="64" cy="60" r="44" fill="none" stroke="#fff" stroke-opacity=".3" stroke-width="3"/>'
          f'{E(22,22,1.18,fill="#fff",streaks=False)}</g>'),
 # Game / community
 "swords": ('<g filter="url(#sh)" stroke-linecap="round">'
            '<path d="M24 24l62 62" stroke="#d9d4d5" stroke-width="12"/><path d="M24 24l62 62" stroke="#fff" stroke-width="4" opacity=".8"/>'
            '<path d="M104 24l-62 62" stroke="#d9d4d5" stroke-width="12"/><path d="M104 24l-62 62" stroke="#fff" stroke-width="4" opacity=".8"/>'
            '<path d="M72 98l26-26M30 72l26 26" stroke="url(#r)" stroke-width="10"/>'
            '<path d="M96 96l14 14M32 96l-14 14" stroke="#5a0710" stroke-width="12"/>'
            '<circle cx="112" cy="112" r="7" fill="url(#r)"/><circle cx="16" cy="112" r="7" fill="url(#r)"/></g>'),
 "crown": ('<g filter="url(#sh)"><path d="M14 40l26 22 24-36 24 36 26-22-10 62H24z" fill="url(#rv)" stroke="#5a0710" stroke-width="3" stroke-linejoin="round"/>'
           '<rect x="24" y="96" width="80" height="14" rx="4" fill="#8f0b18"/>'
           '<circle cx="64" cy="22" r="8" fill="#fff"/><circle cx="12" cy="38" r="7" fill="#fff"/><circle cx="116" cy="38" r="7" fill="#fff"/>'
           '<path d="M56 74l8-10 8 10-8 10z" fill="#fff" opacity=".9"/></g>'),
 "shield": ('<g filter="url(#sh)"><path d="M64 8l46 16v34c0 32-20 52-46 62C38 110 18 90 18 58V24z" fill="url(#rv)" stroke="#5a0710" stroke-width="3"/>'
            '<path d="M64 18l36 12.5v27c0 25-15 41-36 50z" fill="#fff" opacity=".12"/>'
            f'{E(28,28,1.0,fill="#fff",streaks=False)}</g>'),
 "trophy": ('<g filter="url(#sh)"><path d="M36 14h56v30c0 18-12 30-28 30S36 62 36 44z" fill="url(#rv)"/>'
            '<path d="M36 22H18c0 18 8 28 20 30M92 22h18c0 18-8 28-20 30" fill="none" stroke="#c8192a" stroke-width="7"/>'
            '<rect x="57" y="72" width="14" height="20" fill="#8f0b18"/><rect x="38" y="92" width="52" height="12" rx="3" fill="url(#r)"/>'
            '<rect x="30" y="104" width="68" height="12" rx="3" fill="#2a1416" stroke="#e11d2e" stroke-width="2"/>'
            '<path d="M46 22v20c0 8 4 14 10 18" stroke="#fff" stroke-width="5" fill="none" opacity=".35" stroke-linecap="round"/></g>'),
 "fire": ('<g filter="url(#gl)"><path d="M64 6c6 22 34 34 34 66a34 34 0 0 1-68 0c0-18 10-28 18-36 0 12 6 18 12 20-4-22 0-38 4-50z" fill="url(#rv)"/>'
          '<path d="M64 60c4 12 18 18 18 34a18 18 0 0 1-36 0c0-10 6-16 10-20 0 6 3 10 6 11-2-10 0-18 2-25z" fill="#ffb3a8"/></g>'),
 "ticket": ('<g filter="url(#sh)" transform="rotate(-12 64 64)"><path d="M10 36h108v18a10 10 0 0 0 0 20v18H10V74a10 10 0 0 0 0-20z" fill="url(#r)" stroke="#5a0710" stroke-width="3"/>'
            '<path d="M86 40v48" stroke="#fff" stroke-width="3.5" stroke-dasharray="6 6" opacity=".7"/>'
            '<path d="M26 56h46M26 72h34" stroke="#fff" stroke-width="7" stroke-linecap="round"/></g>'),
 "star": ('<g filter="url(#gl)"><path d="M64 8l16 36 39 4-29 26 8 39-34-20-34 20 8-39L9 48l39-4z" fill="url(#rv)" stroke="#5a0710" stroke-width="3" stroke-linejoin="round"/>'
          '<path d="M64 24l10 23 24 2" fill="none" stroke="#fff" stroke-width="5" opacity=".4" stroke-linecap="round"/></g>'),
 "heart": ('<g filter="url(#gl)"><path d="M64 112C22 84 10 62 10 42 10 24 24 12 40 12c11 0 19 6 24 15 5-9 13-15 24-15 16 0 30 12 30 30 0 20-12 42-54 70z" fill="url(#rv)"/>'
           '<path d="M30 30c-6 4-8 10-7 18" stroke="#fff" stroke-width="7" fill="none" opacity=".45" stroke-linecap="round"/></g>'),
 "bell": ('<g filter="url(#sh)"><path d="M64 12c-24 0-36 18-36 40v22l-12 16h96l-12-16V52c0-22-12-40-36-40z" fill="url(#rv)" stroke="#5a0710" stroke-width="3" stroke-linejoin="round"/>'
          '<circle cx="64" cy="104" r="12" fill="#8f0b18"/><circle cx="64" cy="10" r="6" fill="#c8192a"/>'
          '<path d="M44 36c-4 6-6 12-6 20" stroke="#fff" stroke-width="6" fill="none" opacity=".4" stroke-linecap="round"/></g>'),
 "pin": ('<g filter="url(#sh)" transform="rotate(30 64 64)"><path d="M44 10h40l-6 34 14 14H36l14-14z" fill="url(#rv)" stroke="#5a0710" stroke-width="3" stroke-linejoin="round"/>'
         '<path d="M64 58v62" stroke="#d9d4d5" stroke-width="6" stroke-linecap="round"/><path d="M54 18v24" stroke="#fff" stroke-width="5" opacity=".4" stroke-linecap="round"/></g>'),
 "megaphone": ('<g filter="url(#sh)"><path d="M18 50h22l52-30v88L40 78H18z" fill="url(#rv)" stroke="#5a0710" stroke-width="3" stroke-linejoin="round"/>'
               '<path d="M30 78l8 32h16l-6-32z" fill="#8f0b18"/><path d="M104 46c8 6 8 30 0 36" stroke="#e11d2e" stroke-width="7" fill="none" stroke-linecap="round"/></g>'),
 "vote": ('<g filter="url(#sh)"><rect x="16" y="58" width="96" height="58" rx="8" fill="url(#rv)" stroke="#5a0710" stroke-width="3"/>'
          '<rect x="34" y="66" width="60" height="7" rx="3.5" fill="#5a0710"/>'
          '<g transform="rotate(-10 64 40)"><rect x="38" y="10" width="52" height="60" rx="5" fill="#fff"/>'
          '<path d="M50 40l9 9 19-20" fill="none" stroke="#e11d2e" stroke-width="8" stroke-linecap="round" stroke-linejoin="round"/></g></g>'),
 "skull": ('<g filter="url(#sh)"><path d="M64 10c-28 0-46 18-46 44 0 16 8 26 16 32v20h60V86c8-6 16-16 16-32 0-26-18-44-46-44z" fill="#ece8e9" stroke="#2a1416" stroke-width="3"/>'
           '<path d="M30 56c0-8 6-12 14-12s14 4 14 12-6 12-14 12-14-4-14-12zM70 56c0-8 6-12 14-12s14 4 14 12-6 12-14 12-14-4-14-12z" fill="#e11d2e"/>'
           '<path d="M64 72l-7 12h14z" fill="#2a1416"/><path d="M48 96v10M64 96v10M80 96v10" stroke="#2a1416" stroke-width="5"/></g>'),
 "hcf": ('<g filter="url(#sh)"><path d="M64 6l50 20v36c0 30-22 50-50 60C36 112 14 92 14 62V26z" fill="url(#dk)" stroke="url(#r)" stroke-width="6"/>'
         '<g font-family="M" font-style="italic" font-weight="900" text-anchor="middle"><text x="64" y="76" font-size="36" fill="#fff">HCF</text></g></g>'),
 "kitpvp": ('<g filter="url(#sh)" stroke-linecap="round"><path d="M100 14L40 74" stroke="#d9d4d5" stroke-width="16"/><path d="M100 14L40 74" stroke="#fff" stroke-width="5" opacity=".8"/>'
            '<path d="M100 14l14-0-0 14" fill="#d9d4d5"/><path d="M26 64l38 38" stroke="url(#r)" stroke-width="12"/>'
            '<path d="M38 90L16 112" stroke="#5a0710" stroke-width="13"/><circle cx="13" cy="115" r="8" fill="url(#r)"/></g>'),
}

if __name__ == "__main__":
    import json, sys
    out = {k: f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128" width="128" height="128">{DEFS}{v}</svg>' for k, v in ICONS.items()}
    json.dump(out, open(sys.argv[1], "w"))
