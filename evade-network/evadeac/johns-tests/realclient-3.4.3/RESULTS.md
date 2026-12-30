# EvadeAC 3.4.3, test results

We wrote the cheats ourselves and tuned EvadeAC on them. Few players at a time, one Paper 1.21.11 server. "Bad internet" is a relay that adds 40 ms with 25 ms of slowly changing jitter and pauses of up to 350 ms.

## A constant fake ping

Two players held back every ping answer by 600 ms and ran in circles on bad internet, without a teleport. Seconds until each alert:

| Game | Length | Player 1 | Player 2 |
|---|---|---|---|
| 1.21.11 | 280 s | 61, 124, 169, 219, 270 | 64, 101, 150, 213, 274 |
| 1.21.1 | 150 s | 64, 121 | 60, 110 |

With the question switched off, a cheater who used a chest was still caught by clicking in a window that had just opened. Only a delay of 600 ms was tried.

Fair play on the same line with the question every second instead of every 30: chores, fights, bridging, sprint jumps, swimming, sneak and item tapping, 1.21.1 and 1.21.11 side by side. No Ping Spoof alert, and no other alert on the finished build.

## Deaths with a key held down

12 deaths (two players, six each) while walking sideways, sneaking, sprinting or walking back, with the key let go before the respawn. 1.21.11 gave false Motion alerts without the fix and none with it. No alerts on 1.21.1, 1.18.2 and 1.16.5 either. World changes and deaths on a line that jumps between 20 and 400 ms: no alerts on 1.21.11 and 1.20.6.

## Stuck in a block

12 rounds of stone, sand or glass placed into two walking players (1.21.1 and 1.21.11): no alerts. Before the fix a player who was teleported into a block got false Motion alerts.

## Minecraft 1.21.11

The fair, movement and combat tests. In the first round one fair test was not quiet: two players who stand still and hit each other gave "AI: Trigger Bot". That was fixed, and "FAIR solo nearest" was quiet in 4 of 4 repeats. Because the fix touches the combat AI, the kill aura, mob, trigger bot, aim assist and long fight tests ran again on the finished build: fair ones quiet, and every cheat caught except `aurasnap 3`, see below. The rest of the list ran on the build right before. "FAIR new chest then hit" is not counted: its test player hits a mob it does not look at, and EvadeAC notices that, rightly. The `pingspoof` test now runs 75 seconds instead of 14, because the question comes only about every 30.

47 of 47 counted fair tests stayed quiet. 68 of 68 cheats gave an alert, three of them only counted in a repeat: Timer 1.05 and 1.3 stayed under the alert line in the first round, while the test computer was also starting other games, and for speed 1.05 the alerts were in the log but our script missed them. The table shows the repeat for these three.

`aurasnap 3` (a kill aura that turns the head to the target only in the tick of the hit) is a weak spot: over 20 seconds it was caught in the list and in 1 of 4 repeats. That check did not change, and it was as unsteady in earlier versions.

