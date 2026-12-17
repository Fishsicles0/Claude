# Staff, anti-cheat and server tools (Evade Network, Dec 15 2026)

## NEW: EvadeAC 1.6.1 (John's 1.6.0 + 2 fixes; replaces 1.4.5)

**EvadeAC-1.6.1.jar** replaces 1.4.5. It's John's 1.6.0: 12 new checks, smart freezes, decaying buffers, lag pauses, no setbacks, and no logout punishment by default. Review and test log: tests/evadeac-1.6.1-review-and-run.txt.
- **Fix 1 (needed for live):** under "smart" freezes, several checks agreeing froze players even with freezes off (seconds 0 or except all). On the live alert-only config that meant 1 s freezes. Now it never freezes when freezes are off.
- **Fix 2:** No Slow skips for a moment after knockback, so eating a gapple while being comboed doesn't flag.
- A copy of the live alert-only config upgraded cleanly: proof alerts still show, there are 0 freezes, and no hits are blocked.
- Reach is more lenient than 1.4.5. It allows for ping and the player's own last move, so 3.35 blocks passes, while 3.6 and up is flagged and dropped when cancels are on.

## EvadeAC 1.4.5 (replaces 1.4.3/1.4.4): fewer false alarms in HCF fights, proof vs suspicion

**EvadeAC-1.4.5.jar** replaces 1.4.3 and 1.4.4. Config is unchanged; live stays alert-only. Test log: tests/evadeac-1.4.5-hcf-soak-run.txt.
- **Every staff alert is now tagged.** [PROOF] marks something the game can never send: kill aura packet order, Super KB, no miss cooldown, reach, wall hits, nuker, no close, bait ore, place while dig. [CHECK] marks a pattern a fair player can rarely show, so watch before acting. Discord alerts carry the same tag.
- **Aim Assist lure:** now uses where the player sees their opponents, a ping late. Before, a fair player chasing a Speed II opponent past the lure could count as "pulled".
- **Ghost:** every spot the ghost stood on in the last ping + 250 ms counts as on screen. Before, a fair fighter turning fast could click the ghost where it had been a moment earlier. Kill aura bots are still caught.
- **HCF soak:** 8 fair bots with Speed II, Jump Boost, pearls, gapples, sword blocking and rods, at 30-150 ms on 1.21 and 1.8, about 3,900 hits. **Zero alerts.**

## EvadeAC 1.4.4 (same as 1.4.3 with a safer default)

New checks now ship with `cancel: false`, so an upgrade never turns hit blocking on by itself. In 1.4.3, Super KB shipped with cancel true; the live server already set it to false by hand. Installing 1.4.4 is optional; live behaves the same.

## EvadeAC 1.4.3 (replaces 1.4.2): Super Knockback, Bedrock-safe, every-cheat review

