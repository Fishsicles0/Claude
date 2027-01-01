# EvadeAC changelog

## EvadeAC 3.5.0

Staff HQ gets teleports and a new home page. No check changed, no settings to change; everything stays alert only.

### Teleports (with EvadeHCF)
- `/staffhq tp` or the Teleports button: every `/goto` place on one page, sorted by world. `/staffhq tp <place>` goes straight there.
- Live events are on top and glow. One click takes you there, also when the spot is new each time (a meteor, a boss, a care package).
- "Back where you were" undoes your last Staff HQ teleport.
- Needs the `evadehcf.admin` permission, the same as `/goto`. Without EvadeHCF the page isn't there.

### Staff HQ
- New home page: look things up, go somewhere, and "Needs a look": online players with an open report or fresh alerts.
- Next player: teleports you to the player you haven't checked for the longest.
- Open reports page (EvadeHCF): take, close, teleport, timeline.
- Find a player, notes and block history ask for the name or text in chat. Only you see what you type.
- A player's page has spectate, inventory, ender chest, notes, and the last 7 days from the logs.
- The player list sorts by name, alerts or newest. The action log has filters.
- Server health has its own page, now also for the last 21 hours.
- Commands and teleports used from the menu are on that staff member's own timeline.

### Fixed
- The action log and "today" numbers started empty after every restart. They are read back from the last 7 days of logs.
- One damaged line in an activity log hid the rest of that day.

## EvadeAC 3.4.4

EvadeAC does less work when many players fight in one spot, and it has a sharper check for kill auras that turn the head only for the hit. No settings to change; everything stays alert only.

### Less work
With 100 light test players in one fight, EvadeAC's movement check went from about 9% to 6.5% of the main thread's work. The whole server's tick time was too uneven to show a gain.

- **Packets EvadeAC only looks at are passed on as they came.** packetevents writes every packet that a plugin has read back out again, so in a fight each movement sent to each player was encoded twice. EvadeAC never changes a packet, so that work was for nothing.
- **Effects and attributes of other players are no longer read in full.** The number at the start of the message says whose they are.
- **Checking who may be pushing a player is about seven times cheaper.** In a crowd this runs for every player against every other one near them, every tick. Arrows, pearls and drops are left out before it starts. The answers are the same.

### Sharper
- **Aim Snap sees the jump while the mouse keeps moving.** A silent aura adds its turn to what the hand does, so the look doesn't come back to exactly the same spot, and the old rule let some of that pass. The new one looks at the shape: a calm hand, one tick of jump, calm, one tick back, calm. Three of those in a minute alert. The gain is mostly on versions before 1.21.2, which alert about twice as often now; on 1.21.11 it is about the same as before. When the game stutters or the line does, those ticks don't count, because a quick turn looks like a jump there. `checks.aimsnap.sharp-buffer` sets how many it takes.

### Fixed
- **Suspicion against fair players who jump in the moment they are hit (jump reset).** A sprinter who jumps leaps 0.2 blocks forward, against the knockback, and "Velocity (ping-timed)" took that for missing knockback. It never came to an alert in our tests, but a player who does it all the time could have got there.

## EvadeAC 3.4.3

Fixes for false alerts that any player could get, also on the newest Minecraft, and proof of a faked ping without waiting for a teleport. No settings to change; everything stays alert only.

### Fixed
- **False "Motion", and possibly "Inventory Move", after a death.** Whoever died with a movement key down and let go of it before they came back seemed to hold that key until they pressed the next one. The game starts over with a new player there and doesn't tell the server. Affected 1.21.2 and newer the most; 1.16 to 1.21.1 could have the same with sneaking and sprinting.
- **False "Motion" while stuck in a block.** Sand on the head, a block placed on a player or a teleport into one: the game shoves the player out, and EvadeAC didn't know that.
- **False "Aim Grid" after changing the mouse sensitivity.** A fight that cleanly follows other mouse steps now counts as a new sensitivity.
- **False "AI: Trigger Bot" when two players stand still and hit each other.** With nobody taking a step there is little aim to judge, so the combat AI no longer does.

