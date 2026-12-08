#!/usr/bin/env python3
"""site/assets/og.png, og-download.png and og-mods/<mod>.jpg: the 1200x630 pictures shown when an evadeclient.com link is shared (Discord, X, iMessage, TikTok
bios...). Drawn from HTML with the site's own fonts and a real menu screenshot, so the Minecraft versions and the mod
count always match the release (version.json, mods.json). Needs Playwright for Python (pip install playwright).

    python3 scripts/build-og-image.py          # every card
    python3 scripts/build-og-image.py --mods   # only the mod pages' cards (after mods are added or renamed)

Each mod page (/mods/<slug>) shares its own card: the mod's name, group, description and settings count over the
picture its page uses. They are JPEGs (about 60 KB each; a PNG would be ten times that), written only when the text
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
    # file: (screenshot, headline, second line of the headline, text under it)
    "og.png": ("menu.webp", "Your game,", "dialed in.", "The free Minecraft client: <b>{total} mods</b>, instant clips and 3D Replay."),
    "og-download.png": ("launcher-home.webp", "Download", "Evade.", "Free launcher for <b>Windows, macOS and Linux</b>. SHA-256 for every file."),
}


def main() -> None:
    from playwright.sync_api import sync_playwright
    ver = json.loads((ROOT / "site" / "version.json").read_text())
    mcs = sorted({ver["minecraft"], *(ver.get("versions") or {}).keys()}, key=lambda v: [int(x) for x in v.split(".")], reverse=True)
    mods = json.loads((A / "mods.json").read_text())
    total = len(mods["mods"] if isinstance(mods, dict) else mods)
    font = lambda fam, f, w, st="normal": (f"@font-face{{font-family:'{fam}';font-style:{st};font-weight:{w};"
                                          f"src:url(data:font/woff2;base64,{b64(A / f)}) format('woff2')}}")
    jobs = [] if "--mods" in sys.argv else [
        (out, card(font, shot, h1a, h1b, text.format(total=total), mcs)) for out, (shot, h1a, h1b, text) in CARDS.items()]
    jobs += mod_jobs(font, mods["mods"] if isinstance(mods, dict) else mods, mcs)
    render_all(jobs)


# The picture behind each mod page's title (build-pages.py MOD_IMG), by mod group.
MOD_SHOT = {"server": "menu-settings.webp", "visuals": "hud.webp", "hud": "hud-editor.webp", "mods": "play-clip.webp", "misc": "menu.webp"}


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
        shot = MOD_SHOT.get(m["slug"], "menu.webp")
        n = len(m.get("settings") or [])
        h = hashlib.sha256(json.dumps([m["name"], m["cat"], m["desc"], n, mcs,
                                       hashlib.sha256((A / shot).read_bytes()).hexdigest()]).encode()).hexdigest()[:16]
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


def mod_card(font, shot, m, n, mcs) -> str:
    e = htmlmod.escape
    size = 84 if len(m["name"]) <= 12 else 68 if len(m["name"]) <= 16 else 58
    facts = " &middot; ".join(x for x in (f"{n} setting{'s' if n != 1 else ''}" if n else "", "Free", "Server-safe") if x)
    return f"""<!doctype html><html><head><style>
{font('Inter', 'font-inter-latin.woff2', '400 600')}{font('Sora', 'font-sora-latin.woff2', '600 800')}
* {{ margin: 0; box-sizing: border-box; }}
body {{ width: 1200px; height: 630px; overflow: hidden; background: #050506; font-family: Inter; color: #f5f5f7; position: relative; }}
.bg {{ position: absolute; inset: 0; background: url(data:image/webp;base64,{b64(A / shot)}) center/cover; opacity: .34; }}
.fade {{ position: absolute; inset: 0; background: linear-gradient(90deg, #050506 0%, rgba(5,5,6,.92) 45%, rgba(5,5,6,.35) 100%),
  radial-gradient(50% 70% at 12% 30%, rgba(225,29,46,.30), transparent 70%); }}
.left {{ position: absolute; left: 72px; top: 0; bottom: 0; width: 760px; display: flex; flex-direction: column; justify-content: center; }}
.top {{ display: flex; align-items: center; gap: 16px; margin-bottom: 26px; }}
.mark {{ width: 52px; height: 52px; filter: drop-shadow(0 0 16px rgba(225,29,46,.6)); }}
.eyebrow {{ font: 600 22px Inter; letter-spacing: .16em; text-transform: uppercase; color: #ff6b78; }}
h1 {{ font: 800 {size}px/1 Sora; letter-spacing: -.04em; }}
p {{ margin-top: 22px; font-size: 29px; line-height: 1.35; color: #d4d4dc; display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }}
.facts {{ margin-top: 26px; font: 600 22px Inter; color: #f5f5f7; }}
.facts i {{ font-style: normal; color: #3ddc84; margin-right: 8px; }}
.url {{ position: absolute; left: 72px; bottom: 40px; font-size: 22px; color: #8b8b98; }}
.url b {{ color: #c9c9d1; font-weight: 600; }}
</style></head><body><div class="bg"></div><div class="fade"></div>
<div class="left"><div class="top"><img class="mark" src="data:image/svg+xml;base64,{b64(A / 'logo-mark.svg')}"><span class="eyebrow">{e(m["cat"])} mod &middot; Evade Client</span></div>
<h1>{e(m["name"])}</h1><p>{e(m["desc"])}</p><div class="facts"><i>&#10003;</i>{facts}</div></div>
<div class="url">evadeclient.com/mods/<b>{mod_slug(m["name"])}</b> &middot; Minecraft {' and '.join(mcs)}</div>
</body></html>"""


def card(font, shot, h1a, h1b, text, mcs) -> str:
    return f"""<!doctype html><html><head><style>
{font('Inter', 'font-inter-latin.woff2', '400 600')}{font('Sora', 'font-sora-latin.woff2', '600 800')}
* {{ margin: 0; box-sizing: border-box; }}
body {{ width: 1200px; height: 630px; overflow: hidden; background: #050506; font-family: Inter; color: #f5f5f7; position: relative; }}
.glow {{ position: absolute; inset: 0; background: radial-gradient(60% 80% at 18% 40%, rgba(225,29,46,.32), transparent 70%),
  radial-gradient(40% 60% at 85% 70%, rgba(225,29,46,.18), transparent 70%); }}
.left {{ position: absolute; left: 72px; top: 0; bottom: 0; width: 520px; display: flex; flex-direction: column; justify-content: center; }}
.mark {{ width: 64px; height: 64px; margin-bottom: 26px; filter: drop-shadow(0 0 18px rgba(225,29,46,.6)); }}
h1 {{ font: 800 84px/0.98 Sora; letter-spacing: -.045em; }}
h1 span {{ color: #ff3b4c; display: block; }}
p {{ margin-top: 26px; font-size: 27px; line-height: 1.35; color: #c9c9d1; }}
p b {{ color: #fff; font-weight: 600; }}
.mc {{ margin-top: 14px; font: 600 20px Inter; color: #ff6b78; letter-spacing: .01em; }}
.url {{ position: absolute; left: 72px; bottom: 44px; font-size: 22px; color: #8b8b98; }}
.shot {{ position: absolute; left: 640px; top: 92px; width: 760px; border-radius: 18px; overflow: hidden;
  border: 1px solid rgba(255,255,255,.12); box-shadow: 0 40px 90px -20px rgba(0,0,0,.9), 0 0 0 1px rgba(225,29,46,.18), 0 0 80px -10px rgba(225,29,46,.35); }}
.shot img {{ display: block; width: 100%; }}
.chip {{ position: absolute; left: 600px; bottom: 70px; padding: 12px 18px; border-radius: 14px; background: rgba(13,13,16,.92);
  border: 1px solid rgba(255,255,255,.14); font: 600 20px Inter; box-shadow: 0 20px 40px -10px rgba(0,0,0,.8); }}
.chip i {{ font-style: normal; color: #3ddc84; margin-right: 8px; }}
</style></head><body><div class="glow"></div>
<div class="shot"><img src="data:image/webp;base64,{b64(A / shot)}"></div>
<div class="chip"><i>&#10003;</i>Free &middot; no account &middot; no cheats</div>
<div class="left"><img class="mark" src="data:image/svg+xml;base64,{b64(A / 'logo-mark.svg')}">
<h1>{h1a}<span>{h1b}</span></h1>
<p>{text}</p><p class="mc">Minecraft {' and '.join(mcs)} &middot; Java Edition</p></div>
<div class="url">evadeclient.com</div>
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
