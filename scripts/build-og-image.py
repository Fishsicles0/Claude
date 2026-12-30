#!/usr/bin/env python3
"""site/assets/og.png, og-download.png, og-guides/<guide>.jpg and og-mods/<mod>.jpg: the 1200x630 pictures shown when an evadeclient.com link is shared (Discord, X, iMessage, TikTok
bios...). Drawn from HTML with the site's own fonts and a real menu screenshot, so the Minecraft versions and the mod
count always match the release (version.json, mods.json). Needs Playwright for Python (pip install playwright).

    python3 scripts/build-og-image.py          # every card
    python3 scripts/build-og-image.py --mods   # only the mod pages' cards (after mods are added or renamed)
    python3 scripts/build-og-image.py --guides # only the guides' cards (after a guide's h1 or lead changed)

Each mod page (/mods/<slug>) shares its own card: the mod's name, group, description and settings count over a
in-game photo. They are JPEGs (about 60 KB each; a PNG would be ten times that), written only when the text
or picture behind them changed (og-mods/index.json keeps a hash per card), and cards for removed mods are deleted.
"""
import base64
import hashlib
import html as htmlmod
import os
import sys
import json
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
A = ROOT / "site" / "assets"


def b64(p: pathlib.Path) -> str:
    return base64.b64encode(p.read_bytes()).decode()


CARDS = {
    # file: (photo behind it, headline, second line of the headline, text under it)
    "og.png": ("stage-nether-1920.webp", "Nothing", "locked", "A free Minecraft client with <b>{total} mods</b>, clips, 3D replay and every cosmetic unlocked."),
    "og-download.png": ("stage-end-1920.webp", "Download", "Evade", "Free launcher for <b>Windows, macOS and Linux</b>. SHA-256 for every file."),
}


def main() -> None:
    from playwright.sync_api import sync_playwright
    ver = json.loads((ROOT / "site" / "version.json").read_text())
    mcs = sorted({ver["minecraft"], *(ver.get("versions") or {}).keys()}, key=lambda v: [int(x) for x in v.split(".")], reverse=True)
    mods = json.loads((A / "mods.json").read_text())
    total = len(mods["mods"] if isinstance(mods, dict) else mods)
    font = lambda fam, f, w, st="normal": (f"@font-face{{font-family:'{fam}';font-style:{st};font-weight:{w};"
                                          f"src:url(data:font/woff2;base64,{b64(A / f)}) format('woff2')}}")
    if "--guides" in sys.argv:
        return render_all(guide_jobs(font, mcs))
    jobs = [] if "--mods" in sys.argv else [
        (out, card(font, shot, h1a, h1b, text.format(total=total), mcs)) for out, (shot, h1a, h1b, text) in CARDS.items()] + guide_jobs(font, mcs)
    jobs += mod_jobs(font, mods["mods"] if isinstance(mods, dict) else mods, mcs)
    render_all(jobs)


# Change this when the mod cards' design changes, so every card is drawn again.
CARD_LOOK = "network-2"

# The photo behind each mod's card, by mod group.
MOD_SHOT = {"server": "stage-end-1280.webp", "visuals": "stage-agora-1280.webp", "hud": "stage-nether-1280.webp", "mods": "stage-end-1280.webp", "misc": "stage-agora-1280.webp"}


def mod_slug(name: str) -> str:
    """Same as build-pages.py mod_slug: the page address of a mod."""
    import re
    return re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")


