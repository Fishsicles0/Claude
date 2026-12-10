#!/usr/bin/env python3
"""Draws the store's bundle art: one player wearing the whole bundle (wings, hat, mask, back item, aura, pet and blade
together), lit and posed on the bundle's themed stage, with its effects (trails, kill and win effects) glowing round it.

Reads the built items in site-src/cosmetics (model.json, texture.png, emissive.png, thumb-hd.png) and the bundles in
site-src/cosmetics/store.json, and writes site-src/cosmetics/_store/<bundle>/:

  hero.jpg   1600 x 900 key art (launcher banner and bundle page, website banner and bundle sheet)
  card.jpg   800 x 450, the same picture for bundle cards (card.webp, for the website: 1200 x 675)

Original Evade art only. Run after build-cosmetics.py and build-cosmetics-store.py.
Usage: python3 scripts/build-bundle-art.py [--only inferno_set,frost_set] [--size 1600]   (needs Pillow and numpy)
"""
import hashlib
import zlib
import importlib.util
import json
import math
import pathlib
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
COS = ROOT / "site-src/cosmetics"
OUT = COS / "_store"
ART_FILES = ("hero.jpg", "card.jpg", "hero.webp", "hero-800.webp", "card.webp")

_spec = importlib.util.spec_from_file_location("bc", ROOT / "scripts/build-cosmetics.py")
bc = importlib.util.module_from_spec(_spec)
_argv, sys.argv = sys.argv, [sys.argv[0]]
_spec.loader.exec_module(bc)
sys.argv = _argv

MODEL_SLOTS = ("OUTFIT", "WINGS", "CAPE", "HAT", "MASK", "BACK", "AURA", "PET", "ITEM_SKIN")
FX_SLOTS = ("TRAIL", "KILL_EFFECT", "WIN_EFFECT", "AURA")
# the hero pose: weight on one leg, sword arm out, the other arm relaxed, head turned a little to camera
POSE = {"head": (-4, 8, 0), "body": (0, 0, 0), "rightArm": (-28, 0, 12), "leftArm": (8, 0, -10),
        "rightLeg": (10, 0, 3), "leftLeg": (-8, 0, -4)}
YAW, PITCH = -28, 6
BLADE = (-20, 0, -75)
PET_AT, PET_YAW = (17, 24, -7), 40


def hexrgb(s):
    s = s.lstrip("#")
    return np.array([int(s[i:i + 2], 16) / 255 for i in (0, 2, 4)], np.float32)


def load_rgba(path):
    return np.asarray(Image.open(path).convert("RGBA"), np.float32) / 255


