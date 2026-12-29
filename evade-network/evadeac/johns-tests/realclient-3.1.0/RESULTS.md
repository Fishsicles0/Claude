# EvadeAC 3.1.0 and Grim 2.3.75, same tests

EvadeAC gave an alert in **132 of 133** cheat tests, Grim in **111 of 133**. Fair play: EvadeAC stayed quiet in 44 of 44 tests, Grim in 36 of the 37 it ran.

- EvadeAC gave no alert for: pkt bundle.
- Grim gave no alert for: autoblock 1, timer 0.7, fakelag 8t, pongmute, notickend, nojumpdelay, LONG aimassist 6, fakelag fight 8t, fastplace, crystal, pkt respawn, pkt wake, pkt ridejump, pkt elytra, pkt paddle, pkt bundle, pkt tpconfirm, pkt dupinput, anchor, spear stab, brandswap, skinblink.
- `pkt bundle` is a broken packet the server itself disconnects at once.

Read this with care. We wrote the cheats ourselves and EvadeAC was tuned on them, so these numbers favour EvadeAC. To balance that, Grim got two runs and counts as catching a cheat if it flagged anything in either one, with its default settings. Grim also blocks some cheats without a flag, which is not counted here. Only three players were online, all on Minecraft 1.21.11. Tests whose setup turned out to be wrong were repeated. EvadeAC's column joins one full run of a 3.1.0 build with a few repeats. The last change after the full run only touched hits through another player, and fair players were tested again after it.

Repeated because the setup was wrong: scaffold, scaffoldrot and fastbreak .7 (an earlier test left blocks in the way), timer 1.05 (the machine was too busy), solo pierce and FAIR solo nearest (players stood in the wrong place, and the fair one clicked like a machine). In "FAIR new chest then hit" and "FAIR new surround 4t" the test player doesn't look where it clicks. Grim noticed that, rightly, so those two are not counted for Grim.

The table shows up to three alert names per test. "pkt" tests send one kind of broken packet, "LONG" tests run longer, "new" tests are for the checks added in 3.1.0, "aoe" tests use a plugin with area damage and a builder's wand, "FAIR" tests use no cheat at all.