**EvadeAC-1.4.3.jar** replaces EvadeAC-1.4.2.jar. The config is upgraded once on boot (config-rev 4), and the live alert-only settings stay as they are. The full review of every Java and Bedrock cheat is in the Claude Doc "EvadeAC: every known cheat vs Evade Network".
- **Super Knockback (new):** a sprint packet sent before the hit in the same client tick, which the game never does (it sends sprint changes after the hit). The hit is dropped when cancels are on. Native 1.21.11 clients only. Bot test: all 39 Super KB hits blocked; a fair bot with the same hits got no Super KB alert.
- **Bedrock (Geyser):** `bedrock.skip` now covers every check built on aim, tick timing or inventory timing. Reach, multi aura, wall hits, nuker, fast place and bait ores still run for Bedrock players.
- **Criticals** skips 1.8 clients (a soak-test false alarm through ViaRewind), and it never freezes players on other versions.
- **Soak test:** 8 fair bots fought for 5 minutes at 30-150 ms ping on 1.21 and 1.8. There were no false alarms, only known bot quirks (Keep Sprint: the bot never slows down after a sprint hit; 1.8 Aim: the 1.8 bot can't turn its head).

## EvadeAC 1.4.2 (replaces 1.4.1): Client Brand Spoof fix + legit PvP soak

**EvadeAC-1.4.2.jar** replaces EvadeAC-1.4.1.jar. Live config stays as it is.
- **Live 03:30-11:58 UTC (alert-only):** 8 alerts, all Client Brand Spoof on failable and Jxmp1, saying "vanilla but registered vv:server_details". That channel comes from the server's own ViaVersion, not from their clients, so it was a false alarm. ViaVersion, ViaRewind, ViaBackwards, proxy and Geyser channels are now ignored (`checks.clientspoof.ignore-channels`). There were no combat alerts live (the server was quiet).
- **Soak test** (tests/evadeac-1.4.2-soak-run.txt): 8 legit bots fought like people for 5 minutes at 30-150 ms ping on 1.21 and 1.8, about 4,000 hits. **No alerts** from aim, hitbox, ghost, reach, kill aura, velocity, W-tap or any other check. The only exception was Keep Sprint, and only because the bot never does the game's slow-down after a sprint hit.

## EvadeAC 1.4.1 (replaces 1.4.0): live false alarms fixed

**EvadeAC-1.4.1.jar** replaces EvadeAC-1.4.0.jar. Bot test: tests/evadeac-1.4.1-bot-run.txt.

Live on Dec 16, 02:45-02:57 UTC, 1.4.0 flagged two players who weren't cheating 22 times: vKahls on a 1.8 client and MrCleann69 on 26.1. It froze them 6 times.

| False alarm | Why | 1.4.1 |
|---|---|---|
| Aim 11, HitBox 5 | The game aims a hit with the rotation it sends just *after* the click. At the moment of the hit the server still has last tick's aim, so a fast flick in a fight looks 35-54° off | Judged 2 ticks later, using the aim at the hit and the next two. A flick bot that copies this got 5 false alerts on 1.4.0 and 0 on 1.4.1. These checks no longer drop hits (they land before the verdict), and they alert without freezing |
| Ghost 3 | Same cause: a fighter spinning round swept over the ghost, which was only 0.7-1.0 blocks away | Counts only if the ghost was off screen before, at and after the hit, and at least 1.5 blocks away. Alerts without freezing |
| Keep Sprint 2 | 1.8 movement through ViaRewind isn't 1.21 movement | Only checked on 1.21.11 clients |
| Velocity 1 | Same cause, 1.8 knockback | Not checked on 1.8 clients. Movement checks never freeze anyone on another version |

Still blocked on the spot, with no false alarms live: reach past 3.3, kill aura packet order, hits through walls. On first boot, 1.4.1 moves the config once: aim and hitbox `cancel: false`, and freeze.except gets aim, hitbox, ghost, keepsprint, kbverify and velocity.

**Live config after the install:** put freezes back the way John wants (freeze.seconds 5, checks [all], logout kill and the 1-day ban), but keep the six in freeze.except. Set `cancel: true` again only on reach, killaura and wallhit. Take a check off freeze.except only after it has shown zero false alarms live.

## EvadeAC 1.4.0 (replaces 1.3.0): stops the hit before it lands

**EvadeAC-1.4.0.jar** goes in place of EvadeAC-1.3.0.jar (or 1.0.0 on the live server). Config is kept; on first start it moves the old lenient values to the new ones once (reach margin 0.35 to 0.2, hit blocking on). Source: evadeac-1.4.0-source.zip. Bot test: tests/evadeac-1.4.0-bot-run.txt.

### What the Dec 16 live logs showed (vKahls vs notpacker, KitPvP, 01:30-02:08 UTC)
- Live runs **1.0.0**, which only alerts. It did see vKahls: Aim (hit without looking) up to vl 12, 11-43 degrees off, plus reach 3.69. Nothing froze him because 1.0.0 has no freeze. 1.1.0 and later would have frozen him at the first alert (02:06:10).
- **Matrix did act**: it kicked vKahls once (02:04:43, KillAura NPC force field) and notpacker three times (clicks twice, reach once). So its punishments are set up; they're kicks, not bans.
- **notpacker also cheated**: EvadeAC reach up to 4.64 blocks, Matrix reach 3.4, 21 CPS, click stdDev 0.7.
- vKahls switched to a **1.8 client** after his first kick. The 1.3.0 kill aura and miss-cooldown checks only covered 1.21 clients, which is why 1.4.0 adds 1.8 coverage.
- vKahls was op until Jxmp deopped him at 01:44:57 UTC. Ops were never frozen because `evadeac.freeze.exempt` wasn't declared (it defaulted to op). Now fixed.
- latest.log holds player IPs: it stays out of git and out of this folder.

### Blocked on the spot (before any alert or freeze)
| What | 1.4.0 |
|---|---|
| Reach | Hits past 3.3 blocks are dropped on the first hit. Flags start at 3.2, which was 3.35. Lag-compensated like before |
| Hit without looking (kill aura, vKahls' cheat) | Dropped at once if 35 degrees or more off, or from the 2nd miss in 20 s |
| Kill aura packet order | 1.21.2+: the attack comes after that tick's movement packet, which the game can never do, so it's dropped every time. **1.8 clients (new)**: found by packet timing; once proven, further hits are dropped |
| Grown hitbox (Vape / Drip / Doomsday "HitBoxes") (new) | The look ray misses the real hitbox from both the old and the new aim, but lands on a grown one. 3rd and later in 20 s dropped |
| Hits through walls | Dropped (was alert only) |
| Fly / Speed | Setback to last ground, **only when Matrix isn't installed** (Matrix already sets movement back, and two setbacks fight). `setback: true` forces it |

### New alerts
| Check | What |
|---|---|
| Jump Reset (Poseidon JumpReset, velocity modules) | Jumps on the exact tick of 90% of 20 ground hits. Alert only |
| W-Tap (Poseidon / Vape W-Tap) | Same release timing on 80% of 20 sprint hits. W-tapping by hand is fair, so it's alert only and never blocks |
| Auto Pot | Swap, look down, throw, look back up and swap back, each inside one tick, twice in 20 s. Freezes like other checks. Fast hand potters need a few ticks per step |

Doomsday, Drip and Vape: there's little public detail on them, and nothing was downloaded or run. They're 1.8-era ghost clients built around reach, velocity, aim assist, clickers, hitboxes, W-tap and auto pot, and everything on that list now has a check. There's no reliable way to spot the client itself from the server; the checks catch what it does.

### Matrix checks.yml (suggestions only; punishments are John's call)
- Matrix's kicks fired correctly on Dec 16. If you'd rather Matrix never kick (EvadeAC freezes instead), change its `matrix kick ...` commands to `matrix notify ...`.
- Matrix and EvadeAC both block bad hits now. Leave Matrix's KillAura NPC and HitBox on: they caught both players.

## NEW: EvadeAC 1.3.0 (replaces 1.2.0): VER 132 (Poseidon client)

**EvadeAC-1.3.0.jar** goes in place of EvadeAC-1.2.0.jar (config kept, new keys added). Source: evadeac-1.3.0-source.zip. Bot test: tests/evadeac-1.3.0-ver132-bot-run.txt.

VER 132.zip is the full source of **Poseidon Client 0.6.0**, a Fabric 1.21.11 hack client (only read, never built or run). Its cheats are made to look human: log-normal reaction times, random CPS, mouse-step rounded aim. It sends no odd packets (nothing cancels or fakes movement).

| Poseidon module | EvadeAC |
|---|---|
| **Left Clicker** (clicks while held, 8-15 CPS, and it **clears the game's 10-tick miss cooldown** so it can click the air) | **No Miss Cooldown (new)**: after a swing at the air a 1.21 client can't swing, hit or break for 10 of its own ticks. Clicking again sooner = flag. Counted in the client's own ticks, so lag can't fake it. 1.21.2-1.21.11 clients only (older/newer versions through ViaVersion are skipped). Also catches EvadeKit's MissDelay and most air auto clickers. Clicks on a player have no cooldown, so fast clicking on someone is fine |
| **Aim Assist** (sticky, eased, mouse-step rounded, ignores armor stands but NOT invisible players, 90° view, 4.5 blocks) | Aim Assist lure, now also a **routine lure test for every fighter every 40 s**, sent when no real player is close in front of them. A sticky aim assist that has lost its target grabs the lure (setting: aimassist.random-lure-seconds) |
| Hit Select (fake "miss" swings while on a target) | No Miss Cooldown, when it clicks again within 10 ticks |
| Auto Totem (180 ms human-like delay) | Auto Totem catches swaps under 150 ms only. Poseidon's default is slower on purpose, so it can slip through. Lowering this risks freezing fast real players, so it was left as is |
| Inventory Move, Fast Place, Right Clicker | Inventory Move (containers), Fast Place (existing) |
| Jump Reset, W-Tap, Crits, Shield Stun, Auto Tool | Timing aids for things players can do by hand; from reading the code, their Jump Reset probably rarely fires (it checks for the ground after knockback has already lifted you). Velocity checks still cover reduced knockback |
| ESP, Tracers, Nametags, Storage/Chest ESP, Freecam, Trajectories, Logout Spots | Only change their screen; no server can see them. Ore ESP is caught by the bait ores |

## NEW: EvadeAC 1.2.0 (replaces 1.1.1): EvadeKit pack

**EvadeAC-1.2.0.jar** goes in place of EvadeAC-1.1.1.jar (same folder; config.yml keeps your values and gets the new check sections). Source: evadeac-1.2.0-source.zip. Bot test: tests/evadeac-1.2.0-evadekit-bot-run.txt.

### What EvadeKit is (checked Dec 15 from EvadeKit-Release-65.jar, looked at only, never run)
- A hack client for 1.21.11 and 26.3. The jar is only an installer and loader: the cheats themselves are downloaded from the seller's server (ek-gateway…workers.dev) and kept in memory. It runs on Fabric or injects itself into a running **Lunar Client** game (late-injector.dll, Java agent).
- It hides from the usual server-side mod detection: fake "vanilla" brand, spoofed client options, and blocks the sign / anvil / translation-key / resource-pack tricks. It also refuses to load next to three named mods (ServerShield, HotbarOverlay, FactionsMod2024). **So there is no reliable way to detect the client itself from the server. We catch what its cheats do.**
- Cheats it patches in (from its mixin list): Reach, attack range, hitbox, Timer, fake lag, KeepSprint, sprint in any direction, high jump, web and slime bounce, place while breaking, X-ray, ESP/chams/true sight, aim lock (RotationLock), screen that won't close, chest/inventory helpers, a chat "reaction bot", and streamer-style name scrubbing.

### Coverage
| EvadeKit cheat | EvadeAC check |
|---|---|
| Reach / attack range | Reach (existing) + John's Reach |
| Timer | Timer (existing) |
| Aim lock | Aim, Aim Assist lure, Ghost (existing) |
| X-ray | X-Ray bait ores (existing). ESP/chams/true sight only change their screen, so the server can't see those |
| Inventory/chest helpers | Inventory Move, Chest Stealer, Auto Totem (existing) |
| **KeepSprint** | **Keep Sprint (new)**: a sprint hit always slows the attacker to about 60-75% for one tick. Keeping 92%+ on 5 of 6 sprint hits = flag |
| **Sprint in any direction** | **Omni Sprint (new)**: sprinting while moving 110°+ away from where they look for half a second |
| **Web bounce** | **No Web Slowdown (new)**: faster than 2.8 blocks/s on average through cobwebs (the game allows about 1) |
| **Screen that won't close** | **No Screen Close (new)**: clicking in or closing a container the server already closed (every GUI that closes on click is a test) |
| **Place while breaking** | **Place While Breaking (new)**: right-click / place while still holding a block break (the game ignores right-click then) |
| **Fake lag** | **Fake Lag / Blink (new, alert only)**: in fights, movement stops 250+ ms and then 5+ moves arrive at once, 4 times in 30 s. Real lag spikes can look the same, so it never freezes |
| **Fake brand** | **Client Brand Spoof (new, alert only)**: says "vanilla" but registered mod channels. The player page in /guard now shows each player's client brand and channel count |
| High jump, slime bounce | Fly / Speed (existing) |
| Reaction bot | Nothing to catch: the server has no chat reaction games |

Every new check follows John's rule: on an alert the player is frozen 5 s and staff are told at once (fake lag and brand spoof only alert). Nothing bans. All 7 are in /guard → Checks with their settings.

## NEW: EvadeAC 1.1.1 (replaces 1.1.0): better /evadeac menu

**EvadeAC-1.1.1.jar** goes in place of EvadeAC-1.1.0.jar (same folder, configs untouched). Source: evadeac-1.1.1-source.zip. Bot test: tests/evadeac-1.1.1-menu-bot-run.txt (staff bot opened 56 pages and pressed every button, no errors). Everything in 1.1.0 below is unchanged.

John's /evadeac review menu was redesigned in the same red/black look as the /guard control center. Every old feature is still there and settings still go Adjust, then Confirm, then save.
- **Dashboard**: open / reviewed / false-alarm counts, the 7 players with the most open cases as real heads (click = their cases), review queue, all cases, player inspector, your alerts on/off, John's checks, profiles, worlds, stats, and a big Control Center button.
- **Review queue**: each case shows what was measured, the time in Eastern time, world and ping. Open cases glow. **Shift-left = reviewed, shift-right = false alarm** right from the list. Filter cycles Open, Reviewed, False alarms, All.
- **Case page**: the evidence, Reviewed / False alarm / Reopen, plus one-click Teleport, Ghost (2 min), Aim-assist lure, Freeze, Unfreeze, Live debug and "Their control-center page".
- **Player inspector**: online players sorted by open cases, with heads and ping. A player's page counts their cases per check, has "Mark all reviewed" (shift-click to confirm) and the same one-click tools.
- **John's checks / Profiles / Worlds**: icons per check, every profile's limits shown at a glance, the default marked, worlds show their profile and player count. Confirm shows Before/After plainly (ON/OFF, numbers).
- New: `/guard menu <player>` opens that player's control-center page directly.

## NEW: EvadeAC 1.1.0 (replaces 1.0.0)

**EvadeAC-1.1.0.jar** goes in place of EvadeAC-1.0.0.jar (same plugin name, same folder, old config kept and new keys added). Source: evadeac-1.1.0-source.zip. Bot test log: tests/evadeac-1.1.0-bot-run.txt.

### John's rule: it never bans by itself
When any EvadeAC check alerts, the player is **frozen for 5 s**: they can't move (looking around is fine), can't be hurt, can't hit, shoot, place, break, eat, pearl or use commands (except msg, r, helpop, report). Staff get a FREEZE line at once with [Unfreeze] and a click to teleport.
- **Logging out while frozen** = they die where they stand (items drop) and the console runs `ban {player} 1d EvadeAC: logged out while frozen (<check>)` (LibertyBans). Staff see "False alarm? /unban <name>".
- Every freeze and its outcome goes to plugins/EvadeAC/freezes.log, `/guard freezes` and the Freezes page in the menu.
- Same player isn't frozen again for 60 s (they still alert). Matrix alerts don't freeze unless you switch that on. Each check can be set to alert-only in the menu.
- Server stop/restart doesn't count as a logout. Staff /tp on a frozen player still works.

### New checks
| Check | What it catches | Bot test |
|---|---|---|
| Ghost (kill aura) | An invisible fake player that only the fighter's own game knows about follows them, 2.2 blocks behind their back. Hands can't hit what's behind them; kill aura does. | Aura bots caught in 3 s; spinning spam-clicker clean |
| Aim Assist (lure) | Aim stats only make someone a suspect: no mouse grid (GCD of pitch steps under the 0% sensitivity step), turning at one flat speed, pitch locked still over 90°+ turns, hits glued to the hitbox edge. Then an invisible, still lure appears 35° to their side for 2.5 s. Aim pulled onto it (and not onto a real player) twice = alert. | Aim-assist bot caught; normal aimer given 10 lures: 0 ticks locked on, clean |
| Trigger Bot | Hits landing on the exact tick the target slides under the crosshair (60%+ of 10 hits) with almost no missed swings | Caught; aim + spam-click bot clean |
| Clicks (new parts) | Random-number clickers (gap spread flat: kurtosis -1.45 to -0.95 over 120 clicks, no skew; people are above 0) and double-click macros (instant pairs) | Both caught; human-like clicker clean (kurtosis +0.1 to +6) |
| Velocity (ping-timed) | A ping goes out right after each knockback packet. The client's first move after answering it is compared with the knockback: under 40% sideways, a steady share across light and heavy hits, or less upward push than sent. Walls, ceilings, jump resets, water, ladders, webs skipped. | 0% and steady-60% bots caught; full-knockback bot clean (36 hits) |
| Scaffold (new part) | Looking 70°+ down only for the moment a bridge block is placed, 40° or less before and after (silent rotation) | Caught; normal bridger at 80° clean |
| Inventory Move | Walking with a chest/container open (the server can't see someone's own inventory being open, so only containers) | Caught in under 1 s; standing with a chest open clean |
| Auto Totem / Armour | New totem in the off hand, or armour on, within 150 ms of a pop/break (twice) | 44 ms caught; 455 ms clean |
| X-Ray (bait ores) | While someone mines underground, fake diamond / deepslate diamond / ancient debris appears only in their game, sealed two blocks deep in stone, beside or behind them (never ahead). Tunnelling straight to 2 of them in 30 min = alert. The server keeps the real stone. | X-ray bot caught; normal tunneller passed 3 fakes, clean |

### The new menu: /guard (also /ac)
One control center, red/black Evade look, updates live every second:
- **Home**: TPS, checks on, flags and freezes today, ghosts/lures/bait out; the 7 most flagged players online as heads; buttons for everything below. Links to John's /evadeac review queue (and his dashboard links back).
- **Player page**: their flags as bars, last flags per check, and one-click Teleport, Send ghost (2 min), Aim-assist lure, Freeze / Unfreeze, Live debug, Exempt 10 min, Queue for ban wave (+ Lookup / Replay when EvadeHCF is on).
- **Checks**: tabs Combat / Movement / World / Watchers. Left-click a check to turn it on/off; right-click for ALL its settings (every number with left +, right -, shift x5; switches; freeze on/off for that check; who is exempt).
- **Settings**: freeze on/off, length, cooldown, kill on logout, ban length (off/1h/12h/1d/3d/7d), freeze on Matrix alerts; ghost on/off, who gets one, max, distance, burst hits, lure angle; alert sound/buttons/cooldown, Matrix bridge, lag limits, debug-to-console, reload.
- **Recent flags**, **Freezes** (click a logout-ban to /unban a false alarm) and **Ban wave** (shift-click twice to run).
- Staff can look at everything; only admins (evadeac.admin / evadeguard.admin / evadehcf.admin) can change settings. Every change saves to config.yml straight away (comments kept) and is logged in the console.

### New commands
`/guard` (menu), `/guard freeze|unfreeze <player>`, `/guard freezes`, `/guard lure <player>`, `/guard ghost <player> [seconds|off]`.

### Cost
40 bots fighting with every check, ghost and freeze on: 12-28 ms per tick, TPS 20 (limit is 50 ms). A ghost is one packet per tick to one player; no server entity.

### Install
Stop, swap EvadeAC-1.0.0.jar for EvadeAC-1.1.0.jar, start. Nothing else. Roll back by swapping back (the new config keys are ignored by 1.0.0).
Known limits: bots ignore knockback so they all flag Velocity in tests; real players don't. jxmp stays exempt from Clicks and Trigger Bot (his own auto clicker). The kurtosis click check needs 120 clicks, so short fights don't trigger it.

---

Two pieces. Both were tested on a local Paper 1.21.11 rig with mineflayer bots. Nothing here touched the live server.

1. **EvadeAC-1.0.0.jar**: one anti-cheat plugin that merges John's EvadeAC 0.1.2 with our EvadeGuard. It only alerts. It never sets players back, cancels hits or kicks, so it runs next to Matrix (Matrix stays on and stays in charge).
2. **staff-tools-on-1.57.0.diff**: the EvadeHCF staff tools (staff mode, punish menu, sidebar, chat-guard extras, More settings, tab placeholders, report claims, /launchcheck), rebased on evadehcf-src-1.57.0.zip.

## 1. EvadeAC 1.0.0 (merged anti-cheat)

### Install
1. Stop the server. If John's **EvadeAC-0.1.2.jar** is in plugins/, take it out. Don't run both: they share the name and the /evadeac command.
2. Put **EvadeAC-1.0.0.jar** in plugins/. It needs packetevents (already live) for the click and timer checks. DiscordSRV and EvadeHCF are optional.
3. Start the server. If 0.1.2 was used before, its plugins/EvadeAC/config.yml is moved to **evadeac.yml** with John's settings kept. The live world names (world, world_nether, world_the_end, kitpvp, lobby) are added to it. A fresh EvadeGuard config.yml is then written.
4. Permissions: staff need **evadeac.staff**, which now also grants evadeguard.staff. Reviewers need **evadeac.review**. Admins need **evadeac.admin**. Ops have all of them. For MrCleann69 and the Staff group: `lp group staff permission set evadeac.review true`.
5. Optional: to put Matrix flags into the same stream, set Matrix's punishment/alert command to `guard external %player% Matrix-%type% %vl%`. Without that, the console bridge still reads Matrix's console lines.
6. Optional: set `discord.channel` in config.yml to a DiscordSRV channel name (for example "staff"). Alerts are then posted there, rate limited.

Roll back by removing the jar and restarting.

### What's inside
- **EvadeGuard's 16 checks** (config.yml): Reach, Aim (hit without looking), Multi Aura, Hit Through Wall, Criticals, Clicks (CPS cap 24 and a robotic-consistency check), Speed, Fly, No Fall, Velocity (anti-knockback), Timer, Fast Break, Nuker, Fast Place, Scaffold and Chest Stealer.
- **Plus EvadeGuard's tools**: violation levels with decay, lag gating (TPS 17.5 and ping 400), Bedrock skips, flag logs in flags/YYYY-MM-DD.log, the Matrix console bridge, Discord posts and ban waves (`/guard wave add|list|run confirm`).
  - The commands are /guard (aliases ac, eg): `alerts`, `info`, `top`, `status`, `debug`, `exempt`, `external`, `wave` and `reload`.
  - The jxmp auto clicker exemption is kept (exempt.clicks).
- **John's EvadeAC engine** (evadeac.yml): Tracking (aim-lock correlation), Reach, Horizontal and Placement. It also brings his dashboard, profile and world editor (`/evadeac`), player inspect (`/evadeac players|inspect`) and the **review queue** (`/evadeac review`, where staff mark reviewed or false positive).
- **How they work together**: every EvadeAC flag goes into the one GUARD alert stream, with [TP] [Replay] [Lookup] buttons, Discord and the flag log. Every EvadeGuard and Matrix alert also goes into John's review queue, so `/evadeac review` covers all checks.

### What I changed in John's code (each one marked "1.0.0:" in the source)
- **The Horizontal check was off for anyone with any potion effect.** In HCF every Bard, Archer, Rogue and Miner always has effects, so the check never ran there. Now Speed raises the limit by 20% per level, and only levitation, dolphin's grace, water, ice, slime, soul sand and honey skip it. Tested: a 15 b/s speed cheat with effects is now caught; 0.1.2 missed it.
- **Its world names didn't exist on the server** (hcf/kitpvp/practice). Every world fell back to the strict "practice" profile. The real world names are now mapped.
- Bedrock (Geyser) players and evadeguard.bypass are skipped, as in EvadeGuard.
- It now runs inside the merged plugin. Its own settings are in evadeac.yml.
- John's 61 self-tests (Checks, SettingsTest, ReviewTest) all pass on the merged code.

### Fixes to EvadeGuard from the stress test
- **Timer**: a player being pushed back by the server (walls, claims, lag-backs) answers each teleport with an extra position packet. That looked like a timer cheat, and 5 of 40 bots false-flagged. Teleport answers are now not counted. The limit is 400 ms and alerts start at VL 6. A real 40 packets/s timer is still caught.
- **Multi Aura**: the window went from 0.5 s to 0.3 s, because crowded FFA piles switch targets fast.

### Safety review of John's 0.1.2 (read in full)
- It is safe. It makes no network calls, runs no commands and writes no files except its own config (atomic replace). It has no setbacks, kicks or bans. Its menus cancel clicks only in their own inventories.
- It was built from the source, not from the shipped jar.
- **Weak spot: the Tracking check.** It compares yaw and target bearing tick by tick within 0.18°. On bots, packet timing jitter made it fire 0 times, including against a perfect aim-lock bot. It also gave 0 false alarms. It stays on as a low-noise extra, but don't expect it to catch much until it works on packets instead of ticks.
- It clears all its samples whenever one tick takes more than 120 ms (by design), so its coverage drops on laggy moments.

### Test results (local rig; tests/anticheat-bot-run.txt)
- **Legit play gave 0 false alarms from either engine**: combat at 2.6 blocks, taking 1.8 knockback, sprint-jumping, digging, placing, uneven 10 CPS clicking and a human-like strafing fight.
- **Cheats alerted**: Reach (both engines), Aim, Multi Aura, Hit Through Wall, Criticals, Clicks (33 CPS and robotic 12.5 CPS), Speed (both engines), Fly, No Fall, Timer, Velocity, Nuker, Scaffold, Chest Stealer, Matrix lines and `/guard external`.
- **Fast Break**: vanilla already refuses too-fast breaks, so this check is a backup only.
- **Stress test** (40 bots: KitPvP fights, HCF mining and walking, hub chat): TPS stayed at 20.0 throughout.
  - Ticks took 15-21 ms with or without EvadeGuard (no measurable cost). With the merged plugin and the 1.57.0 tools, they took 20-24 ms.
  - The bots ran on the same 4-core machine, so these numbers are rough.
  - Velocity flags in that run are real: mineflayer ignores knockback.
- **Not tested here**: Matrix itself (licence), real players, real ping. Watch `/guard top` and `/evadeac review` for the first days, and mark false positives so thresholds can be tuned.

## 2. Staff tools for EvadeHCF (on 1.57.0)

Apply from the 1.57.0 source root with `patch -p1 < staff-tools-on-1.57.0.diff`. It applied cleanly to a fresh copy and compiles. **EvadeHCF-1.57.0+staff-TEST-BUILD.jar** is the test build from the rig. Build your own from the patch for live.

### New files
StaffPlus, StaffMode, Punish, Sidebar, PlayerSettings, ChatGuardPlus, EvadePapi and LaunchCheck.

### Small edits to existing files
- EvadeHCF.java: start/stop StaffPlus, plus 1 field.
- StaffTools.java: setVanish is package-private, and /lookup gets [Punish] [Punish history] [Anti-cheat flags] buttons.
- Community.java: a /report also goes to the claim system.
- ChatGuard.java: held messages are passed to the strikes; "evadeclient" added to allowed-domains. **Bug fix: the filter blocked our own evadeclient.com address.**
- KpPlus.java: a "More settings" button in /settings.
- plugin.yml: staff, punish, chatguard and launchcheck commands.
- config.yml is not touched. Every `staff-plus.*` key has a code default, and every part can be switched off with `staff-plus.<part>.enabled: false`.

### Where the server already had a version, I tested both and kept the better one
- **Chat filter**: 1.57.0's ChatGuard (spam, repeats, adverts, caps, slurs) stays the filter. ChatGuardPlus adds only what it lacked:
  - 3 held messages in 10 minutes give an automatic 10-minute LibertyBans mute;
  - staff chat shows every held message;
  - a threat-word list (kill yourself...) editable with `/chatguard add|remove`, with whole-word matching so "keys" never hits "kys";
  - `/chatguard test <msg>` and `/chatguard strikes <player> [clear]`.
- **/settings**: 1.57.0's KitPvP/Practice settings menu stays /settings. Its new "More settings" button opens ours: sidebar on/off, coordinates, death messages (everyone, my team, off), streamer mode (coordinates hidden, deaths announced 30 s late) and friend requests. Ours has a button back to the KitPvP settings.

### Features
- **/staff**: staff mode.
  - Vanished, flying and invulnerable, with inventory, location, gamemode, effects and XP saved to disk. Everything is restored on leave, quit, crash or restart.
  - Hotbar: random player (fighters first), inspect (a read-only GUI with action buttons), freeze, anti-cheat flags, lookup, replays, vanish and leave.
  - It can't be entered while combat tagged.
- **/punish <player> [note]**: a punishment ladder GUI.
  - Ladders: cheating, combat-log abuse, toxicity, spam/advertising, bug abuse, ban evasion, bad name/skin/build and ignoring staff.
  - The step goes up with repeat offences over 90 days. It takes two clicks to confirm.
  - It runs LibertyBans commands as the staff member, so LibertyBans' own history and appeal flow still work.
  - Also `/punish history` and `/punish undo`. The ladders can be changed under `staff-plus.punish.ladder`.
- **Sidebar** (none existed in the code): one per realm.
  - HCF: SOTW/EOTW, combat, pearl, PvP timer, class, KOTH, Conquest, Citadel and Stairway/DTC lines, team, DTR (red when raidable), focus, zone and coordinates.
  - KitPvP: kills, deaths, streak, K/D, coins, level and the next event.
  - Hub: rank, playtime, next rank and online per realm.
  - It updates only the lines that change. TAB's scoreboard must stay off (it is).
- **Tab list** (TAB owns it): PlaceholderAPI expansion `evade`.
  - Placeholders: %evade_tps%, %evade_mspt%, %evade_online_hcf|kitpvp|hub%, %evade_ping% and %evade_realm%.
  - Relational: %rel_evade_color% (teammate green, focus pink, enemy red, no team yellow, staff mode aqua) and %rel_evade_tag%.
  - Tested: teammates show green "[Team]", enemies show red.
- **Reports**: every /report gets a number and [Claim] [TP] [Lookup] buttons, and is posted to the DiscordSRV "staff" channel (`staff-plus.reports.discord-channel`). `/staff claim <id>` claims it, and claiming again closes it. `/staff reports` lists them.
- **/launchcheck**: a green/yellow/red pre-launch list.
  - Plugins: Matrix, EvadeAC, LibertyBans, CoreProtect and the chat guard.
  - Combat: OCM 1.8 potions and sword blocking.
  - Backups and worlds: DriveBackupV2 and the age of the newest backup; per-world border, entities and chunks.
  - Performance: TPS/MSPT, view distance, save failures and spark.
  - Other: TAB scoreboard off and sidebar on, DiscordSRV and its staff channel, NuVotifier, SOTW, whitelist and online mode.

### TAB config (edit plugins/TAB on live, then /tab reload)
```yaml
# config.yml -> header-footer.designs.default
      header:
        - "&c&lEVADE &f&lNETWORK"
        - "&7play.evadenetwork.com"
        - ""
      footer:
        - ""
        - "&c&lHCF &f%evade_online_hcf%  &8|  &b&lKitPvP &f%evade_online_kitpvp%  &8|  &7Hub &f%evade_online_hub%"
        - "&7TPS %evade_tps%  &8|  &7Your ping %evade_ping% ms"
        - "&8play.evadenetwork.com  &8|  &7/discord"
# groups.yml -> _DEFAULT_ (keep the rank prefix in front if live uses it)
  tabprefix: "%luckperms-prefix%%rel_evade_tag%%rel_evade_color%"
```
The test used `tabprefix: "%rel_evade_tag%%rel_evade_color%"`. Adding %luckperms-prefix% in front is the same idea with the rank kept.

### Staff tools test results (tests/staff-tools-bot-run.txt, on 1.57.0 + EvadeAC 1.0.0)
- **Staff mode**: items saved, staff hotbar, vanished from tab and all items back on leave.
- **Chat guard**: slur/threat, advert and repeat were held. All 3 reached staff chat, and the 3rd strike ran `mute Bravo 10m ...`. Caps were lowered. evadeclient.com was blocked before the fix.
- **Reports and lookup**: report → claim → close; /lookup buttons present.
- **Punish**: the menu showed 8 ladders. Two clicks ran `/mute Bravo 1h Toxic chat`, and the second offence went to 1d. History is shown.
- **Sidebar and settings**: the sidebar shows in hub, HCF and KitPvP. Turning it off in More settings brings back the normal scoreboard.
- **/launchcheck** ran.
- **Not tested**: real LibertyBans (the local rig has none, so the commands went to the console unknown), DiscordSRV posts (John's bot token step) and Matrix.

## Owner steps (John)
- DiscordSRV: the bot token is yours to paste. Then add a "staff" channel to its Channels list for report and alert posts.
- Run a test restore from a DriveBackupV2 backup once before launch (X58). /launchcheck shows the newest backup's age.
- Before SOTW, pregenerate with Chunky inside the border (X59).
- During the first busy night, run `/spark profiler` for 5 minutes (X57).
