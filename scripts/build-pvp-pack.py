#!/usr/bin/env python3
"""Builds Evade PvP Essentials, the optional resource pack inside the client jar
(src/main/resources/resourcepacks/pvp_essentials/, registered as the built-in pack evade:pvp_essentials).

What the pack does (all visual, none of it changes what the server sees):
  * Smaller held items in first person: swords, axes and other tools, maces, spears, tridents, bows, crossbows,
    fishing rods, shields, blocks, and flat items such as pearls, potions, golden apples and totems.
  * No combat particle clutter: crits, sharpness sparks, damage hearts, sweeps, explosions, smoke, totem pops,
    fireworks.
  * FPS: no cloud texture (nothing to build or draw for clouds) and no vignette.
  * No fire on your screen: the client hides the first-person fire overlay while this pack is on (see PvpPack).

Owner rule: no Mojang assets. The pack ships no Mojang textures: item models keep pointing at the player's own
16x textures, and every PNG here is drawn by this script (clear sprites, the pack icon). Only the first-person
"display" numbers of vanilla's item models are changed; the rest of each model is read from the Minecraft jar in
the Gradle cache (or --jar) so it stays exactly vanilla.

Usage:
  python3 scripts/build-pvp-pack.py            rebuild the pack folder
  python3 scripts/build-pvp-pack.py --zip      also write site/downloads/EvadePvPEssentials.zip (a standalone copy)
  python3 scripts/build-pvp-pack.py --jar PATH use this Minecraft client jar
"""
import argparse
import glob
import json
import os
import pathlib
import shutil
import zipfile

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "src" / "main" / "resources" / "resourcepacks" / "pvp_essentials"
ICON_SRC = ROOT / "src" / "main" / "resources" / "assets" / "evade" / "icon.png"
FONT = ROOT / "src" / "main" / "resources" / "assets" / "evade" / "font" / "inter-display-bold.ttf"
PACK_FORMAT = 75  # Minecraft 1.21.11
VERSION = "1.0"
STAMP = (2026, 1, 1, 0, 0, 0)

# First-person size and drop per model, relative to vanilla. scale multiplies vanilla's scale; drop is added to
# the y translation (model units, 1/16 block); back is added to z (positive: closer to the camera... see notes).
# Keys are model paths under assets/minecraft/models/.
SHRINK = {
    # Swords, axes, pickaxes, shovels, hoes, sticks, and everything else on item/handheld.
    "item/handheld": dict(scale=0.72, drop=-1.6),
    # Pearls, potions, golden apples, totems, food, and everything else flat on item/generated.
    "item/generated": dict(scale=0.66, drop=-1.8),
    # Every full block (and most block items) held in hand.
    "block/block": dict(scale=0.72, drop=-1.0),
    "item/handheld_rod": dict(scale=0.72, drop=-1.0),
    "item/handheld_mace": dict(scale=0.66, drop=-1.4),
    "item/bow": dict(scale=0.75, drop=-1.2),
    "item/crossbow": dict(scale=0.75, drop=-1.2),
    "item/spear_in_hand": dict(scale=0.66, drop=-1.6),
    "item/trident_in_hand": dict(scale=0.72, drop=-3.0),
    "item/shield": dict(scale=0.72, drop=-3.0),
    "item/shield_blocking": dict(scale=0.72, drop=-2.0),
}

# Combat clutter: these particles get a fully clear sprite (they still spawn, so timing and sounds are vanilla).
CLEAR_PARTICLES = [
    "crit", "enchanted_hit", "damage_indicator", "sweep_attack",
    "explosion", "poof", "smoke", "large_smoke", "white_smoke",
    "totem_of_undying", "firework", "flash",
]
CLEAR_SPRITE = "evade:pvp_clear"  # assets/evade/textures/particle/pvp_clear.png

DESCRIPTION = "Smaller weapons, no fire or hit clutter, more FPS"


def find_jar(arg):
    if arg:
        return arg
    hits = glob.glob(os.path.expanduser("~/.gradle/caches/fabric-loom/1.21.11/minecraft-client.jar"))
    if not hits:
        raise SystemExit("Minecraft 1.21.11 client jar not found: run ./gradlew compileJava once, or pass --jar")
    return hits[0]


def r(v):
    return round(v, 3)


