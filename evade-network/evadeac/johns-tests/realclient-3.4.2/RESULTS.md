# EvadeAC 3.4.2, test results

We wrote the cheats ourselves and tuned EvadeAC on them. Few players at a time, one Paper 1.21.11 server. "Bad internet" is a relay that adds 40 ms with 25 ms of slowly changing jitter and pauses of up to 350 ms.

## Two more versions: 1.7.10 and 1.13.2

Fair play on bad internet, about 3 minutes each (chores, fight, sprint jumps, bridging, sneak tapping, using items): no alerts. Of about 1,650 judged moves of 1.7.10 one was slightly off, of 1.13.2 none.

Cheats, 12 to 16 seconds each on a good line. 1.7.10: glide, fly, speed 1.05, speed 1.3 and air speed 1.1 caught. 1.13.2: glide, fly, air speed 1.1, Timer 1.1 and speed 1.05 caught. Speed 1.05 is not caught in every round, because moves next to blocks are not always judged.

## World changes and deaths on older versions

Real 1.7.10, 1.8.9, 1.9.4, 1.10.2, 1.11, 1.12.2, 1.13.2, 1.14.4 and 1.15.2 games walked around while they changed worlds and died 18 times, on a line that jumps between 20 and 400 ms. No alerts with the fixes. Before them we saw false Motion or Gravity alerts here on 1.9 to 1.13. A single move is still off now and then, which is not enough for an alert.

Right after a world change, glide, high jump and air speed 1.3 were caught on 1.11 and 1.12.2. Speed 1.3 was caught there too, in one of two rounds within 12 seconds. After such a session glide and speed 1.05 were caught on all nine.

## Minecraft 1.21.11

The fair, movement and combat tests ran on a build from the same day, and the ones that depend on the last changes again on the finished code. The other tests of the full list (`../realclient-3.4.1/RESULTS.md`) were not repeated, their checks did not change. "FAIR new chest then hit" is not counted: its test player hits a mob it does not look at, and EvadeAC notices that, rightly.

47 of 47 counted fair tests stayed quiet. 67 of 68 cheats gave an alert. The one that was not caught is `pingspoof`: every ping answer late by the same time, without a teleport. The kill aura that locks onto mobs was caught in 3 of 3 rounds in its own test and in both rounds of this list; in 3.4.1 it was 3 of 6.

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
| auralock 3 | Aim, Motion |
| aurawall 4.5 | Motion, Aim, Reach |
| fly 1 | Gravity, Fly |
| auracrit 3 | Motion, Multi Move, Gravity |
| highjump 1.2 | Gravity |
| aurasnap 3 | Aim Snap |
| airjump 1 | Gravity, Fly |
| aurapost 3 | Motion, Aim, HitBox |
| strafe 1 | Motion |
| multiaura 1 | Multi Aura, Ghost, HitBox |
| tpaura 1 | Gravity, Aim, HitBox |
| fastfall 1 | Gravity |
| spider | Gravity |
| bhop 0.45 | Motion |
| reach 3.1 | Reach |
| bhop 0.32 | Motion |
| longjump | Gravity, Motion |
| reach 3.2 | Reach |
| step 1 | Gravity |
| step 2 | Gravity |
| reach 3.5 | Reach |
| noslow eat | No Slow |
| noslow bow | No Slow |
| waterspeed 1.2 | Motion |
| fastladder | Fast Ladder |
| creativefly | Gravity, Motion, Fly |
| elytrafly | Elytra |
| LONG aurasmooth 3 | Reach, AI: Kill Aura, Trigger Bot |
| FAIR elytra | quiet |
| FAIR boat | quiet |
| boatfly | Vehicle |
| boatspeed | Vehicle |
| phase | Phase / NoClip, Motion |
| timer 1.05 | Timer |
| timer 1.3 | Timer |
| LONG reach 3.1 | Reach |
| timer 0.7 | Slow Timer |
| pingspoof | no alert |
| pongdrop | Ping Spoof |
| pongmute | Ping Spoof |
| LONG FAIR fight | quiet |
| ponghold | Ping Spoof |
| FAIR drop off | quiet |
| reversestep | Gravity |
| FAIR low jumps | quiet |
| nojumpdelay | No Jump Delay, Speed |
| FAIR fight kb2 | quiet |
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
| MOB aura 3 | Motion, Aim, Aim Grid |
| MOB auralock 3 | Aim, Motion |
| MOB aurasnap 3 | Aim Snap, HitBox |
| MOB multiaura 1 | Multi Aura, HitBox |
| MOB reach 3.2 | Reach |
| MOB reach 3.5 | Reach |
| MOB reach 4.5 | Reach |
| FAIR MOB still | quiet |
| solo pierce | Hit Through Wall |
| FAIR solo nearest | quiet |
| FAIR aoe fight | quiet |
| omnisprint back | Omni Sprint |
| omnisprint side | Omni Sprint |
| hungersprint | Invalid Sprint |
| critspacket 1 | Multi Move, Gravity, Packet Order |
| superkb 1 | Super Knockback, Bad Packets |
| keepsprint 1 | Keep Sprint |
| hitbox 0.15 | HitBox, Reach, AI: Trigger Bot |