def mod_jobs(font, mods: list, mcs: list) -> list:
    out_dir = A / "og-mods"
    out_dir.mkdir(exist_ok=True)
    index_f = out_dir / "index.json"
    index = json.loads(index_f.read_text()) if index_f.exists() else {}
    jobs, keep = [], set()
    for m in mods:
        slug = mod_slug(m["name"])
        shot = MOD_SHOT.get(m["slug"], "stage-agora-1280.webp")
        n = len(m.get("settings") or [])
        h = hashlib.sha256(json.dumps([m["name"], m["cat"], m["desc"], n, mcs,
                                       hashlib.sha256((A / shot).read_bytes()).hexdigest(), CARD_LOOK]).encode()).hexdigest()[:16]
        keep.add(slug)
        if index.get(slug) == h and (out_dir / f"{slug}.jpg").exists():
            continue
        index[slug] = h
        jobs.append((f"og-mods/{slug}.jpg", mod_card(font, shot, m, n, mcs)))
    for f in out_dir.glob("*.jpg"):  # a renamed or removed mod leaves no stale card behind
        if f.stem not in keep:
            f.unlink()
            index.pop(f.stem, None)
    index_f.write_text(json.dumps(dict(sorted(index.items())), indent=0) + "\n")
    return jobs


def guide_jobs(font, mcs: list) -> list:
    """One card per guide in site-src/guides: its headline and the line under it."""
    (A / "og-guides").mkdir(exist_ok=True)
    jobs = []
    for f in sorted((ROOT / "site-src" / "guides").glob("*.html")):
        meta = dict(line.split(": ", 1) for line in f.read_text().split("\n---\n", 1)[0].strip().splitlines())
        lead = meta["lead"].replace("{{MCS}}", " and ".join(mcs))
        jobs.append((f"og-guides/{f.stem}.jpg", mod_card(font, "stage-agora-1280.webp", {"name": meta["h1"].rstrip("?"), "desc": lead}, 0, mcs,
                                                       guide=f.stem, end="?" if meta["h1"].endswith("?") else ".")))
    return jobs


def mod_card(font, shot, m, n, mcs, guide: str = "", end: str = ".") -> str:
    e = htmlmod.escape
    size = 88 if len(m["name"]) <= 12 else 68 if len(m["name"]) <= 16 else 58
    facts = " &middot; ".join(x for x in (f"{n} setting{'s' if n != 1 else ''}" if n else "", "Free", "Server-safe") if x)
    return f"""<!doctype html><html><head><style>
{font('Montserrat', 'font-montserrat.woff2', '500 800')}{font('Montserrat', 'font-montserrat-italic.woff2', '800 900', 'italic')}
* {{ margin: 0; box-sizing: border-box; }}
body {{ width: 1200px; height: 630px; overflow: hidden; background: #0b0708; font-family: Montserrat; font-weight: 500; color: #f5f5f7; position: relative; }}
.bg {{ position: absolute; inset: 0; background: url(data:image/webp;base64,{b64(A / shot)}) center/cover; }}
.fade {{ position: absolute; inset: 0; background: linear-gradient(90deg, rgba(11,7,8,.94) 0%, rgba(11,7,8,.72) 55%, rgba(11,7,8,.2) 100%),
  radial-gradient(50% 70% at 12% 30%, rgba(225,29,46,.30), transparent 70%); }}
.left {{ position: absolute; left: 72px; top: 0; bottom: 0; width: 760px; display: flex; flex-direction: column; justify-content: center; }}
.top {{ display: flex; align-items: center; gap: 16px; margin-bottom: 26px; }}
.mark {{ width: 52px; height: 52px; filter: drop-shadow(0 0 16px rgba(225,29,46,.6)); }}
.eyebrow {{ font: 700 24px Montserrat; color: #ff8a93; }}
h1 {{ font: italic 900 {size}px/.94 Montserrat; letter-spacing: -.04em; text-transform: uppercase; }}
h1 i {{ color: #ff5d69; }}
p {{ margin-top: 22px; font-size: 29px; line-height: 1.35; color: #d4d4dc; display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }}
.facts {{ margin-top: 26px; font: 600 22px Montserrat; color: #f5f5f7; }}
.facts i {{ font-style: normal; color: #3ddc84; margin-right: 8px; }}
.url {{ position: absolute; left: 72px; bottom: 40px; font-size: 22px; color: #8b8b98; }}
.url b {{ color: #c9c9d1; font-weight: 600; }}
</style></head><body><div class="bg"></div><div class="fade"></div>
<div class="left"><div class="top"><img class="mark" src="data:image/svg+xml;base64,{b64(A / 'logo-mark.svg')}"><span class="eyebrow">{"Guide" if guide else e(m["cat"]) + " mod"} &middot; Evade Client</span></div>
<h1>{e(m["name"])}<i>{end}</i></h1><p>{e(m["desc"])}</p>{"" if guide else f'<div class="facts"><i>&#10003;</i>{facts}</div>'}</div>
<div class="url">evadeclient.com/{"guides" if guide else "mods"}/<b>{guide or mod_slug(m["name"])}</b> &middot; Minecraft {' and '.join(mcs)}</div>
</body></html>"""


