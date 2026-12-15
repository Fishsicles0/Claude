# KitPvP plus: every KitPvP / Practice / duel item from John's guides that we didn't have (Dec 15 2026)

**Patch:** `kitpvp-plus-on-1.55.0.patch`, made against `evadehcf-src-1.55.0.zip` (EvadeHCF 1.55.0).
It applies with no fuzz: from the source root (the folder holding `com/` and `plugin.yml`), run `patch -p1 < kitpvp-plus-on-1.55.0.patch`.
The full patched source is in `evadehcf-src-1.55.0-kitpvp-plus.zip`, and the four new classes are also in `new-files/`.
It compiles clean against paper-api 1.21.11, FAWE 2.16.3, Apollo 1.3.0, DiscordSRV 1.29.0 and PlaceholderAPI 2.11.6. plugin.yml keeps version 1.55.0, so bump it yourself.

**How it fits with 1.56.0:** it never touches EventIslands, SpawnPaste, SelfTest, config.yml, WorldTools or `KpExtras.eventLive()`.
- **KitPvp.java** gets small hooks: a `plus` field and its start-up, `kitOf(Player)`, one Kit of the Week lore line in the kit menu, the custom kill line, the setting filters on the kill and streak broadcasts, `/cosmetics` routing and KpPlus command routing. None of them are near the map-rotation code.
- **KpExtras.java** gets a `plus` field, the Kit of the Week bonus in `onKill`, the daily deal in `openShop`/`buy`, and the 10th-crate bonus in `openCrate`/`preview`.
- **Hub.java** gets new command labels on its ALLOWED list.
- **plugin.yml** gets 6 new commands, added before `permissions:`. The file keeps its CRLF line endings.

## What the 4 PDFs hold (2 are duplicates)
- The 22-page PDF has guide sections 1-8, the 11 sample plugins, and sections 12-14 (competitor research, the feature catalog and more plugin ideas).
- The 16-page PDF is sections 1-8 of the 22-page one, word for word, so it's a duplicate.
- The 6-page PDF is sections 12-14 of the 22-page one, so it's a duplicate.
- The 7-page PDF is an earlier draft of the same guide (sections 1-7 with a plugin roadmap and no code). It's covered by the others.

## Checked against the live code (1.55.0): already there, nothing to build
- Free kits with mastery levels, streaks and bounties with broadcasts (KpBounty), coins, XP and levels, prestige (KpPrestige), daily quests, spawn protection, the anti-spawn-kill rule and the 3 s kill protection.
- Combat tag, an arena with outposts, leaderboards and holograms (kills, level, streak, Hall of Fame), kill effects, a kit preview, ender-chest storage and the duel kit editor (KitEditor).
- Revenge, the [1v1 them] button after a death (X15), the combo counter (X18) and kit stats (X29).
- Practice inside KitPvP: unranked and ranked queues with a widening Elo range, divisions (Bronze to Champion) and tiers (HT1 to LT5).
- More Practice: placements, decay, monthly champions, joining several queues at once, best-of rounds, parties (split and party vs party), FFA, bot practice, the daily Practice Cup, LMS, the 1v1 zone, custom kit codes, spectating, rematch and a fight summary.
- Every 1.8 ladder in the guide: NoDebuff, Debuff, Gapple, Combo, Sumo, Archer, BuildUHC, Classic, Soup and Boxing. BedFight, Bridges, Spleef and SkyWars were removed by John.
- The menus to join it all: the hotbar Duels gem, /queue and the DuelBoard hologram.

## Built here (all free, all earned, nothing changes a fight)
| Guide item | What it does | Commands |
|---|---|---|
| One profile for both modes (3.3, 13 "profile pages") | One card with the KitPvP stats (K/D, assists, streak, combo, most-played kit), Practice (rating, division, the top 6 ladders with tier and W/L, FFA, Cup wins), HCF (kills and deaths this map, team), level, prestige, worn title, achievements, KitPvP playtime and coins. Works on other players too. | `/profile [name]` |
| Leaderboards: KDR, playtime (3.2) | Adds 9 boards: kills, KDR (needs 50+ kills), best streak, best combo, assists, duel wins, FFA kills, KitPvP playtime and most achievements. Each shows your own rank. | `/leaderboards [board]`, `/lb` |
| Settings menu (13 GUIs) | Lets you turn off other players' kill lines, streak news, other players' projectile trails, titles in chat, achievement news and the daily reward line. Duel requests can be switched here too. It only changes what you see. | `/settings` |
| Achievements + titles (13 Progression) | 30 achievements across KitPvP, levels and Practice (kills, streaks, combos, assists, every kit, mastery, levels 10/50/100, prestige 5, 10 h played, duel wins, duel win streak, Gold/Diamond/Master division, 5 ranked ladders, FFA kills, Cup win). They pay coins, the big ones also give a key, and 22 give a chat title. They read the stats we already keep, so past play counts right away: one summary line on first login, no spam. | `/achievements [name]`, `/titles` |
| Cosmetics: death messages, trails, titles (3.2; plan X14) | A coin shop with 8 kill messages (your line in chat when you get a kill), 8 projectile trails (arrows, pearls, splash potions) and 7 titles. Prices run from 300 to 2,500 coins. You buy each once and keep it. The level-unlocked kill effects stay as they were, and `/cosmetics` now opens a menu with all four. | `/cosmetics`, `/kpcosmetics` |
| Weekly quests (3.2) | Three bigger goals every Monday at 00:00 ET, from a pool of 8 (60/100 kills, 25 assists, 10/20 duel wins, 30 FFA kills, 2,500 XP, 3 h played). Each pays 150 coins and a Rare key, and doing all three adds an Epic key. Progress is counted from your stats, so it needs no hooks. | `/weekly` |
| Kit of the Week (plan X16) | One of the 7 kits gives +25% coins and XP on kills, rotating every Monday through every kit. It's shown on the kit menu, in /weekly and on arrival. Staff can force a kit with `kitpvp-plus.kit-of-the-week: <id>` or turn it off with `kitpvp-plus.kit-of-the-week-enabled: false`. | `/kotw` |
| Daily login key (13 Keys) | Your first KitPvP visit each ET day pays 20 coins, plus 5 more for each day in a row, up to 60. Every 7th day adds a Rare key and every 30th an Epic key. Miss a day and it resets. This is separate from HCF's /daily. Turn it off with `kitpvp-plus.login-streak: false`. | `/kpdaily` |
| Pity counter (13 Keys) | Every 10th crate of a kind also gives the next key up (a Legendary gives 500 coins). The crate preview shows how many crates are left to go. | crates |
| Rotating daily shop (13 Shops) | One KitPvP shop item a day is 30% off, the same for everyone. | `/kpshop` |