| Test | Alerts (up to three) |
|---|---|
| FAIR walk | quiet |
| FAIR circle | quiet |
| FAIR fight | quiet |
| FAIR invwalk | quiet |
| FAIR fight timed | quiet |
| FAIR circlejump | quiet |
| speed 1.05 | Motion |
| FAIR fight 1.8 | quiet |
| speed 1.3 | Motion |
| aura 3 | Motion, Aim |
| airspeed 1.1 | Motion |
| glide 1 | Gravity |
| auralock 3 | Aim, Trigger Bot, AI: Trigger Bot |
| aurawall 4.5 | Reach, Motion, Aim |
| fly 1 | Gravity, Fly |
| auracrit 3 | Motion, Multi Move, Gravity |
| highjump 1.2 | Gravity |
| aurasnap 3 | Aim Snap |
| airjump 1 | Gravity |
| aurapost 3 | HitBox, AI: Trigger Bot, Aim |
| strafe 1 | Motion |
| multiaura 1 | HitBox, Aim, Reach |
| tpaura 1 | HitBox, Gravity, Motion |
| fastfall 1 | Gravity |
| spider | Gravity |
| critspacket 1 | Gravity, Multi Move, Kill Aura |
| bhop 0.45 | Motion |
| superkb 1 | Super Knockback, Bad Packets, AI: Trigger Bot |
| bhop 0.32 | Motion |
| longjump | Gravity, Motion |
| keepsprint 1 | Reach, AI: Trigger Bot, Keep Sprint |
| step 1 | Gravity |
| step 2 | Gravity |
| noslow eat | No Slow |
| hitbox 0.15 | Reach, AI: Trigger Bot, HitBox |
| noslow bow | No Slow |
| waterspeed 1.2 | Motion |
| reach 3.1 | Reach |
| fastladder | Fast Ladder |
| creativefly | Gravity, Motion, Fly |
| elytrafly | Elytra |
| reach 3.2 | Reach |
| FAIR elytra | quiet |
| FAIR boat | quiet |
| reach 3.5 | Reach |
| boatfly | Vehicle |
| boatspeed | Vehicle |
| phase | Phase / NoClip, Motion |
| timer 1.05 | Timer |
| LONG aurasmooth 3 | Trigger Bot, Reach, AI: Trigger Bot |
| timer 1.3 | Timer |
| timer 0.7 | Slow Timer |
| LONG reach 3.1 | Reach |
| pingspoof | Slow Timer, Ping Spoof |
| pongdrop | Ping Spoof |
| pongmute | Ping Spoof |
| ponghold | Ping Spoof |
| LONG FAIR fight | quiet |
| omnisprint back | Omni Sprint |
| omnisprint side | Omni Sprint |
| hungersprint | Invalid Sprint |
| FAIR drop off | quiet |
| FAIR fight kb2 | quiet |
| reversestep | Gravity |
| FAIR low jumps | quiet |
| nojumpdelay | No Jump Delay, Speed |
| chestaura noaim | Block Aim, Hits With Chest Open |
| FAIR kb | quiet |
| antikb 0 | Velocity |
| antikb .6 | Velocity, Gravity, Motion |
| antikbh .8 | Motion, Velocity |
| pkt flyabil | False Claim |
| pkt ridejump | False Claim |
| FAIR wall | quiet |
| FAIR step 1 | quiet |
| FAIR ladder | quiet |
| FAIR web | quiet |
| FAIR water top | quiet |
| FAIR water deep | quiet |
| FAIR levitation | quiet |
| FAIR eat | quiet |
| FAIR bow | quiet |
| FAIR sneak | quiet |
| FAIR side | quiet |
| FAIR back | quiet |
| FAIR place | quiet |
| FAIR high fall | quiet |
| FAIR speed 2 | quiet |
| FAIR jump boost | quiet |
| FAIR slow | quiet |
| FAIR chores | quiet |
| new screenaura | Hits With Chest Open, HitBox |
| FAIR new chest then hit | HitBox |
| FAIR new anchor 4t | quiet |
| FAIR new surround 4t | quiet |
| FAIR new stab | quiet |
| FAIR new windcharge | quiet |
| FAIR new windcharge idle | quiet |
| FAIR new tnt | quiet |
| FAIR aoe slot | quiet |
| FAIR aoe place | quiet |
| FAIR aoe chores | quiet |
| FAIR MOB fight | quiet |
| FAIR MOB fight timed | quiet |
| FAIR MOB fight 1.8 | quiet |
| MOB aura 3 | Motion, Aim |
| MOB auralock 3 | Aim, Motion |
| MOB aurasnap 3 | Aim Snap, HitBox |
| MOB multiaura 1 | Multi Aura, HitBox, Motion |
| MOB reach 3.2 | Reach |
| MOB reach 3.5 | Reach |
| MOB reach 4.5 | Reach |
| FAIR MOB still | quiet |
| solo pierce | Hit Through Wall |
| FAIR solo nearest | quiet |
| FAIR aoe fight | quiet |
