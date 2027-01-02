#!/usr/bin/env python3
"""Builds site/hcf.html, site/kitpvp.html and site/updates.html, and fills the news and patch note cards in site/index.html.
Run from evadenetwork-site after editing src/updates.json, src/hcf-data.json, src/hcf-body.html or index.html's
header, menu or footer:   python3 src/build-pages.py
src/build-voice.py does the same job for the voice and 404 pages."""
import re, json, html, pathlib, datetime, subprocess
SRC = pathlib.Path(__file__).resolve().parent; SITE = SRC.parent / 'site'
e = html.escape
rel = json.loads((SRC/'updates.json').read_text())['releases']; rel = [r for r in rel if not r.get('hidden')]
hcf = json.loads((SRC/'hcf-data.json').read_text())
ICON = lambda n: f'<svg class="ic" aria-hidden="true"><use href="#i-{n}"/></svg>'

def day(r):
    if 'date' not in r: return e(r['when'])
    d = datetime.date.fromisoformat(r['date']); return f'<time datetime="{r["date"]}">{d:%b} {d.day}, {d.year}</time>'

# Event times come from assets/schedule.js, so the page, the calendar files and the home page can't disagree.
SCHED = json.loads(subprocess.check_output(['node', '-e', "global.window={};global.document={querySelector:()=>null,querySelectorAll:()=>[]};eval(require('fs').readFileSync(process.argv[1],'utf8'));console.log(JSON.stringify(window.EVADE_SCHEDULE.EVENTS))", str(SITE/'assets/schedule.js')]))
DAYS = ['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday']
def clock(h, m): return f'{h%12 or 12}{f":{m:02d}" if m else ""} {"AM" if h < 12 else "PM"}'
def usual(x):
    t = x['times']
    if len(t) == 12: return f'Every 2 hours, from {clock(*t[0])}'
    return (' and '.join(DAYS[d] for d in days(x)) or 'Daily') + ', ' + ', '.join(clock(*i) for i in t)
def days(x): return [] if x.get('day') is None else x['day'] if isinstance(x['day'], list) else [x['day']]
def week():
    # one row per day: the 6 PM and the 10 PM event, and anything else that runs on that day only
    at = lambda d, h: [x for x in SCHED if x['mode'] == 'HCF' and d in days(x) and x['times'][0][0] == h]
    row = ''
    for d in (1, 2, 3, 4, 5, 6, 0):
        rest = [x for x in SCHED if d in days(x) and x['times'][0][0] not in (18, 22)]
        cell = lambda h: ''.join(e(x['name']) for x in at(d, h)) or '<span class="wk-no">No event</span>'
        more = ''.join(f'<span class="wk-x">{e(x["name"])} at {clock(*x["times"][0])}</span>' for x in rest)
        row += f'<tr data-day="{d}"><th scope="row">{DAYS[d][:3]}<span class="wk-d">{DAYS[d][3:]}</span></th><td>{cell(18)}{more if d == 0 else ""}</td><td>{cell(22)}{more if d else ""}</td></tr>'
    return f'<table class="wk" data-week><caption class="sr">HCF events by day of the week, US Eastern time</caption><thead><tr><th scope="col">Day</th><th scope="col">6 PM ET</th><th scope="col">10 PM ET</th></tr></thead><tbody>{row}</tbody></table>'

