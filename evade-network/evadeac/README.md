# EvadeAC

A free, open source anti-cheat for Paper 1.21.11 servers (Java 21). It tells staff what it saw, in plain words, and it never bans anyone by itself.

Licence: GPL-3.0-only (see `LICENSE`). Changes per version: `CHANGELOG.md`.

## What it does

- **Scans for cheat clients when a player joins.** About 2 seconds after joining, EvadeAC asks the player's own game to fill in 30 names that only exist when a certain mod is installed. Meteor, Wurst, Aoba, ThunderHack, LiquidBounce, BleachHack, Freecam, X-Ray mods and others give themselves away. A client that blanks the answers or never answers is reported too. The names come from the mods' own files, so a game without those mods has nothing to give away.
- **Replays the game's own movement.** For every tick of a 1.21.2+ client, EvadeAC works out where that player can be: walking, sprinting, jumping, water, ladders, webs, levitation, elytra, knockback. Speed, fly, step, spider, jesus, strafe, no slow, anti-knockback and the rest show up as moves the game can't make.
- **Sees fights from the attacker's own screen.** It rebuilds where the enemy was drawn on their screen in the tick of the hit, then measures reach and whether the crosshair was really on them.
- **Checks the rules of the client itself.** More than one move in a tick, hits sent in the wrong order, swapping slots inside one tick, breaking blocks in fewer ticks than the tool needs, claiming to fly, paddling without a boat, crash packets, and so on.
- **Combat AI.** Three small local models look at two-second windows of a fight. No cloud, nothing leaves your server.
- **Watches what people do, not only how they move.** Hitting with a chest open, anchors set off too fast, walls of blocks in one moment, spear jabs without the wait, hits through another player, ignored explosions.
- **Staff tools.** `/guard` control centre, alert history with the reason for every alert, a review queue, freezes, and ban waves that only run when you start them.

## Install

1. Stop the server.
2. Put `EvadeAC-3.4.4.jar` in `plugins/`. Paper 1.21.11 is needed. packetevents 2.15+ is strongly advised: without it only the basic checks run.
3. Start the server. Everything starts on **alert only**: no kicks, no freezes, no cancelled hits.
4. Staff need the permission `evadeac.staff` (alerts and menus) or `evadeac.admin` (settings).

## Settings worth knowing

- **Older clients.** 1.8 to 1.16.5 players come in through ViaVersion and ViaBackwards. ViaBackwards normally answers the server's pings for them. Since 3.3.0 EvadeAC asks it to let the player's own game answer (the same as its option `handle-pings-as-inv-acknowledgements`), so reach is judged with what the player really had on screen. `older-clients.real-pings: false` turns that off.
- **Exempt by accident.** The permission `evadeguard.bypass` turns the checks off for a player. A rank with the `*` permission has it too.
- **Disk space.** The fight recorder for the combat AI keeps up to 21 days or 500 MB of fights in `plugins/EvadeAC/ai/`. The limits are in `config.yml`.
- **A typo in `config.yml`** doesn't cost you your settings. `/guard reload` says which line is wrong and changes nothing. At a restart the broken file is kept next to the new one.

## Commands

| Command | What it does |
|---|---|
| `/guard` | Control centre menu |
| `/guard scan [player]` | What the join scan found, or scan someone again |
| `/guard info <player>`, `/guard top` | Alerts and history |
| `/guard motion [player]` | How much of their movement was judged and the worst error |
| `/guard debug <player>` | Live numbers for one player |
| `/guard exempt <player> <minutes>` | Stop checking someone for a while |
| `/guard reload` | Read `config.yml` again |

## Kick cheat clients at the door

In `config.yml`:

```yaml
scan:
  action: alert   # change to kick
  kick: [cheat]   # "cheat" = hack clients. Add "mod" to also refuse Freecam, Baritone, World Downloader...
```

Only a definite answer is ever kicked, never a guess. Try `alert` for a few days first.

## Before you block anything

Every check has its own `cancel:` switch and all of them ship as `false`. Watch the alerts on your own server first. If a check stays quiet on people you trust, turn its switch on.

## What no server plugin can see

- A cheat that hides its name from the join scan **and** only does things a person could do: aim assist that turns at hand speed and does not sit exactly on the enemy, a slow auto clicker, X-ray that is used carefully, ESP and other things that only change the cheater's own screen.
- Clients loaded into another client's memory (injectors). They have no name to find. Only what they do in the game can give them away.
- Players on 1.7 to 1.21.1 come in through ViaVersion (with ViaBackwards and ViaRewind) and don't tell the server when a tick ends or which keys are held. Movement is predicted exactly for 1.7.6 to 1.21.1, checked with sixteen real games from 1.7.10 to 1.21.1. 1.7.2 to 1.7.5 still get the older, looser movement checks. Reach allows 0.12 blocks extra on 1.7 and 1.8. On 1.9 to 1.21.1 it is exact (0.05 extra) only while the attacker keeps moving. Hits on mobs are only judged on 1.21.11.
- A fake ping that delays every answer by the same time is caught within a minute or two (3.4.3), on 1.21 and newer. On older versions it looks like real lag. A cheat that also holds back everything else is lagging for real: its own hits and moves arrive late too.
- 1.7 to 1.16.5 clients know no blocks below height 0 or above 255. Movement isn't judged there.
- Bedrock players (Geyser/Floodgate) are skipped by every check that depends on Java movement or aim.