def card(font, shot, h1a, h1b, text, mcs) -> str:
    return f"""<!doctype html><html><head><style>
{font('Montserrat', 'font-montserrat.woff2', '500 800')}{font('Montserrat', 'font-montserrat-italic.woff2', '800 900', 'italic')}
* {{ margin: 0; box-sizing: border-box; }}
body {{ width: 1200px; height: 630px; overflow: hidden; background: #0b0708; font-family: Montserrat; font-weight: 500; color: #f5eff0; position: relative; }}
.bg {{ position: absolute; inset: 0; background: url(data:image/webp;base64,{b64(A / shot)}) 50% 42% / cover; }}
.fade {{ position: absolute; inset: 0; background: linear-gradient(90deg, rgba(11,7,8,.86), rgba(11,7,8,.55) 52%, rgba(11,7,8,.05)), linear-gradient(0deg, rgba(11,7,8,.7), transparent 40%); }}
.left {{ position: absolute; left: 72px; top: 0; bottom: 34px; width: 860px; display: flex; flex-direction: column; justify-content: center; }}
.top {{ display: flex; align-items: center; gap: 18px; font: 700 30px Montserrat; margin-bottom: 28px; }}
.top img {{ width: 58px; height: 58px; }}
h1 {{ font: italic 900 138px/.88 Montserrat; letter-spacing: -.045em; text-transform: uppercase; }}
h1 i {{ color: #ff5d69; }}
p {{ margin-top: 30px; font-size: 30px; line-height: 1.35; color: #f0e6e8; max-width: 740px; }}
p b {{ color: #fff; font-weight: 700; }}
.foot {{ position: absolute; left: 72px; bottom: 40px; font: 700 23px Montserrat; color: #ded2d4; }}
</style></head><body><div class="bg"></div><div class="fade"></div>
<div class="left"><div class="top"><img src="data:image/svg+xml;base64,{b64(A / 'logo-mark.svg')}">Evade Client</div>
<h1>{h1a}<br>{h1b}<i>.</i></h1>
<p>{text}</p></div>
<div class="foot">evadeclient.com &nbsp;&middot;&nbsp; Minecraft {' and '.join(mcs)}</div>
</body></html>"""


def render_all(jobs: list) -> None:
    """Draws each (file under site/assets, html) in one browser: PNG for .png, JPEG (quality 82) for .jpg."""
    if not jobs:
        print("share pictures up to date")
        return
    from playwright.sync_api import sync_playwright
    with sync_playwright() as pw:
        # CHROMIUM=/path/to/chrome uses a browser already on the machine instead of Playwright's own download
        b = pw.chromium.launch(executable_path=os.environ.get("CHROMIUM") or None)
        pg = b.new_page(viewport={"width": 1200, "height": 630})
        for out, html in jobs:
            pg.set_content(html)
            pg.evaluate("document.fonts.ready")
            pg.wait_for_timeout(150)
            jpg = out.endswith(".jpg")
            pg.screenshot(path=str(A / out), type="jpeg" if jpg else "png", **({"quality": 82} if jpg else {}))
            print(f"built site/assets/{out}")
        b.close()


if __name__ == "__main__":
    main()