# ---------- home page: patch log cards, between the build markers ----------
idx = (SITE/'index.html').read_text()
cards = ''.join(f'''<article class="card note"><div class="note-top"><span class="tag">{e(r['mode'])}</span><h3><a href="/updates#{r['id']}">{e(r['version'])}</a></h3><span class="meta">{day(r)}</span></div><ul>{''.join(f'<li>{x}</li>' for x in r['home'])}</ul></article>''' for r in [r for r in rel if r.get('home')][:3])
idx, n = re.subn(r'(<!-- build:notes -->).*?(<!-- /build:notes -->)', lambda m: m[1]+cards+m[2], idx, flags=re.S)
assert n == 1, 'notes marker missing in index.html'
# ---------- home page: event cards (schedule.js sorts them, the page shows the next eight) ----------
SHORT = {'koth':'Hold the hill for 2 minutes. Starts when two teams are out.','gates':'A hall in the Nether opens. Mobs, crops and ore pay 2x.','stairway':'Hold the top of the tower for 60 seconds.','core':'Break the core more than any other team.',
         'citadel':'Hold the keep for 5 minutes to own its treasury.','conquest':'Four zones at once. First team to 300 points wins.','teams':'Team against team. Needs 4 teams.',
         'sg':'Loot the chests, then fight. Last one standing wins.','skydrops':'Supply crates fall all over the warzone.','spleef':'Punch the floor out from under everyone.','treasure':'Find the one chest hidden in the warzone.',
         'oitc':'One arrow kills. First to 12 kills wins.','egghunt':'Find glowing eggs in the warzone.','killconfirmed':"Kill, then pick up the dog tag to score.",'boss':'Kill the boss and its guards in the warzone.',
         'totem':'The team that breaks the last block wins.','king':'One player is the King. Kill them to win.','hotzone':'Hold a zone that keeps moving.','feast':'Five loaded chests unlock in the wild.','payload':'Push the cart down the road to spawn.',
         'dragon':'Kill the dragon and take its egg home.','golden':'Double coins and XP for 10 minutes.','cup':'A 1v1 bracket. Needs 4 players.'}
assert set(SHORT) == {x['id'] for x in SCHED}, 'schedule.js and SHORT in build-pages.py list different events'
order = ['koth','stairway','gates','teams','golden','cup','citadel','conquest']   # the eight shown without JavaScript
evc = ''.join(f'<article class="card evt" data-event="{x["id"]}"><div><h3>{e(x["name"])}</h3><p>{e(SHORT[x["id"]])}</p></div><div class="evt-t"><span class="tag">{x["mode"]}</span><time data-when>{usual(x)} ET</time><span data-until></span></div></article>'
              for x in sorted(SCHED, key=lambda x: order.index(x['id']) if x['id'] in order else 99))
idx, n = re.subn(r'(<!-- build:events -->).*?(<!-- /build:events -->)', lambda m: m[1]+evc+m[2], idx, flags=re.S)
assert n == 1, 'events marker missing in index.html'
(SITE/'index.html').write_text(idx)

# ---------- shared shell ----------
s = idx
sprite = s[s.find('<svg class="sprite"'):s.find('</svg>', s.find('<svg class="sprite"'))+6]
fix = lambda t: re.sub(r'(<a [^>]*?)href="#', r'\1href="/#', t)
hdr = fix(s[s.find('<header class="hdr"'):s.find('</header>')+9])
panel = fix(s[s.find('<div class="panel" id="panel"'):s.find('<main id="content">')])
foot = fix(re.sub(r'<label class="switch">.*?</label>', '', s[s.find('<footer class="foot">'):s.find('</footer>')+9], flags=re.S))
def page(path, title, desc, body, css, js, ld, image='og.jpg', preload='', url=None, robots=''):
    if image == 'og.jpg': image = next((n for n in (f'og-{path[1:]}-2.jpg', f'og-{path[1:]}.jpg') if (SITE/'assets'/n).exists()), image)   # src/og/build.js
    url = url or 'https://evadenetwork.com' + path; cur = lambda t: t.replace(f'<a href="{path}">', f'<a href="{path}" aria-current="page">').replace(f'<a class="hdr-st" href="{path}">', f'<a class="hdr-st" href="{path}" aria-current="page">')
    out = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>{e(title)}</title>
