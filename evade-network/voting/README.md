# Evade Network voting sites (Dec 15 2026)

All free. You make the accounts; votes never cost players anything, and rewards stay small (nothing you can buy).

## 1. Sites to list on (biggest first)

| # | Site | Why | Votifier |
|---|------|-----|----------|
| 1 | https://minecraft-mp.com | Biggest list (~2.7M visits/month) | v1 key |
| 2 | https://minecraftservers.org | ~1.85M visits/month | v1 key or v2 token |
| 3 | https://minecraft-server-list.com | ~1.4M visits/month | v1 key |
| 4 | https://www.planetminecraft.com/servers/ | Huge community site, needs a PMC account | v1 key |
| 5 | https://topg.org/minecraft-servers | Big multi-game list | v1 key |
| 6 | https://minecraft-server.net | Mid-size, quick approval | v1 key |
| 7 | https://topminecraftservers.org | Mid-size | v1 key |
| 8 | https://minecraft.buzz | Newer, PvP-heavy audience | v1 key |

Start with 1 to 5. Most lists reset votes on the 1st of each month and delete servers with low uptime, so list only once the server stays up. Vote bots break every site's rules: never buy or fake votes.

## 2. What to paste on every site

- **Server name:** Evade Network
- **IP:** play.evadenetwork.com  (port 25565; the old play.evadeclient.com still works too)
- **Version:** 1.21.11 (players can join on 1.7 to 26.4)
- **Website:** https://evadenetwork.com
- **Discord:** https://discord.gg/KPJ3TwpQdm
- **Country:** United States
- **Banner:** banner-468x60.gif (animated, 68 KB) or banner-468x60.png. 468x60 is the size most lists use. If a site takes a bigger banner, use banner-936x120.png (same art, twice as sharp).
- **Tags/categories:** HCF, Factions, KitPvP, PvP, Duels, 1.8 PvP, Events, KOTH, Teams, Ranked

**Short description (one line):**
> Old-school 1.8 PvP: HCF with 5-man teams, KitPvP with ranked duels, weekly events. No pay-to-win, ever.

**Long description:**
> ⚔ EVADE NETWORK ⚔
>
> A PvP network built for players who actually want to fight. Old 1.8 combat on a modern server, three ways to play, and nothing for sale that makes you stronger.
>
> HCF: 5-man teams, a huge spawn with a Citadel hidden under a mountain, KOTH, Conquest, raiding, deathbans and a real end of the world every map.
>
> KitPvP: 15 kits, ranked and casual duels, arena events like Hardpoint, Kill Rush and Gold Rush, weekly quests, Kit of the Week, achievements and titles. The map swaps every two weeks.
>
> Fair play: no pay-to-win, no paid ranks, no loot boxes for money. Playtime ranks are cosmetic only. Active staff and anti-cheat.
>
> Join: play.evadenetwork.com  |  Discord: discord.gg/KPJ3TwpQdm
>
> Vote every day with /vote for a free Common Key and coins.

## 3. Votifier (once, on the server)

1. Install **NuVotifier** (free, open source). Tested build: `nuvotifier-bukkit-3.3.6-dist.jar` from the maintained NuVotifier fork on Modrinth (https://modrinth.com/plugin/azuvotifier, release 3.3.6, Nov 2025; SHA-512 starts `913f62da2f8d6867`). The original GitHub release (2.7.3) is older and was not tested here. Use only one of them, downloaded from those pages.
2. Votifier needs its own open TCP port (it can't share 25565). In the Apex panel look for an extra/additional port; if there's none, open an Apex ticket: "Please allocate one extra TCP port for NuVotifier on my server." Put that number in `plugins/Votifier/config.yml` (`port:`), host `0.0.0.0`, then restart.
3. Copy the public key from `plugins/Votifier/rsa/public.key` (one long line) into each site's Votifier box, with IP `104.193.178.28` (or play.evadenetwork.com) and the Votifier port. For minecraftservers.org you can use the v2 token from `config.yml` instead.
4. Press each site's "Test vote" button. A working vote shows in console, in chat, and in Discord #milestones.

**Tested Dec 15** on a copy of the server (Paper 1.21.11 + NuVotifier 3.3.6 + EvadeHCF 1.57.0 + FAWE): a v1 key vote and a v2 token vote both arrived, and each gave the Common Key with the chat broadcast.

## 4. What already happens on a vote (no new code)

- EvadeHCF (KitPvP): Common Key + 25 coins, broadcast in chat.
- EvadeDiscord: post in #milestones. Keep its `votes.reward-commands` EMPTY, or players get rewarded twice.

## 5. Gaps (need code, ask John first)

- `/vote` is taken by community polls; with no poll running it just says "There's no vote running". It should list the voting links.
- No vote streaks, monthly top voter, vote party, or "you haven't voted today" reminder.
- A vote for a name that never joined makes a blank player entry; offline votes should be kept until they join.
