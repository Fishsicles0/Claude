# The new HCF End (John's uploaded End, Dec 16) + EvadeHCF 1.60.0

John's upload `world_the_end.rar` was a 1.8 world (2020/2021). It has been converted to 1.21.11 on a Paper 1.21.11-133 test server.
Nothing in the map was changed. The island is made of spruce bark (1.8 log id 17), and it looked the same in 1.8.

## What's in the map (world coordinates, End)
- **End Spawn**: a round stone platform at the north end, centre -22, 60, -91, with a beacon under the floor. A bridge runs south to the island.
- **Main island**: x -112..95, z -108..125. It has paths, trees, glass "rivers", and 46 spawners in pits (33 enderman, 13 creeper).
- **End KOTH**: an island to the east, joined by a bridge. A plaza with four trees has a red wool ring in the middle (x 128..134, z 73..79, floor y 55).
- **Exit**: a small walled pad at the south tip. Its 3x3 pool (x -10..-8, y 55, z 122..124) was water and becomes End portal blocks.
- Previews: previews/end-map-top.png, end-spawn.png, end-koth.png, end-exit.png (real 1.21.11 textures). Full map as a schem: end-map-all.schem (min -128, 0, -128).

## EvadeHCF 1.60.0 (on top of 1.59.1)
- `end-map:` config (on by default): no code-built End plaza, bridge, pad or vanilla exit fountain.
- Arrival from any End portal: the platform (-22, 60, -91, facing the bridge). The vanilla obsidian square at 100, 48, 0 is never made.
- End Spawn platform (x -33..-9, z -101..-81) = safezone. The rest of the End = no-build warzone: no mining, no placing, no explosion damage.
- The Nether and the End can't be claimed (claims are overworld only now; before, a claim made while standing in the End landed on the overworld at the same x/z).
- The End KOTH zone "End" moves to the ring automatically. `koth.zones.end`: 5-minute cap, prize = **Speed III for the whole winning team for 20 minutes**. It comes back after milk, death or logout until the time is up. It only applies on the HCF map, shows on the sidebar as "Speed III 19:42", and survives restarts (teambuffs.yml). There are no keys, shards or loot for this KOTH, but team KOTH points still count (John's card: End KOTH only; other KOTHs unchanged).
- The pool becomes End portal blocks. Leaving drops you at the end of a random road, as before. Fixed: on a player's first exit (end credits) the portal event never fired, so they landed at spawn. Touching the exit portal now counts for 10 minutes.
- The map's spawners are set to the server's grinder speed (grinder.* config) as their chunks load.
- On first start, a live config.yml without these sections gets `end-map` and `koth.zones.end` copied in, with a console line saying so.
- The self-test has 7 new End map checks.
- Source: branch `claude/project-thread-pamcz1`. Diff vs 1.59.1: evadehcf-1.60.0-end-map-on-1.59.1.patch. Player changelog: top of evade-network/evadehcf/CHANGELOG.md.

## Install (server thread only; merge with the Nether work into ONE EvadeHCF jar)
1. Stop the server. Rename the live `world_the_end` to `world_the_end-old-vanilla` as the rollback.
2. Unzip world_the_end-1.21.11.zip into the server root, giving `world_the_end/` with level.dat and DIM1/. Check the SHA-256 in SHA256SUMS.txt.
   level.dat is already set: dragon fight off (killed, no scan), mob_griefing off, fire spread off. It has no player data.
3. Replace the EvadeHCF jar with the merged jar (or EvadeHCF-1.60.0.jar if the Nether work isn't merged yet; never two EvadeHCF jars).
4. Start. The console should say: `Dimensions: End map: arrival -22 60 -91, exit pool 9 portal blocks, KOTH End ok`.
5. Run `/hcf selftest`. All "End map:" lines should PASS.
6. Decor thread's spawn gates: set `spawn-portals.end-world: world_the_end` and `spawn-portals.end: "-22 60 -91 0"`.
Rollback: stop, swap the folders back, put the old jar back, and set `end-map.enabled: false`.

## Tests (Paper 1.21.11 + FAWE 2.16.3 test server, mineflayer bots)
- endmap.js: 15/15 (endmap-test-results.txt). It covers the portal in, landing on the platform, the arrival message, no breaking, spawner speed, the 5:00 cap, Speed III for the capper and a teammate elsewhere and none for another team, no loot, coming back after effect clear, and the exit portal landing on a road at 319, 0 while keeping the speed.
- Self-test: 635 pass / 30 fail. 1.59.1 on the same test server has the same 30 fails, all from the bare test server (no spawn build, no NPCs, no rotation schems).
- Bot note: mineflayer treats End portal blocks as solid. The tests mark them as empty and answer the end-credits screen.
