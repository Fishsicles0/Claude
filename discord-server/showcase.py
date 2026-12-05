"""The #cosmetics showcase image, built from the Evade Shop's live catalogue.

render(items) draws an "EVADE COSMETICS · ALL FREE" (or "EVADE SHOP · COMING SOON") grid: every animated Special item (up to 10)
plus a varied pick of others, 15 tiles in all. Uses the Chromium + Playwright that are
pre-installed in this environment (through node), and only Python's standard library, so the
hourly sync can run it without installing anything.

fingerprint(items) says which lineup an image shows; sync_site.py redraws the image only when
it changes.
"""

from __future__ import annotations

import hashlib
import html
import json
import struct
import subprocess
import tempfile
import urllib.request
from pathlib import Path

import site_content

TILES = 15
SLOT_LABEL = {"CAPE": "Cape", "WINGS": "Wings", "HAT": "Hat", "PET": "Pet", "AURA": "Aura", "BACK": "Back",
              "MASK": "Mask", "EMOTE": "Emote", "TRAIL": "Trail", "KILL_EFFECT": "Kill effect",
              "WIN_EFFECT": "Win effect", "ITEM_SKIN": "Sword skin"}
VARIETY = ["WINGS", "CAPE", "PET", "BACK", "ITEM_SKIN", "HAT", "AURA", "MASK", "TRAIL"]


def pick(items: list[dict]) -> list[dict]:
    """Specials first (up to 10), then one item per slot in VARIETY order, round-robin."""
    has_thumb = [i for i in items if "thumb.png" in (i.get("assets") or {}).get("files", {})]
    chosen = [i for i in has_thumb if i.get("rarity") == "special"][:10]
    pools = {slot: [i for i in has_thumb if i.get("slot") == slot and i not in chosen] for slot in VARIETY}
    while len(chosen) < TILES and any(pools.values()):
        for slot in VARIETY:
            if pools[slot] and len(chosen) < TILES:
                chosen.append(pools[slot].pop(0))
    return chosen


def is_free(items: list[dict]) -> bool:
    return all(not it.get("priceCents") for it in items)


def fingerprint(items: list[dict]) -> str:
    key = json.dumps([len(items), is_free(items)] + [(i["id"], (i.get("assets") or {}).get("files", {}).get("thumb.png"))
                                     for i in pick(items)])
    return hashlib.sha256(key.encode()).hexdigest()[:12]


def _png_size(data: bytes) -> tuple[int, int]:
    return struct.unpack(">II", data[16:24]) if data[:8] == b"\x89PNG\r\n\x1a\n" else (0, 0)


def render(items: list[dict], out: Path) -> Path:
    chosen = pick(items)
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        tiles = []
        for it in chosen:
            req = urllib.request.Request(f"{site_content.SITE}/cosmetics/{it['id']}/thumb.png", headers=site_content.UA)
            data = urllib.request.urlopen(req, timeout=30).read()
            (tmp / f"{it['id']}.png").write_bytes(data)
            w, h = _png_size(data)
            # Animated items are a vertical strip of frames: show the first (square) one.
            style = f"background-image:url('{it['id']}.png');" + ("image-rendering:pixelated;" if w and w <= 128 else "")
            special = it.get("rarity") == "special"
            tag = "✦ Special · animated" if special else SLOT_LABEL.get(it.get("slot"), str(it.get("slot", "")).title())
            tiles.append(f'<div class="t{" sp" if special else ""}"><div class="img" style="{style}"></div>'
                         f'<div class="n">{html.escape(it["name"])}</div><div class="k">{tag}</div></div>')
        kinds = ", ".join(label for slot, label, _ in site_content.SLOTS if any(i.get("slot") == slot for i in items))
        free = is_free(items)
        page = PAGE.replace("{{BADGE}}", "All free" if free else "Coming soon").replace(
            "{{TITLE}}", "EVADE <span>COSMETICS</span>" if free else "EVADE <span>SHOP</span>").replace(
            "{{FOOT}}", "Free for every Evade player · open the Wardrobe in game · browse in 3D at <b>evadeclient.com/shop</b>"
            if free else "Cosmetic only · no gameplay advantage · preview every item in 3D at <b>evadeclient.com/shop</b>")
        page = page.replace("{{COUNT}}", str(len(items))).replace("{{KINDS}}", html.escape(kinds)).replace("{{TILES}}", "".join(tiles))
        (tmp / "showcase.html").write_text(page)
        script = (
            "const {chromium}=require('playwright');(async()=>{const b=await chromium.launch();"
            "const p=await b.newPage({viewport:{width:1600,height:900}});"
            f"await p.goto('file://{tmp}/showcase.html');await p.waitForTimeout(500);"
            f"await p.screenshot({{path:{json.dumps(str(out))},fullPage:true}});await b.close()}})()"
            ".catch(e=>{console.error(e);process.exit(1)})")
        subprocess.run(["node", "-e", script], check=True, timeout=120, capture_output=True)
    return out


PAGE = """<!doctype html><html><head><meta charset="utf-8"><style>
html,body{margin:0;width:1600px;background:#0a0607}
.w{padding:56px 60px 60px;background:radial-gradient(ellipse 70% 40% at 50% 0%,rgba(229,56,59,.30),transparent 70%),
 linear-gradient(180deg,#120809,#0a0607);font-family:'Helvetica Neue',Arial,sans-serif;color:#f3eded}
h1{margin:0;text-align:center;font:italic 900 78px/1 'Arial Black',Arial,sans-serif;letter-spacing:-1px;text-shadow:0 0 26px rgba(255,60,70,.55)}
h1 span{color:#ff4552}
.soon{display:block;width:max-content;margin:18px auto 8px;padding:8px 22px;border:2px solid #ff4552;border-radius:999px;
 font:700 24px/1 'Helvetica Neue',Arial;letter-spacing:6px;color:#ffb3b8;text-transform:uppercase}
.sub{text-align:center;color:#cdb6b8;font-size:22px;margin:16px 60px 40px;line-height:1.4}
.g{display:grid;grid-template-columns:repeat(5,1fr);gap:22px}
.t{background:linear-gradient(180deg,#1c1214,#140c0e);border:1px solid #2e1d20;border-radius:18px;padding:14px 14px 18px;text-align:center}
.t.sp{border-color:#7a2026;box-shadow:0 0 22px rgba(229,56,59,.22) inset}
.img{height:230px;width:230px;margin:0 auto;background-repeat:no-repeat;background-size:100% auto;background-position:center top}
.n{margin-top:12px;font:700 23px/1.2 'Helvetica Neue',Arial}
.k{margin-top:6px;font:600 17px/1 'Helvetica Neue',Arial;color:#a89396;letter-spacing:1px}
.sp .k{color:#ff6b74}
.f{text-align:center;margin-top:40px;color:#a89396;font-size:21px;letter-spacing:1px}
.f b{color:#ff4552}
</style></head><body><div class="w">
<h1>{{TITLE}}</h1><span class="soon">{{BADGE}}</span>
<div class="sub">{{COUNT}} cosmetics · {{KINDS}}</div>
<div class="g">{{TILES}}</div>
<div class="f">{{FOOT}}</div>
</div></body></html>"""