The config keys are optional and the defaults are on, so config.yml is untouched. Data lives in the new `plugins/EvadeHCF/kitpvp-plus.yml`, saved through SafeStore.

## "Test both, keep the better one": the guide's sample plugins vs ours
I compared them by reading their code, not by installing them. As printed they don't build: the code is wrapped mid-word by the PDF, and the guide itself says to "expect minor fixes on first build".
| Sample | Its version | Ours | Keep |
|---|---|---|---|
| EvadeKits | A 27-slot menu with permission ("rank") kits and a 5 s cooldown. `/kiteditor` is declared but never written, and it clears your whole inventory. | 7 free kits with mastery, preview, auto-kit and refill on kill, plus KitEditor for duel layouts | **Ours** |
| EvadeStats | One stats.yml per world, with the streak kept in memory only. It broadcasts every 5 streak to the whole server and has no farm or alt check. | kitpvp.yml with assists, combo and per-kit stats, same-IP and repeat-kill farm protection, and now 9 boards | **Ours** |
| EvadeCosmetics | 3 kill effects, sold through permissions and lost on restart | 9 level kill effects plus this shop's messages, trails and titles, all saved | **Ours** |
| EvadeQuests | 2 fixed daily quests kept in memory (gone on restart). It pays through an `eco` command we don't have and counts block breaks, which KitPvP doesn't allow. | 3 daily quests (KpExtras) plus 3 weekly ones here, saved | **Ours** |
| EvadeHub `/queue` | `mvtp` into the KitPvP world | Real ranked and unranked queues | **Ours** |
None of the sample jars should be installed.

## Left out on purpose
- **"Perks and passives with caps" (3.2).** Any combat perk bought with coins means players who have grinded longer win more 1.8 fights, which breaks the nothing-pay-to-win rule. I didn't build it. If John wants it, it would have to be perks that don't touch combat.
- **Rank kits, battle pass, partner items.** These break John's rules.
- **Map vote and rotation, hourly KitPvP events.** They belong to 1.56.0 and the events thread.
- **The X30 kit balance tweaks.** They wait for John.
- **A Practice NPC on the island.** It's covered by the hotbar Duels gem, /queue and the DuelBoard. A new NPC spot would need checking against the spawn decor rules first.

## Tested (local Paper 1.21.11 build 133 + FAWE 2.16.3 with the real kitpvp/agora schematics, mineflayer bots on separate 127.0.0.x addresses so the same-IP farm rule lets kills count; `bot-test.log`)
- **Achievements:** a bot with seeded old stats (320 kills, best streak 12, combo 11, 60 duel wins, NoDebuff 1320 Elo) unlocked exactly the 13 expected achievements in one summary line, with +1,195 coins and 4 Rare + 1 Epic keys. A live 15-hit combo unlocked the 3 combo achievements with a title and a sound.
- **Profile, leaderboards, settings, titles, /weekly, /kpdaily, /kpshop and the cosmetics menus** all opened with the right data. The KDR board showed `#1 Vet 3.20`. `/profile Vet` worked from the hub.
- **Shop:** bought a kill message (300), a trail (1,000) and a title (800), and the coins went down to match. The daily deal showed "Strength I 150 → 105 (30% off)".
- **Kill line:** a real kill printed "Bravo was sent to the shadow realm by Alpha (10.0❤)". The victim saw it, and a third player with Kill messages turned off didn't.
- **Kit of the Week:** a kill with Fighter paid 6 coins instead of 5, and Kills went to 1.
- **Titles in chat:** the console shows `[Warrior] <Vet> gg from vet`, and taking the title off removes it straight away.
- **Pearl trail:** the thrower got end_rod particles.
- **10th-crate bonus:** opening 10 Common crates gave "LUCKY 10TH CRATE: Rare Key" on the 10th.
- **Login streak:** with yesterday's date and a 6-day streak set, the next visit gave "+50 coins and a Rare Key (day 7 in a row)". The data survived 3 restarts.
- **/hcf selftest:** 546 pass, 42 fail. All 42 fails are HCF-world builds that the blank local rig doesn't have (NPCs, KOTH zones, Stairway, Conquest) and none are KitPvP. Re-run it on the live server after applying.
- **Not tested:** what other players see when a title is hidden for them (the bots can't render chat decorations, though the console showed the title), weekly quest completion (it would need 60+ real kills, but the counting was checked at 0 and 1), and a 30-day Epic login key.
