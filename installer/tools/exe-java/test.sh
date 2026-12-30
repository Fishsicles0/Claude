#!/usr/bin/env bash
# Runs the real .exe under Wine with each layout of the Minecraft Launcher's Java, and reads Launch4j's own log to see
# which Java it picked. Needs wine, wine32 and xvfb, and Mojang's Windows Java in <jres>/delta and <jres>/epsilon.
# Usage: test.sh <Evade-Installer.exe> <jres folder>
set -uo pipefail
exe="$(realpath "$1")"; jres="$(realpath "$2")"; here="$(dirname "$(realpath "$0")")"
work="$(mktemp -d)"; pfx="${EVADE_WINEPREFIX:-$work/prefix}"; fail=0
w() { env -i HOME="$work" PATH=/usr/bin:/bin WINEPREFIX="$pfx" WINEDEBUG=-all DISPLAY="$DISPLAY" "$@"; }
if [ -z "${DISPLAY:-}" ]; then exec xvfb-run -a -s "-screen 0 1280x900x24" "$0" "$@"; fi
[ -d "$pfx/drive_c" ] || w wine wineboot -i >/dev/null 2>&1
user="$(ls -d "$pfx"/drive_c/users/*/ | grep -v Public | head -1)"
local="$user/AppData/Local"; roam="$user/AppData/Roaming"
store="$local/Packages/Microsoft.4297127D64EC6_8wekyb3d8bbwe/LocalCache/Local/runtime"
classic="$roam/.minecraft/runtime"; msi="$pfx/drive_c/Program Files (x86)/Minecraft Launcher/runtime"
put() { mkdir -p "$1/$2/windows-x64"; ln -s "$jres/$3" "$1/$2/windows-x64/$2"; }
clean() { rm -rf "$local/Packages/Microsoft.4297127D64EC6_8wekyb3d8bbwe" "$classic" "$msi" "$local/EvadeJava" "$local/EvadeJava.part"; }
# try <name> <text the picked Java's path must hold, or NONE>
try() {
	local dir="$work/run"; rm -rf "$dir"; mkdir -p "$dir"; cp "$exe" "$dir/Evade-Installer.exe"
	(cd "$dir" && w timeout -k 2 "${WAIT:-14}" wine Evade-Installer.exe --l4j-debug >/dev/null 2>&1)
	w wineserver -k >/dev/null 2>&1; w wineserver -w >/dev/null 2>&1
	local got; got="$(tr -d '\r' < "$dir/launch4j.log" 2>/dev/null | sed -n 's/^Launcher:[[:space:]]*//p' | tail -1)"
	if { [ "$2" = NONE ] && [ -z "$got" ] && [ -s "$dir/launch4j.log" ]; } || { [ "$2" != NONE ] && [[ "$got" == *"$2"* ]]; }
	then echo "PASS: $1 -> ${got:-no Java, shows the message}"; else echo "FAIL: $1 -> ${got:-no Java}"; fail=1; tail -15 "$dir/launch4j.log" 2>/dev/null; fi
}
clean; put "$store" java-runtime-epsilon epsilon;   try "only Minecraft 26 played, Store launcher" 'LocalCache\Local\runtime\java-runtime-epsilon'
clean; put "$classic" java-runtime-epsilon epsilon; try "only Minecraft 26 played, .minecraft" '.minecraft\runtime\java-runtime-epsilon'
clean; put "$msi" java-runtime-epsilon epsilon;     try "only Minecraft 26 played, old .msi launcher" 'Minecraft Launcher\runtime\java-runtime-epsilon'
clean; put "$store" java-runtime-delta delta;       try "only 1.21 played, Store launcher" 'LocalCache\Local\runtime\java-runtime-delta'
clean; put "$classic" java-runtime-epsilon epsilon; put "$store" java-runtime-delta delta; try "both played" 'java-runtime-delta'
clean; mkdir -p "$classic/java-runtime-delta/windows-x64/java-runtime-delta/bin"; put "$classic" java-runtime-epsilon epsilon; try "1.21's Java folder is empty" 'java-runtime-epsilon'
clean;                                              try "no Java at all" NONE
clean; rm -rf "$work"
exit $fail