def shrink_display(model, scale, drop):
    disp = model.get("display", {})
    for key in ("firstperson_righthand", "firstperson_lefthand"):
        t = disp.get(key)
        if t is None:
            continue
        t = dict(t)
        t["scale"] = [r(s * scale) for s in t.get("scale", [1, 1, 1])]
        tr = list(t.get("translation", [0, 0, 0]))
        tr[1] = r(tr[1] + drop)
        t["translation"] = tr
        disp[key] = t
    model["display"] = disp
    return model


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n")


def clear_png(path, size):
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.new("RGBA", size, (0, 0, 0, 0)).save(path, optimize=True)


def icon(path):
    """512x512 pack icon: the Evade mark on a dark tile with a red PvP band."""
    size = 512
    img = Image.new("RGBA", (size, size), (14, 16, 21, 255))
    d = ImageDraw.Draw(img)
    # soft red glow from the bottom
    for i in range(size):
        a = int(70 * max(0.0, (i - size * 0.45) / (size * 0.55)) ** 1.6)
        d.line([(0, i), (size, i)], fill=(225, 38, 54, a))
    mark = Image.open(ICON_SRC).convert("RGBA").resize((300, 300), Image.LANCZOS)
    img.alpha_composite(mark, ((size - 300) // 2, 46))
    band_h = 118
    d.rounded_rectangle([40, size - band_h - 34, size - 40, size - 34], radius=26, fill=(225, 38, 54, 255))
    font = ImageFont.truetype(str(FONT), 84)
    text = "PvP"
    box = d.textbbox((0, 0), text, font=font)
    tw, th = box[2] - box[0], box[3] - box[1]
    d.text(((size - tw) / 2 - box[0], size - 34 - band_h / 2 - th / 2 - box[1]), text, font=font, fill=(255, 255, 255, 255))
    # rounded corners
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, size - 1, size - 1], radius=64, fill=255)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    out.save(path, optimize=True)


def build(jar):
    if OUT.exists():
        shutil.rmtree(OUT)
    OUT.mkdir(parents=True)
    write_json(OUT / "pack.mcmeta", {"pack": {
        "description": DESCRIPTION,
        "pack_format": PACK_FORMAT,
        "min_format": PACK_FORMAT,
        "max_format": PACK_FORMAT,
    }})
    icon(OUT / "pack.png")
    mc = OUT / "assets" / "minecraft"
    with zipfile.ZipFile(jar) as z:
        for model, how in SHRINK.items():
            src = json.loads(z.read(f"assets/minecraft/models/{model}.json"))
            write_json(mc / "models" / f"{model}.json", shrink_display(src, how["scale"], how["drop"]))
        for p in CLEAR_PARTICLES:
            z.getinfo(f"assets/minecraft/particles/{p}.json")  # fail loudly if Mojang renames one
            write_json(mc / "particles" / f"{p}.json", {"textures": [CLEAR_SPRITE]})
    ns, name = CLEAR_SPRITE.split(":")
    clear_png(OUT / "assets" / ns / "textures" / "particle" / f"{name}.png", (8, 8))
    clear_png(mc / "textures" / "environment" / "clouds.png", (256, 256))
    clear_png(mc / "textures" / "misc" / "vignette.png", (256, 256))
    (OUT / "README.txt").write_text(
        f"Evade PvP Essentials {VERSION}\n\n"
        "Smaller held items in first person, no combat particle clutter (crits, sharpness, damage hearts, sweeps,\n"
        "explosions, smoke, totem pops, fireworks), no clouds and no vignette. With Evade Client it also hides the\n"
        "fire on your screen. Your own 16x item textures are kept.\n\n"
        "Made for Evade Client by Evade Client. Free.\n")


def zip_copy():
    dest = ROOT / "site" / "downloads" / "EvadePvPEssentials.zip"
    dest.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(dest, "w", zipfile.ZIP_DEFLATED) as z:
        for f in sorted(OUT.rglob("*")):
            if f.is_file():
                info = zipfile.ZipInfo(f.relative_to(OUT).as_posix(), STAMP)
                info.compress_type = zipfile.ZIP_DEFLATED
                z.writestr(info, f.read_bytes())
    print("wrote", dest)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jar")
    ap.add_argument("--zip", action="store_true")
    a = ap.parse_args()
    build(find_jar(a.jar))
    print("built", OUT)
    if a.zip:
        zip_copy()


if __name__ == "__main__":
    main()
