#!/usr/bin/env python3
"""Makes the launcher's Home photos from full-size Evade Network shots.

python3 installer/tools/hero-images.py <folder of full-size shots> name=file.jpg [name=file.jpg ...]
Names: keep, spawn, temple, hub. Each is cropped to 1920 wide or less and written to
installer/src/main/resources/evade/hero/photo-<name>.jpg (quality 88, no upscaling).
"""
import os
import sys

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "evade", "hero")


def main():
    src, pairs = sys.argv[1], [a.split("=", 1) for a in sys.argv[2:]]
    for name, file in pairs:
        im = Image.open(os.path.join(src, file)).convert("RGB")
        w, h = im.size
        ch = min(h, round(w * 10 / 16))
        im = im.crop((0, (h - ch) // 2, w, (h - ch) // 2 + ch))
        if im.width > 1920:
            im = im.resize((1920, round(1920 * im.height / im.width)), Image.LANCZOS)
        out = os.path.join(OUT, f"photo-{name}.jpg")
        im.save(out, quality=88, optimize=True, progressive=False)
        print(out, im.size, os.path.getsize(out) // 1024, "KB")


if __name__ == "__main__":
    main()