## How it was tested

Real Minecraft 1.21.11 clients (Fabric), driven by a small test mod that presses the normal keys and moves the mouse, joined a real Paper server and ran every cheat in the list below. The same list ran against Grim 2.3.75. The test list and scripts are in `johns-tests/realclient-3.1.0/`. The test mod itself is not published, because it contains working cheats.

<!-- RESULTS -->
EvadeAC gave an alert in **132 of 133** cheat tests, Grim in **111 of 133**. Fair play: EvadeAC stayed quiet in 44 of 44 tests, Grim in 36 of the 37 it ran.

- EvadeAC gave no alert for: pkt bundle.
- Grim gave no alert for: autoblock 1, timer 0.7, fakelag 8t, pongmute, notickend, nojumpdelay, LONG aimassist 6, fakelag fight 8t, fastplace, crystal, pkt respawn, pkt wake, pkt ridejump, pkt elytra, pkt paddle, pkt bundle, pkt tpconfirm, pkt dupinput, anchor, spear stab, brandswap, skinblink.
- `pkt bundle` is a broken packet the server itself disconnects at once.

Read this with care. We wrote the cheats ourselves and EvadeAC was tuned on them, so these numbers favour EvadeAC. To balance that, Grim got two runs and counts as catching a cheat if it flagged anything in either one, with its default settings. Grim also blocks some cheats without a flag, which is not counted here. Only three players were online, all on Minecraft 1.21.11. Tests whose setup turned out to be wrong were repeated. EvadeAC's column joins one full run of a 3.1.0 build with a few repeats. The last change after the full run only touched hits through another player, and fair players were tested again after it.

Every test is listed in `johns-tests/realclient-3.1.0/RESULTS.md`.

Other tests of 3.1.0:

| What | Result |
|---|---|
| Fair players on bad internet (up to 150 ms each way, with stalls) | 15 of 15 without an alert |
| Real 1.8.9, 1.12.2, 1.16.5, 1.19.4, 1.20.1, 1.20.4, 1.21.1, 1.21.4, 1.21.8 and 26.3 clients through ViaVersion, ViaBackwards and ViaRewind, about 40 seconds each | all joined and played, no false alert after the fix for 1.16.5 |
| Join scan on Fabric, Forge, NeoForge and the plain game | clean games are clean, a planted cheat name is found |
| 60 light players that hit each other all the time, 4 cores | a server tick took 15 ms with EvadeAC and 12 ms without |
| Server killed three times in the middle of alerts | every file could be read again |
| 560 players joining, fighting and leaving | nothing of them is kept, memory stays flat |
| Every settings file broken, packetevents missing, upgrade from 3.0.0 | starts, says what is wrong, keeps your settings |

New in 3.2.0, tested apart from the list above (`johns-tests/realclient-3.2.0/`):

| What | Result |
|---|---|
| Real 1.21.11 clients: the normal fair play tests again, plus fair fights with mobs | 42 of 42 without an alert |
| Bigger hitbox and longer reach (3.2 blocks and up) on mobs | caught |
| Real 1.21.1 clients through ViaVersion, fair play, also on bad internet | no alerts |
| Speed, fly, glide and reach 3.6 on a real 1.21.1 client | caught. Reach 3.3 was not |

New in 3.3.0 (`johns-tests/realclient-3.3.0/`), with two real 1.8.9 clients on ViaVersion, ViaBackwards and ViaRewind:

| Test | Result |
| --- | --- |
| Fair play: walking a course, sprint jumps, sneaking, bridging, swimming, blocking, building, mining, eating, bow, fights, on good and bad internet | no alerts. In a full run on bad internet about 92% of 4,570 moves could be judged, and none of those was off by more than 0.0001 blocks |
| Speed 1.05 and 1.3, air speed 1.05, strafe, glide, fly, air jump, high jump, fast fall | caught, on bad internet |
| Kill aura, bigger hitbox (0.4), reach 3.3 and 3.6 | caught, on bad internet |
| No knockback, and half knockback | caught, on bad internet. A fair player hit 183 times on the course, in water, in a closed box and standing still: no alerts |
| Timer 1.5 | caught. Timer 1.1 was not, in 20 seconds on bad internet |

New in 3.4.0 (`johns-tests/realclient-3.4.0/`), with real 1.8.9, 1.12.2, 1.16.5, 1.18.2, 1.19.4, 1.20.4, 1.20.6, 1.21.1 and 1.21.11 clients:

| Test | Result |
| --- | --- |
| Fair play on each of the eight older versions, about 3 minutes each on bad internet: chores, fight, sprint jumps, bridging, sneak tapping, blocking or eating | no alerts |
| Speed 1.05 on all eight; glide, fly and air speed 1.1 on 1.8.9, 1.20.4, 1.20.6 and 1.21.1 | caught |
| Timer 1.1 on 1.8.9 and 1.16.5, on very bad internet | caught |
| Reach 3.5 on 1.12.2 to 1.21.1 | caught on all seven |
| 1.21.11: longest of 2,464 fair hits | 3.000 blocks. The limit is 3.03 |
| 1.21.11: reach 3.05 on very bad internet, against a target that stands still | caught |
| 1.21.11: the full list again | 47 of 47 fair tests quiet, 141 of 142 cheats caught, three of them only when repeated |

New in 3.4.1 (`johns-tests/realclient-3.4.1/`), with real 1.9.4, 1.10.2, 1.11, 1.14.4, 1.15.2, 1.17.1 and 1.21.11 clients:

| Test | Result |
| --- | --- |
| Fair play on each of the six new versions, about 3 minutes each on bad internet | no alerts |
| Glide, fly, air speed 1.1 and Timer 1.1 on all six | caught |
| Speed 1.05 on all six | caught, but not in every 16-second round |
| Fair ping that jumps between 20, 300, 600 and 900 ms, with 58 teleports | no alerts |
| Both ping answers delayed by 600 ms, a teleport every 5 seconds | caught in 10 of 10 rounds. Without teleports it is not caught |
| 1.21.11: all fair, movement and combat tests again | 47 of 47 fair tests quiet, 141 of 142 cheats caught, three of them only when repeated. A kill aura that locks onto mobs was caught in 3 of 6 rounds |

New in 3.4.2 (`johns-tests/realclient-3.4.2/`), with real 1.7.10 to 1.15.2 and 1.21.11 clients:

| Test | Result |
| --- | --- |
| Fair play on 1.7.10 and 1.13.2, about 3 minutes each on bad internet | no alerts |
| Glide, fly, speed 1.05 and air speed 1.1 on both | caught |
| 18 world changes and deaths on each of nine versions from 1.7.10 to 1.15.2, on a line that jumps between 20 and 400 ms | no alerts |
| Glide and speed 1.05 on the same nine versions after that | caught |
| 1.21.11: the fair, movement and combat tests again | 47 of 47 fair tests quiet, 67 of 68 cheats caught. The missed one is a fake ping without teleports |
| 1.21.11: a kill aura that locks onto mobs | caught in every round (3.4.1: 3 of 6) |

New in 3.4.3 (`johns-tests/realclient-3.4.3/`):

| Test | Result |
| --- | --- |
| 1.21.11: every ping answer 600 ms late, no teleports, two players for 280 seconds | caught on both, first after 61 and 64 seconds, 5 times each |
| Fair play on bad internet, 1.21.1 and 1.21.11, with the new question every second instead of every 30 | no alerts |
| 12 deaths with a movement key held down, 1.21.1 and 1.21.11 | no alerts (3.4.2 without the fix: false Motion) |
| The same 12 deaths on 1.16.5 and 1.18.2; world changes and deaths on 1.20.6 and 1.21.11 | no alerts |
| Stuck in stone, sand and glass 12 times, 1.21.1 and 1.21.11 | no alerts |
| 1.21.11: the fair, movement and combat tests again | 47 of 47 fair tests quiet (one after a fix), 68 of 68 cheats caught, three of them only when repeated. A kill aura that snaps the head only for the hit was caught in 2 of 5 rounds |

New in 3.4.4 (`johns-tests/realclient-3.4.4/`):

| Test | Result |
| --- | --- |
| 1.21.11: the fair, movement and combat tests again | 47 of 47 fair tests quiet, 68 of 68 cheats caught, all in the first round |
| A kill aura that snaps the head only for the hit | 36 of 39 snaps recognised on 1.21.11; about twice as many alerts as 3.4.3 on 1.21.1 and 1.20.6 |
| Fair play on bad internet, 1.8, 1.12, 1.16.5, 1.20.6 and 1.21.1 | no alerts |
| 100 light test players in one fight | the movement check takes 6.5% of the main thread's work instead of 9%. Tick time not provably better |

Not tested: Lunar, Badlion and Feather (they need a signed-in account), Folia (not supported), and servers other than Paper 1.21.11.

## Build

```
mvn package
```

The jar is `target/EvadeAC-3.4.4.jar`.

## Credits

EvadeAC's code is its own. These projects publish how they work, and their ideas or check lists helped: Grim, aGrim, LightningGrim, Hawk, Nemesis, CultAC and Shard (GPL-3), Arctic (AGPL-3), Artemis and Boar (MIT), MX-Project, StoneAC, NoCheatPlus, TotemGuard, and the public check lists of Intave, TruthfulAC, Vulcan and Polar. No code of theirs is in EvadeAC. packetevents (GPL-3) reads the packets.
