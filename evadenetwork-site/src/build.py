#!/usr/bin/env python3
"""Fills the store page and the draft policy pages from their templates.
Run after editing anything in src/:  python3 src/build.py   (writes into site/).
Plain string templating, no dependencies. The output files in site/ are committed, so deploying
never needs this script; it only keeps the FAQ text and its structured data in one place."""
import html, json, pathlib, re
SRC = pathlib.Path(__file__).resolve().parent; SITE = SRC.parent / 'site'
E_PATHS = '<g transform="translate(9 0) skewX(-16)"><path d="M14 10h9v44h-9z"/><path d="M25 10h29l-4 9H25z"/><path d="M25 45h25l-4 9H25z"/><path d="M29 27.5h21l-3.5 9H29z"/><path d="M1 28.5h10v2.5H1z" opacity=".75"/><path d="M-5 33h14v2.5H-5z" opacity=".45"/></g>'
def emark(gid, cls):
    return (f'<svg class="{cls}" viewBox="-6 6 64 52" aria-hidden="true"><defs><linearGradient id="{gid}" x1="0" y1="0" x2="1" y2="1">'
            f'<stop offset="0" stop-color="#ff6a77"/><stop offset=".5" stop-color="#e11d2e"/><stop offset="1" stop-color="#8f0b18"/></linearGradient></defs>'
            f'<g fill="url(#{gid})">{E_PATHS}</g></svg>')
DC = '<svg class="dc" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M20.3 4.4A19.6 19.6 0 0 0 15.4 3l-.6 1.3a18.2 18.2 0 0 0-5.6 0L8.6 3a19.5 19.5 0 0 0-4.9 1.5C.6 9.1-.3 13.7.1 18.2a19.7 19.7 0 0 0 6 3l1.3-2.1c-.7-.3-1.4-.6-2-1l.5-.4a14 14 0 0 0 12.2 0l.5.4c-.6.4-1.3.7-2 1l1.3 2.1a19.6 19.6 0 0 0 6-3c.5-5.2-.9-9.7-3.6-13.8zM8 15.5c-1.2 0-2.2-1.1-2.2-2.4s1-2.4 2.2-2.4 2.2 1.1 2.2 2.4-1 2.4-2.2 2.4zm8 0c-1.2 0-2.2-1.1-2.2-2.4s1-2.4 2.2-2.4 2.2 1.1 2.2 2.4-1 2.4-2.2 2.4z"/></svg>'

# FAQ: (question, answer). Answers may hold simple <a> links. DRAFT answers are marked in the text.
FAQ = [
 ("Is anything in the store pay-to-win?",
  "No. Everything is cosmetic or a small convenience that never changes a fight: zero stats, kits, keys, lives or gear. Everyone plays with the same kits and the same rules."),
 ("How does delivery work?",
  "Set your Minecraft Java name before you check out. After payment, the item is given to that name automatically, right away if you are online or the next time you join. Gifts go to the name you enter for the gift. If something has not arrived within 24 hours, <a href=\"/support\">contact support</a>."),
 ("What does \u201clifetime\u201d mean?",
  "Ranks, cosmetics and perks stay on your Minecraft name for as long as Evade Network runs. They are one-time purchases, not subscriptions, and they never expire."),
 ("What survives an HCF map reset?",
  "Everything you buy: ranks, tags, colors, messages, effects and perks. A map reset clears in-game progress like factions, claims, gear and balance for everyone, buyers included."),
 ("How do refunds work?",
  "If an item never arrives or you were charged twice, you get a full refund. Because items are delivered instantly, other refunds are handled case by case within 14 days. Parents: if your child bought something without permission, contact us within 30 days. Read the <a href=\"/legal/refunds\">refund policy</a> (draft until the store opens)."),
 ("I\u2019m a parent. What is my child buying?",
  "Digital cosmetic items for our Minecraft server. Every purchase is a one-time payment with a clear price: no subscriptions, no random loot boxes, and nothing that gives an advantage. Players under 18 need a parent or guardian\u2019s permission to buy. The payment provider emails a receipt for every order."),
 ("Can I buy something for a friend?",
  "Yes. Any item can be sent as a gift: choose \u201cSend as a gift\u201d in your cart and enter their Minecraft name. Gift cards give store credit they can spend on anything."),
 ("Do I need an account?",
  "No. The store only needs your Minecraft Java name. Evade Network is Java Edition only."),
]
def faq_html():
    out = []
    for i, (q, a) in enumerate(FAQ):
        out.append(f'    <details class="qa"><summary><h3>{html.escape(q)}</h3><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg></summary><div class="qa-a"><p>{a}</p></div></details>')
    return '\n'.join(out)
def faq_ld():
    plain = lambda s: re.sub(r'<[^>]+>', '', s)
    return json.dumps({"@type": "FAQPage", "@id": "https://evadenetwork.com/store#faq", "mainEntity": [
        {"@type": "Question", "name": q, "acceptedAnswer": {"@type": "Answer", "text": plain(a)}} for q, a in FAQ]}, ensure_ascii=False)
