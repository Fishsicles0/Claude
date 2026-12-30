# EvadeAC 3.4.1, test results

We wrote the cheats ourselves and tuned EvadeAC on them. Few players at a time, one Paper 1.21.11 server. "Bad internet" is a relay that adds 40 ms with 25 ms of slowly changing jitter and pauses of up to 350 ms.

## Six more versions: 1.9.4, 1.10.2, 1.11, 1.14.4, 1.15.2 and 1.17.1

Fair play on bad internet, about 3 minutes each (chores, fight, sprint jumps, bridging, sneak tapping, using items): no alerts.

Cheats, 12 to 20 seconds each on a good line: glide, fly, air speed 1.1 and Timer 1.1 were caught on all six. Speed 1.05 was caught on all six as well, but not in every round: a round of 16 seconds is sometimes too short, because moves next to blocks are not always judged.

## Ping

- Fair 1.21.11 players on a line that jumps between 20, 300, 600 and 900 ms, both ways and download only, with 58 teleports: no alerts. 3.4.0 gave false Ping Spoof alerts here.
- Fair players on bad and very bad internet with 54 teleports and a fight: no alerts.
- Both ping answers 600 ms late, a teleport every 5 seconds: caught in 10 of 10 rounds. Without teleports it is not caught (`pingspoof` in the list).
- Changing worlds and dying on a slow line: no alerts in 3 of 3 runs. 3.4.0 gave a false Gravity note in 2 of 3. Speed, air speed, glide and high jump right after a world change: caught.

## 50 players

With players that answer pings, 3.4.0 and 3.4.1 cost the same. With players whose pings all stay unanswered, EvadeAC's part of the main thread went from 14.2% to 11.1%.

## Minecraft 1.21.11, full list

The full list ran on a build from the same day. The finished code then ran the 109 fair, movement and combat tests again, and those results are the ones shown. "FAIR new chest then hit" is not counted: its test player hits a mob it does not look at, and EvadeAC notices that, rightly.

One mistake in our setup: `solo pierce` borrowed the player of the other tests while they were running. It made `chestaura noaim` and `antikb 0` look missed. Everything that ran at the same time or needs knockback was repeated with that fixed.

