# Builds site/voice.html and site/404.html from index.html's header, menu and footer + each page's own body.
# Run after changing the header, menu or footer in index.html:  python3 src/build-voice.py site
import re, sys, pathlib
site = pathlib.Path(sys.argv[1]).resolve(); s = (site/'index.html').read_text()
sprite = s[s.find('<svg class="sprite"'):s.find('</svg>', s.find('<svg class="sprite"'))+6]
hdr = s[s.find('<header class="hdr"'):s.find('</header>')+9]
panel = s[s.find('<div class="panel" id="panel"'):s.find('<main id="content">')]
foot = s[s.find('<footer class="foot">'):s.find('</footer>')+9]
fix = lambda t: re.sub(r'(<a [^>]*?)href="#', r'\1href="/#', t)
hdr, panel, foot = fix(hdr), fix(panel), fix(foot)
foot = re.sub(r'<label class="switch">.*?</label>', '', foot, flags=re.S)
VOICE_ON = False   # John, Dec 30: voice is off for now. True brings the full voice page back (see src/parked/README.md)
body = (site.parent/'src'/('voice-body.html' if VOICE_ON else 'voice-off-body.html')).read_text()
extra = '''<symbol id="i-mic" viewBox="0 0 24 24"><path d="M12 3a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7"/></symbol>
<symbol id="i-micoff" viewBox="0 0 24 24"><path d="M9 9v3a3 3 0 0 0 5.1 2.1M15 10V6a3 3 0 0 0-5.7-1.3M5.5 11a6.5 6.5 0 0 0 10.7 5M18.5 11a6.5 6.5 0 0 1-.6 2.7M12 17.5V21M8.5 21h7M4 4l16 16"/></symbol>
<symbol id="i-head" viewBox="0 0 24 24"><path d="M4 15v-3a8 8 0 0 1 16 0v3M4 15a2 2 0 0 1 2-2h1v7H6a2 2 0 0 1-2-2zM20 15a2 2 0 0 0-2-2h-1v7h1a2 2 0 0 0 2-2z"/></symbol>
<symbol id="i-headoff" viewBox="0 0 24 24"><path d="M4 15v-3a8 8 0 0 1 12.5-6.6M19.4 9.2A8 8 0 0 1 20 12v3M4 15a2 2 0 0 1 2-2h1v7H6a2 2 0 0 1-2-2zM20 15a2 2 0 0 0-2-2h-1v7h1a2 2 0 0 0 2-2zM3 3l18 18"/></symbol>
<symbol id="i-copy" viewBox="0 0 24 24"><path d="M9 9h10v10H9zM5 15V5h10"/></symbol>
<symbol id="i-check" viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7.5"/></symbol>
<symbol id="i-gear" viewBox="0 0 24 24"><path d="M12 15.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM19.4 13.5l1.6 1.2-2 3.4-1.9-.7a7.6 7.6 0 0 1-2 1.2L14.8 21h-4l-.3-2.1a7.6 7.6 0 0 1-2-1.2l-2 .7-2-3.4 1.7-1.3a7.7 7.7 0 0 1 0-2.4L4.5 10l2-3.4 2 .7a7.6 7.6 0 0 1 2-1.2L10.8 3h4l.3 2.1a7.6 7.6 0 0 1 2 1.2l1.9-.7 2 3.4-1.6 1.2a7.7 7.7 0 0 1 0 2.3z"/></symbol>
<symbol id="i-vol" viewBox="0 0 24 24"><path d="M4 9.5h3.5L12 5.5v13l-4.5-4H4zM15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11"/></symbol>
'''
sprite = sprite.replace('</defs></svg>', extra + '</defs></svg>') if '</defs></svg>' in sprite else sprite.replace('</svg>', extra + '</svg>', 1)
head = '''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Proximity Voice Chat | Evade Network</title>
<meta name="description" content="Talk to the players near you on Evade Network, right in your browser. Join play.evadenetwork.com and type /voice.">
<meta name="theme-color" content="#0b0708">
<link rel="canonical" href="https://evadenetwork.com/voice">
<meta property="og:type" content="website"><meta property="og:site_name" content="Evade Network"><meta property="og:url" content="https://evadenetwork.com/voice"><meta name="twitter:card" content="summary_large_image">
<meta property="og:title" content="Proximity Voice Chat | Evade Network"><meta property="og:description" content="Talk to the players near you. Join play.evadenetwork.com and type /voice.">
<meta property="og:image" content="https://evadenetwork.com/assets/og.jpg">
<link rel="icon" href="/favicon.ico" sizes="any"><link rel="icon" href="/favicon.svg" type="image/svg+xml"><link rel="apple-touch-icon" href="/apple-touch-icon.png"><link rel="manifest" href="/site.webmanifest">
<link rel="preload" href="/assets/font-montserrat-italic.woff2" as="font" type="font/woff2" crossorigin><link rel="preload" href="/assets/font-montserrat.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="/assets/soon.css">
<link rel="stylesheet" href="/assets/home.css">
<link rel="stylesheet" href="/assets/home-plus.css">
<link rel="stylesheet" href="/assets/voice.css">
</head>
<body class="home voice-page">
'''
out = head + sprite + '\n<a class="skip" href="#voice">Skip to voice chat</a>\n' + hdr + '\n' + panel + body + '\n' + foot + '''
<script src="/assets/soon.js" defer></script>
<script src="/assets/voice.js" defer></script>
<script src="/assets/site.js" defer></script>
</body>
</html>
'''
if not VOICE_ON:
    say = 'Voice chat on Evade Network is turned off for now.'
    out = out.replace('Talk to the players near you on Evade Network, right in your browser. Join play.evadenetwork.com and type /voice.', say).replace('Talk to the players near you. Join play.evadenetwork.com and type /voice.', say)
    out = out.replace('Proximity Voice Chat | Evade Network', 'Voice Chat | Evade Network').replace('<meta name="theme-color"', '<meta name="robots" content="noindex">\n<meta name="theme-color"', 1)
    out = out.replace('<script src="/assets/voice.js" defer></script>\n', '').replace('<script src="/assets/soon.js" defer></script>\n', '').replace('/assets/voice.css', '/assets/guide.css')
    out = out.replace('href="#voice">Skip to voice chat', 'href="#content">Skip to content').replace('<body class="home voice-page">', '<body class="home guide-page">')
(site/'voice.html').write_text(out); print('voice.html', len(out))

# ---------- 404 page ----------
nf_head = '''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Page not found | Evade Network</title>
<meta name="robots" content="noindex">
<meta name="theme-color" content="#0b0708">
<link rel="icon" href="/favicon.ico" sizes="any"><link rel="icon" href="/favicon.svg" type="image/svg+xml"><link rel="apple-touch-icon" href="/apple-touch-icon.png"><link rel="manifest" href="/site.webmanifest">
<link rel="preload" href="/assets/font-montserrat-italic.woff2" as="font" type="font/woff2" crossorigin><link rel="preload" href="/assets/font-montserrat.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="/assets/soon.css">
<link rel="stylesheet" href="/assets/home.css">
<link rel="stylesheet" href="/assets/home-plus.css">
<link rel="stylesheet" href="/assets/site.css">
</head>
<body class="home nf-page" data-site-menu>
'''
nf_body = (site.parent/'src'/'404-body.html').read_text()
nf = nf_head + sprite + '\n<a class="skip" href="#content">Skip to content</a>\n' + hdr + '\n' + panel + nf_body + '\n' + foot + '''
<script src="/assets/site.js" defer></script>
</body>
</html>
'''
(site/'404.html').write_text(nf); print('404.html', len(nf))