def frame_of(arr, tw, th, k):
    """Frame k of a texture strip (frames stacked top to bottom, each png-width x png-width*th/tw)."""
    fh = int(round(arr.shape[1] * th / tw))
    n = max(1, arr.shape[0] // fh)
    k %= n
    return arr[k * fh:(k + 1) * fh]


def face_spec(faces):
    if not faces:
        return None
    names = {"up": "top", "down": "bottom"}
    return {names.get(k, k): (tuple(v["uv"]), int(v.get("rotation", 0)) // 90) for k, v in faces.items()}


def add_item(scene, mats, iid, slot, frame=3, tint=None):
    d = COS / iid
    model = json.loads((d / "model.json").read_text())
    tw, th = model["texture"]
    tex = frame_of(load_rgba(d / "texture.png"), tw, th, frame)
    em = frame_of(load_rgba(d / "emissive.png"), tw, th, frame) if (d / "emissive.png").exists() else None
    item_space = model.get("space") == "item"
    if item_space:
        # held in the right hand: the grip in the fist, the blade raised up and out past the shoulder
        flip = np.diag([1.0, -1.0, 1.0, 1.0])
        base = mats["rightArm"] @ bc.translate([-1, 10, -0.5]) @ bc.rotate(*BLADE) @ flip \
            @ np.diag([1.1, 1.1, 1.1, 1.0]) @ bc.translate([-8, -3, -8])
    placed = {}
    if slot == "PET":
        # the pet stands on the ground at the player's left, turned to camera, a little bigger than in game so it
        # reads: its feet (the lowest cube) on the floor, its middle on the spot
        cubes = [c for b in model["bones"] for c in b.get("cubes", [])]
        lo = np.min([c["origin"] for c in cubes], 0)
        hi = np.max([np.add(c["origin"], c["size"]) for c in cubes], 0)
        span = float(max(hi - lo))
        k = min(3.0, 12.0 / max(float(hi[1] - lo[1]), span * 0.6, 1e-3))
        pet_base = bc.translate(PET_AT) @ bc.rotate(0, PET_YAW, 0) @ np.diag([k, k, k, 1.0]) \
            @ bc.translate([-(lo[0] + hi[0]) / 2, -hi[1], -(lo[2] + hi[2]) / 2])
    for b in model["bones"]:
        anim = b.get("anim") or {}
        if anim.get("type") == "blink":
            continue
        rx, ry, rz = b.get("rotation", [0, 0, 0])
        t = anim.get("type")
        if t == "wing":
            ry += anim.get("side", 1) * (anim.get("base", 0) - 18)   # spread wider than at rest
        elif t == "wing_tip":
            ry += anim.get("side", 1) * anim.get("base", 0)
        pv = b.get("pivot", [0, 0, 0])
        if b.get("parent"):
            parent = placed[b["parent"]]
        elif item_space:
            parent = base
        else:
            parent = mats.get(bc.ATTACH.get(b.get("attach", "body")), np.eye(4))
            if model.get("scale", 1) != 1:
                o, k = model.get("scaleOrigin", [0, 0, 0]), model["scale"]
                parent = parent @ bc.translate(o) @ np.diag([k, k, k, 1.0]) @ bc.translate([-v for v in o])
            if slot == "PET":
                parent = pet_base
        if t == "cape":
            M = parent @ bc.translate(pv) @ bc.rotate(14, 0, 0) @ bc.rotate(0, 180, 0) @ bc.translate([-v for v in pv])
        else:
            M = parent @ bc.translate(pv) @ bc.rotate(rx, ry, rz) @ bc.translate([-v for v in pv])
        placed[b["name"]] = M
        color = np.ones(4, np.float32)
        if b.get("tint") and tint is not None:
            color[:3] = hexrgb(tint)
        color[3] = b.get("alpha", 1.0)
        for c in b.get("cubes", []):
            faces = face_spec(c.get("faces"))
            scene.cube(M, c["origin"], c["size"], c.get("uv"), c.get("inflate", 0), c.get("mirror", False), tw, th,
                       tex, color, b.get("emissive", False), None if b.get("emissive") else em, faces)


def render_figure(items, size, frame=3):
    """The player wearing every model item of the bundle, transparent background."""
    scene = bc.Scene()
    mats = bc.add_mannequin(scene, POSE, shadow=False)
    # the arm matrices from add_mannequin are the parts' pivots turned by the pose
    for iid, slot, tint in items:
        add_item(scene, mats, iid, slot, frame, tint)
    # a fixed frame round the player, so every bundle's figure is the same size whatever it wears
    return bc.render_scene(scene, YAW, PITCH, size=size, ss=2, bloom=1.0,
                           frame=((-30, -26), (30, 30)), margin=1.0)


# ---------------------------------------------------------------------------------------------------- the stage

def radial(w, h, cx, cy, rx, ry):
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    return np.sqrt(((xx - cx) / rx) ** 2 + ((yy - cy) / ry) ** 2)


def stage(w, h, top, bottom, accent, seed):
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, h, dtype=np.float32)[:, None, None]
    img = hexrgb(top)[None, None] * (1 - t) + hexrgb(bottom)[None, None] * t
    img = np.broadcast_to(img, (h, w, 3)).copy()
    acc = hexrgb(accent)
    # a big back light behind the figure, a cooler fill on the left, and the floor pool
    cx, cy = w * 0.62, h * 0.46
    img += acc * (np.clip(1 - radial(w, h, cx, cy, w * 0.42, h * 0.62), 0, 1) ** 2 * 0.55)[..., None]
    img += acc * (np.clip(1 - radial(w, h, w * 0.18, h * 0.2, w * 0.5, h * 0.5), 0, 1) ** 3 * 0.18)[..., None]
    floor = np.clip(1 - radial(w, h, cx, h * 0.83, w * 0.3, h * 0.07), 0, 1) ** 1.5
    img += (acc * 0.6 + 0.4) * (floor * 0.5)[..., None]
    # god rays fanning down from above the figure
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    ang = np.arctan2(xx - cx, yy + h * 0.25)
    rays = np.zeros_like(ang)
    for _ in range(9):
        a0, wid, s = rng.uniform(-0.75, 0.75), rng.uniform(0.02, 0.07), rng.uniform(0.04, 0.10)
        rays += np.exp(-((ang - a0) / wid) ** 2) * s
    rays *= np.clip(1 - yy / (h * 0.95), 0, 1) ** 1.2
    img += acc * rays[..., None]
    # floating motes in the accent colour, some blurred (out of focus), some sharp
    motes = Image.new("RGB", (w, h))
    dr = ImageDraw.Draw(motes)
    for _ in range(int(w * h / 9000)):
        x, y, r = rng.uniform(0, w), rng.uniform(0, h * 0.9), rng.choice([1, 1, 1.5, 2, 3, 5])
        v = int(rng.uniform(60, 200))
        dr.ellipse((x - r, y - r, x + r, y + r), fill=(v, v, v))
    m = np.asarray(motes.filter(ImageFilter.GaussianBlur(1.2)), np.float32)[..., 0] / 255
    img += (acc * 0.7 + 0.3) * (m * 0.55)[..., None]
    # vignette
    vig = np.clip(radial(w, h, w / 2, h / 2, w * 0.75, h * 0.8), 0, 1.4)
    img *= (1 - 0.55 * np.clip(vig - 0.35, 0, 1) ** 1.6)[..., None]
    return img


def add_light(base, im, x, y, scale=1.0, alpha=1.0, mode="screen"):
    """Places an RGBA picture on the float stage, screen-blended (effects are light) or normally composited."""
    if scale != 1.0:
        im = im.resize((max(1, int(im.width * scale)), max(1, int(im.height * scale))), Image.LANCZOS)
    a = np.asarray(im.convert("RGBA"), np.float32) / 255
    h, w = base.shape[:2]
    x0, y0 = int(x - a.shape[1] / 2), int(y - a.shape[0] / 2)
    sx0, sy0 = max(0, -x0), max(0, -y0)
    dx0, dy0 = max(0, x0), max(0, y0)
    dx1, dy1 = min(w, x0 + a.shape[1]), min(h, y0 + a.shape[0])
    if dx1 <= dx0 or dy1 <= dy0:
        return
    src = a[sy0:sy0 + dy1 - dy0, sx0:sx0 + dx1 - dx0]
    dst = base[dy0:dy1, dx0:dx1]
    k = src[..., 3:4] * alpha
    if mode == "screen":
        c = src[..., :3] * k
        dst[:] = 1 - (1 - np.clip(dst, 0, 1)) * (1 - c)
    else:
        dst[:] = dst * (1 - k) + src[..., :3] * k


def still_of(iid):
    d = COS / iid
    p = d / "thumb-hd.png"
    im = Image.open(p if p.exists() else d / "thumb.png").convert("RGBA")
    if im.height > im.width:
        im = im.crop((0, 0, im.width, im.width))
    return im


def hero(bundle, col, catalog, W=1600, H=900, frame=3):
    byid = {i["id"]: i for i in catalog}
    items, fx = [], []
    for iid in bundle["items"]:
        it = byid[iid]
        has_model = (COS / iid / "model.json").exists()
        if it["slot"] in MODEL_SLOTS and has_model:
            items.append((iid, it["slot"], it.get("defaultColor")))
        elif it["slot"] in FX_SLOTS:
            fx.append((iid, it["slot"]))
    img = stage(W, H, col["backdrop"][0], col["backdrop"][1], col["accent"], zlib.crc32(bundle["id"].encode()) & 0xffff)
    fig_size = int(H * 1.16)
    cx, cy = W * 0.62, H * 0.44
    # effects behind the figure: the win effect high and wide, the kill effect off to the side, the trail on the floor
    for iid, slot in fx:
        im = still_of(iid)
        if slot == "WIN_EFFECT":
            add_light(img, im, cx, H * 0.36, scale=H * 1.05 / im.height, alpha=0.9)
        elif slot == "KILL_EFFECT":
            add_light(img, im, W * 0.87, H * 0.3, scale=H * 0.5 / im.height, alpha=0.95)
        elif slot == "TRAIL":
            add_light(img, im, W * 0.38, H * 0.78, scale=H * 0.55 / im.height, alpha=0.95)
        elif slot == "AURA":
            add_light(img, im, cx, H * 0.55, scale=H * 0.95 / im.height, alpha=0.85)
    fig = render_figure(items, fig_size, frame)
    # contact shadow and a soft accent rim glow so the figure sits on the stage
    sh = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(sh).ellipse((cx - H * 0.17, H * 0.8, cx + H * 0.17, H * 0.86), fill=(0, 0, 0, 150))
    add_light(img, sh.filter(ImageFilter.GaussianBlur(H * 0.015)), W / 2, H / 2, mode="over")
    a = np.asarray(fig, np.float32)[..., 3]
    glow = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(fig_size * 0.02))
    gl = Image.new("RGBA", fig.size, tuple(int(v * 255) for v in hexrgb(col["accent"])) + (0,))
    gl.putalpha(glow.point(lambda v: int(v * 0.55)))
    add_light(img, gl, cx, cy, alpha=1.0)
    add_light(img, fig, cx, cy, mode="over")
    out = Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8))
    return out


