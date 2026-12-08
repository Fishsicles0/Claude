#!/usr/bin/env bash
# Builds the mod and the installer, then copies them + version info into site/ so the download buttons
# serve the latest builds. The installer reads site/version.json to know what to install.
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew build :installer:jar :installer:createExe :clips:jar :clips:createExe --no-daemon -q
VERSION=$(grep '^mod_version=' gradle.properties | cut -d= -f2)
MC=$(grep '^minecraft_version=' gradle.properties | cut -d= -f2)
JAR="build/libs/evade-client-${VERSION}.jar"
EXE="installer/build/launch4j/Evade-Installer.exe"
IJAR="installer/build/libs/EvadeInstaller.jar"
mkdir -p site/downloads
# Old versioned jars go (never the 26.3 build, which the same pattern matches).
for f in site/downloads/evade-client-[0-9]*.jar; do case "$f" in *-26.3-latest.jar) ;; *) rm -f "$f" ;; esac; done
rm -f site/downloads/Evade-Texture-Pack.zip
# Evade for Minecraft 26.3: its own Gradle build (versions/26.3) made from the same sources, which needs Java 25.
# Set JDK25 to a Java 25 home; without one the site keeps the 26.3 build it already has.
JDK25="${JDK25:-}"
if [ -z "$JDK25" ] && [ -x /opt/jdk25/jdk-25.0.5.1+2/bin/java ]; then JDK25=/opt/jdk25/jdk-25.0.5.1+2; fi
if [ -n "$JDK25" ]; then
  (cd versions/26.3 && ./remap.sh >/dev/null && JAVA_HOME="$JDK25" ./gradlew build --no-daemon -q -I init-mirror.gradle)
  cp "versions/26.3/build/libs/evade-client-${VERSION}+mc26.3.jar" site/downloads/evade-client-26.3-latest.jar
else
  echo "JDK25 not set: keeping site/downloads/evade-client-26.3-latest.jar as it is"
