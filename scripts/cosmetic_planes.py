#!/usr/bin/env python3
"""Flat parts that don't fight with themselves in the game.

A plane (a cube with one side 0) has two faces in exactly the same place, and the game draws the glow layer from one side
only: wherever the far face won the depth test, the near face's glow was thrown away, which showed as dark stripes running
through glowing blades and wings (found on the Cyber Katana, 2026-12-30). part_planes() rewrites a model.json so that never
happens, without changing its texture:

  * a cut shape (planes stacked a fraction apart) keeps only the faces that look outwards;
  * a ground sigil keeps only its upper face;
  * any other plane becomes two, a hundredth of a unit either side of where it was, one face each (left alone when the item
    has see-through texels: there both faces would blend over each other).

edge_walls() then closes the sides of cut shapes. Seen along the blade the thin planes were a comb of separate lines; short
walls along the outline join them, coloured from the plane right behind the front one, so the shape looks solid from every side.

Run it after build-cosmetics.py --write, on the items just built (it changes nothing the second time):
    python3 scripts/cosmetic_planes.py [--only a,b] [--check]
"""
import argparse
import hashlib
import json
import re
from pathlib import Path

GAP = 0.01
MAX_CUBES = 256
PAIRS = {0: ("west", "east"), 1: ("up", "down"), 2: ("north", "south")}      # the face towards -axis, then towards +axis


def box_rects(cube):
    """The box-UV rectangle [u1, v1, u2, v2] of each face, as CosmeticModel and player3d.js lay them out."""
    sx, sy, sz = (int(v) for v in cube["size"])
    u, v = cube["uv"]
    k, l, m, n, o = u + sz, u + sz + sx, u + sz + 2 * sx, u + 2 * sz + sx, u + 2 * sz + 2 * sx
    q, r = v + sz, v + sz + sy
    f = {"up": [k, v, l, q], "down": [l, q, m, v], "west": [u, q, k, r], "north": [k, q, l, r], "east": [l, q, n, r], "south": [n, q, o, r]}
    if cube.get("mirror"):
        f["west"], f["east"] = f["east"], f["west"]
        f = {name: [c, b, a, d] for name, (a, b, c, d) in f.items()}
    return {name: [float(x) for x in rect] for name, rect in f.items()}


def plane_axis(cube):
    """The axis a plane is flat along (None: not a plane, or its two faces are not in the same place)."""
    zero = [a for a in range(3) if cube["size"][a] == 0]
    if len(zero) != 1 or cube.get("inflate"):
        return None
    if "faces" in cube and not all(f in cube["faces"] for f in PAIRS[zero[0]]):
        return None
    return zero[0]


def one_face(cube, axis, side, shift=0.0):
    name = PAIRS[axis][side]
    face = cube["faces"][name] if "faces" in cube else {"uv": box_rects(cube)[name]}
    origin = list(cube["origin"])
    origin[axis] = round(origin[axis] + shift, 4)
    return {"origin": origin, "size": cube["size"], "faces": {name: face}}


def stacks(cubes):
    """{index: side} for the planes of cut shapes: 0 keeps the -z face, 1 the +z face."""
    groups = {}
    for i, c in enumerate(cubes):
        if plane_axis(c) == 2:
            groups.setdefault((*c["origin"][:2], *c["size"]), []).append(i)
    out = {}
    for ids in groups.values():
        ids.sort(key=lambda i: cubes[i]["origin"][2])
        run = [ids[0]]
        for i in ids[1:] + [None]:
            if i is not None and 0 < cubes[i]["origin"][2] - cubes[run[-1]]["origin"][2] <= 0.45:
                run.append(i)
                continue
            if len(run) >= 3:
                out.update({j: int(k >= len(run) / 2) for k, j in enumerate(run)})
            run = [i]
    return out


def part_planes(model, see_through):
    """Rewrites the bones of a model.json in place; returns how many planes changed."""
    changed = 0
    for form in [model] + list(model.get("tools", {}).values()):
        total = sum(len(b["cubes"]) for b in form["bones"])
        for bone in form["bones"]:
            stack = stacks(bone["cubes"])
            sigil = bone.get("emissive") and re.match(r"(sigil|waist)_\d$", bone["name"]) and bone["rotation"][0] == 90
            cubes = []
            for i, c in enumerate(bone["cubes"]):
                axis = plane_axis(c)
                if axis is None:
                    cubes.append(c)
                elif i in stack:
                    cubes.append(one_face(c, axis, stack[i]))
                elif sigil and axis == 2:
                    cubes.append(one_face(c, axis, 1))
                elif not see_through and not bone.get("emissive") and bone.get("alpha", 1) == 1 and total < MAX_CUBES:
                    cubes += [one_face(c, axis, 0, -GAP), one_face(c, axis, 1, GAP)]
                    total += 1
                else:
                    cubes.append(c)
                    continue
                changed += axis is not None
            bone["cubes"] = cubes
    return changed


def boundary_walls(solid, slack):
    """[(position, first row, past the last row, column to take the colour from)] of walls on the right-hand edges of a mask
    [row][column], in texels. Rows whose edge lies within ``slack`` share one wall, at the innermost of them."""
    out, open_ = [], []                                 # open_: [first row, edges so far (min), max, start of the narrowest run]
    rows, cols = len(solid), len(solid[0])
    for y in range(rows + 1):
        runs = []
        if y < rows:
            x = 0
            while x < cols:
                if solid[y][x]:
                    a = x
                    while x < cols and solid[y][x]:
                        x += 1
                    runs.append((a, x))
                x += 1
        still = []
        for g in open_:
            hit = next((r for r in runs if max(g[2], r[1]) - min(g[1], r[1]) <= slack and max(g[3], r[0]) < min(g[1], r[1])), None)
            if hit:
                runs.remove(hit)
                still.append([g[0], min(g[1], hit[1]), max(g[2], hit[1]), max(g[3], hit[0])])
            else:
                out.append((g[1], g[0], y, g[1] - 1))
        open_ = still + [[y, b, b, a] for a, b in runs]
    return out


