#!/usr/bin/env python3
"""Downloads the mods the Evade Installer can add (Simple Voice Chat + the performance mods, 1.21.11 Fabric) into
libs/test-mods, so the in-game tests run Evade alongside them.

They're other people's mods: only used by `runClientGameTest` and never bundled into Evade or hosted by us.
Players get them from Modrinth through the Evade Installer.
Pass --no-perf to test with Simple Voice Chat only. Pass --packs to add the resource pack feature mods and
LambDynamicLights (the installer's "Pack features" and "Dynamic lights" options) as well. Pass --no-shaders to
leave Iris out, so the newest Sodium is tested (Iris pins an exact, older one). By default the builds in scripts/tested-mods.json are fetched;
pass --latest to try the newest releases instead. Pass --record (after a passing
full gametest with these mods) to write the exact builds into scripts/tested-mods.json, which the release list
hands to the launcher so players get those builds. Pass --mc 26.3 for the Minecraft 26.3 build (into
versions/26.3/libs/test-mods), --mc 1.21.10 and older for versions/older/libs/test-mods/<version>.

Tried and left out (benchmarked in the gametest): ScalableLux (more stutter when loading chunks), C2ME (needs
Java 22; Minecraft 1.21.11 ships Java 21), ModernFix-mVUS (overwrites the same method as Lithium).
Checksums are verified against Modrinth.
"""
import glob, hashlib, json, os, sys, urllib.request

if "--help" in sys.argv or "-h" in sys.argv:  # print the notes above instead of replacing libs/test-mods
    print(__doc__)
    sys.exit(0)
MC = sys.argv[sys.argv.index("--mc") + 1] if "--mc" in sys.argv else "1.21.11"
ROOT = os.path.join(os.path.dirname(__file__), "..")
BUILD = MC if os.path.isdir(os.path.join(ROOT, "versions", MC)) else MC.rsplit(".", 1)[0]  # 26.4.1 is built in versions/26.4
OUT = os.path.join(ROOT, "libs", "test-mods") if MC == "1.21.11" else os.path.join(ROOT, "versions", BUILD, "libs", "test-mods")
if os.path.isdir(os.path.join(ROOT, "versions", "older", MC)):  # versions below 1.21.11 share one project
    OUT = os.path.join(ROOT, "versions", "older", "libs", "test-mods", MC)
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
if "--no-shaders" in sys.argv:  # players without the Shaders option get the newest Sodium, not the one Iris pins
    PROJECTS = [p for p in PROJECTS if p != "iris"]
if "--packs" in sys.argv:
    PROJECTS += ["continuity", "cit-resewn-continuation", "entitytexturefeatures", "entity-model-features", "skyboxify",
                 "lambdynamiclights"]
for old in glob.glob(os.path.join(OUT, "*.jar")):
    os.remove(old)
# Exact versions to use instead of the newest release, per Minecraft version. BadOptimizations 3.x crashes the dev
# (named-mappings) client at startup on 1.21.11; 2.4.1 is the last build that runs under runClientGameTest.
# Sodium Extra's page asks for Sodium 0.5.6 on 1.20.4, which Iris refuses; both accept 0.5.8.
# Sodium Extra 0.9.6+ on 1.21.1 insists on a newer Sodium than the one Iris is built for.
PINS = {"1.21.11": {"badoptimizations": "2.4.1"}, "1.20.4": {"sodium": "mc1.20.4-0.5.8"},
        "1.21.1": {"sodium": "mc1.21.1-0.8.13-fabric", "sodium-extra": "mc1.21.1-0.9.5+fabric"}}.get(MC, {})
# Unless --latest: the builds recorded in scripts/tested-mods.json (what players get), so tests match the launcher.
_TESTED = os.path.join(ROOT, "scripts", "tested-mods.json")
if "--latest" not in sys.argv and os.path.exists(_TESTED):
    PINS = {**json.load(open(_TESTED)).get(MC, {}), **PINS}
SKIP = {}.get(MC, set())  # projects to leave out per version (e.g. a mod whose only build conflicts with the rest)
PROJECTS = [p for p in PROJECTS if p not in SKIP]
FABRIC_API = "P7dR8mSH"
# Pick a version per project first, then honour exact versions other mods require (Iris names the Sodium it was
# built for, and newer Sodium refuses older Iris), then download.
chosen, queue, pinned_ids = {}, list(PROJECTS), set()
while queue:
    slug = queue.pop(0)
    versions = get(f"https://api.modrinth.com/v2/project/{slug}/version?{Q}")
    if not versions:
        print("no", MC, "build of", slug, "- skipped")
        continue
    v = next((x for x in versions if x["version_type"] == "release"), versions[0])
    if slug in PINS:
        v = next((x for x in versions if x["version_number"] == PINS[slug]), None) \
            or next((x for x in versions if x["version_number"].startswith(PINS[slug])), v)
    if v["project_id"] in chosen:
        continue
    chosen[v["project_id"]] = v
    if slug in PINS and v["version_number"].startswith(PINS[slug]):
        pinned_ids.add(v["project_id"])
    for d in v["dependencies"]:  # required libraries, e.g. Cloth Config for MoreCulling
        if d["dependency_type"] == "required" and d["project_id"] and d["project_id"] not in (FABRIC_API, *chosen):
            queue.append(d["project_id"])
for v in list(chosen.values()):
    for d in v["dependencies"]:
        if d["dependency_type"] == "required" and d.get("version_id") and d["project_id"] in chosen and d["project_id"] not in pinned_ids \
                and chosen[d["project_id"]]["id"] != d["version_id"]:
            pinned = get(f"https://api.modrinth.com/v2/version/{d['version_id']}")
            print(v["name"], "needs", pinned["name"])
            chosen[d["project_id"]] = pinned
for v in chosen.values():
    fetch(v)
# --record: remember these exact builds as the ones Evade is tested with. build-site.sh puts the list in version.json
# ("testedMods"), and the launcher installs these builds instead of a newer, untested release.
if "--record" in sys.argv:
    path = os.path.join(ROOT, "scripts", "tested-mods.json")
    data = json.load(open(path)) if os.path.exists(path) else {}
    slugs = {}
    for v in chosen.values():
        slug = get(f"https://api.modrinth.com/v2/project/{v['project_id']}")["slug"]
        slugs[slug] = v["version_number"]
    data[MC] = dict(sorted(slugs.items()))
    json.dump(data, open(path, "w"), indent=2, sort_keys=True)
    open(path, "a").write("\n")
    print("recorded", len(slugs), "tested builds for", MC, "in scripts/tested-mods.json")