### New
- **Proof of a faked ping, at any time.** About every 30 seconds EvadeAC sends a ping and right behind it a tiny question that every game since 1.20.5 answers by itself (it asks for a cookie nobody ever stored; nothing is saved on the player's computer). The game answers both in order. Whoever answers the question first twice in 10 minutes is holding back their ping answers. The same goes for clicking in a window, clicking items or hitting something new that was sent behind a ping they haven't answered. A constant fake ping was only noticed after teleports before. `checks.pingspoof.ask-seconds` sets how often, 0 turns the question off.

## EvadeAC 3.4.2

Fixes for false alerts on players with Minecraft 1.7 to 1.15 after a world change or death, and a sharper check for kill auras that lock onto mobs. No settings to change; everything stays alert only.

### Fixed
- **False "Motion", and possibly "Omni Sprint" and "Invalid Sprint", after a world change or death (1.7 to 1.15).** Those games make a new player there who neither sprints nor sneaks, and don't tell the server. On 1.9 and 1.10 the new player could also sprint without the sprint speed. EvadeAC now allows both ways until the player really starts or stops sprinting. Speed, glide and fly cheats right after a world change are still caught.
- **False "Gravity" in a chunk that hasn't arrived yet.** The game falls slowly there until the chunk comes in.
- **False "Gravity" under a low ceiling.** Before 1.14 a sneaking player is taller than the server thinks and bumps their head sooner.
- **A pause when a fight starts.** Every 10 minutes EvadeAC read up to 400 old players' names from disk for its invisible watcher, while the game waited: usually 60 to 105 ms, once 546 ms. It now does that in the background.

### New
- **Kill auras that lock onto mobs.** The aim lock check now follows mobs as well as players. Such an aura was caught in 3 of 6 rounds before, and in 3 of 3 now.
- **Movement prediction for 1.7.10 and 1.13.** Checked with real 1.7.10 and 1.13.2 games. Every version from 1.7.6 up is judged exactly now. Only 1.7.2 to 1.7.5 are left on the older, looser checks; `checks.motion.all-versions: true` judges them as well.

## EvadeAC 3.4.1

Fixes for false alerts on fair players, a real proof for a faked ping, and exact movement checks for almost every older version. No settings to change; everything stays alert only.

### Fixed
- **False "Ping Spoof" when a player's ping changes.** A line that became several hundred ms faster or slower and stayed that way could give alerts for up to half a minute, because the check compared with a slow average. It now compares only pings that were on their way at the same moment.
- **False "Gravity" note when changing worlds on a slow line.** The last steps in the old world were checked against the blocks of the new one.
- **False "Motion" on versions before 1.21.2.** After a pause in the internet line, ViaVersion passes the sneak key on later than the moves that belong to it. And a sneaking player who gets pushed or slides off an edge moves a little differently for one tick. Both are allowed for now.
- Lighter on the server when many pings stay unanswered (bad lines). On good lines the load is the same as in 3.4.0. The review cases are now written to disk without stopping the game for it.

### New
- **Proof of a faked ping.** The game answers a ping and a teleport in the order they came, and no internet line can turn that around. EvadeAC sends a ping right before each teleport. Whoever answers the teleport first twice in 10 minutes is holding back their ping answers. Only for players on the server's own Minecraft version. 3.4.0 caught our test of this only by luck.
- **Movement prediction for 1.9 to 1.11, 1.14, 1.15 and 1.17 to 1.18.1.** Checked with real 1.9.4, 1.10.2, 1.11, 1.14.4, 1.15.2 and 1.17.1 games. Only 1.7 and 1.13 are left on the older, looser checks. `checks.motion.all-versions: true` judges those two as well.

## EvadeAC 3.4.0

Players on Minecraft 1.12, 1.16 and 1.18.2 to 1.20.6 are now judged as exactly as new ones, and reach is measured much more precisely on every version from 1.9 up. No settings to change; everything stays alert only.

### New
- **Movement prediction for 1.12.x, 1.16.x and 1.18.2 to 1.20.6.** Checked with real 1.12.2, 1.16.5, 1.18.2, 1.19.4, 1.20.4 and 1.20.6 games. Still on the older, looser checks: 1.7, 1.9 to 1.11, 1.13 to 1.15 and 1.17 to 1.18.1. `checks.motion.all-versions: true` judges those too.
- **Exact reach for 1.9 to 1.21.1.** Four hits from past 3.05 blocks in 10 minutes give an alert, while the attacker keeps moving. Before, 1.21 allowed 3.08 and older versions 3.33 blocks, and much of a long reach still slipped through.
- **Sharper reach on 1.21.2 and newer.** EvadeAC took the nearest of several places the enemy could have been. It now knows the right one, so reach 3.05 is caught.
- **Timer for older versions.** A game that runs 10% too fast is caught on 1.8 to 1.21.1 as well.

### Fixed
- EvadeAC's marker behind the enemy's positions sometimes left a full tick (50 ms) late, on every version. Its picture of the attacker's screen was off for a moment then.
- For older versions the end of a tick was taken from a packet that ViaVersion adds, which can come early or late. The player's own movement packet is used now.
- On flat ground with nothing around, small speed cheats could be excused as "a wall is near", on every version.
- Standing on the last millimetre of a block could count as hovering.
- 1.17 to 1.20.6 games send their position twice when they use an item. That second one was counted as a move.

## EvadeAC 3.3.0

Minecraft 1.8 players are now judged as exactly as new ones. No settings to change; everything stays alert only.

### New
- **Movement prediction for 1.8.x players.** They used to get only the older, looser speed and fly checks. Measured with a real 1.8.9 game: its own water, knockback, sneaking, sword blocking and ice.
- **Exact reach for 1.8 to 1.16.5 players without setup.** EvadeAC switches on ViaBackwards' own option for anti-cheats at start, so the player's game answers the pings. Turn it off with `older-clients.real-pings: false`. Exact limit for 1.8: 3.12 blocks.
- **Ignored knockback on 1.8.x.** Three clear hits in a row whose knockback never shows in any later move give a Velocity alert. Walls, ceilings, water and deaths don't count.

### Fixed
- 1.8 to 1.16.5 players below height 0 or above 255, where their game has no blocks, could get a false Hover alert. They are left out there.
- Holding a bow or a block for more than 10 seconds while walking could have looked like a wrong speed to the prediction.
- Falling past the edge of a slab into its side, and tapping sneak quickly on an older version, could each count as one wrong move.
- Sprinting into mobs with charged hits could give a false Keep Sprint alert. The game only slows a sprinter who hits a player.
- A hit that killed the player looked like 0% knockback taken, because the server stops moving a dead player. A few deaths in one fight could give a false Velocity alert.
- Letting go of a sneak at the edge of a block could count as one tiny wrong move, on every version.
- Aim Grid could learn a mouse step that is bigger than the game allows from someone who only made big, even turns, and then alert in their fights.

## EvadeAC 3.2.0

Closes two gaps the 3.1.0 audit left open: hits on mobs, and 1.21.1 players. No settings to change; everything stays alert only.

### New
- **Reach and HitBox on mobs.** Until now the exact checks only judged hits on players. EvadeAC now also follows mobs as the attacker's own screen draws them, with their real size (babies, slimes, scaled mobs). A mob that is riding, being ridden or changing size is left out for 5 seconds. Turn it off with `sight.mobs: false`.
- **Movement prediction for 1.21 and 1.21.1 players.** They used to get only the older, looser speed and fly checks. Checked with a real 1.21.1 game through ViaVersion.
- **Reach for 1.21 to 1.21.10 players** allows 3.08 blocks instead of 3.33. Measured on 1.21.1.

### Fixed
- Swinging fast through a crowd of mobs could give one Multi Aura point. With a mob among the targets it now takes 5 different ones in 0.3 seconds instead of 3.
- Sneaking of players on older versions wasn't seen by the movement prediction (ViaVersion sends it in another packet), so it would have judged them wrongly.
- A sped-up game (Timer) that runs at 10 FPS slipped past the exact Timer check. It is caught now.
- Mobs and players that stand still no longer cost any work on every tick.

## EvadeAC 3.1.0

A full audit: every source file read again, 20 other anti-cheats compared, and the plugin tested for compatibility, speed, security, reliability and effectiveness. The config upgrades itself once (config-rev 14). New checks alert only (`cancel: false`), sit in `freeze.except` and are skipped for Bedrock.

### New
- **Container** (`screenact`): hitting, mining or placing while a chest is open on the player's own screen.
- **Anchor Aura** (`anchoraura`): place, charge and set off a respawn anchor faster than hands can.
- **Surround** (`surround`): blocks on several sides of the player in the same moment.
- **Fast Stab** (`faststab`): spear jabs sooner than the weapon allows.
- **Hit through a player**: a hit on someone who stands behind somebody else on the attacker's screen.
- **No explosion push**: knockback check for TNT, crystals and wind charges.
- **Bad packets**: the same position sent over and over. **Client spoof**: a second client name in one session, skin layers switched on and off by a program.
- `time-zone:` sets the time zone of dates in menus and logs. Empty means the time zone of the machine.

### Works with more plugins and versions
- Vein miners, tree fellers, builder's wands, area damage items and plugins that change the held slot no longer cause Nuker, Fast Place, Scaffold, Multi Aura, Reach or Bad Packets alerts.
- Speed, step height and reach follow the player's attributes everywhere, also in the review checks.
- 1.8 to 1.16.5 players: ViaBackwards answers the server's pings for them at once. That caused a false Ping Spoof and wrong reach timing. EvadeAC sees this now and uses their normal ping instead.

### Fixed: false alarms
- Wind charges and explosions no longer look like Step or Fly.
- Putting on three equal helmets with shift + double click no longer looks like Auto Armor.
- Hitting a player who has not turned for 4 seconds is no longer judged by the combat AI. Aim on a still target proves nothing.

### Fixed: security and reliability
- Any player could make staff (and Discord) see a punishment that never happened, by typing `/ban` without permission. Only commands the sender may use are reported now.
- One cheater who floods could fill the history and the log. Each player and check gets 20 lines per 10 seconds, the rest is counted.
- A hack client could switch movement prediction off by sending elytra packets all the time.
- A typo in `config.yml` replaced the whole file with the defaults at the next start, and a broken `evadeac.yml` switched the review checks off. The broken file is kept now, the console says which line is wrong, and `/guard reload` refuses a broken file and keeps the running settings.
- Without packetevents no check ran at all, because joins were never noticed. The basic checks work now.
- Review cases, staff history and ban wave files are written next to the old file first, so a crash can't leave half a file.
- Data of players who left is cleared, a lure can't stay on screen after a reload, a cut off recording no longer stops AI training, and logs are always UTF-8.

## EvadeAC 3.0.0

Replaces 2.0.1. The config upgrades itself once (config-rev 13). Every new check ships with `cancel: false`, sits in `freeze.except` and is skipped for Bedrock, so a server on alert-only stays on alert-only. Licence is now stated as GPL-3.0-only.

### New
- **Join scan** (`scan:`): asks the client's own game for 30 names that only exist with a certain mod. Names cheat clients about 2 seconds after joining. `action: alert` (default) or `kick`. `/guard scan [player]`.
- **Exact fights** (1.21.2+): reach, hitbox and trigger bot are judged in the very tick of the hit, from what was on the attacker's own screen. Keep Sprint is judged from the movement maths. **Aim lock** flags aim that stays on the exact middle of the enemy, to a tenth of a degree, while it has to turn to stay there.
- **More movement is replayed**: water, elytra, ladders, levitation, sneaking, falling, and the first move after standing still. In fights 92 to 94% of all moves are judged (2.0 judged 11%).
- **Clock checks** count the client's own ticks, so lag can't hide or cause them: Timer from 5% faster, Slow Timer, Fast Break, Fast Place, Fake Lag in equal packs, Chest Stealer with an even delay.
- **Rule book**: Multi Move, Slot Swap in one tick, Packet Order, Multi Break, Air Place, Hidden Face Click, False Claim, Crash packets, Vehicle, Elytra, Ping Spoof (faked, held back, thrown away or never answered), No Jump Delay, Crystal Aura.
- **No pause between blocks:** the game waits 5 ticks before a held button starts the next block. Starting it at once 8 times in a row now counts as Fast Break (`checks.fastbreak.no-wait`).
- **Items moved while walking:** shift-clicking something in your own inventory with a movement key held (auto armour) counts after two times in 5 minutes. The game lets go of every key when a screen opens.

### Changed
- A new install exempts nobody. Servers that already exempt a player keep that exemption when they upgrade.

### Fixed
- EvadeAC's own invisible watcher and aim-test player could nudge fair players in a fight. They no longer collide with anyone.
- Bad internet (up to a second of freeze) no longer causes Motion, Gravity, Air Place or Reach alerts: pushes by players seen late, an elytra taken off in the air, and blocks the server refused are all allowed for.
- Levitation or slow falling running out no longer counts as an odd up/down move for the moment before the player's game hears about it.
- A player the server kicks for a crash packet now still shows up in the staff alerts.
- Keep Sprint alerted on fair fast clickers with the 1.9+ hit cooldown. Only fully charged hits count now.
- Reach could read a fair hit as up to 3.35 blocks when the server's and the client's ticks drifted apart. The ping now leaves at the very end of the server tick.
- Jumping under a two-block ceiling, riding a boat over uneven water, and shift + double click in a chest no longer count against anyone.

## EvadeAC 2.0.0 (movement prediction, tested with the real game client; replaces 1.9.0)

**EvadeAC-2.0.0.jar** replaces EvadeAC-1.9.0.jar (or any older one). Install ONLY this jar. Test log: tests/evadeac-2.0.0-test-run.txt.

**Install:** stop the server, replace the jar, start. The config upgrades once to config-rev 12 (log line "Config moved to 2.0.0 ..."). Live stays alert-only: the new checks get `cancel: false`, go in `freeze.except` and are skipped for Bedrock.

### Tested with the REAL Minecraft client
Earlier versions were tested with mineflayer bots, which don't move, click or take knockback like the real game. 2.0 adds a test rig that runs the **real 1.21.11 game client** (headless, with a small driver mod that presses the normal keys and moves the mouse in whole mouse steps). Real clients walked an obstacle course, fought each other at 0, 80-100 and 250 ms ping, built, mined, shot bows, and ran 12 cheat modes. The rig is in tests/realclient-2.0.0/.

### Movement prediction (new checks: Motion and Gravity)
- EvadeAC now replays the game's own walking, sprinting, jumping and falling maths for every movement packet (the method Grim is known for; our own code) and compares it with where the player really went.
- **Motion** flags sideways moves no key combination can make: speed, strafe, bunny hop, air control. **Gravity** flags up/down moves that don't follow gravity: fly, glide, high jump, air jump, spider, fast fall.
- 1.21.2+ clients send the keys they hold, so their prediction is exact. On real clients the worst fair error was 0.0025 blocks a tick over ~45,000 moves.
- Anything the maths can't know exactly is skipped, never guessed: water, ladders, webs, slime, honey, soul sand, mixed ice edges, being pushed, unconfirmed knockback, effects changing, teleports, elytra, riptide and vehicles.
- Only 1.21.2+ clients are judged by default. 1.8-1.21.1 clients through ViaVersion/ViaRewind haven't been tested with a real client yet; `checks.motion.all-versions: true` turns them on.
- `/guard motion [player]` shows how much of their movement was judged and the worst error.

### New key rules (1.21.2+ clients)
- **Omni Sprint:** still sprinting 8 ticks after letting go of forward. The game stops a sprint at once.
- **Inventory Move:** movement keys held for 10 ticks with a container open. The game lets go of every key when a screen opens.

### False alarms found with the real client and fixed
- **Fly "still rising after 15 updates":** fired on fair players stepping up slabs and stairs mid-jump. This is the alert a fair player got on live. Gravity now judges rising exactly, so the old rule only runs where prediction doesn't (Bedrock, older clients).
- **No Miss Cooldown is now OFF.** It was marked PROOF, but it was wrong. The real game clears its 10-tick miss cooldown as soon as you let go of the mouse button, so a fair player who clicks can swing again 1-3 ticks after a miss. It fired about 45 times a minute on fair real clients in PvP. It is also no longer a PROOF check.
- **Block Aim:** fired on players breaking blocks right after swimming (the swimming eye height wasn't tried). All eye heights are tried now.
- Velocity, Super Knockback and Keep Sprint stayed quiet on real clients, which confirms they only fired on the old bots.

### Reach: limit tightened
- The reach limit for 1.21 clients is now 3.03 (was 3.05). Fair real clients never went past 2.99 in more than 1,900 hits at up to 250 ms ping.
- Reach 3.15 and 3.3 cheats on a real client are both caught.

### Tests (real 1.21.11 clients unless marked)
| | Result |
|---|---|
| Fair walking, flat + obstacle course (~45,000 moves) | 0 Motion/Gravity alerts, worst error 0.0025 blocks |
| Fair PvP, 2 real clients at 0 / 80-100 / 250 ms (12+ min) | 0 staff alerts after the fixes above (1 knockback flag at 250 ms, below its alert level) |
| Building, mining, bows for 5 min (one at 250 ms) | 0 alerts |
| Speed +3%, +10%, air speed, strafe | caught (Motion) |
| Glide, fly, high jump, air jump, spider, fast fall | caught (Gravity; fly also by the old Fly check) |
| Reach 3.15 / 3.3 | caught |
| Instant-reaction aim (no human delay) | caught by the Combat AI |
| 1.8.9 bots fighting (old rig) | 0 new alerts |

**Honest limits:** aim assist that moves in mouse steps and reacts at human speed still can't be proven by any server-side check. The Combat AI and lure catch the stronger kinds. Movement prediction for 1.8 Lunar players is off until it can be tested with a real 1.8 client.

## EvadeAC 1.9.0 (exact reach from the player's own screen; ideas from CultAC, Shard, Artemis, MX, StoneAC; replaces 1.8.4)

**EvadeAC-1.9.0.jar** replaces EvadeAC-1.8.0.jar. Install ONLY this jar. Test log: tests/evadeac-1.9.0-test-run.txt.

**Install:** stop the server, replace the jar, start. The config upgrades once (config-rev 9, log line "Config moved to 1.9.0 ..."). New checks get `cancel: false` and go in `freeze.except`, so live stays alert-only.

### Sources (no code copied)
CultAC and Shard are GPL-3 Grim forks, Artemis is MIT, and MX-Project is public domain. StoneAC publishes only a README (no code). The ideas were rebuilt in our own code.

### Exact reach and hitbox ("client view")
- EvadeAC now keeps track of where every enemy is **drawn on each player's own screen**. It records every position the server sends and adds a ping after them each tick. It then copies the game's own 3-tick smoothing, the method Grim, CultAC, Shard and Artemis use. Pending packets count as possible too, so lag can't cause a false alarm.
- **Reach** is measured along the player's look line to where it enters the drawn hitbox, just like the game does. The limit is 3.0 + 0.05 blocks (1.8: + 0.09 more for 1/32-block positions). The old limit was about 3.35 to 3.6, with ping guesswork. It needs 3 long hits in 30 s, or 1 hit past 3.6.
- **Hitbox:** a hit where the look never crossed the drawn enemy box (plus 0.1) on any of the 3 looks around the hit counts. It takes 4 in 30 s. The old reach and hitbox alerts step aside when the client view judged the hit, so you don't get a double alert.
- 1.9 to 1.21.1 clients through ViaVersion get +0.3 extra room (their ticks can't be timed exactly). Bedrock players are skipped.
- The player page shows the **last hit's reach** and its limit.

### Aim assist
- **New "aim delay" score (watch only):** people follow a moving enemy about 150-250 ms late. Software follows it in the same tick. EvadeAC scores this per fight from the client view, and the score shows on the player page. **It does not alert.** In bot tests, fair aim and light aim assist overlapped, so alerts stay off (`checks.aimtrack.alerts: false`) until it has been checked on real players.
- Aim assist is still covered by Aim Grid (off the mouse steps), the Combat AI, the lure and ghost, and the new exact hitbox (silent aim).

### StoneAC ideas EvadeAC didn't have
- **Auto Respawn:** the death screen's Respawn button works only after 1 s, so a client respawn sooner than 0.8 s is software. Plugin respawns (KitPvP auto-respawn) and doImmediateRespawn worlds are skipped.
- **Auto Armor:** 3+ armour pieces put on within 150 ms.
- **Auto Fish:** reeling in sooner than ping + 100 ms after a bite, 3 times (not bot-tested).
- Skipped: regen and anti-hunger (the server controls health and hunger now), fast eat (Fast Use has it), sneak spam (harmless), and parkour/auto-switch (false alarms on normal PvP).

### Tests (Paper 1.21.11 rig, live alert-only config, 25-250 ms round trip, 1.21.11 + 1.8.9 bots)
| | Result |
|---|---|
| Fair fighters (8 at 4 pings, then 12 incl. 1.8) | max reach 3.02 blocks, **0 reach/hitbox alerts** |
| Reach 3.1 | not caught (too close to 3.0 to separate from lag) |
| Reach 3.2 / 3.3 / 3.5, 1.21 at 12-125 ms | **caught** (4-39 alerts per fight) |
| Reach 3.3 / 3.4 on 1.8 | **caught** |
| Auto respawn / auto armor bots | **caught**; fair respawn (1.5 s) and fair armour (0.4 s) 0 alerts |
| 5 min full soak (fair fighters, 1.8, builders, respawn, armour) | **0 false alarms from any new check** |

The only other alerts on fair bots were the known bot artifacts: Velocity, No Miss Cooldown, Super Knockback, plus Combat AI on 1.8 bots (mineflayer 1.8 can't aim, so those bots hit without looking).

**Honest limits:** "perfect" isn't possible for either. Reach of 3.1 or less sits inside normal lag and smoothing. Light aim assist that stays on the mouse steps and reacts at human speed can't be told apart from a good player without real data.


## EvadeAC 1.8.4 (John's 3 open choices; replaces 1.8.3 and older)

**EvadeAC-1.8.4.jar**: install ONLY this jar. No config change of its own (from older versions it still upgrades once to config-rev 10, see 1.8.3). Live stays exactly as it is.

- **Drag clicking:** Max CPS only counts after 3 seconds in a row over 24 CPS (`checks.clicks.max-cps-seconds`). Drag/butterfly bursts last about a second, so fair drag clickers never alert; a steady auto clicker still does. Tested: drag bot (1 s bursts at ~32 CPS for 30 s) 0 Clicks alerts, steady 30 CPS bot caught in 3 s.
- **Fresh installs are alert-only** (freeze.enabled false, every cancel false), the same as live. Existing configs keep their values. The startup line and /guard status now say what the server really does ("alert-only (no freezes, no cancels)").
- **Logging out while frozen** stays unpunished: staff are always told (with the quit reason) and it is logged, in line with "EvadeAC never bans by itself". `freeze.logout.command` can still be set by hand.

## EvadeAC 1.8.3 (everything left on the audit list)

(Superseded by 1.8.4.) Config upgrades once to config-rev 10 (also does rev 9 if coming from 1.8.0). Freezes and cancels untouched: live stays alert-only.

- **New check: Hover** (alert only, no freeze, no cancel, skipped for Bedrock): hanging perfectly still in mid-air for 2 s while the client keeps sending. Paper's move events never showed this, so Fly couldn't see it. Skips water, ladders, webs, scaffolding, boats/entities, freezes, pearls/teleports (5 s), joins and world changes (8 s), lag. Tested: hover bot caught, 40 fair bots 0 alerts. (With allow-flight=false, vanilla also kicks after 4 s.)
- **Chest Steal:** shift-dragging across neighbouring slots (Mouse Tweaks style) only counts under 12 ms per slot (`checks.cheststeal.drag-gap-ms`); jumps across the chest still use 35 ms.
- **Auto Pot:** only counts when the whole swap-in .. swap-back took at most 220 ms (`checks.autopot.max-total-ms`), so fast hand potters don't trip it.
- **Fast Use switched off:** the 1.21 server times eating, drinking and bows itself, so the cheat can't work and the check could only misread lag.
- **Grim/Matrix bridge:** their violation level is capped at 50.
- **/evadeac review verdicts are saved** (plugins/EvadeAC/evadeac-cases.yml) and survive restarts.

Compatibility run (Paper 1.21.11): ViaVersion/ViaBackwards 5.13.2, ViaRewind 4.2.1, Geyser 2.12.2 + Floodgate, LuckPerms 5.5.95, LibertyBans 1.2.0, PlaceholderAPI 2.12.3, OldCombatMechanics 2.8.1, CoreProtect CE 25.0, packetevents 2.15.1, EvadeHCF 1.71.0: everything loads, Staff HQ hooks LibertyBans + LuckPerms + PAPI + CoreProtect, placeholders answer. 40 fair bots (27 on 1.21.11, 13 on 1.8.9) fighting for 2 min: 0 EvadeAC alerts; server 16.8 ms per tick with EvadeAC vs 16.5 ms without (about 0.3 ms). Ghost: fair turn-round fighter 0 alerts, kill aura caught.

## EvadeAC 1.8.2 (second audit pass)

(Superseded by 1.8.3.) No config change of its own (from 1.8.0 it still upgrades once to config-rev 9, see 1.8.1). Live stays alert-only.

- **Scoreboard/TAB placeholders** (`%evadeac_staff_online%` etc.) were worked out on TAB's own thread while the main thread changed the same list, which can throw errors, and re-scanned 1,000 actions on every request. Now worked out once a second on the main thread.
- **Matrix bridge** gave the alert to the first online player whose name appeared anywhere in the line (a Matrix line that also names a victim could land on the victim; a player called e.g. "Speed" or "Matrix" got matched by the word). Now the first name in the line wins, and alert words are never taken as names.
- **Menus no longer copy chests:** every inventory click on the server made our 3 menu listeners ask Paper for the inventory owner, which snapshots the whole chest each time. Now `getHolder(false)` (no copy).
- **Fight recorder** dropped one window whenever more than 5,000 were waiting; a hand-edited bad label line broke every benchmark/training run. Both fixed.
- **Freeze logout text:** the warning said "kills you" when kill was off by default in one place, and a non-ban logout command was shown as "banned a ban". Fixed.
- **/evadeac** has tab completion.
- Log clean-up reads the thread-safe config copy.

Tests: John's self-tests 16 + 22 pass; rig re-run: fair turn-round fighter with a ghost 0 alerts, kill aura still caught.

## EvadeAC 1.8.1 (full audit fixes; replaces 1.8.0)

**EvadeAC-1.8.1.jar** replaced EvadeAC-1.8.0.jar (superseded by 1.8.2). Test log: tests/evadeac-1.8.1-test-run.txt.

**Install:** stop the server, replace the jar, start. The config upgrades once (config-rev 9): it only adds one allowed player to `exempt.aitrigger`. Freezes and cancels stay exactly as they are, so live stays alert-only. New keys use their defaults when missing.

### False alarms fixed
- **Ghost watcher could take fair hits.** The client hits the closest entity under the crosshair, so a fighter who spun round toward an enemy behind them could click the invisible ghost first, and 4 such "facing" hits in 2 s alerted. Now the ghost is parked under the ground while their head turns fast or a real player is behind them (`ghost.park`), and a ghost hit with a real player in the same line is never counted (`ghost.facing-clear-degrees`). Kill aura still hits it and is still caught.
- **Aim lure could take fair hits.** The lure is taken away the moment a real player walks into its line (`ghost.lure-clear-degrees`), and hits on a lure never count (lures judge aim pull only).
- **Drag/butterfly clicking:** Consistency and Kurtosis only judge clicks slower than 45 ms apart (`checks.clicks.consistency-min-gap-ms`). Drag clicks are judged by max CPS only.
- **Invalid Sprint:** blindness only counts for 1.9+ clients (1.8 can sprint while blind).
- **Auto Block:** the last few ticks of eating/blocking (plus ping) no longer count.
- **Place While Dig:** only while still looking at the block being dug (it could stay "digging" after an insta-break).
- **Nuker, Fast Break, Fast Place, Chest Steal** now pause during lag spikes like the other timing checks.
- **A player with an allowed auto clicker** is exempt from the AI trigger-bot check too (it was already exempt from clicks and trigger bot).

### Fixes
- **Smart freezes** count only checks that are allowed to freeze when they add up confidence (alert-only checks no longer push a freeze over the line).
- **Logs are cleaned up:** flags logs after `alerts.keep-days` (90), Staff HQ activity logs after `staffhq.keep-days`. Before, both grew forever (activity logs hold all chat and commands).
- **/staffhq** works for everyone the Staff HQ button shows for (`evadehcf.admin` was denied).
- **Staff HQ pages** only react to the staff member who opened them, and close if they lose staff.
- **/guard spectate** adds a note to the target's Staff HQ timeline (staff can see inside chests and bases there).
- Combat AI forgets players who left (memory), and the bypass permission is cached instead of looked up on every move packet.
- Fresh installs start at the newest config version (they used to print 8 "Config moved" lines).

### Tests
John's self-tests: 16 settings + 22 review/timing assertions pass. Paper 1.21.11 rig: fair spin and turn-round fighters with a ghost on them 0 alerts; kill aura bot hitting the ghost still caught (Ghost HIGH, Aim, HitBox). Live-style rev 8 config upgraded once to rev 9; old logs deleted, today's kept.

## EvadeAC 1.8.0 (ideas from Grim, aGrim, Hawk, Arc, Arctic and TruthfulAC; replaces 1.7.0)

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
