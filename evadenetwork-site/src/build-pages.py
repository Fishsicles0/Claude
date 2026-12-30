#!/usr/bin/env python3
"""Builds site/hcf.html, site/kitpvp.html and site/updates.html, and fills the news and patch note cards in site/index.html.
Run from evadenetwork-site after editing src/updates.json, src/hcf-data.json, src/hcf-body.html or index.html's
header, menu or footer:   python3 src/build-pages.py
src/build-voice.py does the same job for the voice and 404 pages."""
import re, json, html, pathlib, datetime
SRC = pathlib.Path(__file__).resolve().parent; SITE = SRC.parent / 'site'
e = html.escape
rel = json.loads((SRC/'updates.json').read_text())['releases']; rel = [r for r in rel if not r.get('hidden')]
hcf = json.loads((SRC/'hcf-data.json').read_text())
ICON = lambda n: f'<svg class="ic" aria-hidden="true"><use href="#i-{n}"/></svg>'

def day(r):
    if 'date' not in r: return e(r['when'])
    d = datetime.date.fromisoformat(r['date']); return f'<time datetime="{r["date"]}">{d:%b} {d.day}, {d.year}</time>'

# ---------- home page: patch log cards, between the build markers ----------
idx = (SITE/'index.html').read_text()
cards = ''.join(f'''<article class="card note"><div class="note-top"><span class="tag">{e(r['mode'])}</span><h3><a href="/updates#{r['id']}">{e(r['version'])}</a></h3><span class="meta">{day(r)}</span></div><ul>{''.join(f'<li>{x}</li>' for x in r['home'])}</ul></article>''' for r in rel if r.get('home'))
idx, n = re.subn(r'(<!-- build:notes -->).*?(<!-- /build:notes -->)', lambda m: m[1]+cards+m[2], idx, flags=re.S)
assert n == 1, 'notes marker missing in index.html'
(SITE/'index.html').write_text(idx)

# ---------- shared shell ----------
s = idx
sprite = s[s.find('<svg class="sprite"'):s.find('</svg>', s.find('<svg class="sprite"'))+6]
fix = lambda t: re.sub(r'(<a [^>]*?)href="#', r'\1href="/#', t)
hdr = fix(s[s.find('<header class="hdr"'):s.find('</header>')+9])
panel = fix(s[s.find('<div class="panel" id="panel"'):s.find('<main id="content">')])
foot = fix(re.sub(r'<label class="switch">.*?</label>', '', s[s.find('<footer class="foot">'):s.find('</footer>')+9], flags=re.S))
def page(path, title, desc, body, css, js, ld, image='og.jpg', preload=''):
    if image == 'og.jpg' and (SITE/'assets'/f'og-{path[1:]}.jpg').exists(): image = f'og-{path[1:]}.jpg'   # src/og/build.js
    url = 'https://evadenetwork.com' + path; cur = lambda t: t.replace(f'<a href="{path}">', f'<a href="{path}" aria-current="page">')
    out = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>{e(title)}</title>
