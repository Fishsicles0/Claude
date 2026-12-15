# Evade Network: faster server, same gameplay (Dec 15)

Read from the live files in project files (server.properties, paper-global.yml, paper-world-defaults.yml,
latest.log, plugin list). Paper is already well tuned (Alternate Current redstone, optimize-explosions,
max-entity-collisions 2, entity save limits, sync-chunk-writes off). These are the wins left, biggest first.
All are config only and reversible. Measure before/after with `/spark tps` and `/spark profiler --timeout 120`.

| # | Change | Where | Why |
|---|---|---|---|
| 1 | Pregenerate every world: `/chunky world world`, `/chunky radius 1100`, `/chunky start` (then `world_nether` r 550, `world_the_end` r 450, `kitpvp`, `lobby`) | Chunky (installed) | Generating chunks while people explore is the biggest source of lag spikes on a 2000 border. Run it before launch, when nobody is on. |
| 2 | `simulation-distance=6` (was 10) | server.properties | Mobs, crops and redstone tick in a radius around each player. 6 instead of 10 ticks about 2.5x fewer chunks. PvP and raids are unaffected (they happen right next to you). |
| 3 | `view-distance=8` (was 10) | server.properties | Fewer chunks sent and kept loaded per player. Players see 128 blocks, plenty for HCF; Evade Client/Lunar can still fake more. |
| 4 | `spawn-limits: monster: 50` (default 70) and `despawn-ranges: monster: hard: 96` | paper-world-defaults.yml `entities.spawning` | Fewer idle mobs. Grinding still works: spawners aren't affected by spawn limits. |
| 5 | `alt-item-despawn-rate: enabled: true, items: {cobblestone: 300, netherrack: 300, cobbled_deepslate: 300}` | paper-world-defaults.yml `entities.spawning` | Raid/mining junk on the floor despawns after 15 s instead of 5 min. |
| 6 | `merge-radius: item: 3.5, exp: 4.0` | spigot.yml `world-settings.default` | Fewer item and XP-orb entities after fights and grinding. |
| 7 | `tick-rates: container-update: 1` → keep; `grass-spread: 4` → keep; add `behavior: villager: validatenearbypoi: 60` | paper-world-defaults.yml | Villagers aren't used; this stops them scanning blocks every tick if any spawn. |
| 8 | Remove **Plan** if nobody reads it | plugins | It writes every session to a database and runs a web server. Discord's status card, /online, /player and spark cover what Plan shows. (Keep it if John uses its website.) |
| 9 | Aikar's flags in the Apex startup line: `-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseIntervalMillis=100 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1` with `-Xms` = `-Xmx` | Apex panel, Startup | Shorter garbage-collection pauses (the micro-stutters in fights). Apex often has a "use Aikar's flags" toggle. |
| 10 | Check the LibertyBans command clash: the boot log says `/ban /mute /kick /unban /unbanip` already existed when LibertyBans tried to register them | test `/ban` in game; if it isn't LibertyBans, alias them in commands.yml to `libertybans:ban` etc. | Otherwise staff may run the built-in or Essentials command and those bans won't show in LibertyBans history. |

Don't touch: `entity-broadcast-range-percentage` (players must see each other far away in PvP), anti-xray, OldCombatMechanics, Matrix.