<meta name="description" content="{e(desc)}">
<meta name="theme-color" content="#0b0708">{robots and f'<meta name="robots" content="{robots}">'}
<link rel="canonical" href="{url}">
<meta property="og:type" content="article"><meta property="og:site_name" content="Evade Network"><meta property="og:url" content="{url}"><meta property="og:title" content="{e(title)}"><meta property="og:description" content="{e(desc)}"><meta property="og:image" content="https://evadenetwork.com/assets/{image}"><meta property="og:image:width" content="1200"><meta property="og:image:height" content="630"><meta name="twitter:card" content="summary_large_image">
<link rel="icon" href="/favicon.ico" sizes="any"><link rel="icon" href="/favicon.svg" type="image/svg+xml"><link rel="apple-touch-icon" href="/apple-touch-icon.png"><link rel="manifest" href="/site.webmanifest">
<link rel="preload" href="/assets/font-montserrat-italic.woff2" as="font" type="font/woff2" crossorigin><link rel="preload" href="/assets/font-montserrat.woff2" as="font" type="font/woff2" crossorigin>{preload}
''' + ''.join(f'<link rel="stylesheet" href="/assets/{c}">\n' for c in ['soon.css','home.css','home-plus.css','site.css',*css]) + f'''{'<script type="application/ld+json">'+json.dumps({"@context":"https://schema.org","@graph":ld}, ensure_ascii=False)+'</script>' if ld else ''}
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
body = (SRC/'hcf-body.html').read_text().replace('{{WEEK}}', week()).replace('{{ENCHANTS}}', '\n'.join(map(ench, hcf['enchants']))).replace('{{ABILITIES}}', '\n'.join(map(abil, hcf['abilities'])))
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
     'KitPvP and 1.8 duels on Evade Network: 8 free kits, 10 duel arenas, 15 duel kits with 8 ranked ladders, daily events and quests. Java 1.8 and up.',
     kb, ['guide.css'], ['schedule.js','guide.js'],
     [{"@type":"Article","headline":"Evade Network KitPvP and duels guide","url":"https://evadenetwork.com/kitpvp","dateModified":max(r['date'] for r in rel if 'date' in r),"author":{"@type":"Organization","name":"Evade Network","url":"https://evadenetwork.com/"},"image":"https://evadenetwork.com"+Q+"-1280.webp"}, crumbs('KitPvP and duels','/kitpvp')],
     preload=f'\n<link rel="preload" as="image" href="{Q}-p900.webp" media="(max-aspect-ratio: 3/4)" fetchpriority="high"><link rel="preload" as="image" href="{Q}-1920.webp" imagesrcset="{Q}-720.webp 720w, {Q}-1280.webp 1280w, {Q}-1920.webp 1920w" imagesizes="(max-aspect-ratio: 1/1) 170vh, 100vw" media="(min-aspect-ratio: 3.001/4)" fetchpriority="high">')

# ---------- /join, /what-is-hcf, /events (thread "Turn evadenetwork.com visitors into players") ----------
ORG = {"@type":"Organization","name":"Evade Network","url":"https://evadenetwork.com/"}
def pre(p): return f'\n<link rel="preload" as="image" href="{p}-p900.webp" media="(max-aspect-ratio: 3/4)" fetchpriority="high"><link rel="preload" as="image" href="{p}-1920.webp" imagesrcset="{p}-720.webp 720w, {p}-1280.webp 1280w, {p}-1920.webp 1920w" imagesizes="(max-aspect-ratio: 1/1) 170vh, 100vw" media="(min-aspect-ratio: 3.001/4)" fetchpriority="high">'
def src(name, **more):
    b = (SRC/f'{name}-body.html').read_text()
    for k, v in more.items(): b = b.replace('{{'+k+'}}', v)
    b = re.sub(r'\{\{i:([\w-]+)\}\}', lambda m: ICON(m[1]), b); assert '{{' not in b, name; return b

page('/join', 'How to Join Evade Network: Minecraft Server IP and Help',
     'Join Evade Network free on Minecraft Java 1.8 or newer. The server address is play.evadenetwork.com. Steps, versions and fixes if you can\'t connect.',
     src('join'), ['guide.css','players.css'], ['guide.js','players.js'], [crumbs('How to join','/join')], preload=pre('/media/photos/hub-2-island'))

page('/what-is-hcf', 'What Is HCF in Minecraft? Hardcore Factions Explained',
     'HCF means Hardcore Factions. What DTR, raidable, SOTW, KOTH and deathban mean, how a map goes, how it differs from Factions, and tips for your first fights.',
     src('what-is-hcf'), ['guide.css','players.css'], ['guide.js'],
     [{"@type":"Article","headline":"What is HCF in Minecraft?","url":"https://evadenetwork.com/what-is-hcf","datePublished":"2026-12-30","dateModified":"2026-12-30","author":ORG,"publisher":ORG,"image":"https://evadenetwork.com/media/photos/hcf-spawn-5-aerial-1280.webp"}, crumbs('What is HCF?','/what-is-hcf')],
     preload=pre('/media/photos/hcf-spawn-5-aerial'))

