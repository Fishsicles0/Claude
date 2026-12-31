#!/usr/bin/env python3
"""site/assets/launcher-*.webp: the Evade Launcher pictures on /download, /press and the home page, from the
launcher's own headless screenshots, so the site shows the launcher that ships (its version, news and pages).

    ./gradlew :installer:screenshots -Pout=build/launcher-shots
    python3 scripts/build-launcher-shots.py build/launcher-shots

Each picture is written at 1600 px wide and as NAME-half.webp (800 px) for phones (srcset in build-pages.py).
"""
import pathlib
import sys
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "site" / "assets"
SHOTS = {"04-home.png": "launcher-home", "10-instances.png": "launcher-instances", "10v-versions.png": "launcher-versions",
         "11-instances-new.png": "launcher-templates", "14-mods-browse.png": "launcher-mods"}


def main() -> None:
    src = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ROOT / "installer" / "build" / "screenshots")
    for f, name in SHOTS.items():
        if not (src / f).is_file():
            print(f"  skipped {name}: no {f} in {src}")
            continue
        im = Image.open(src / f).convert("RGB")
        for suffix, w in (("", 1600), ("-half", 800)):
            out = OUT / f"{name}{suffix}.webp"
            im.resize((w, round(im.height * w / im.width)), Image.LANCZOS).save(out, "WEBP", quality=84, method=6)
            print(f"  {out.name:28} {out.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
