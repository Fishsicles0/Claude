# EvadeAC 1.0.0

Evade Network's own anti-cheat: John's EvadeAC 0.1.2 review engine (package network.evade, GPL-3.0-only, see src/main/resources/LICENSE) merged with EvadeGuard (package com.evaderaid.guard). Alerts only: no setbacks, kicks or cancelled hits, so it runs next to Matrix.

Build: `mvn -B package` (Java 21) -> target/EvadeAC-1.0.0.jar. John's self-tests are in johns-tests/ (Checks, SettingsTest, ReviewTest; 61 assertions pass).
Install, permissions and test results: ../upgrades/staff/README.md.

## 1.7.0 (Dec 19 2026)
- Combat AI (`com.evaderaid.guard.ai`, `CombatAI.java`): local mlsac.net-style neural nets for kill aura, trigger bot and aim assist on 2 s fight windows; alert-only (`aiaura`, `aitrigger`, `aiassist`), fight recorder, labels, `/guard ai bench|train|apply|reset`. Built-in models in `src/main/resources/ai/models.txt`.
- Offline trainer + benchmark with simulated fights in `src/bench/java` (not in the jar): `javac` them against `target/classes`, then `java com.evaderaid.guard.ai.BenchMain both models.txt 300`.
- Staff HQ (`StaffHQ.java`, `StaffMenu.java`, `StaffHooks.java`): our own rebuild of the StaffHQ plugin (timelines, staff time, punishments, ranks, reports, CoreProtect, PlaceholderAPI), local only.
