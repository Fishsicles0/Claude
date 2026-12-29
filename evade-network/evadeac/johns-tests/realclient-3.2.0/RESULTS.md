# EvadeAC 3.2.0, tests of the changes

This is not the full list of 3.1.0 again (that one is in `../realclient-3.1.0/RESULTS.md`), only the parts the changes could touch. We wrote the cheats ourselves and tuned EvadeAC on them.

## Real 1.21.11 clients

Fair play: 42 of 42 tests without an alert. One more test, "FAIR new chest then hit", is not counted: its test player hits a mob it does not look at, and EvadeAC now notices that, rightly.

"solo pierce" and "timer 1.05" gave no alert in this run. "solo pierce" needs the other test player out of the way and was caught when it ran alone. "timer 1.05" was a real gap: the test game ran at 10 FPS, where the exact Timer check never started counting. That was fixed, and the test caught it afterwards. Seven fair tests at 10 FPS on bad internet then gave no alert.

| Test | Alerts |
|---|---|
| FAIR walk | no alert |
| FAIR circle | no alert |
| FAIR fight | no alert |
| FAIR invwalk | no alert |
| FAIR fight timed | no alert |
| FAIR circlejump | no alert |
| speed 1.05 | Motion |
| FAIR fight 1.8 | no alert |
| speed 1.3 | Motion |
| aura 3 | Motion, Aim |
| glide 1 | Gravity |
| fly 1 | Gravity, Fly |
| auralock 3 | Aim, AI: Kill Aura |
| step 1 | Gravity |
| aurawall 4.5 | Motion, Reach, Aim |
| FAIR elytra | no alert |
| auracrit 3 | Motion, Gravity, Multi Move, Packet Order |
| FAIR boat | no alert |
| aurasnap 3 | Aim Snap |
| aurapost 3 | HitBox, Aim, Packet Order |
| timer 1.05 | no alert |
| multiaura 1 | HitBox, Ghost, Aim, Multi Aura, Reach |
| FAIR drop off | no alert |
| FAIR low jumps | no alert |
| hitbox 0.4 | Reach, Aim, AI: Trigger Bot |
| scaffold | Block Aim |
| scaffoldrot | Motion |
| FAIR kb | no alert |
| hitbox 0.15 | HitBox, Reach |
| FAIR wall | no alert |
| FAIR step 1 | no alert |
| FAIR ladder | no alert |
| reach 3.1 | Reach |
| FAIR web | no alert |
| FAIR water top | no alert |
| reach 3.2 | Reach, Packet Order |
| FAIR water deep | no alert |
| FAIR levitation | no alert |
| reach 3.5 | Reach, Packet Order |
| FAIR eat | no alert |
| FAIR bow | no alert |
| FAIR sneak | no alert |
| FAIR side | no alert |
| FAIR back | no alert |
| LONG aurasmooth 3 | Packet Order, Reach, AI: Kill Aura |
| FAIR place | no alert |
| FAIR high fall | no alert |
| FAIR speed 2 | no alert |
| FAIR jump boost | no alert |
| FAIR slow | no alert |
| LONG trigger 1 | AI: Trigger Bot, Trigger Bot |
| LONG trigger 1.8 | AI: Trigger Bot, Reach |
| FAIR chores | no alert |
| FAIR new chest then hit | HitBox |
| FAIR new anchor 4t | no alert |
| LONG reach 3.1 | Reach |
| FAIR new surround 4t | no alert |
| FAIR new stab | no alert |
| FAIR fight kb2 | no alert |
| FAIR new windcharge | no alert |
| solo pierce | no alert |
| FAIR new windcharge idle | no alert |
| FAIR new tnt | no alert |
| FAIR solo nearest | no alert |
| FAIR MOB fight | no alert |
| FAIR MOB fight timed | no alert |
| FAIR MOB fight 1.8 | no alert |
| FAIR MOB still | no alert |

Mob tests with cheats, on earlier builds of 3.2.0: aura (Motion), aurasnap (Aim Snap, HitBox), hitbox 0.4 and 0.2 (HitBox), reach 3.2, 3.5 and 4.5 (Reach) were caught. "auralock", which turns the real view onto the mob and hits when a person could, was caught in one run of two. The final build was checked again with hitbox 0.4 and three fair tests.

## Real 1.21.1 clients through ViaVersion

| Test | Alerts |
|---|---|
| fair: walk, circle, sprint jumps, sneaking, eating, sideways, backwards, chores, fights | none |
| fair on bad internet (up to 150 ms each way, with stalls): walk, sprint jumps, sneaking, chores, a 55 second fight | none |
| speed 1.05 and 1.3, air speed 1.1 | Motion |
| glide, fly | Gravity |
| reach 3.6 | Reach |
| reach 3.3 | no alert in 42 seconds |

## Speed

30 light players fighting 120 mobs on one server, with the following of mobs switched off and on in turns: 41.6 and 43.8 ms a tick without, 42.3 and 47.1 ms with. That is about as much as two runs of the same setup differ. (The mobs and the fights themselves make these ticks heavy.)
