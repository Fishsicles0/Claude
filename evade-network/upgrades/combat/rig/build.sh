#!/bin/bash
# rebuild EvadeHCF from /tmp/src into the rig server
set -e
rm -rf /tmp/rig/build/hcf && mkdir -p /tmp/rig/build/hcf
cd /tmp/src
CP="$(find /tmp/rig/server/libraries -name '*.jar' | tr '\n' ':')/tmp/rig/dl/FastAsyncWorldEdit-Paper-2.16.3.jar:/tmp/rig/dl/DiscordSRV-Build-1.30.5.jar:/tmp/rig/dl/apollo-api.jar:/tmp/rig/dl/apollo-common.jar:/tmp/rig/dl/placeholderapi.jar"
javac -nowarn -proc:none -encoding UTF-8 -cp "$CP" -d /tmp/rig/build/hcf $(find com -name '*.java') 2>&1 | grep -v "^Note:\|Picked up" || true
cp plugin.yml config.yml spawn.schematic /tmp/rig/build/hcf/ && cp -r arenas /tmp/rig/build/hcf/
cd /tmp/rig/build/hcf && jar cf /tmp/rig/server/plugins/EvadeHCF-1.55.0.jar . 2>&1 | grep -v Picked || true
echo built $(ls /tmp/rig/build/hcf/com/evaderaid/hcf | wc -l) classes
