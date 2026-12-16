# EvadeHCF changelog (player-facing; posted in #changelog by version)

## 1.62.2 | Store delivery hardening
- Store orders that can't be delivered alert staff once instead of every 30 seconds.
- Player names on store orders are looked up off the main thread (no lag spike for names that never joined).

## 1.62.1 | Fixes
- The Totem never goes up on a faction's claim, a road or a build.
- Glowstone Mountain picks bare Nether away from builds, and staff can place it by hand.

## 1.62.0 | End of the World and more
- End of the World now has a real finale: the border closes in toward spawn, then a capzone opens at the middle of spawn. Hold it for 30 minutes to win the map.
- New events: Totem and Mini Totem. Every block breaks in one hit, and the team that breaks the last block wins.
- The PvP timer for new players is now 1 hour.
- Glowstone Mountain in the Nether can be mined again.
- Splash Poison, Slowness and Weakness are capped at level I and a short time.
- Piglins no longer trade ender pearls or Fire Resistance potions.
- New free Fishing kit (/kit fishing): a rod and food, every 2 hours.
- /kit layout: arrange every HCF kit once and its items always land in your slots.
- Store cosmetics work in game: ranks, chat colours, trails, kill effects, tags and join messages (/perks). Nothing on the store affects a fight.

## 1.61.0 | Big HCF update
- Loot protection: when you get a kill, only your team can pick up the drops for 5 seconds.
- /f menu: your whole team in one menu (members, home, claim, map, focus, rally, invite and more).
- The sidebar counts down to the end of the map once the date is set, and /settings lets you hide each part of the sidebar.
- New HCF tab list with your faction, your location, the Faction Top and your team (needs the new TAB layout).
- Distance markers on the edges of all 4 roads every 250 blocks.
- Ore Mountain: a dome of ores in the overworld warzone that refills every 45 minutes.
- The End is now reached through 4 End portals out on the map, one in each quadrant.
- New events: Kill the King, and a weekly Dragon Fight in the End (Sundays 3 PM ET) for faction points, keys and shards.
- Winter event until January 6: a Present for every hour played and a Hub Snowball Fight every evening at 7 PM ET. Presents hold winter-only cosmetics.
- Spawner crowbars (Merchant, 200 shards): lift a spawner and place it in your own claim (8 per claim).
- /mentor pairs new players with experienced ones. The mentor gets 30 shards when the new player reaches 2 hours.
- After a death with an empty inventory you get stone tools, food and torches (every 30 minutes).
- A new player record gives everyone online a Common Key.
- Turtle Master and Slow Falling potions are off on HCF, like Strength II and Invisibility.
- Shulker boxes are off on HCF. Village iron golems no longer spawn, so golem farms don't work.
- Hoppers, observers and pistons are capped per chunk. No more rain on the HCF map.
- The F-Top board at spawn now shows the top 3 KOTH cappers too.
- /server hub works again.

## 1.60.7 | Nether Outpost
- The Nether KOTH is now the Nether Outpost, a much bigger blackstone citadel: a walled plaza with four gates, a pillared pavilion with a glowing chandelier, basalt obelisks, four tall crimson spires and a raised 9x9 cap square (Nether plain, 110, 110).
- Take it like the End Outpost: stand in the cap square alone with your team for 60 seconds (+3 faction points). While your team holds it, the whole team has a Farm Boost: +25% drops and XP from spawner mobs and +25% nether wart. Lose the outpost and the boost stops. /outpost shows both outposts.
- No AFK farming: a hold on either outpost (End or Nether) runs out 60 minutes after the capture. The rewards stop, the outpost is free again, and that team has to wait 15 minutes before it can take it back. The sidebar shows how long the hold has left.

## 1.60.6 | Staff keep fly, warps from your claim
- Staff keep their game mode and /fly when they change worlds, teleport to someone in another world, or log back in, and take no fall damage for 15 seconds after either.
- /warp now also works from inside your own team's claim (still 3 seconds standing still, still blocked in combat).

## 1.60.5 | End Outpost and Nether farm boost
- The End is about points and shards: the KOTH square in the End is now the End Outpost. Stand in it alone with your team for 60 seconds to take it (+3 faction points). While you hold it, every 5 minutes your team gets +1 faction point and each member in the End gets 2 shards. Another team in the square pauses the capture. /outpost shows who holds it.
- The Nether is about grinding: winning the Nether KOTH gives your whole team a 60-minute Farm Boost: +25% drops and XP from spawner mobs and +25% nether wart. KOTH points still count.
- The End KOTH area is rebuilt bigger: a walled plaza with four gates, a pillared pavilion, a beacon and a raised 9x9 cap square.

