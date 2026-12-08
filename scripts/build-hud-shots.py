#!/usr/bin/env python3
"""site/assets/hud.webp and hud-editor.webp, the in-game HUD pictures on Home, Showcase and the press kit, from the
SiteScenes game test: a meadow at noon with pearl and wind charge cooldowns running, no FPS counter and no chat.

    JAVA_TOOL_OPTIONS="-Devade.sitescenes=true -Devade.sitescenes.only=meadow -Devade.sitescenes.nofps=true \
      -Devade.sitescenes.dir=$PWD/site-scenes" xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest -q
    python3 scripts/build-hud-shots.py [site-scenes]

build-pages.py then writes their half-width copies. (build-shots.py, which converts the regular game test's
screenshots, leaves these two alone: those runs show an FPS counter and test chat.)
"""
import pathlib
import sys

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
src = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ROOT / "site-scenes")
for shot, out in (("meadow-hud.png", "hud.webp"), ("meadow-editor.png", "hud-editor.webp")):
    f = src / shot
    if not f.is_file():
        sys.exit(f"build-hud-shots: {f} is missing (run the SiteScenes game test first, see this file's header)")
    Image.open(f).convert("RGB").save(ROOT / "site" / "assets" / out, quality=70, method=6)
    print(f"built site/assets/{out}")
