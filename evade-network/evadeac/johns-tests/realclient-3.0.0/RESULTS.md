# EvadeAC 3.0.0 and Grim 2.3.75, same tests

EvadeAC gave an alert in **123 of 124** cheat tests, Grim in **106 of 124**. Fair play: EvadeAC stayed quiet in 32 of 32 tests, Grim in 30 of the 31 it ran.

- EvadeAC gave no alert for: pkt bundle.
- Grim gave no alert for: autoblock 1, timer 0.7, fakelag 8t, pongmute, notickend, nojumpdelay, LONG aimassist 6, fastplace, fakelag fight 8t, crystal, pkt respawn, pkt wake, pkt ridejump, pkt elytra, pkt paddle, pkt bundle, pkt tpconfirm, pkt dupinput.
- `pkt bundle` is a broken packet the server itself disconnects at once.

Read this with care. We wrote the cheats ourselves and EvadeAC was tuned on them, so these numbers favour EvadeAC. To balance that, Grim got two full runs and counts as catching a cheat if it flagged anything in either one, with its default settings. Grim also blocks some cheats without a flag, which is not counted here. Only three players were online, all on Minecraft 1.21.11. Tests whose setup turned out to be wrong were repeated on both. EvadeAC's column joins one full run with reruns after the last fixes, so not every test ran on the very last build.

The table shows up to three alert names per test. "pkt" tests send one kind of broken packet, "LONG" tests run two minutes, "FAIR" tests use no cheat at all.

