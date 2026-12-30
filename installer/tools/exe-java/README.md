# The .exe's Java search

`Evade-Installer.exe` is a Launch4j wrapper. Launch4j looks for Java in a list of at most 260 characters, which has room
for one of the Minecraft Launcher's Java versions. Minecraft 26.1 and newer bring Java 25 (`java-runtime-epsilon`)
instead of 1.21's Java 21 (`java-runtime-delta`), so on a PC that had only played 26.x the launcher said it had no Java.

- `findjava.c` runs before Launch4j's start-up code. It puts every Java the Minecraft Launcher has installed into the
  variable `EVADE_MC_JAVA`, which `bundledJrePath` in `installer/build.gradle` names. A new Minecraft Java version means
  one more name in `NAMES`.
- `guihead.o` is what the build links into the .exe: Launch4j 3.50's own `guihead.o` (MIT, see
  Launch4j's `head/LICENSE.txt`) with its call to `prepare` pointed at `evadePrepare`.
- `build.sh <stock guihead.o>` makes it again (needs `gcc-mingw-w64-i686`). Delete `installer/build/tmp/launch4j` first
  to get the stock file back; the build puts ours over it.
- `test.sh` runs the real .exe under Wine with each Java layout.
