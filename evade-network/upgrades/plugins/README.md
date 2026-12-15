# Guide plugins vs EvadeHCF (Dec 15 2026)

The master guide (Evade_Network_Master_Guide.pdf, section 11) has 11 custom plugins. EvadeHCF 1.55.0 already has every one of them. I compared them feature by feature, rebuilt the guide's own jars from the PDF, tested both on local Paper 1.21.11 servers with bots, and built into EvadeHCF the parts where the guide had something we lacked.

**Do not install the guide jars.** Every command they add (/koth, /stats, /freeze, /vanish, /combattag, /energy, /replay, /queue ...) is already EvadeHCF's, so they would fight over the same commands. Four of them don't even load (see below).

## Files
- `guide-upgrades-on-1.55.0.patch`: apply from the source root of `evadehcf-src-1.55.0.zip` (the folder holding com/ and config.yml): `patch -p1 < guide-upgrades-on-1.55.0.patch`. It dry-runs clean and compiles clean against paper 1.21.11, FAWE/WorldEdit 7.3, PlaceholderAPI, Apollo 1.3.0 and DiscordSRV.
- `GuideUpgrades.java`: the one new file. It is also inside the patch.
- `EvadeHCF-1.55.0-guide-upgrades-TESTBUILD.jar`: the jar I tested. It is a local test build, so rebuild from the patch for the server.
- `tests/`: bot scripts and results. testB* is EvadeHCF, testA is the guide jars.
- `guide-plugins-for-comparison-only/`: the guide's 11 Maven projects as rebuilt from the PDF, with the plugin.yml fix. They are kept for reference only.

Files touched: Additions, EvadeHCF (2 lines: field + register), Koth, Progress, KitEditor, Ranks, KitPvp (small: 2 additions next to `equip()`), plus the new GuideUpgrades. **No config.yml, plugin.yml or SelfTest change.** The patch doesn't touch EventIslands, SpawnPaste, KpExtras or WorldTools. The 1.56.0 KitPvp map-rotation work should merge around it: my KitPvp hunk is only the end of `equip()` and a new `equipForEditor()` right after it.