47 of 47 counted fair tests stayed quiet. 141 of 142 cheats gave an alert, three of them only when repeated.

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
| auralock 3 | Aim |
| aurawall 4.5 | Motion, Reach, Aim |
| fly 1 | Gravity, Fly |
| auracrit 3 | Motion, Gravity, Packet Order |
| highjump 1.2 | Gravity |
| aurasnap 3 | Aim Snap as a note only in this run; alert in 3 of 3 repeats |
| airjump 1 | Gravity, Fly |
| aurapost 3 | HitBox, Aim |
| strafe 1 | Motion |
| multiaura 1 | Ghost, HitBox, Aim |
| tpaura 1 | Gravity, Multi Move, Motion |
| fastfall 1 | Gravity |
| spider | Gravity |
| critspacket 1 | Gravity, Multi Move, Kill Aura |
| bhop 0.45 | Motion |
| superkb 1 | Super Knockback, Bad Packets, AI: Trigger Bot |
| bhop 0.32 | Motion |
| longjump | Gravity, Motion |
| keepsprint 1 | Trigger Bot, Keep Sprint |
| step 1 | Gravity |
| step 2 | Gravity |
| hitbox 0.4 | Reach, Aim, HitBox |
| nofall | No Fall |
| groundtrue | No Fall, Motion |
| antihunger | Motion, Gravity |
| hitbox 0.15 | Reach, HitBox, Aim |
| noslow eat | No Slow |
| attrswap 1 | Slot Swap in one tick, AI: Trigger Bot |
| noslow bow | No Slow |
| macedmg 1 | Gravity, Multi Move, Motion |
| noweb | No Web Slowdown |
| autoblock 1 | Attack While Using Item |
| jesus | Gravity, Motion |
| waterspeed 1.2 | Motion |
| keepsprint 1.8 | Reach |
| fastladder | Fast Ladder |
| nolevitation | Gravity |
| reach 3.1 | Reach, Packet Order |
| creativefly | Motion, Gravity, Fly |
| elytrafly | Elytra |
| elytraboost .05 | Elytra |
| reach 3.2 | Reach, Packet Order |
| FAIR elytra | quiet |
| FAIR boat | quiet |
| reach 3.5 | Reach, Packet Order |
| boatfly | Vehicle |
| boatspeed | Vehicle |
| phase | Phase / NoClip, Motion |
| vclip 3 | Gravity, Phase / NoClip |
| hclip 4 | Speed, Motion |
| LONG aurasmooth 3 | AI: Kill Aura |
| timer 1.05 | Timer |
| timer 1.3 | Timer |
| LONG trigger 1 | Trigger Bot, Aim, AI: Trigger Bot |
| timer 0.7 | Slow Timer |
| blink 20t | Timer, Multi Move, False Claim |
| fakelag 8t | Fake Lag / Blink |
| pingspoof | Slow Timer (the late ping answers themselves need a teleport, see above) |
| LONG trigger 1.8 | AI: Trigger Bot, Reach |
| pongdrop | none in 16 seconds, too short for it; caught in 3 of 3 rounds of 45 seconds (Ping Spoof) |
| pongmute | Ping Spoof |
| ponghold | Ping Spoof |
| notickend | False Claim |
| omnisprint back | Omni Sprint |
| omnisprint side | Omni Sprint |
| LONG reach 3.1 | Reach, Packet Order |
| hungersprint | Invalid Sprint |
| sneakfast | Motion |
| FAIR drop off | quiet |
| reversestep | Gravity |
| FAIR low jumps | quiet |
| nojumpdelay | No Jump Delay |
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
| LONG autoclick 22 | Clicks, Reach |
| cheststeal | Chest Stealer |
| cheststeal slow | Chest Stealer |
| ghosthand | Block Aim, Hits With Chest Open |
| chestaura noaim | Block Aim, Hits With Chest Open |
| invmove | Auto Totem / Armour, Inventory Move |
| autoarmor | Inventory Move, Auto Totem / Armour |
| autototem | Auto Totem / Armour, Inventory Move |
| derp | Motion |
| LONG FAIR fight | quiet |
| spin 60 | Motion |
| rot360 | Motion |
| crystal | Crystal Aura |
| regen pkts | Timer, Multi Move |
| autopot | Auto Pot, Slot Swap in one tick, Packet Order |
| FAIR kb | quiet |
| antikb 0 | Velocity |
| antikb .6 | Gravity, Motion, Velocity |
| antikbh .8 | Motion |
| pkt bigpos | Bad Packets, Multi Move |
| FAIR fight kb2 | quiet |
| pkt nanpos | Crash / Exploit Packet |
| solo pierce | Hit Through Wall |
| pkt creative | Crash / Exploit Packet |
| pkt badslot | Crash / Exploit Packet |
| FAIR solo nearest | quiet |
| pkt badclick | Crash / Exploit Packet |
| FAIR aoe fight | quiet |
| pkt digface | False Claim |
| pkt negseq | Crash / Exploit Packet |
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
| new stab 12t | Fast Spear Stab |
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
| MOB aura 3 | Motion, Aim Grid |
| MOB auralock 3 | none in this run; alert in 3 of 6 runs in total |
| MOB aurasnap 3 | Aim Snap, Motion |
| MOB multiaura 1 | Multi Aura, HitBox, Motion |
| MOB hitbox 0.4 | HitBox, Reach |
| MOB hitbox 0.2 | HitBox |
| MOB reach 3.2 | Reach |
| MOB reach 3.5 | Reach |
| MOB reach 4.5 | Reach |
| FAIR MOB still | quiet |
