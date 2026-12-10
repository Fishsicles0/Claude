#!/usr/bin/env python3
"""Turn the SiteScenes gametest shots into the home page's feature-row images (site/assets/scene-*.webp, panel-*.webp).

Shoot first, with Evade Shaders at sunset and GUI scale 3 (about 25 minutes per spot under software rendering):
  JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Devade.sitescenes=true -Devade.sitescenes.dir=$PWD/build/site-scenes \
    -Devade.sitescenes.shaders=HIGH -Devade.sitescenes.gui=3 -Devade.sitescenes.time=11900 -Devade.sitescenes.yaw=95 \
    -Devade.sitescenes.only=cherry,forest,taiga,meadow -Devade.sitescenes.nofps=true" \
    xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest --no-daemon -q
then: python3 scripts/build-site-scenes.py build/site-scenes
Each row is a real Minecraft view; the menu and emote rows lay a crop of the open panel (shot in the same spot) on top.
"""
import sys
from PIL import Image

import sys
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter

SRC = sys.argv[1] if len(sys.argv) > 1 else "build/site-scenes"
OUT = "site/assets"
# row -> spot. The scenes are cut to the 7:5 tile frame; the open UI goes on top as its own picture at native size
# (panel-*.webp), so the menu text and emote wheel stay sharp on retina phones.
ROWS = {"mods": "forest", "hud": "taiga", "emotes": "forest", "replay": "taiga"}


def save(img, name, q=84):
    img.save(f"{OUT}/{name}", "WEBP", quality=q, method=6)
    print(f"  {name:22} {img.size[0]}x{img.size[1]}")


def frame(im, cx=0.5, cy=0.5, w=1512):
    """A 7:5 window of the 1920x1080 shot, centred near (cx, cy), scaled to 1120 px wide."""
    h = round(w * 5 / 7)
    x = min(max(round(cx * im.width - w / 2), 0), im.width - w)
    y = min(max(round(cy * im.height - h / 2), 0), im.height - h)
    return im.crop((x, y, x + w, y + h)).resize((1120, 800), Image.LANCZOS)


def look(im):
    """Lift the shader haze a little (contrast, colour) and darken the edges toward the site's black."""
    im = ImageEnhance.Contrast(im).enhance(1.14)
    im = ImageEnhance.Color(im).enhance(1.12)
    w, h = im.size
    m = Image.new("L", im.size, 0)
    ImageDraw.Draw(m).ellipse((-w * .25, -h * .3, w * 1.25, h * 1.3), fill=255)
    m = m.filter(ImageFilter.GaussianBlur(120)).point(lambda v: int(110 + v * 145 / 255))
    return Image.composite(im, Image.new("RGB", im.size), m)


def shot(spot, kind):
    return Image.open(f"{SRC}/{spot}-{kind}.png").convert("RGB")


# (The mods and emotes backgrounds keep to the left 1260 px: the far ocean on the right draws white streaks under
# software rendering.)
# Menu: the scene behind, two columns of the Cards view at GUI scale 3 (No Fog ... Waypoints, World Map switched on)
save(look(frame(shot(ROWS["mods"], "clean"), 0.0, 0.62, w=1260)), "scene-mods.webp")
save(shot(ROWS["mods"], "menu").crop((480, 206, 1360, 860)), "panel-mods.webp", q=90)
# HUD: the real HUD (cooldowns, keystrokes, armour, hotbar). The empty hand is painted out with the same view's
# clean shot (F1 hides the hand too).
hud, clean = shot(ROWS["hud"], "hud"), shot(ROWS["hud"], "clean")
box = (1290, 740, 1750, 1080)
hud.paste(clean.crop(box), box[:2])
save(look(frame(hud, 0.62, 0.6)), "scene-hud.webp")
# Emotes: the wheel, cut round, over the scene
save(look(frame(shot(ROWS["emotes"], "clean"), 0.0, 0.6, w=1260)), "scene-emotes.webp")
e, r = shot(ROWS["emotes"], "emotes"), 364
wheel = e.crop((960 - r, 540 - r, 960 + r, 540 + r)).convert("RGBA")
mask = Image.new("L", (r * 8, r * 8), 0)
ImageDraw.Draw(mask).ellipse((0, 0, r * 8 - 1, r * 8 - 1), fill=255)
wheel.putalpha(mask.resize((2 * r, 2 * r), Image.LANCZOS))
wheel.save(f"{OUT}/panel-emotes.webp", "WEBP", quality=90, method=6)
print(f"  {'panel-emotes.webp':22} {wheel.size[0]}x{wheel.size[1]}")
# Replay: third person in the same scene; the page lays the replay editor's real timeline (panel-replay.webp) on top
save(look(frame(shot(ROWS["replay"], "third"), 0.5, 0.52, w=1300)), "scene-replay.webp")
# panel-replay.webp is cut once from the replay editor screenshot (tile-replay.webp, scripts/build-shots.py): its
# timeline bar, x 12-1268, y 600-708, darkened 25% and given round corners. It doesn't change with these scenes.
