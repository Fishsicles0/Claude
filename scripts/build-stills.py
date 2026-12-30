#!/usr/bin/env python3
"""Small still pictures of every public cosmetic for the home page's wardrobe: site/cosmetics/<id>/still.webp.

The shop's own pictures are animated strips of up to 600 KB, too heavy for a grid of small tiles. This takes the first
frame of the sharpest one at 320 px. Run it after adding cosmetics; items without one fall back to the shop picture.
"""
import json
import pathlib
from concurrent.futures import ProcessPoolExecutor

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent / "site/cosmetics"


def still(d):
    src = next((d / n for n in ("thumb-hd.png", "thumb-anim.png", "thumb.png") if (d / n).exists()), None)
    if not src:
        return 0
    im = Image.open(src)
    im = im.crop((0, 0, im.width, im.width)).convert("RGBA")
    if im.width > 320:
        im = im.resize((320, 320), Image.LANCZOS)
    im.save(d / "still.webp", quality=82, method=4)
    return (d / "still.webp").stat().st_size


if __name__ == "__main__":
    items = json.loads((ROOT / "catalog.json").read_text())["items"]
    with ProcessPoolExecutor() as pool:
        sizes = [n for n in pool.map(still, [ROOT / i["id"] for i in items if not i.get("exclusive")]) if n]
    print(f"{len(sizes)} stills, {sum(sizes) // 1024} KB")
