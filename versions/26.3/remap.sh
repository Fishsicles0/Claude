#!/usr/bin/env bash
# Rewrites Evade's shared sources (written against Minecraft 1.21.11) into Minecraft 26.3's names, into
# versions/26.3/build/remapped/, which this build then compiles. Run it after changing shared code:  ./remap.sh
# How: remap/make_tiny.py turns Loom's 1.21.11 Mojang mappings into "1.21.11 member -> its 26.3 name" (using the
# moves and renames listed in remap/*.txt), then Loom's migrateMappings (Mercury) rewrites the sources type-aware,
# mixin targets included. Anything that changed more than its name is written by hand in "//#if MC26" blocks.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; root="$(cd "$here/../.." && pwd)"
tiny=$(ls ~/.gradle/caches/fabric-loom/1.21.11/loom.mappings.1_21_11.layered+hash.*/mappings.tiny 2>/dev/null | head -1)
if [ -z "$tiny" ]; then (cd "$root" && ./gradlew -q compileJava); tiny=$(ls ~/.gradle/caches/fabric-loom/1.21.11/loom.mappings.1_21_11.layered+hash.*/mappings.tiny | head -1); fi
out="$here/build/remap"; rm -rf "$out"; mkdir -p "$out/m2/evade/mc26/1.0" "$out/jar/mappings"
python3 "$here/remap/make_tiny.py" "$tiny" "$out/jar/mappings/mappings.tiny"
(cd "$out/jar" && python3 -c "import zipfile;z=zipfile.ZipFile('../m2/evade/mc26/1.0/mc26-1.0.jar','w');z.write('mappings/mappings.tiny');z.close()")
echo '<project><modelVersion>4.0.0</modelVersion><groupId>evade</groupId><artifactId>mc26</artifactId><version>1.0</version></project>' > "$out/m2/evade/mc26/1.0/mc26-1.0.pom"
rm -rf "$here/build/remapped"
cd "$root"
./gradlew -q -I "$here/remap/remap-init.gradle" compileSvcstubJava
./gradlew -q -I "$here/remap/remap-init.gradle" migrateMappings --mappings "evade:mc26:1.0" --input src/main/java --output "$here/build/remapped/main/java"
# The in-game tests: same remap, with the compiled 1.21.11 mod on the classpath so their calls into Evade resolve.
./gradlew -q compileJava
EVADE_REMAP_TESTS=1 ./gradlew -q -I "$here/remap/remap-init.gradle" migrateMappings --mappings "evade:mc26:1.0" --input src/gametest/java --output "$here/build/remapped/gametest/java"
echo "Remapped into $here/build/remapped"