def main():
    args = sys.argv[1:]
    only = set(args[args.index("--only") + 1].split(",")) if "--only" in args else None
    W = int(args[args.index("--size") + 1]) if "--size" in args else 1600
    store = json.loads((COS / "store.json").read_text())
    catalog = json.loads((COS / "catalog.json").read_text())["items"]
    cols = {c["id"]: c for c in store["collections"]}
    for b in store["bundles"]:
        if only and b["id"] not in only:
            continue
        col = cols[b["collection"]]
        im = hero(b, col, catalog, W, W * 9 // 16)
        d = OUT / b["id"]
        d.mkdir(parents=True, exist_ok=True)
        im.save(d / "hero.jpg", quality=88, optimize=True, progressive=True)
        # the card: the same picture a little closer in on the player, feet to wingtips
        cw, ch = int(W * 0.84), int(W * 0.84) * 9 // 16
        x0 = min(W - cw, int(W * 0.62 - cw / 2))
        card = im.crop((x0, int(ch * 0.02), x0 + cw, int(ch * 0.02) + ch)).resize((800, 450), Image.LANCZOS)
        card.save(d / "card.jpg", quality=86, optimize=True, progressive=True)
        # WebP copies for the website (about half the bytes; the launcher keeps using the JPEGs)
        im.save(d / "hero.webp", quality=80, method=6)
        im.resize((800, 450), Image.LANCZOS).save(d / "hero-800.webp", quality=80, method=6)
        # the website's card WebP is 1200 px so a 3x phone screen never stretches it (the launcher keeps the 800 px JPEG)
        im.crop((x0, int(ch * 0.02), x0 + cw, int(ch * 0.02) + ch)).resize((1200, 675), Image.LANCZOS).save(d / "card.webp", quality=82, method=6)
        b["art"] = {name: hashlib.sha256((d / name).read_bytes()).hexdigest()[:12] for name in ART_FILES}
        print(f"  {b['id']}", file=sys.stderr, flush=True)
    # the store lists each bundle's pictures with a short hash of their bytes (cache keys for the launcher and site)
    (COS / "store.json").write_text(json.dumps(store, indent=1) + "\n")


if __name__ == "__main__":
    main()
