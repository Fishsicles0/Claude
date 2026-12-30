#!/usr/bin/env bash
# Rebuilds guihead.o: Launch4j 3.50's own guihead.o, unchanged except that it calls evadePrepare (findjava.c) first.
# Needs gcc-mingw-w64-i686. Usage: build.sh <Launch4j's guihead.o, e.g. installer/build/tmp/launch4j/3.50/head/guihead.o>
set -euo pipefail
cd "$(dirname "$0")"
stock="$1"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
i686-w64-mingw32-gcc -c -Os -Wall -Werror -fno-ident -fno-asynchronous-unwind-tables -DWINBASEAPI= -o "$tmp/findjava.o" findjava.c
i686-w64-mingw32-objcopy --redefine-sym _prepare=_evadePrepare "$stock" "$tmp/stock.o"
i686-w64-mingw32-ld -r -o guihead.o "$tmp/stock.o" "$tmp/findjava.o"
i686-w64-mingw32-nm guihead.o | grep -E 'repare|WinMain'
sha256sum guihead.o
