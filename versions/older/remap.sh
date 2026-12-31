#!/usr/bin/env bash
# Rewrites Evade's shared sources (Minecraft 1.21.11) into an older version's names, into build/remapped/<version>/.
# Run it after changing shared code:  ./remap.sh 1.21.10 [main|gametest]
set -euo pipefail
mc="$1"; what="${2:-all}"
here="$(cd "$(dirname "$0")" && pwd)"; root="$(cd "$here/../.." && pwd)"
tiny() { ls ~/.gradle/caches/fabric-loom/"$1"/loom.mappings.*/mappings.tiny 2>/dev/null | head -1; }
[ -n "$(tiny 1.21.11)" ] || (cd "$root" && ./gradlew -q compileJava)
[ -n "$(tiny "$mc")" ] || (cd "$here" && ./gradlew -q -Pmc="$mc" compileSvcstubJava)
m="$here/build/remap/m2/evade/older/$mc"; jar="$here/build/remap/jar-$mc"; rm -rf "$m" "$jar"; mkdir -p "$m" "$jar/mappings"
python3 "$here/remap/make_tiny.py" "$(tiny 1.21.11)" "$(tiny "$mc")" "$jar/mappings/mappings.tiny"
(cd "$jar" && python3 -c "import zipfile,sys;z=zipfile.ZipFile(sys.argv[1],'w');z.write('mappings/mappings.tiny');z.close()" "$m/older-$mc.jar")
echo "<project><modelVersion>4.0.0</modelVersion><groupId>evade</groupId><artifactId>older</artifactId><version>$mc</version></project>" > "$m/older-$mc.pom"
cd "$root"; I="$here/remap/remap-init.gradle"
if [ "$what" != gametest ]; then
  rm -rf "$here/build/remapped/$mc/main"
  ./gradlew -q -I "$I" compileSvcstubJava
  ./gradlew -q -I "$I" migrateMappings --mappings "evade:older:$mc" --input src/main/java --output "$here/build/remapped/$mc/main/java"
fi
if [ "$what" != main ]; then
  rm -rf "$here/build/remapped/$mc/gametest"
  ./gradlew -q compileJava processResources  # a missing resources folder on the class path stops the migration
  EVADE_REMAP_TESTS=1 ./gradlew -q -I "$I" migrateMappings --mappings "evade:older:$mc" --input src/gametest/java --output "$here/build/remapped/$mc/gametest/java"
fi
echo "Remapped into $here/build/remapped/$mc"