| Test | EvadeAC 3.0.0 | Grim 2.3.75 |
|---|---|---|
| speed 1.05 | Motion | Simulation |
| speed 1.3 | Motion | Simulation |
| airspeed 1.1 | Motion | Simulation |
| glide 1 | Gravity | Simulation, GroundSpoof |
| aura 3 | Aim, Motion | Simulation, AntiKB, Reach |
| fly 1 | Fly, Gravity | Simulation, GroundSpoof |
| auralock 3 | Aim, Trigger Bot | Reach |
| highjump 1.2 | Gravity | Simulation |
| aurawall 4.5 | AI: Kill Aura, Aim, Motion | Simulation, AntiKB, Reach |
| airjump 1 | Gravity | Simulation, GroundSpoof |
| auracrit 3 | Aim, Gravity, Kill Aura | Simulation, Timer, Post |
| strafe 1 | Motion | Simulation |
| aurasnap 3 | Aim Snap, Motion | Hitboxes, Reach |
| fastfall 1 | Gravity | Simulation, GroundSpoof |
| aurapost 3 | Aim, HitBox, Motion | Hitboxes, Post, Reach |
| spider | Gravity | Simulation |
| multiaura 1 | Aim, Ghost, HitBox | Hitboxes |
| bhop 0.45 | Motion | Simulation |
| tpaura 1 | Aim, Gravity, HitBox | Timer, Simulation, Post |
| bhop 0.32 | Motion | Simulation |
| critspacket 1 | Gravity, Kill Aura, Motion | Timer, Simulation, GroundSpoof |
| longjump | Gravity, Motion | Simulation, GroundSpoof |
| step 1 | Gravity | Simulation |
| superkb 1 | Bad Packets, Super Knockback | Simulation, BadPacketsF, Hitboxes |
| step 2 | Gravity | Simulation |
| keepsprint 1 | AI: Trigger Bot, Keep Sprint, Trigger Bot | Simulation, Hitboxes, Reach |
| nofall | No Fall | GroundSpoof |
| groundtrue | Motion, No Fall | Simulation |
| hitbox 0.4 | AI: Trigger Bot, HitBox, Reach | Hitboxes, Reach |
| antihunger | Gravity, Motion | Simulation, GroundSpoof |
| noslow eat | No Slow | NoSlow |
| noslow bow | No Slow | NoSlow |
| hitbox 0.15 | AI: Trigger Bot, Reach | Hitboxes, Reach |
| noweb | No Web Slowdown | Simulation |
| attrswap 1 | Slot Swap in one tick | Simulation, AntiKB, Hitboxes |
| jesus | Gravity, Motion | Simulation |
| waterspeed 1.2 | Motion | Simulation |
| macedmg 1 | Gravity, Kill Aura, Motion | Timer, Simulation, Post |
| fastladder | Fast Ladder | Simulation |
| autoblock 1 | Attack While Using Item, Motion, Trigger Bot | **nothing** |
| nolevitation | Gravity | Simulation |
| keepsprint 1.8 | Keep Sprint | Simulation, Hitboxes, Reach |
| creativefly | Fly, Gravity, Motion | Simulation, GroundSpoof |
| elytrafly | Elytra | Simulation, GroundSpoof, ElytraB |
| elytraboost .05 | Elytra | Simulation, ElytraB, AntiKB |
| reach 3.1 | Packet Order, Reach | Post, Reach, Hitboxes |
| reach 3.2 | Packet Order, Reach | Reach, Post |
| boatfly | Vehicle | Simulation |
| boatspeed | Vehicle | Simulation |
| phase | Motion, Phase / NoClip | Simulation |
| reach 3.5 | Reach | Reach, Post, Hitboxes |
| vclip 3 | Gravity | Simulation, GroundSpoof |
| hclip 4 | Motion, Speed | Simulation |
| timer 1.05 | Timer | Timer, Simulation, GroundSpoof |
| timer 1.3 | Timer | Timer, Simulation |
| LONG aurasmooth 3 | AI: Kill Aura, Reach, Trigger Bot | Reach |
| timer 0.7 | Slow Timer | **nothing** |
| blink 20t | False Claim, Multi Move, Timer | Timer, Simulation, BadPacketsN |
| LONG trigger 1 | AI: Trigger Bot, Trigger Bot | Hitboxes, Reach |
| fakelag 8t | Fake Lag / Blink | **nothing** |
| pingspoof | Ping Spoof | Simulation, TransactionOrder, Timer |
| pongdrop | Ping Spoof | TransactionOrder |
| LONG trigger 1.8 | AI: Trigger Bot, Reach, Trigger Bot | Hitboxes, Reach |
| pongmute | Ping Spoof | **nothing** |
| ponghold | Ping Spoof | TransactionOrder |
| notickend | False Claim, Ping Spoof | **nothing** |
| omnisprint back | Omni Sprint | Simulation |
| omnisprint side | Omni Sprint | Simulation |
| hungersprint | Invalid Sprint | SprintA |
| sneakfast | Motion | Simulation |
| LONG reach 3.1 | Packet Order, Reach | Reach, Post, Hitboxes |
| reversestep | Gravity | Simulation |
| nojumpdelay | No Jump Delay, Speed | **nothing** |
| scaffold | Block Aim | RotationPlace, Simulation, GroundSpoof |
| scaffoldrot | Motion | Simulation, RotationPlace, GroundSpoof |
| LONG aimassist 6 | Aim | **nothing** |
| tower | Gravity | Simulation, GroundSpoof |
| airplace | Air Place | AirLiquidPlace, PositionPlace |
| fastplace | Air Place, Fast Place | **nothing** |
| fakelag fight 8t | Fake Lag / Blink | **nothing** |
| nuker insta | Block Aim, Multi Break, Nuker | AirLiquidBreak |
| nuker solid | Block Aim, Hidden Face Click | PositionBreakA |
| fastbreak .7 | Fast Break | FastBreak, GroundSpoof, Simulation |
| LONG autoclick 16 | Clicks, Reach | Hitboxes, Reach |
| cheststeal | Chest Stealer | PositionPlace |
| LONG autoclick 22 | Clicks | Hitboxes, Reach |
| cheststeal slow | Chest Stealer | PositionPlace |
| ghosthand | Block Aim | RotationPlace, PositionPlace |
| chestaura noaim | Block Aim | RotationPlace, PositionPlace |
| invmove | Auto Totem / Armour, Inventory Move | MultiActionsC |
| autoarmor | Auto Totem / Armour, Inventory Move | MultiActionsC |
| autototem | Auto Totem / Armour, Inventory Move | MultiActionsC |
| derp | Motion | Simulation, GroundSpoof |
| spin 60 | Motion | Simulation, GroundSpoof |
| rot360 | Motion, Yaw Wrap | Simulation, AimModulo360 |
| regen pkts | Multi Move, Timer | Timer |
| crystal | Crystal Aura | **nothing** |
| antikb 0 | Velocity | Simulation, AntiKB, GroundSpoof |
| autopot | Auto Pot, Multi Move, Packet Order | Timer, BadPacketsJ, Post |
| antikb .6 | Gravity, Motion, Velocity | Simulation, AntiKB, GroundSpoof |
| antikbh .8 | Motion | Simulation, AntiKB |
| pkt bigpos | Bad Packets, Multi Move | Timer, CrashA, Simulation |
| pkt nanpos | Crash / Exploit Packet | CrashC |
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
| FAIR walk | quiet | quiet |
| FAIR circle | quiet | quiet |
| FAIR fight | quiet | quiet |
| FAIR circlejump | quiet | quiet |
| FAIR fight timed | quiet | quiet |
| FAIR fight 1.8 | quiet | quiet |
| FAIR elytra | quiet | ElytraB, Simulation |
| FAIR boat | quiet | quiet |
| FAIR drop off | quiet | quiet |
| FAIR low jumps | quiet | quiet |
| LONG FAIR fight | quiet | quiet |
| FAIR kb | quiet | quiet |
| FAIR fight kb2 | quiet | quiet |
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
| FAIR invwalk | quiet | not run |