## What was added (all our own code, all free, nothing pay-to-win)
| Guide plugin | Added to EvadeHCF |
|---|---|
| EvadeCombatLog | "You're no longer combat tagged." (chat + action bar + soft chime) when an HCF tag runs out. A death doesn't trigger it. |
| EvadeSeasons | SOTW now tells everyone when it ends by itself, with a broadcast, a "PvP IS ON" title for players on the map, and a Discord post. Before this, only `/sotw end` announced it. Countdown at 2h, 1h, 30m, 10m, 5m, 1m, 30s, 10s and 5..1s. |
| EvadeStaff | `/sc` with no message toggles staff-chat mode (the guide's /staffchat toggle); `/sc <msg>` works as before. Frozen players take no damage of any kind: fall, fire and lava, not just player hits. Vanished staff don't pick up items (sneak to pick up on purpose), aren't targeted by mobs, don't trip pressure plates and can't hit players (action bar "/vanish to fight"). Creative is exempt. |
| EvadeKOTH | Each KOTH can have its own cap time and rewards: `koth.zones.<name>.cap-minutes` and `koth.zones.<name>.rewards` (same {player}/{koth} format). A KOTH with no entry uses the global `koth.cap-minutes` / `koth.rewards`, exactly as now. |
| EvadeStats | `/stats top [kills|kdr|streak|deaths]` prints the HCF top 10 (KDR needs 10 kills). The guide's /top is left out because it clashes with the usual Essentials /top. HCF also announces when someone ends a 5+ kill streak, which KitPvP already did. |
| EvadeKits | `/kiteditor` in KitPvP now lists the 7 FFA kits (Fighter, Tank, Archer...) under the duel kits. Save an order, and every time you take that kit (menu or respawn) it comes in your order. Refills still work because they add by item, not by slot. |
| EvadeCosmetics | The guide's "flame" kill effect: Flame Burst in the playtime-rank kill effects (same tier as Blood Splash). |

Optional switches (no config change needed, all default true): `guide-upgrades.tag-ended-message`, `guide-upgrades.sotw-countdown`, `guide-upgrades.sotw-end-announce`, `guide-upgrades.freeze-no-damage`, `guide-upgrades.vanish-extras`.

## Where EvadeHCF was already better (kept ours, nothing added)
- **Classes**: ours has 5 classes with class limits per team, warm-up, per-effect cooldowns, Mage, Miner diamond rewards and Lunar cooldowns. The guide's Bard hold gives Strength II nonstop (John removed the Strength hold, O50), its Rogue backstab gives no kill credit, and its "Diamond" class does nothing.
- **Hub**: ours is a whole world with a realm selector GUI, online counts, Bedrock forms and NPCs. The guide's runs `mvtp`, but Multiverse isn't installed.
- **Quests**: ours has 9 daily missions (3 a day, shards plus a key for all 3) plus team quests and KitPvP quests. The guide's has 2 fixed quests, loses progress on every restart and pays with `eco give`, but we have no economy.
- **Replay**: ours replays both players as armour stands with hits and crits marked. The guide's replays one villager's movement only.
- **CombatLog core**: both leave a villager, but ours wears the player's armour, keeps the chunk loaded and goes through the death rules.
- **KOTH core**: ours has a boss bar, schedule, max length, Nether/End KOTHs and the final countdown. The guide's uses one fixed 300 s cap for every hill and lets anyone, staff in creative included, cap it.

## Guide jar bugs found (why not to use them)
1. **4 of 11 don't load at all** on Paper 1.21.11: EvadeSeasons, EvadeKOTH, EvadeReplay and EvadeCosmetics have a `:` inside the plugin.yml description ("Invalid plugin.yml"). Quoting the description fixes it.
2. **Guide staff chat reaches nobody, and so does the "logged out while frozen" alert.** Both use `Bukkit.broadcast(msg, "evade.staff")`, but the permission is never declared, so not even ops are subscribed. The bot test showed the line vanish.
3. The guide's vanish still picks up items (bot test: 0 -> 3 diamonds), and new joiners can see vanished staff.
4. The guide's SOTW only takes whole hours (min 1 h), and its "ends in" reminder only fires on exact 30-minute marks. Its KOTH is fixed at 300 s for every hill.
5. The guide's cosmetics, kits and staff need permissions (evade.cosmetic.*, evade.kit.*) that only a permissions plugin can grant. Our free-to-earn rank system already covers this without a store.

## Tests (local, private Paper 1.21.11 + FAWE 2.16.3, mineflayer bots, never the live server)
EvadeHCF with the patch: **every check passed**.
- Hit tags both players; after 30 s both get "no longer combat tagged".
- Frozen player: health 20 -> 20 after /damage fall + on_fire; unfrozen: 20 -> 18.8.
- `/sc` toggle on: the line reached staff, and the non-staff bot didn't see it. Toggle off: public again. `/sc <msg>` still works.
- Vanished: the item stayed on the ground; sneaking picked it up; visible again: normal pickup. A vanished hit did no damage.
- `/sotw start 1`: "ends in 1:00, 0:30, 0:10, 0:05..0:01", then "SOTW is over. PvP is on!".
- `/koth start ember` with `koth.zones.ember.cap-minutes: 1` gave "Cap time 1:00". The capture paid the per-KOTH reward (3 emeralds) instead of the global list.
- `/stats top` and `/stats top kdr` print. `/stats` is unchanged.
- `/kiteditor` picker shows FFA kits (Tank at slot 19). I swapped sword and gapples and saved ("Saved your Tank (FFA) layout"). Taking Tank from /kit gave gapples in slot 1 and sword in slot 2.
- Combat logger (unchanged): the villager stayed; after it was killed, the rejoin said "Your combat logger was killed" and the player was deathbanned.
- `/hcf selftest`: 552 passed, 40 failed. All 40 failures are the empty test world: NPCs/boards/arena not pasted, the Parkour/Stairway not built, and 8 schedule-spacing warnings that already fail on 1.55.0. None of them touch this patch, and there were no exceptions in the log.

Not tested with a real player: the flame kill effect (bots can't see particles), the Discord post when SOTW ends (no DiscordSRV locally), and the HCF streak-ended line (it needs a 5-kill streak under deathban).
