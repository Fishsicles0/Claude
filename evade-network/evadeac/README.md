# EvadeAC 1.0.0

## NEW: EvadeAC 1.8.0 (ideas from Grim, aGrim, Hawk, Arc, Arctic and TruthfulAC; replaces 1.7.0)

**EvadeAC-1.8.0.jar** replaces EvadeAC-1.7.0.jar. Install ONLY this jar (never the StaffHQ jar). Test log: tests/evadeac-1.8.0-test-run.txt.

**Install:** stop the server, replace the jar, start. The config upgrades once (config-rev 8). The 5 new rules get `cancel: false`, alert vl 1, and go in `freeze.except` and `bedrock.skip`. Freezes and cancels stay exactly as they are, so live stays alert-only. Grim is NOT needed and is not installed by this.

### Where the ideas came from (no code copied)
Grim, aGrim, Hawk and Arctic are GPL-3. TruthfulAC has its own licence (no selling, no relicensing). Arc is a small 1.8 anticheat. I read all of them and wrote our own versions of the ideas EvadeAC was missing. LightningGrim is a Grim fork with nothing extra for us. Wave's code is offline (the repo asks for a login), so it wasn't used. Grim's movement simulation is too big to rebuild safely; the free Grim plugin can run next to EvadeAC instead (see below).

### New checks (all alert-only)
- **No Swing** (proof): hits without an arm swing. Accepts the 1.8 and 1.9+ swing orders and ViaRewind's reordering.
- **Duplicate Look** (proof): look packets that don't turn, which the real game never sends. Same-version clients only.
- **Yaw Wrap** (proof): the yaw jumps a full turn in one tick (cheats that "normalise" aim). Skips the moment after the server turns the player, allowing for ping.
- **Bad Packets** (more reasons): same hotbar slot twice, start/stop sprint twice, block-place cursor outside the block, attacking yourself, and our ping checks answered out of order.
- **Block Aim**: places or breaks a block the player wasn't looking at (scaffold, ghost hand, nuker). It checks the real block shape, all 3 eye heights and the turn between ticks.
- **Aim Grid**: learns each player's mouse sensitivity outside fights. Aim that leaves the mouse's steps only during fights means software is moving the head (aim assist).
- **Grim bridge:** if Grim is ever installed, its flags show in EvadeAC alerts, history and Staff HQ as "Grim <check>". It ignores the first 10 s after a join and needs Grim vl 5.

### In game
- `/guard spectate <player>`: spectator mode, behind the suspect. `/guard spectate` again puts you back where you were, in your old game mode (also on logout or restart).
- **Player page:** client version (with a "via" tag for ViaVersion players), estimated mouse sensitivity, a **Packet rules** card with each new rule's vl and Grim flags, and a Spectate button.
- Home page shows whether the Grim bridge is on.
- **Combat AI:** players at 150 ms ping or more need 8 sure windows instead of 4 (fixed 2 false alarms on laggy fair bots).

### Tests (Paper 1.21.11 rig, live alert-only config, lag 25-250 ms round trip, 1.21.11 and 1.8.9 bots)
| | Result |
|---|---|
| 7 cheat bots (no swing, dup look, yaw wrap, dup slot, dup sprint, block aim, aim assist) | **all caught** |
| Kill aura at 125 ms ping | still caught by the Combat AI |
| 5 min soak, 17 fair bots (fights at every ping, 1.8.9, builders, legit aim), Grim installed | **0 false alarms from the new rules** |
| Grim 2.3.74 next to EvadeAC | boots clean, its flags come through the bridge |

The only alerts on fair bots were the known bot artifacts (mineflayer ignores knockback and the attack cooldown): Velocity, No Miss Cooldown, Super Knockback.

**Honest limits**
- Aim Grid misses aim assists that already snap to the mouse steps.
- Bad slot and self hit: Paper itself kicks for those, so EvadeAC rarely sees them.
- With Grim installed, Grim drops some bad packets before EvadeAC sees them. Those cheats then show as Grim alerts, not EvadeAC ones. Without Grim, EvadeAC catches them itself.
- Grim flags test bots a lot (their movement isn't vanilla), so the bot tests can't prove Grim fair on real players. **Installing Grim live is John's call.** If he does, start with staff and Grim's own alerts before trusting the bridge.


Evade Network's own anti-cheat: John's EvadeAC 0.1.2 review engine (package network.evade, GPL-3.0-only, see src/main/resources/LICENSE) merged with EvadeGuard (package com.evaderaid.guard). Alerts only: no setbacks, kicks or cancelled hits, so it runs next to Matrix.

Build: `mvn -B package` (Java 21) -> target/EvadeAC-1.0.0.jar. John's self-tests are in johns-tests/ (Checks, SettingsTest, ReviewTest; 61 assertions pass).
Install, permissions and test results: ../upgrades/staff/README.md.

## 1.7.0 (Dec 19 2026)
- Combat AI (`com.evaderaid.guard.ai`, `CombatAI.java`): local mlsac.net-style neural nets for kill aura, trigger bot and aim assist on 2 s fight windows; alert-only (`aiaura`, `aitrigger`, `aiassist`), fight recorder, labels, `/guard ai bench|train|apply|reset`. Built-in models in `src/main/resources/ai/models.txt`.
- Offline trainer + benchmark with simulated fights in `src/bench/java` (not in the jar): `javac` them against `target/classes`, then `java com.evaderaid.guard.ai.BenchMain both models.txt 300`.
- Staff HQ (`StaffHQ.java`, `StaffMenu.java`, `StaffHooks.java`): our own rebuild of the StaffHQ plugin (timelines, staff time, punishments, ranks, reports, CoreProtect, PlaceholderAPI), local only.