def edge_walls(model, texture, frames):
    """Adds the walls to every cut shape that has none yet; returns how many."""
    import numpy as np
    from PIL import Image
    im = np.asarray(Image.open(texture).convert("RGBA"))[..., 3]
    k = model.get("textureScale", 1)
    im = im.reshape(frames, im.shape[0] // frames, im.shape[1]).min(0) > 25     # solid in every frame
    added = 0
    forms = [model] + list(model.get("tools", {}).values())
    room = MAX_CUBES - 6 - sum(len(b["cubes"]) for f in forms for b in f["bones"])
    for form in forms:
        for bone in form["bones"]:
            groups = {}
            for c in bone["cubes"]:
                f = c.get("faces", {})
                if c["size"][2] == 0 and c["size"][0] and c["size"][1] and len(f) == 1 and not next(iter(f.values())).get("rotation"):
                    groups.setdefault((*c["origin"][:2], *c["size"]), []).append(c)
            for (ox, oy, sx, sy, _), planes in groups.items():
                planes.sort(key=lambda c: c["origin"][2])
                z = [c["origin"][2] for c in planes]
                if len(planes) < 3 or max(b - a for a, b in zip(z, z[1:])) > 0.45 or any(c["size"][0] == 0 for c in bone["cubes"] if "faces" in c):
                    continue
                name, face = next(iter(planes[1]["faces"].items()))
                u1, v1, u2, v2 = face["uv"]
                if name != "north":                     # the back face is laid mirrored; the first inner one never is
                    continue
                m = im[round(v1 * k):round(v2 * k), round(u1 * k):round(u2 * k)]
                if not m.any():
                    continue
                h, w = m.shape
                for slack in (1, 2, 3, 4, 6):
                    sides = [boundary_walls(m, slack), boundary_walls(m[:, ::-1], slack),
                             boundary_walls(m.T, slack), boundary_walls(m.T[:, ::-1], slack)]
                    if sum(map(len, sides)) <= min(72, room):
                        break
                else:
                    continue
                depth = round(z[-1] - z[0], 4)
                for side, walls in enumerate(sides):
                    n = h if side >= 2 else w
                    for at, a, b, col in walls:
                        if side % 2:
                            at, col = n - at, n - 1 - col
                        c = (col + 0.5) / k
                        if side < 2:
                            cube = {"origin": [round(ox + at / k, 4), round(oy + a / k, 4), z[0]], "size": [0, round((b - a) / k, 4), depth],
                                    "faces": {"west" if side else "east": {"uv": [round(u1 + c, 4), round(v1 + a / k, 4), round(u1 + c, 4), round(v1 + b / k, 4)]}}}
                        else:
                            cube = {"origin": [round(ox + a / k, 4), round(oy + at / k, 4), z[0]], "size": [round((b - a) / k, 4), 0, depth],
                                    "faces": {"up" if side % 2 else "down": {"uv": [round(u1 + a / k, 4), round(v1 + c, 4), round(u1 + b / k, 4), round(v1 + c, 4)]}}}
                        bone.setdefault("_walls", []).append(cube)
                        added += 1
                        room -= 1
    for form in forms:
        for bone in form["bones"]:
            bone["cubes"] += bone.pop("_walls", [])
    return added


def see_through(png):
    """Any texel clearly between solid and empty (AnimatedTexture.partialAlpha: the game then blends the whole item)."""
    import numpy as np
    from PIL import Image
    im = Image.open(png)
    if im.mode == "P" and "transparency" not in im.info:
        return False
    a = np.asarray(im.convert("RGBA"))[..., 3]
    return bool(((a > 12) & (a < 243)).any())


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", default="")
    ap.add_argument("--check", action="store_true", help="change nothing, exit 1 if an item still needs it")
    a = ap.parse_args()
    root = Path(__file__).resolve().parent.parent
    site, jar = root / "site-src/cosmetics", root / "src/main/resources/assets/evade/cosmetics"
    only = set(filter(None, a.only.split(",")))
    changed = {}
    for d in sorted(site.iterdir()):
        path = d / "model.json"
        if not path.exists() or (only and d.name not in only) or (jar / d.name / "model.json").exists():
            continue                                    # what is in the jar must stay as the jar has it
        model = json.loads(path.read_text())
        n = part_planes(model, see_through(d / "texture.png"))
        frames = (json.loads((d / "item.json").read_text()).get("animation") or {}).get("frames", 1)
        w = edge_walls(model, d / "texture.png", frames)
        if w and a.only:
            print(f"{d.name}: {w} walls")
        n += w
        if n:
            data = (json.dumps(model, indent=1) + "\n").encode()
            changed[d.name] = hashlib.sha256(data).hexdigest()
            if not a.check:
                path.write_bytes(data)
    print(f"{len(changed)} items with flat parts to split" + ("" if a.check else ", rewritten"))
    if a.check:
        raise SystemExit(1 if changed else 0)
    for cat in (site / "catalog.json", jar / "catalog.json"):
        if cat.exists():
            j = json.loads(cat.read_text())
            for e in j["items"]:
                files = (e.get("assets") or {}).get("files", {})
                if e["id"] in changed and "model.json" in files:
                    files["model.json"] = changed[e["id"]]
            cat.write_bytes((json.dumps(j, indent=1) + "\n").encode())


if __name__ == "__main__":
    main()
