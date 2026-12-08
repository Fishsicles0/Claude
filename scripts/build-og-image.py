#!/usr/bin/env python3
"""site/assets/og.png and og-download.png: the 1200x630 pictures shown when an evadeclient.com link is shared (Discord, X, iMessage, TikTok
bios...). Drawn from HTML with the site's own fonts and a real menu screenshot, so the Minecraft versions and the mod
count always match the release (version.json, mods.json). Needs Playwright for Python (pip install playwright).

    python3 scripts/build-og-image.py
"""
import base64
import os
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
    for out, (shot, h1a, h1b, text) in CARDS.items():
        render(out, card(font, shot, h1a, h1b, text.format(total=total), mcs))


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


def render(out: str, html: str) -> None:
    from playwright.sync_api import sync_playwright
    with sync_playwright() as pw:
        # CHROMIUM=/path/to/chrome uses a browser already on the machine instead of Playwright's own download
        b = pw.chromium.launch(executable_path=os.environ.get("CHROMIUM") or None)
        pg = b.new_page(viewport={"width": 1200, "height": 630})
        pg.set_content(html)
        pg.wait_for_timeout(300)
        pg.screenshot(path=str(A / out))
        b.close()
    print(f"built site/assets/{out}")


if __name__ == "__main__":
    main()
