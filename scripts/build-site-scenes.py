#!/usr/bin/env python3
"""Turn the SiteScenes gametest shots into the home page's feature-row images (site/assets/scene-*.webp, panel-*.webp).

Shoot first (about 6 minutes per spot under software rendering):
  JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Devade.sitescenes=true -Devade.sitescenes.dir=$PWD/build/site-scenes" \
    xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest --no-daemon -q
then: python3 scripts/build-site-scenes.py build/site-scenes
Each row is a real Minecraft view; the menu and emote rows lay a crop of the open panel (shot in the same spot) on top.
"""
import sys
from PIL import Image

SRC = sys.argv[1] if len(sys.argv) > 1 else "build/site-scenes"
OUT = "site/assets"
# row -> (spot) ; the backgrounds are cut to the 7:5 feature frame
ROWS = {"mods": "forest", "hud": "meadow", "emotes": "taiga"}


def save(img, name, q=82):
    img.save(f"{OUT}/{name}", "WEBP", quality=q, method=6)
    print(f"  {name:22} {img.size[0]}x{img.size[1]}")


def frame(im, cx=0.5, cy=0.5, w=1400):
    """A 7:5 window of the 1920x1080 shot, centred near (cx, cy), scaled to 1120 px wide."""
    h = round(w * 5 / 7)
    x = min(max(round(cx * im.width - w / 2), 0), im.width - w)
    y = min(max(round(cy * im.height - h / 2), 0), im.height - h)
    return im.crop((x, y, x + w, y + h)).resize((1120, 800), Image.LANCZOS)


def shot(spot, kind):
    return Image.open(f"{SRC}/{spot}-{kind}.png").convert("RGB")


# Menu: the forest behind, two columns of the Cards view (the menu's glass shows the same forest through it)
save(frame(shot(ROWS["mods"], "clean"), 0.5, 0.66), "scene-mods.webp")
save(shot(ROWS["mods"], "menu").crop((480, 206, 1360, 650)), "panel-mods.webp", q=88)
# HUD: the real HUD in the meadow, right-hand side (compass, mod list, keystrokes, armour and hotbar)
save(frame(shot(ROWS["hud"], "hud"), 0.64, 0.4, w=1380), "scene-hud.webp")
# Emotes: the wheel over the taiga lake
save(frame(shot(ROWS["emotes"], "clean"), 0.42, 0.66), "scene-emotes.webp")
save(shot(ROWS["emotes"], "emotes").crop((520, 110, 1400, 970)), "panel-emotes.webp", q=88)