| Test | EvadeAC 3.1.0 | Grim 2.3.75 |
|---|---|---|
| speed 1.05 | Motion | Simulation |
| speed 1.3 | Motion | Simulation |
| aura 3 | Aim, Motion | Simulation, AntiKB, Reach |
| airspeed 1.1 | Motion | Simulation |
| glide 1 | Gravity | Simulation, GroundSpoof |
| auralock 3 | Aim, Motion | Reach |
| aurawall 4.5 | Aim, Motion, Reach | Simulation, AntiKB, Reach |
| fly 1 | Fly, Gravity | Simulation, GroundSpoof |
| auracrit 3 | Gravity, Motion, Multi Move | Simulation, Timer, Post |
| highjump 1.2 | Gravity | Simulation |
| aurasnap 3 | Aim Snap | Hitboxes, Reach |
| airjump 1 | Gravity | Simulation, GroundSpoof |
| aurapost 3 | Aim, HitBox | Hitboxes, Post, Reach |
| strafe 1 | Gravity, Motion | Simulation |
| multiaura 1 | Aim, Ghost, HitBox | Hitboxes |
| tpaura 1 | Aim, Gravity, HitBox | Timer, Simulation, Post |
| fastfall 1 | Gravity | Simulation, GroundSpoof |
| spider | Gravity | Simulation |
| critspacket 1 | Gravity, Kill Aura, Motion | Timer, Simulation, GroundSpoof |
| bhop 0.45 | Motion | Simulation |
| superkb 1 | AI: Trigger Bot, Bad Packets, Super Knockback | Simulation, BadPacketsF, Hitboxes |
| bhop 0.32 | Motion | Simulation |
| longjump | Gravity | Simulation, GroundSpoof |
| keepsprint 1 | Keep Sprint, Trigger Bot | Simulation, Hitboxes, Reach |
| step 1 | Gravity | Simulation |
| step 2 | Gravity | Simulation |
| hitbox 0.4 | AI: Trigger Bot, HitBox, Reach | Hitboxes, Reach |
| nofall | No Fall | GroundSpoof |
| groundtrue | Motion, No Fall | Simulation |
| antihunger | Gravity, Motion | Simulation, GroundSpoof |
| hitbox 0.15 | AI: Trigger Bot, HitBox, Reach | Hitboxes, Reach |
| noslow eat | No Slow | NoSlow |
| attrswap 1 | Slot Swap in one tick | Simulation, AntiKB, Hitboxes |
| noslow bow | No Slow | NoSlow |
| macedmg 1 | Gravity, Kill Aura, Motion | Timer, Simulation, Post |
| noweb | No Web Slowdown | Simulation |
| autoblock 1 | Attack While Using Item, Motion | **nothing** |
| jesus | Gravity, Motion | Simulation |
| waterspeed 1.2 | Motion | Simulation |
| keepsprint 1.8 | Keep Sprint | Simulation, Hitboxes, Reach |
| fastladder | Fast Ladder | Simulation |
| nolevitation | Gravity | Simulation |
| reach 3.1 | Packet Order, Reach | Post, Reach, Hitboxes |
| creativefly | Fly, Gravity, Motion | Simulation, GroundSpoof |
| elytrafly | Elytra | Simulation, GroundSpoof, ElytraB |
| elytraboost .05 | Elytra | Simulation, ElytraB, AntiKB |
| reach 3.2 | Hit Through Wall, Packet Order, Reach | Reach, Post |
| reach 3.5 | Hit Through Wall, Packet Order, Reach | Reach, Post, Hitboxes |
| boatfly | Vehicle | Simulation |
| boatspeed | Vehicle | Simulation |
| phase | Motion, Phase / NoClip | Simulation |
| vclip 3 | Gravity, Phase / NoClip | Simulation, GroundSpoof |
| hclip 4 | Motion, Speed | Simulation |
| LONG aurasmooth 3 | AI: Kill Aura, Trigger Bot | Reach |
| timer 1.05 | Timer | Timer, Simulation, GroundSpoof |
| timer 1.3 | Timer | Timer, Simulation |
| LONG trigger 1 | Reach, Trigger Bot | Hitboxes, Reach |
| timer 0.7 | Slow Timer | **nothing** |
| blink 20t | False Claim, Multi Move, Slow Timer | Timer, Simulation, BadPacketsN |
| fakelag 8t | Fake Lag / Blink | **nothing** |
| pingspoof | Ping Spoof | Simulation, TransactionOrder, Timer |
| LONG trigger 1.8 | AI: Trigger Bot | Hitboxes, Reach |
| pongdrop | Ping Spoof | TransactionOrder |
| pongmute | Ping Spoof | **nothing** |
| ponghold | Ping Spoof | TransactionOrder |
| notickend | False Claim | **nothing** |
| omnisprint back | Omni Sprint | Simulation |
| omnisprint side | Omni Sprint | Simulation |
| LONG reach 3.1 | Reach | Reach, Post, Hitboxes |
| hungersprint | Invalid Sprint | SprintA |
| sneakfast | Motion | Simulation |
| reversestep | Gravity | Simulation |
| nojumpdelay | No Jump Delay, Speed | **nothing** |
| LONG aimassist 6 | Aim | **nothing** |
| scaffold | Block Aim | RotationPlace, Simulation, GroundSpoof |
| scaffoldrot | Motion | Simulation, RotationPlace, GroundSpoof |
| fakelag fight 8t | Fake Lag / Blink | **nothing** |
| tower | Gravity | Simulation, GroundSpoof |
| airplace | Air Place | AirLiquidPlace, PositionPlace |
| fastplace | Air Place, Fast Place | **nothing** |
| LONG autoclick 16 | Clicks, HitBox | Hitboxes, Reach |
| nuker insta | Block Aim, Block Reach, Multi Break | AirLiquidBreak |
| nuker solid | Block Aim, Clicks | PositionBreakA |
| fastbreak .7 | Fast Break | FastBreak, GroundSpoof, Simulation |
| LONG autoclick 22 | Clicks, Reach | Hitboxes, Reach |
| cheststeal | Chest Stealer | PositionPlace |
| cheststeal slow | Chest Stealer | PositionPlace |
| ghosthand | Block Aim, Hits With Chest Open | RotationPlace, PositionPlace |
| chestaura noaim | Block Aim, Hits With Chest Open | RotationPlace, PositionPlace |
| invmove | Auto Totem / Armour, Inventory Move | MultiActionsC |
| autoarmor | Auto Totem / Armour, Inventory Move | MultiActionsC |
| autototem | Auto Totem / Armour, Inventory Move | MultiActionsC |
| derp | Motion | Simulation, GroundSpoof |
| spin 60 | Motion | Simulation, GroundSpoof |
| rot360 | Motion | Simulation, AimModulo360 |
| crystal | Crystal Aura | **nothing** |
| regen pkts | Multi Move, Timer | Timer |
| autopot | Auto Pot, Multi Move, Packet Order | Timer, BadPacketsJ, Post |
| antikb 0 | Velocity | Simulation, AntiKB, GroundSpoof |
| antikb .6 | Gravity, Motion, Velocity | Simulation, AntiKB, GroundSpoof |
| antikbh .8 | Motion | Simulation, AntiKB |
| pkt bigpos | Bad Packets, Multi Move | Timer, CrashA, Simulation |
| pkt nanpos | Crash / Exploit Packet | CrashC |
| solo pierce | Hit Through Wall | Hitboxes |
| pkt creative | Crash / Exploit Packet | CrashB |
| pkt badslot | Crash / Exploit Packet | BadPacketsY, BadPacketsA |
| pkt badclick | Crash / Exploit Packet | MultiActionsC |
| pkt digface | False Claim | BadPacketsL |
| pkt negseq | Crash / Exploit Packet | CrashG, AirLiquidBreak |
| pkt flyabil | False Claim | BadPacketsI |
| pkt respawn | False Claim | **nothing** |
| pkt spectate | False Claim | BadPacketsK |
| pkt wake | False Claim | **nothing** |
| pkt ridejump | False Claim | **nothing** |
| pkt elytra | Elytra | **nothing** |
| pkt paddle | False Claim | **nothing** |
| pkt anvil | Crash / Exploit Packet | ExploitA |
| pkt book | Crash / Exploit Packet | ExploitB |
| pkt bundle | **nothing** | **nothing** |
| pkt tab | Crash / Exploit Packet | CrashH |
| pkt keepalive | False Claim | BadPacketsO |
| pkt tpconfirm | False Claim | **nothing** |
| pkt dupinput | False Claim | **nothing** |
| pkt selfhit | Crash / Exploit Packet | SelfInteract, PacketOrderB |
| pkt ghosthit | No Swing | PacketOrderB |
| new screenaura | Hits With Chest Open | Hitboxes, PositionPlace, RotationPlace |
| new anchor 1t | Anchor Aura | **nothing** |
| new surround 0t | Auto Surround, Block Aim | RotationPlace |
| new stab 12t | Fast Spear Stab | **nothing** |
| new repeatpos | Bad Packets, Multi Move | Timer |
| new brandswap | Client Brand Spoof | **nothing** |
| new skinblink | False Claim | **nothing** |
| new noexplosion | Motion, Velocity | Simulation, AntiExplosion |
| FAIR walk | quiet | quiet |
| FAIR circle | quiet | quiet |
| FAIR fight | quiet | quiet |
| FAIR invwalk | quiet | not run |
| FAIR fight timed | quiet | quiet |
| FAIR circlejump | quiet | quiet |
| FAIR fight 1.8 | quiet | quiet |
| FAIR elytra | quiet | ElytraB, Simulation |
| FAIR boat | quiet | quiet |
| FAIR drop off | quiet | quiet |
| FAIR low jumps | quiet | quiet |
| LONG FAIR fight | quiet | quiet |
| FAIR kb | quiet | quiet |
| FAIR fight kb2 | quiet | quiet |
| FAIR solo nearest | quiet | quiet |
| FAIR aoe fight | quiet | not run |
| FAIR wall | quiet | quiet |
| FAIR step 1 | quiet | quiet |
| FAIR ladder | quiet | quiet |
| FAIR web | quiet | quiet |
| FAIR water top | quiet | quiet |
| FAIR water deep | quiet | quiet |
| FAIR levitation | quiet | quiet |
| FAIR eat | quiet | quiet |
| FAIR bow | quiet | quiet |
| FAIR sneak | quiet | quiet |
| FAIR side | quiet | quiet |
| FAIR back | quiet | quiet |
| FAIR place | quiet | quiet |
| FAIR high fall | quiet | quiet |
| FAIR speed 2 | quiet | quiet |
| FAIR jump boost | quiet | quiet |
| FAIR slow | quiet | quiet |
| FAIR chores | quiet | quiet |
| FAIR new chest then hit | quiet | not run |
| FAIR new anchor 4t | quiet | quiet |
| FAIR new surround 4t | quiet | not run |
| FAIR new stab | quiet | quiet |
| FAIR new windcharge | quiet | quiet |
| FAIR new windcharge idle | quiet | quiet |
| FAIR new tnt | quiet | quiet |
| FAIR aoe slot | quiet | not run |
| FAIR aoe place | quiet | not run |
| FAIR aoe chores | quiet | not run |
