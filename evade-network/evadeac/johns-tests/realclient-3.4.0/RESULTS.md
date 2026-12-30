# EvadeAC 3.4.0, test results

We wrote the cheats ourselves and tuned EvadeAC on them. Few players at a time, one Paper 1.21.11 server. "Bad internet" is a relay that adds 40 ms with 25 ms of slowly changing jitter and pauses of up to 350 ms. "Very bad" shakes every packet on its own.

## Reach, measured against the real distance in the attacker's own game

| Client | Line | Hits judged | Within 0.01 blocks | Too long at most |
|---|---|---|---|---|
| 1.20.6 | bad | 51 | 49 | 0.001 |
| 1.19.4 | bad | 62 | 59 | 0.004 |
| 1.20.6 | very bad | 68 | 56 | 0.215 |
| 1.19.4 | very bad | 85 | 78 | 0.052 |
| 1.18.2 | bad | 97 | 89 | 0.008 |
| 1.16.5 | bad | 81 | 77 | 0.136 |

Single hits can read too long, so an alert on 1.9 to 1.21.1 takes four hits past 3.05 blocks. The longest fair hit measured on 1.12.2 was 2.999, on 1.21.11 3.000 (2,039 hits on a good line, 425 on bad ones).

Reach 3.5 gave a Reach alert on 1.12.2, 1.16.5, 1.18.2, 1.19.4, 1.20.4, 1.20.6 and 1.21.1. It takes four long hits first: one run on 1.16.5 had only three and stayed quiet. Reach 3.3 landed too few long hits in 40 seconds to say anything. On 1.21.11 reach 3.05 and 3.1 were caught on very bad internet, against a target that stands still.

## Movement and Timer

Fair play, no alerts, bad internet, about 3 minutes each: 1.8.9, 1.12.2, 1.16.5, 1.18.2, 1.19.4, 1.20.4, 1.20.6 and 1.21.1 (chores, fight, sprint jumps, bridging, sneak tapping, using items). Three single moves were off in all of it, far below an alert.

Caught with the final code: speed 1.05, glide, fly, air speed 1.1 and ignored knockback on 1.8.9, 1.20.4, 1.20.6 and 1.21.1; Timer 1.1 on 1.8.9 and 1.16.5 on very bad internet, where fair play stayed quiet. Caught a few builds earlier: speed 1.05 and Timer 1.1 on 1.12.2, 1.16.5, 1.18.2 and 1.19.4.

## Minecraft 1.21.11, full list

"FAIR new chest then hit" is not counted: its test player hits a mob it does not look at, and EvadeAC notices that, rightly. The list ran on a build that still took the nearest place for reach; the sharper reach was added after it and tested with the reach and fight tests above.