# id -> what it is, the calendar entry's hour (None = no calendar file: it runs every 2 hours), minutes to block out
EV = {'koth':('Hold the hill for 2 minutes. The winner gets gapples, diamonds, pearls and one extra prize to pick.',20,30),
      'gates':('A hall in the Nether opens for 45 minutes. Mobs, crops, ore and XP pay 2x, and everyone gets 20 minutes inside.',19,45),
      'stairway':('Climb a 90-block tower and hold the top alone for 60 seconds.',None,0),
      'core':('A core appears at one of the event sites. The team that breaks it the most wins.',None,0),
      'citadel':('Hold the walled keep alone for 5 minutes. The winners own its treasury until the next siege.',18,60),
      'conquest':('Hold four shrines to score. The first team to 300 points wins, and each death costs your team 10.',18,60),
      'teams':('Team against team, in a bracket.',21,60),
      'sg':('Loot the chests, then fight. The last one standing wins. Type <code>/games join</code>, and your own items are kept safe.',13,30),
      'skydrops':('Supply crates fall all over the warzone. Get to one first for potions, pearls, abilities, enchant books and keys.',16,15),
      'spleef':('Punch the floor out from under everyone. The last one standing wins. Type <code>/games join</code>.',17,10),
      'treasure':('One chest is hidden in the warzone. After 5 minutes you get a box to search in, and it keeps shrinking.',17,30),
      'oitc':('One arrow kills, and a kill gives your arrow back. First to 12 kills wins. Type <code>/games join</code>.',23,10),
      'egghunt':('Glowing eggs are hidden round the warzone for 10 minutes. Each one pays shards, and the most eggs wins.',18,10),
      'killconfirmed':("Every kill drops a dog tag for 20 minutes. Pick up an enemy's tag to score, or a teammate's to deny it.",18,20),
      'boss':('A boss and its guards stand in the warzone. The most damage wins team points, and the last hit gets a Rare key.',22,15),
      'totem':('A pillar goes up in the warzone. Every block breaks in one hit, and the team that breaks the last one wins.',22,20),
      'king':('One player is the King for 15 minutes and everyone sees where they are. Kill them, or survive as King, to win.',22,15),
      'hotzone':('Hold a zone that keeps moving round the warzone.',22,15),
      'feast':('Five loaded chests land in the wild and unlock when a timer runs out.',22,10),
      'payload':('Stand by the cart to push it down the road to spawn. The team that pushed it furthest wins.',22,15),
      'dragon':('A dragon circles over the End. The winners take the Dragon Egg home.',15,20),
      'golden':('Double coins and XP on every KitPvP kill for 10 minutes.',20,10),
      'cup':('A 1v1 bracket anyone can enter with <code>/ptourney join</code>. The kit changes every day.',21,45)}
assert set(EV) == {x['id'] for x in SCHED}, 'schedule.js and EV in build-pages.py list different events'
(SITE/'calendar').mkdir(exist_ok=True)
for f in (SITE/'calendar').glob('*.ics'): f.unlink()
VTZ = 'BEGIN:VTIMEZONE\r\nTZID:America/New_York\r\nBEGIN:DAYLIGHT\r\nTZOFFSETFROM:-0500\r\nTZOFFSETTO:-0400\r\nTZNAME:EDT\r\nDTSTART:20070311T020000\r\nRRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=2SU\r\nEND:DAYLIGHT\r\nBEGIN:STANDARD\r\nTZOFFSETFROM:-0400\r\nTZOFFSETTO:-0500\r\nTZNAME:EST\r\nDTSTART:20071104T020000\r\nRRULE:FREQ=YEARLY;BYMONTH=11;BYDAY=1SU\r\nEND:STANDARD\r\nEND:VTIMEZONE\r\n'
def ics(x):
    text, hour, mins = EV[x['id']]
    if hour is None: return ''
    hm = next(t for t in x['times'] if t[0] == hour); first = datetime.date(2026, 12, 27)  # a Sunday
    if days(x): first += datetime.timedelta(days=days(x)[0])
    rule = 'FREQ=WEEKLY;BYDAY=' + ','.join(DAYS[d][:2].upper() for d in days(x)) if days(x) else 'FREQ=DAILY'
    need = f' Needs {x["need"]}.' if x.get('need') else ''
    desc = (re.sub('<[^>]+>', '', text) + need + ' Join at play.evadenetwork.com. Times can change: https://evadenetwork.com/events').replace(',', '\\,').replace(';', '\\;')
    lines = ['BEGIN:VEVENT', f'UID:{x["id"]}@evadenetwork.com', 'DTSTAMP:20261230T000000Z', f'DTSTART;TZID=America/New_York:{first:%Y%m%d}T{hm[0]:02d}{hm[1]:02d}00', f'DURATION:PT{mins}M', 'RRULE:'+rule,
             f'SUMMARY:{x["name"]} on Evade Network ({x["mode"]})', 'DESCRIPTION:'+desc, 'URL:https://evadenetwork.com/events', 'TRANSP:TRANSPARENT', 'END:VEVENT']
    fold = lambda l: '\r\n '.join(l[i:i+70] for i in range(0, len(l), 70))
    (SITE/'calendar'/f'{x["id"]}.ics').write_bytes(('BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Evade Network//Events//EN\r\nCALSCALE:GREGORIAN\r\n'+VTZ+'\r\n'.join(map(fold, lines))+'\r\nEND:VCALENDAR\r\n').encode())
    which = f' <span>({clock(*hm)} ET)</span>' if len(x['times']) > 1 else ''
    return f'<a class="p-cal" href="/calendar/{x["id"]}.ics" download="evade-{x["id"]}.ics" aria-label="Add {e(x["name"])} to your calendar">{ICON("cal")}Add to calendar{which}</a>'
