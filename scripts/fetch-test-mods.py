#!/usr/bin/env python3
"""Downloads the mods the Evade Installer can add (Simple Voice Chat + the performance mods, 1.21.11 Fabric) into
libs/test-mods, so the in-game tests run Evade alongside them.

They're other people's mods: only used by `runClientGameTest` and never bundled into Evade or hosted by us.
Players get them from Modrinth through the Evade Installer.
Pass --no-perf to test with Simple Voice Chat only. Pass --mc 26.3 for the Minecraft 26.3 build (into
versions/26.3/libs/test-mods).

Tried and left out (benchmarked in the gametest): ScalableLux (more stutter when loading chunks), C2ME (needs
Java 22; Minecraft 1.21.11 ships Java 21), ModernFix-mVUS (overwrites the same method as Lithium).
Checksums are verified against Modrinth.
"""
import glob, hashlib, json, os, sys, urllib.request

MC = sys.argv[sys.argv.index("--mc") + 1] if "--mc" in sys.argv else "1.21.11"
ROOT = os.path.join(os.path.dirname(__file__), "..")
OUT = os.path.join(ROOT, "libs", "test-mods") if MC == "1.21.11" else os.path.join(ROOT, "versions", MC, "libs", "test-mods")
Q = "game_versions=%5B%22" + MC + "%22%5D&loaders=%5B%22fabric%22%5D"


def get(u):
    return json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "EvadeClient-dev"})))


def fetch(version):
    f = [x for x in version["files"] if x["primary"]][0]
    path = os.path.join(OUT, f["filename"])
    if os.path.exists(path):
        return
    data = urllib.request.urlopen(urllib.request.Request(f["url"], headers={"User-Agent": "EvadeClient-dev"})).read()
    assert hashlib.sha512(data).hexdigest() == f["hashes"]["sha512"], "checksum mismatch"
    open(path, "wb").write(data)
    print("downloaded", f["filename"])


os.makedirs(OUT, exist_ok=True)
PROJECTS = ["simple-voice-chat"] + ([] if "--no-perf" in sys.argv else
            ["sodium", "lithium", "ferrite-core", "immediatelyfast", "entityculling", "moreculling", "krypton", "badoptimizations", "sodium-extra", "fast-ip-ping", "fastquit", "iris"])
for old in glob.glob(os.path.join(OUT, "*.jar")):
    os.remove(old)
# 26.3 (2026-12-05): the only Iris releases need Sodium 0.9.2, which More Culling and Sodium Extra refuse.
SKIP = {"26.3": {"iris"}}.get(MC, set())
PROJECTS = [p for p in PROJECTS if p not in SKIP]
FABRIC_API = "P7dR8mSH"
# Pick a version per project first, then honour exact versions other mods require (Iris names the Sodium it was
# built for, and newer Sodium refuses older Iris), then download.
chosen, queue = {}, list(PROJECTS)
while queue:
    slug = queue.pop(0)
    versions = get(f"https://api.modrinth.com/v2/project/{slug}/version?{Q}")
    if not versions:
        print("no", MC, "build of", slug, "- skipped")
        continue
    v = next((x for x in versions if x["version_type"] == "release"), versions[0])
    if v["project_id"] in chosen:
        continue
    chosen[v["project_id"]] = v
    for d in v["dependencies"]:  # required libraries, e.g. Cloth Config for MoreCulling
        if d["dependency_type"] == "required" and d["project_id"] and d["project_id"] not in (FABRIC_API, *chosen):
            queue.append(d["project_id"])
for v in list(chosen.values()):
    for d in v["dependencies"]:
        if d["dependency_type"] == "required" and d.get("version_id") and d["project_id"] in chosen \
                and chosen[d["project_id"]]["id"] != d["version_id"]:
            pinned = get(f"https://api.modrinth.com/v2/version/{d['version_id']}")
            print(v["name"], "needs", pinned["name"])
            chosen[d["project_id"]] = pinned
for v in chosen.values():
    fetch(v)
