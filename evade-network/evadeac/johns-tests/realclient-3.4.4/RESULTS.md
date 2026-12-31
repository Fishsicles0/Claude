# EvadeAC 3.4.4, test results

We wrote the cheats ourselves and tuned EvadeAC on them. Few players at a time, one Paper 1.21.11 server. "Bad internet" is a relay that adds 40 ms with 25 ms of slowly changing jitter and pauses of up to 350 ms.

## Work for the server

100 light test players in one fight, two fresh servers for each version, 3 cores. 3.4.4 was measured as a test build, before the last small changes to Aim Snap and the jump reset. EvadeAC's movement check took 9.7 and 8.7% of the main thread's samples in 3.4.3, and 6.8 and 6.3% in 3.4.4. The average tick was 40.9 to 49.7 ms with 3.4.3 and 41.3 to 44.9 ms with 3.4.4. Those ranges overlap, so a gain in tick time is not proven.

The new way to work out who may be pushing a player gave the same answer as the old one in 400,000 random cases (`PassedTest.java`), in 18 ns instead of 132 ns.

## A kill aura that turns the head only for the hit

The cheater walks around with a moving mouse, turns to the target in one tick, hits in the next and turns back in the one after. The other player is brought back beside them every 4 seconds (`snaps.py`).

| Game | 3.4.3 | 3.4.4 |
|---|---|---|
| 1.21.11, 60 seconds | 9 Aim Snap alert messages | 12 alert messages, 36 of 39 snaps recognised |
| 1.21.1 and 1.20.6 on bad internet, 4 rounds of 48 seconds | 7 alert messages | 16 alert messages |

Earlier results said this cheat was caught in only some rounds. That was mostly our test: in short repeats a third, idle player stood in the middle, so the cheater often never got near the player it was meant to hit.

The rule does not count when the player's game runs at about 10 frames a second, because a fair quick turn looks the same there.

`flicks.py` works out how fast a hand would have to be to look like that. With 60 or more frames a second only turns of 25 degrees or more that take 80 ms or less in each direction pass, with a stop of 50 ms at most between them, and three of them with a hit are needed within a minute. That is calculated, not measured on people. Our fair test players are not as quick as the best real ones.

## Older versions

Fair fights, circles and bridging or walking on bad internet: no alerts on 1.8, 1.12, 1.16.5, 1.20.6 and 1.21.1. Glide and speed 1.05 were caught on all five.

## Jump reset

In a fair fight a player who sprints and jumps in the tick the knockback arrives moved much less than the knockback alone would give, which counted as suspicious. After the fix 15 fair fights in a row left no note at all, and a 7-minute two-sided fight gave no alert. All three anti-knockback cheats (0%, 60%, and 80% sideways) are still caught.

## Minecraft 1.21.11

47 of 47 counted fair tests stayed quiet and 68 of 68 cheats gave an alert, all in the first round. "FAIR new chest then hit" is not counted: its test player hits a mob it does not look at, and EvadeAC notices that, rightly. The list ran before the last three changes (older versions, a stricter snap rule, the jump reset). After them 14 fight cheats and the fair fight and movement tests ran again on the finished build with the same result. The older versions ran before the jump reset fix.

One fair fight left a single Gravity note, below the alert line. It did not come back in the fights above, and we don't know the cause.

We noticed that our 1.21.11 test games drop to 10 frames a second after a while without a key press, so parts of our earlier lists probably ran that way. This list ran with that switched off.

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
| auralock 3 | Aim, AI: Trigger Bot, Motion |
| aurawall 4.5 | Reach, Motion, Aim |
| fly 1 | Gravity, Fly |
| auracrit 3 | Motion, Gravity, Multi Move |
| highjump 1.2 | Gravity |
| aurasnap 3 | Aim Snap |
| airjump 1 | Gravity, Fly |
| aurapost 3 | HitBox, Reach, Aim |
| strafe 1 | Motion |
| multiaura 1 | HitBox, Aim, Ghost |
| tpaura 1 | Gravity, Motion, Kill Aura |
| fastfall 1 | Gravity |
| spider | Gravity |
| critspacket 1 | Gravity, Multi Move, Kill Aura |
| bhop 0.45 | Motion |
| superkb 1 | Super Knockback, Motion, Bad Packets |
| bhop 0.32 | Motion |
| longjump | Gravity, Motion |
| keepsprint 1 | Trigger Bot, AI: Trigger Bot, Keep Sprint |
| step 1 | Gravity |
| step 2 | Gravity |
| noslow eat | No Slow |
| hitbox 0.15 | Reach, Trigger Bot, AI: Trigger Bot |
| noslow bow | No Slow |
| waterspeed 1.2 | Motion |
| reach 3.1 | Reach, Packet Order |
| fastladder | Fast Ladder |
| creativefly | Gravity, Motion, Fly |
| elytrafly | Elytra |
| reach 3.2 | Reach, Packet Order |
| FAIR elytra | quiet |
| FAIR boat | quiet |
| reach 3.5 | Reach, Packet Order |
| boatfly | Vehicle |
| boatspeed | Vehicle |
| phase | Phase / NoClip, Motion |
| timer 1.05 | Timer |
| LONG aurasmooth 3 | AI: Kill Aura |
| timer 1.3 | Timer |
| timer 0.7 | Slow Timer |
| LONG reach 3.1 | Reach, Packet Order |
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
| antikb .6 | Gravity, Motion, Velocity |
| antikbh .8 | Motion |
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
| MOB auralock 3 | Aim |
| MOB aurasnap 3 | Aim Snap, Motion |
| MOB multiaura 1 | Multi Aura, HitBox |
| MOB reach 3.2 | Reach, Packet Order |
| MOB reach 3.5 | Reach, Packet Order |
| MOB reach 4.5 | Packet Order, Reach |
| FAIR MOB still | quiet |
| solo pierce | Hit Through Wall |
| FAIR solo nearest | quiet |
| FAIR aoe fight | quiet |