<meta name="description" content="{e(desc)}">
<meta name="theme-color" content="#0b0708">
<link rel="canonical" href="{url}">
<meta property="og:type" content="article"><meta property="og:site_name" content="Evade Network"><meta property="og:url" content="{url}"><meta property="og:title" content="{e(title)}"><meta property="og:description" content="{e(desc)}"><meta property="og:image" content="https://evadenetwork.com/assets/{image}"><meta property="og:image:width" content="1200"><meta property="og:image:height" content="630"><meta name="twitter:card" content="summary_large_image">
<link rel="icon" href="/favicon.ico" sizes="any"><link rel="icon" href="/favicon.svg" type="image/svg+xml"><link rel="apple-touch-icon" href="/apple-touch-icon.png"><link rel="manifest" href="/site.webmanifest">
<link rel="preload" href="/assets/font-montserrat-italic.woff2" as="font" type="font/woff2" crossorigin><link rel="preload" href="/assets/font-montserrat.woff2" as="font" type="font/woff2" crossorigin>{preload}
''' + ''.join(f'<link rel="stylesheet" href="/assets/{c}">\n' for c in ['soon.css','home.css','home-plus.css','site.css',*css]) + f'''<script type="application/ld+json">{json.dumps({"@context":"https://schema.org","@graph":ld}, ensure_ascii=False)}</script>
</head>
<body class="home guide-page" data-site-menu>
{sprite}
<a class="skip" href="#content">Skip to content</a>
{cur(hdr)}
{cur(panel)}{body}
{cur(foot)}
''' + ''.join(f'<script src="/assets/{j}" defer></script>\n' for j in ['site.js',*js]) + '</body>\n</html>\n'
    (SITE/(path[1:]+'.html')).write_text(out); print(path, len(out))
crumbs = lambda name, path: {"@type":"BreadcrumbList","itemListElement":[{"@type":"ListItem","position":1,"name":"Home","item":"https://evadenetwork.com/"},{"@type":"ListItem","position":2,"name":name,"item":"https://evadenetwork.com"+path}]}

# ---------- /hcf ----------
def ench(x):
    lv = ' or '.join(str(c) for c in x['cost'])
    tier = ' or '.join(f'<span class="tier t-{t.lower()}">{t}</span>' for t in x['tiers'])
    lead = f'{x["name"]}{" I or II" if len(x["tiers"]) > 1 else ""}'
    return f'<tr><th scope="row">{e(lead)}</th><td data-l="What it does">{e(x["text"])}</td><td data-l="Goes on">{e(x["on"].capitalize())}</td><td data-l="Tier">{tier}</td><td data-l="Price" class="num">{lv + " levels" if lv else "Events only"}</td></tr>'
def abil(x):
    return f'<tr><th scope="row">{e(x["name"])}</th><td data-l="What it does">{e(x["text"])}</td><td data-l="Cooldown" class="num">{x["cd"]} s</td><td data-l="Price" class="num">{x["cost"]} shards</td></tr>'
body = (SRC/'hcf-body.html').read_text().replace('{{ENCHANTS}}', '\n'.join(map(ench, hcf['enchants']))).replace('{{ABILITIES}}', '\n'.join(map(abil, hcf['abilities'])))
body = re.sub(r'\{\{i:([\w-]+)\}\}', lambda m: ICON(m[1]), body)
assert '{{' not in body
P = '/media/photos/nether-2-koth'
page('/hcf', 'Minecraft HCF Server Guide: Rules, Events, Enchants | Evade Network',
     'How Hardcore Factions works on Evade Network: 5-player teams, DTR, claims, KOTH and Citadel times, classes, custom enchants, abilities and commands.',
     body, ['guide.css'], ['schedule.js','guide.js'],
     [{"@type":"Article","headline":"Evade Network HCF guide","url":"https://evadenetwork.com/hcf","dateModified":max(r['date'] for r in rel if 'date' in r),"author":{"@type":"Organization","name":"Evade Network","url":"https://evadenetwork.com/"},"image":"https://evadenetwork.com/media/photos/nether-2-koth-1280.webp"}, crumbs('HCF Guide','/hcf')],
     preload=f'\n<link rel="preload" as="image" href="{P}-p900.webp" media="(max-aspect-ratio: 3/4)" fetchpriority="high"><link rel="preload" as="image" href="{P}-1920.webp" imagesrcset="{P}-720.webp 720w, {P}-1280.webp 1280w, {P}-1920.webp 1920w" imagesizes="(max-aspect-ratio: 1/1) 170vh, 100vw" media="(min-aspect-ratio: 3.001/4)" fetchpriority="high">')

# ---------- /kitpvp ----------
kb = re.sub(r'\{\{i:([\w-]+)\}\}', lambda m: ICON(m[1]), (SRC/'kitpvp-body.html').read_text()); assert '{{' not in kb
Q = '/media/photos/kitpvp-5-agora-arena'
page('/kitpvp', 'Minecraft KitPvP and 1.8 Duels Server Guide | Evade Network',
     'KitPvP and 1.8 duels on Evade Network: 7 free kits, 10 duel arenas, 15 duel kits with 8 ranked ladders, daily events and quests. Java 1.8 and up.',
     kb, ['guide.css'], ['schedule.js','guide.js'],
     [{"@type":"Article","headline":"Evade Network KitPvP and duels guide","url":"https://evadenetwork.com/kitpvp","dateModified":max(r['date'] for r in rel if 'date' in r),"author":{"@type":"Organization","name":"Evade Network","url":"https://evadenetwork.com/"},"image":"https://evadenetwork.com"+Q+"-1280.webp"}, crumbs('KitPvP and duels','/kitpvp')],
     preload=f'\n<link rel="preload" as="image" href="{Q}-p900.webp" media="(max-aspect-ratio: 3/4)" fetchpriority="high"><link rel="preload" as="image" href="{Q}-1920.webp" imagesrcset="{Q}-720.webp 720w, {Q}-1280.webp 1280w, {Q}-1920.webp 1920w" imagesizes="(max-aspect-ratio: 1/1) 170vh, 100vw" media="(min-aspect-ratio: 3.001/4)" fetchpriority="high">')

# ---------- /updates ----------
def release(r):
    g = ''.join((f'<h3>{e(x["name"])}</h3>' if x.get('name') else '') + '<ul>' + ''.join(f'<li>{i}</li>' for i in x['items']) + '</ul>' for x in r['groups'])
    return f'''<article class="up" id="{r['id']}" aria-labelledby="{r['id']}-h" data-mode="{e(r['mode'])}">
  <div class="up-side"><p class="up-v">{e(r['version'])}</p><p class="up-d">{day(r)}</p></div>
  <div class="up-body"><h2 id="{r['id']}-h">{e(r['title'])}</h2>{g}</div>
</article>'''
ub = f'''<main id="content">
<section class="up-top"><div class="wrap">
  <h1>Patch <span class="o">log</span><span class="dot">.</span></h1>
  <p class="g-lead">What changed on the server, newest first. New here? Read the guides to <a href="/hcf">HCF</a> and <a href="/kitpvp">KitPvP and duels</a>.</p>
</div></section>
<div class="wrap ups">
{chr(10).join(map(release, rel))}
</div>
</main>'''
page('/updates', 'Patch Log: HCF, KitPvP and Network Updates | Evade Network',
     'Every update to Evade Network, newest first: HCF 2.0 with custom enchants, abilities, the Rift and the Map Pass, new KitPvP duel arenas and tournaments.',
     ub, ['guide.css'], [], [{"@type":"CollectionPage","name":"Evade Network patch log","url":"https://evadenetwork.com/updates"}, crumbs('Patch Log','/updates')])