## 1.60.4 | Nether exit gates
- Two decorated walk-in exit gates far out in the Nether: off the east road (x 433, z 50) and off the west road (x -497, z -50). Walk in to go back to the HCF spawn; not while combat-tagged. /spawn still works too.

## 1.60.3 | Combat wall on every spawn
- The red combat-tag wall now follows the real safezone edge in every world: the overworld spawn, the Nether spawn hall and the End arrival platform.

## 1.60.2 | Spawn portal polish
- The Nether and End gate signs sit higher, and the portal panes no longer glow through walls.
- Fixed: the Nether gate sign was removed on every restart by the old Duel Arena cleanup.
- Fixed: on servers with an older config, the spawn Nether gate dropped players on the Nether roof.
- Fixed: nether wart didn't replant when staff harvested it.
- The Nether border is the end of the map (radius 1136) even on older configs.

## 1.60.1 | Events stay in their realm
- HCF events and news (KOTH, Conquest, Citadel, tournaments, bounties, care packages and more) now only show to players on HCF, and KitPvP arena events only to players in KitPvP. The Hub sees neither. Server-wide news like votes and playtime ranks still goes to everyone.
- Fixed: /hcf grinders build found no roads on servers with an older config.

## 1.60.0 | A new Nether and a new End
- The End is a whole new map: a floating island with a safe End Spawn platform, a bridge down to the island, enderman and creeper spawners all over it, and the End KOTH on its own island to the east.
- The End KOTH takes 5 minutes to cap. The winning team gets Speed III for 20 minutes, and it comes back after milk, death or logging out until the time is up.
- Leave through the exit portal at the south tip of the island. It drops you at the end of a random road, as before.
- The End can't be built in, mined or claimed. The End Spawn platform is a safezone.
- The End's spawners run at the same speed as every other grinder.
- /warp now lists the Nether Gate and End Gate too, and takes short names: /warp nether, end, crates, hof, spawn, shop, koth.
- Nether grinders line the roads: blaze arenas down the north road, magma cube arenas down the south road (/hcf grinders build).
- The whole Nether is no-claim and no-mine. Only ripe nether wart can be broken, and it replants itself.
- Four nether wart farms, one beside each Nether road about 850 blocks out (/hcf warts build). Farm wart grows back in 2 minutes.
- Outposts in the Nether: Strength (east road), Speed (west road) and Fire Resistance (north road), about 600 blocks out. Stand on one for 1 minute to take it and your team gets that effect at level I for 10 minutes. They don't stack: one Nether outpost per team at a time.
- KitPvP crate items now go straight into your inventory (dropped at your feet if it's full) instead of your loot bag. Picking a kit keeps them.
- The Nether is a brand new map: a walled spawn hall, four long roads, fortresses with blaze spawners all the way out, and magma cube grinders.
- New walk-in Nether and End gates on the spawn plaza. Walk through to go; the Nether spawn hall's portal brings you back to the gate.
- The Nether KOTH has moved to 110, 110, off the south road.
- The Nether spawn hall is a safezone and the rest of the Nether is warzone, roads included.

## 1.59.1 | Your map, new events and chat cards
- New /recap: your map so far. Kills, deaths, best streak, damage dealt, ores mined, event wins, KOTH caps and time played.
- Class stats: kills, deaths and time worn for every class. /stats shows your best class this map.
- /recap top shows the map's best players, from top killer to best Bard.
- When the End of the World starts, everyone gets their final map card, and the highlights go to Discord.
- Bards now see a faint gold ring at the 20-block range of their effects, and how many teammates are inside it.
- Big raids get a short recap in game and on Discord when they end. It names the teams, never the coordinates.
- Hover over a name in chat to see that player's rank, team, DTR, K/D and KitPvP level. Click it for their stats.
- Back after two weeks away? You get a Common key and the latest patch notes.
- New events: Kill Confirmed (dog tags), Egg Hunt (in the warzone) and the Warzone Boss.
- New /refer: in your first day, name the friend who brought you. After 5 hours of play you both get a Common key.
- Event wins now say how many kills the fight had, how long it lasted and who the top fighter was, in game and on Discord.
- Skipped events now say why they were skipped.
- Fixed: our own links (like the Discord invite) were held by the chat filter after a config reload.