def evrow(x):
    need = f' Needs {x["need"]}.' if x.get('need') else ''
    return f'    <li data-event="{x["id"]}"><div class="ev-n"><h3>{e(x["name"])} <span class="p-mode">{x["mode"]}</span></h3><p>{EV[x["id"]][0]}{need}</p>{ics(x)}</div><p class="ev-t"><time data-when>{usual(x)}</time><span data-until></span></p></li>'
page('/events', 'Event Times: KOTH, Citadel and KitPvP Cups | Evade Network',
     'When the next KOTH, Citadel, Conquest, Golden Hour and Practice Cup start on Evade Network, in your own time zone. Add them to your calendar.',
     src('events', EVENTS='\n'.join(map(evrow, SCHED)), WEEK=week()), ['guide.css','players.css'], ['schedule.js','players.js'], [crumbs('Events','/events')], preload=pre('/media/photos/events-1-citadel'))

# Shell for /leaderboards, /player and /team: worker/stats.js fills the {{...}} parts with the live numbers.
page('/_stats', '{{TITLE}}', '{{DESC}}', '<main id="content">{{BODY}}</main>', ['guide.css','players.css'], ['players.js'], [], image='og-leaderboards-2.jpg', url='{{URL}}')

# ---------- /updates ----------
def release(r, i):
    g = ''.join((f'<h3>{e(x["name"])}</h3>' if x.get('name') else '') + '<ul>' + ''.join(f'<li>{i}</li>' for i in x['items']) + '</ul>' for x in r['groups'])
    return f'''<article class="up" id="{r['id']}" aria-labelledby="{r['id']}-h" data-mode="{e(r['mode'])}">
  <div class="up-side"><p class="up-v">{e(r['version'])}</p><p class="up-d">{day(r)}</p></div>
  <div class="up-body"><h2 id="{r['id']}-h">{e(r['title'])}</h2>{g if i < 3 else f'<details class="up-m"><summary>Show what changed</summary>{g}</details>'}</div>
</article>'''
ub = f'''<main id="content">
<section class="g-hero g-short"><div class="g-bg" aria-hidden="true"><picture><source media="(max-aspect-ratio: 3/4)" srcset="/media/photos/end-4-outpost-p900.webp"><img src="/media/photos/end-4-outpost-1920.webp" srcset="/media/photos/end-4-outpost-720.webp 720w, /media/photos/end-4-outpost-1280.webp 1280w, /media/photos/end-4-outpost-1920.webp 1920w" sizes="(max-aspect-ratio: 1/1) 170vh, 100vw" alt="" width="1920" height="1200" fetchpriority="high"></picture></div><div class="wrap">
  <h1>Patch <span class="o">log</span><span class="dot">.</span></h1>
  <p class="g-lead">What changed on the server, newest first. New here? Read the guides to <a href="/hcf">HCF</a> and <a href="/kitpvp">KitPvP and duels</a>.</p>
</div></section>
<div class="wrap ups">
{chr(10).join(release(r, i) for i, r in enumerate(rel))}
</div>
</main>'''
page('/updates', 'Patch Log: HCF, KitPvP and Network Updates | Evade Network',
     'Every update to Evade Network, newest first: the Gates of Hell, store ranks, custom enchants, new KitPvP duel arenas and tournaments.',
     ub, ['guide.css'], ['guide.js'], [{"@type":"CollectionPage","name":"Evade Network patch log","url":"https://evadenetwork.com/updates"}, crumbs('Patch Log','/updates')], preload=pre('/media/photos/end-4-outpost'))