fi
cp "$JAR" site/downloads/evade-client-latest.jar
cp "$JAR" "site/downloads/evade-client-${VERSION}.jar"
cp "$EXE" site/downloads/Evade-Installer.exe
cp "$IJAR" site/downloads/EvadeInstaller.jar
# Evade Clips: on the main site (the installer downloads it from here) and on clips.evadeclient.com.
CJAR="clips/build/libs/EvadeClips.jar"
CEXE="clips/build/launch4j/Evade-Clips.exe"
CLIPS_VERSION=$(grep "^version = " clips/build.gradle | cut -d"'" -f2)
# The Evade Launcher's own version: set only in installer/build.gradle (the exe, jar and LauncherInfo are stamped from it).
LAUNCHER_VERSION=$(grep "^version = " installer/build.gradle | cut -d"'" -f2)
cp "$CJAR" site/downloads/EvadeClips.jar
cp "$CEXE" site/downloads/Evade-Clips.exe
mkdir -p clips-share/public/downloads
cp "$CJAR" clips-share/public/downloads/EvadeClips.jar
cp "$CEXE" clips-share/public/downloads/Evade-Clips.exe
# Evade Shaders: "Evade Shaders v<version>.zip" + a stable EvadeShaders.zip (fails the build if a program won't compile
# when glslangValidator is installed).
if command -v glslangValidator >/dev/null; then python3 scripts/build-evade-shaders.py --validate; else python3 scripts/build-evade-shaders.py; fi
SHADERS_VERSION=$(tr -d '[:space:]' < shaders/evade-shaders/VERSION)
SZIP="site/downloads/EvadeShaders.zip"
kb() { echo "$(( $(stat -c%s "$1") / 1024 )) KB"; }
sha() { sha256sum "$1" | cut -d' ' -f1; }
# ffmpeg for Evade Clips (Windows): ONE pinned build with its SHA-256 in version.json, so the launcher never installs a
# floating or unchecked build. To move to a newer build, change FFMPEG_URL and set FFMPEG_SHA256 to the sha256sum of
# the zip you checked. Left empty, it is computed from the pinned (immutable, versioned) URL once per build; if that
# download fails, version.json falls back to the builder's published checksum and the launcher fails closed without it.
FFMPEG_URL="https://github.com/GyanD/codexffmpeg/releases/download/7.1.1/ffmpeg-7.1.1-essentials_build.zip"
FFMPEG_SHA256="04861d3339c5ebe38b56c19a15cf2c0cc97f5de4fa8910e4d47e5e6404e4a2d4"
if [ -z "$FFMPEG_SHA256" ]; then
  FFMPEG_SHA256=$(curl -fsSL --max-time 300 "$FFMPEG_URL" | sha256sum | cut -d' ' -f1) || FFMPEG_SHA256=""
  [ "$FFMPEG_SHA256" = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855" ] && FFMPEG_SHA256=""  # empty download
  [ -n "$FFMPEG_SHA256" ] && echo "ffmpeg pinned: set FFMPEG_SHA256=\"$FFMPEG_SHA256\" in scripts/build-site.sh after checking it"
fi
if [ -n "$FFMPEG_SHA256" ]; then
  FFMPEG_JSON="\"url\": \"${FFMPEG_URL}\", \"sha256\": \"${FFMPEG_SHA256}\""
else
  FFMPEG_JSON="\"url\": \"https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip\", \"sha256url\": \"https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip.sha256\""
fi
# Evade Server API plugin for Paper servers (needs repo.papermc.io; skipped if it can't build, keeping the last one).
if ./gradlew :server-plugin:build --no-daemon -q; then
  cp "$(ls -t server-plugin/build/libs/EvadeServerAPI-*.jar | head -1)" site/downloads/EvadeServerAPI.jar
fi
VERSIONS_JSON=""
J26=site/downloads/evade-client-26.3-latest.jar
if [ -f "$J26" ]; then
  V26=$(unzip -p "$J26" fabric.mod.json | python3 -c "import json,sys; print(json.load(sys.stdin)['version'].split('+')[0])")
  VERSIONS_JSON=$(printf '\n  "versions": {\n    "26.3": { "version": "%s", "file": "downloads/evade-client-26.3-latest.jar", "size": "%s", "sha256": "%s" }\n  },' "$V26" "$(kb "$J26")" "$(sha "$J26")")
fi
SERVER_API_JSON=""
if [ -f site/downloads/EvadeServerAPI.jar ]; then
  SERVER_API_JSON=$(printf '\n  "serverApi": { "file": "downloads/EvadeServerAPI.jar", "size": "%s", "sha256": "%s" },' "$(kb site/downloads/EvadeServerAPI.jar)" "$(sha site/downloads/EvadeServerAPI.jar)")
fi
# The exact builds of the FPS, shader and voice mods the gametest last passed with (scripts/fetch-test-mods.py --record):
# the launcher installs these instead of a newer, untested release.
TESTED_MODS_JSON=$(python3 -c "import json,sys; print(json.dumps(json.load(open('scripts/tested-mods.json'))))" 2>/dev/null || echo "{}")
cat > site/version.json <<JSON
{
  "version": "${VERSION}",
  "minecraft": "${MC}",
  "loader": "Fabric",
  "file": "downloads/evade-client-latest.jar",
  "size": "$(kb "$JAR")",
  "sha256": "$(sha "$JAR")",${VERSIONS_JSON}
  "installer": {
    "version": "${LAUNCHER_VERSION}",
    "windows": { "file": "downloads/Evade-Installer.exe", "size": "$(kb "$EXE")", "sha256": "$(sha "$EXE")" },
    "jar": { "file": "downloads/EvadeInstaller.jar", "size": "$(kb "$IJAR")", "sha256": "$(sha "$IJAR")" }
  },
  "clips": {
    "version": "${CLIPS_VERSION}",
    "windows": { "file": "downloads/Evade-Clips.exe", "size": "$(kb "$CEXE")", "sha256": "$(sha "$CEXE")" },
    "jar": { "file": "downloads/EvadeClips.jar", "size": "$(kb "$CJAR")", "sha256": "$(sha "$CJAR")" },
    "ffmpeg": { ${FFMPEG_JSON} }
  },${SERVER_API_JSON}
  "shaders": {
    "evade": { "file": "downloads/EvadeShaders.zip", "version": "${SHADERS_VERSION}", "size": "$(kb "$SZIP")", "sha256": "$(sha "$SZIP")" }
  },
  "testedMods": ${TESTED_MODS_JSON},
  "date": "$(date +%F)"
}
JSON
# Release signature: with EVADE_SIGNING_KEY pointing at the OFFLINE Ed25519 key (never in this repo or on the server),
# sign version.json's exact bytes into version.json.sig. Launchers check it once ReleaseManifest.PUBLIC_KEYS has a key. Day to day the Release workflow signs instead.
if [ -n "${EVADE_SIGNING_KEY:-}" ]; then
  openssl pkeyutl -sign -inkey "$EVADE_SIGNING_KEY" -rawin -in site/version.json | base64 -w0 > site/version.json.sig
  echo "version.json signed"
fi
# Refresh the site screenshots from the latest gametest run, if one is present.
if ls build/run/clientGameTest/screenshots/*_evade-menu.png >/dev/null 2>&1; then
  python3 scripts/build-shots.py
fi
cat > clips-share/public/downloads/clips.json <<JSON
{
  "version": "${CLIPS_VERSION}",
  "windows": { "file": "Evade-Clips.exe", "size": "$(kb "$CEXE")", "sha256": "$(sha "$CEXE")" },
  "jar": { "file": "EvadeClips.jar", "size": "$(kb "$CJAR")", "sha256": "$(sha "$CJAR")" }
}
JSON
python3 scripts/build-pages.py
# Each mod page's share card follows its mod (name, description, settings count); only changed cards are redrawn.
# The pages are built again so their share-picture links carry the new cards' hashes. Needs Playwright for Python.
if python3 -c "import playwright" 2>/dev/null; then
  if python3 scripts/build-og-image.py --mods; then python3 scripts/build-pages.py >/dev/null
  else echo "build-site: mod share cards not refreshed (the pages keep the last ones)"; fi
else
  echo "build-site: Playwright for Python not installed, mod share cards not refreshed (pip install playwright)"
fi
# clips.evadeclient.com shows the same checksums: rebuild its pages from this version.json so they never drift.
python3 scripts/build-clips-share.py
echo "site/ updated: Evade ${VERSION} ($(kb "$JAR")), Evade Launcher ${LAUNCHER_VERSION}: installer exe $(kb "$EXE"), installer jar $(kb "$IJAR"), Evade Clips ${CLIPS_VERSION} ($(kb "$CEXE") exe, $(kb "$CJAR") jar)"