# Static first paint of the category bar and the "All" cards, from the same catalogue the page script reads.
# The script re-renders them with identical markup, so there is no layout shift and the cards exist without JavaScript.
def catalog():
    src = (SITE / 'assets/catalog.js').read_text()
    return json.loads(src[src.index('{', src.index('EVADE_CATALOG')):src.rindex('}') + 1])
ARROW = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12h14M13 6l6 6-6 6"/></svg>'
def tabs_html(c):
    t = [{'id': 'all', 'name': 'All'}] + c['categories']
    return ''.join(f'<button type="button" role="tab" class="tab" id="tab-{x["id"]}" data-cat="{x["id"]}" aria-controls="panel" aria-selected="{"true" if i == 0 else "false"}" tabindex="{0 if i == 0 else -1}">{html.escape(x["name"])}</button>' for i, x in enumerate(t)) + '<span class="tab-pill" aria-hidden="true"></span>'
def cards_html(c):
    buy = lambda i: i.get('status') == 'on_sale' and isinstance(i.get('price'), int) and i['price'] > 0
    out = []
    for i, k in enumerate(c['categories']):
        n = sum(1 for it in c['items'] if it['cat'] == k['id'] and buy(it))
        e = html.escape
        out.append(f'''<article class="cat c-{k['id']}{' wide' if k.get('wide') else ''}"{f' data-fit="{k["artFit"]}"' if k.get('artFit') else ''} style="--art:url({k['art']})">
  <div class="c-art" aria-hidden="true"></div><span class="glare" aria-hidden="true"></span>
  <span class="c-n" aria-hidden="true">{i + 1:02d}</span><span class="c-soon">{f'{n} on sale' if n else 'Opening soon'}</span>
  <div class="c-tx"><p class="c-k">{e(k['kicker'])}</p><h3 id="ch-{k['id']}">{e(k['name'])}</h3><p>{e(k['blurb'])}</p></div>
  <button type="button" class="c-go" data-go="{k['id']}"><span>{e(k['cta'])}</span>{ARROW}</button></article>''')
    return '<div class="cats">' + ''.join(out) + '</div>'
def fill(t):
    t = re.sub(r'\{\{E:(\w+):([\w-]+)\}\}', lambda m: emark(m.group(1), m.group(2)), t)
    c = catalog(); t = t.replace('{{NCAT}}', f"{len(c['categories']):02d}").replace('{{TABS}}', tabs_html(c)).replace('{{CARDS}}', cards_html(c))
    return t.replace('{{DC}}', DC).replace('{{FAQ_HTML}}', faq_html()).replace('{{FAQ_LD}}', faq_ld())

# site/store-preview.html is now edited by hand (store in the home design, Dec 18). Its old template is
# out of date, so it is only rebuilt when asked:  python3 src/build.py --store
import sys
if '--store' in sys.argv: (SITE / 'store-preview.html').write_text(fill((SRC / 'store-preview.tpl.html').read_text())); 
# Policy pages: one shell, body from src/legal/*.html. All are DRAFTS until John signs them off.
shell = (SRC / 'legal.tpl.html').read_text()
for f in sorted((SRC / 'pages').glob('*.html')):
    body = f.read_text(); title = re.search(r'<h1>(.*?)</h1>', body).group(1)
    # Dec 20: section ids + an "On this page" list built from the h2s (sticky on desktop, folded on phones).
    secs = []
    def _id(m):
        t = re.sub('<[^>]+>', '', m.group(1)); sid = re.sub(r'[^a-z0-9]+', '-', html.unescape(t).lower()).strip('-')
        secs.append((sid, t)); return f'<h2 id="{sid}"><span class="h2n" aria-hidden="true">{len(secs):02d}</span>{m.group(1)}</h2>'
    body = re.sub(r'<h2>(.*?)</h2>', _id, body)
    toc = ''.join(f'<li><a href="#{i}">{t}</a></li>' for i, t in secs)
    toc = f'<details class="toc" open><summary>On this page</summary><ol>{toc}</ol></details>' if len(secs) > 2 else ''
    body = re.sub(r'(</h1>\s*(?:<p class="upd">.*?</p>)?)', lambda m: m.group(1) + '\n' + toc, body, count=1, flags=re.S)
    desc = re.search(r'<!--\s*desc:(.*?)-->', body).group(1).strip()
    out = fill(shell).replace('{{TITLE}}', html.unescape(re.sub('<[^>]+>', '', title))).replace('{{DESC}}', desc).replace('{{BODY}}', body)
    href = '/' + f.stem.replace('legal-', 'legal/'); out = out.replace(f'<a href="{href}">', f'<a href="{href}" aria-current="page">', 1)
    dest = SITE / (f.stem.replace('legal-', 'legal/') + '.html'); dest.parent.mkdir(exist_ok=True); dest.write_text(out)
    print('wrote', dest.relative_to(SITE))