# ---------- /store ----------
import runpy
icons = ','.join(runpy.run_path(str(SRC/'store/icons.py'))['names']); js = SITE/'assets/store.js'
js.write_text((SRC/'store/store.js').read_text().replace('{{ICONS}}', icons))
P = '/media/photos/hcf-spawn-6-plaza'
page('/store', 'Evade Store: Spend Your HCF Gift Card Code | Evade Network',
     'Win an HCF map or event on Evade Network, get a gift card code and spend it here on ability items and more. Nothing costs real money.',
     (SRC/'store-body.html').read_text(), ['guide.css','store.css'], ['store.js'], [crumbs('Store','/store')],
     preload=f'\n<link rel="preload" as="image" href="{P}-960.webp" media="(max-aspect-ratio: 3/4)" fetchpriority="high"><link rel="preload" as="image" href="{P}-1920.webp" imagesrcset="{P}-720.webp 720w, {P}-1280.webp 1280w, {P}-1920.webp 1920w" imagesizes="(max-aspect-ratio: 1/1) 170vh, 100vw" media="(min-aspect-ratio: 3.001/4)" fetchpriority="high">')

# ---------- /support ----------
page('/support', 'Help and Support | Evade Network',
     'Get help on Evade Network: open a Discord ticket, report a player or a bug in game, appeal a punishment, or fix a connection problem.',
     src('support'), ['guide.css'], ['guide.js'], [crumbs('Support','/support')], preload=pre('/media/photos/hub-2-island'))

# ---------- /legal/*: DRAFTS until John signs them off, so they stay out of search. Text: src/pages/legal-*.html ----------
POL = [('privacy','Privacy')]   # terms and refunds are parked with the paid store
(SITE/'legal').mkdir(exist_ok=True)
for k, _ in POL:
    b = (SRC/'pages'/f'legal-{k}.html').read_text(); title = re.search('<h1>(.*?)</h1>', b)[1]; desc = re.search(r'<!--\s*desc:(.*?)-->', b)[1].strip()
    upd = re.search('<p class="upd">(.*?)</p>', b, re.S)[1]; b = b[b.find('<h2>'):]; secs = []
    def sid(m):
        t = html.unescape(re.sub('<[^>]+>', '', m[1])); i = re.sub(r'[^a-z0-9]+', '-', t.lower()).strip('-'); secs.append((i, m[1])); return f'<h2 id="{i}">{m[1]}</h2>'
    b = re.sub('<h2>(.*?)</h2>', sid, b)
    tabs = ''.join(f'<a href="/legal/{x}"{" aria-current=page" if x == k else ""}>{n}</a>' for x, n in POL if len(POL) > 1)
    toc = '<ul>' + ''.join(f'<li><a href="#{i}">{t}</a></li>' for i, t in secs) + '</ul>'
    page(f'/legal/{k}', f'{html.unescape(title)} | Evade Network', desc, f'''<main id="content" class="pol">
<section class="up-top"><div class="wrap"><h1>{title}<span class="dot">.</span></h1><p class="g-lead">{upd}</p></div></section>
<nav class="g-nav pol-nav" aria-label="Store policies"><div class="wrap">{tabs}</div></nav>
<div class="wrap pol-in">
  <nav class="pol-toc" aria-label="On this page"><p>On this page</p>{toc}</nav>
  <div class="pol-doc"><p class="pol-draft" role="note"><b>Draft.</b> This page is not final and does not apply yet. Parts marked ??? are waiting on a decision.</p>{b}</div>
</div></main>''', ['guide.css'], [], [], robots='noindex,nofollow')