The finished 3.4.0 jar then ran all fair and all combat tests of the list again. Every cheat was caught. "FAIR chores" gave an Inventory Move alert there, rightly: the test player had opened a chest by accident and its script kept holding the walk keys, which the game doesn't do. With a test player that closes the chest it stayed quiet.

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
| auralock 3 | Trigger Bot, Aim, Motion |
| aurawall 4.5 | Aim, Motion, Reach |
| fly 1 | Gravity, Fly |
| auracrit 3 | Gravity, Motion, Multi Move |
| highjump 1.2 | Gravity |
| aurasnap 3 | AI: Trigger Bot, Aim Snap |
| airjump 1 | Gravity, Fly |
| aurapost 3 | HitBox, Aim, Motion |
| strafe 1 | Motion |
| multiaura 1 | Aim, Ghost, HitBox |
| tpaura 1 | HitBox, Gravity, Motion |
| fastfall 1 | Gravity |
| spider | Gravity |
| critspacket 1 | Multi Move, Kill Aura, HitBox |
| bhop 0.45 | Motion |
| superkb 1 | Super Knockback, Bad Packets, AI: Trigger Bot |
| bhop 0.32 | Motion |
| longjump | Gravity, Motion |
| keepsprint 1 | AI: Trigger Bot, Reach, Trigger Bot |
| step 1 | Gravity |
| step 2 | Gravity |
| hitbox 0.4 | HitBox, AI: Trigger Bot, Reach |
| nofall | No Fall |
| groundtrue | No Fall, Motion |
| antihunger | Motion, Gravity |
| hitbox 0.15 | Reach, HitBox, AI: Trigger Bot |
| noslow eat | No Slow |
| attrswap 1 | Slot Swap in one tick, AI: Trigger Bot |
| noslow bow | No Slow |
| macedmg 1 | Motion, Multi Move, Kill Aura |
| noweb | No Web Slowdown |
| autoblock 1 | Attack While Using Item, Trigger Bot, AI: Trigger Bot |
| jesus | Gravity, Motion |
| waterspeed 1.2 | Motion |
| keepsprint 1.8 | Keep Sprint |
| fastladder | Fast Ladder |
| nolevitation | Gravity |
| reach 3.1 | Reach, Clicks |
| creativefly | Gravity, Motion, Fly |
| elytrafly | Elytra |
| elytraboost .05 | Elytra |
| reach 3.2 | Reach |
| FAIR elytra | quiet |
| FAIR boat | quiet |
| reach 3.5 | Reach, Hit Through Wall |
| boatfly | Vehicle |
| boatspeed | Vehicle |
| phase | Phase / NoClip, Motion |
| vclip 3 | Gravity |
| hclip 4 | Speed, Motion |
| LONG aurasmooth 3 | Trigger Bot, AI: Trigger Bot, AI: Kill Aura |
| timer 1.05 | Timer |
| timer 1.3 | Timer |
| LONG trigger 1 | Trigger Bot, AI: Trigger Bot |
| timer 0.7 | Slow Timer |
| blink 20t | Timer, Multi Move, False Claim |
| fakelag 8t | Fake Lag / Blink |
| pingspoof | none in this run; caught in 8 of 11 runs in total |
| LONG trigger 1.8 | AI: Trigger Bot, Reach |
| pongdrop | Ping Spoof |
| pongmute | Ping Spoof |
| ponghold | Ping Spoof |
| notickend | False Claim |
| omnisprint back | Omni Sprint |
| omnisprint side | Omni Sprint |
| LONG reach 3.1 | Reach |
| hungersprint | Invalid Sprint |
| sneakfast | Motion |
| FAIR drop off | quiet |
| reversestep | Gravity |
| FAIR low jumps | quiet |
| nojumpdelay | No Jump Delay, Speed |
| LONG aimassist 6 | Aim |
| scaffold | Block Aim |
| scaffoldrot | Motion |
| fakelag fight 8t | Fake Lag / Blink |
| tower | Gravity |
| airplace | Air Place |
| fastplace | Fast Place, Air Place |
| LONG autoclick 16 | Clicks, Reach |
| nuker insta | Nuker, Multi Break, Block Aim |
| nuker solid | Block Aim, Hidden Face Click |
| fastbreak .7 | Fast Break |
| LONG autoclick 22 | Clicks |
| cheststeal | Chest Stealer |
| cheststeal slow | Chest Stealer |
| ghosthand | Block Aim, Hits With Chest Open |
| chestaura noaim | Hits With Chest Open, Block Aim |
| invmove | Auto Totem / Armour, Inventory Move |
| autoarmor | Auto Totem / Armour, Inventory Move |
| autototem | Inventory Move, Auto Totem / Armour |
| derp | Motion |
| LONG FAIR fight | quiet |
| spin 60 | Motion |
| rot360 | Motion |
| crystal | Crystal Aura |
| regen pkts | Timer, Multi Move |
| autopot | Multi Move, Slot Swap in one tick, Packet Order |
| FAIR kb | quiet |
| antikb 0 | Velocity |
| antikb .6 | Gravity, Velocity, Motion |
| antikbh .8 | Motion |
| pkt bigpos | Bad Packets, Multi Move |
| FAIR fight kb2 | quiet |
| pkt nanpos | Crash / Exploit Packet |
| solo pierce | none in this run (the other player was in the way); caught when run alone |
| pkt creative | Crash / Exploit Packet |
| pkt badslot | Crash / Exploit Packet |
| FAIR solo nearest | quiet |
| pkt badclick | Crash / Exploit Packet |
| pkt digface | False Claim |
| pkt negseq | Crash / Exploit Packet |
| FAIR aoe fight | quiet |
| pkt flyabil | False Claim |
| pkt respawn | False Claim |
| pkt spectate | False Claim |
| pkt wake | False Claim |
| pkt ridejump | False Claim |
| pkt elytra | Elytra |
| pkt paddle | False Claim |
| pkt anvil | Crash / Exploit Packet |
| pkt book | Crash / Exploit Packet |
| pkt bundle | none, the server itself disconnects the player |
| pkt tab | Crash / Exploit Packet |
| pkt keepalive | False Claim |
| pkt tpconfirm | False Claim |
| pkt dupinput | False Claim |
| pkt selfhit | Crash / Exploit Packet |
| pkt ghosthit | No Swing |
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
| new anchor 1t | Anchor Aura |
| FAIR new anchor 4t | quiet |
| new surround 0t | Auto Surround, Block Aim |
| FAIR new surround 4t | quiet |
| new stab 12t | none in this run; caught in 3 of 3 repeats |
| FAIR new stab | quiet |
| new repeatpos | Bad Packets, Multi Move |
| new brandswap | Client Brand Spoof |
| new skinblink | False Claim |
| new noexplosion | Motion, Velocity |
| FAIR new windcharge | quiet |
| FAIR new windcharge idle | quiet |
| FAIR new tnt | quiet |
| FAIR aoe slot | quiet |
| FAIR aoe place | quiet |
| FAIR aoe chores | quiet |
| FAIR MOB fight | quiet |
| FAIR MOB fight timed | quiet |
| FAIR MOB fight 1.8 | quiet |
| MOB aura 3 | Motion, Yaw Wrap |
| MOB auralock 3 | Aim Snap |
| MOB aurasnap 3 | Aim Snap, Motion |
| MOB multiaura 1 | Multi Aura, HitBox |
| MOB hitbox 0.4 | HitBox |
| MOB hitbox 0.2 | HitBox |
| MOB reach 3.2 | Reach |
| MOB reach 3.5 | Reach |
| MOB reach 4.5 | Reach |
| FAIR MOB still | quiet |
