# EvadeDiscord

Evade Network's own Discord bridge (free, our code). It runs on **DiscordSRV's bot connection**, so it is
the same Evade Network bot and needs no second token. Built from John's "Minecraft Server + Discord
Integration Guide" (Dec 15 2026).

| Guide item | What EvadeDiscord does |
|---|---|
| Link accounts | DiscordSRV `/discord link` in game, then `/link code:1234` on Discord (or DM the bot). A missing Linked role is put back every 30 minutes; the **Linked** role is added on link. Linked staff (`evadediscord.staff`) get **Staff**. |
| Bot commands (GSMC) | Slash commands, guild-only: `/status` `/online` `/player <name>` `/link` for everyone; `/say` and `/whitelist add/remove/list` for Staff, Developer, Admin, Owner. |
| Monitoring | `🟢︱server-status` embed edited every minute (players per realm, TPS, uptime) + live count in the Important category name. `📈︱server-alerts`: started, stopping, TPS < 15 (twice in a row) and recovery with per-world entity/chunk counts, `/evadediscord backup [note]`. |
| Milestones | `🎖️︱milestones`: first joins (player #N), playtime ranks (needs the 3-line EvadeHCF patch in `patches/`), votes. |
| Vote rewards | Hooks NuVotifier if installed (free). Announces votes; `votes.reward-commands` is empty by default (keep any reward cosmetic, never pay-to-win). |
| Staff alerts | `/helpop <msg>` (60 s cooldown) and a copy of EvadeHCF's `/report` go to `🚨︱reports` with realm + coordinates and ping @Staff. |
| Tickets | `🎫︱create-ticket` panel with a menu: Support, Report a player, Appeal, Bug report, Staff application, Other. Opens a private channel in `🎫 Tickets` (member + Staff/Dev/Admin/Owner), pings @Staff, asks that type's questions, shows the linked Minecraft name. **Claim** (staff) and **Close** buttons; on close a `.txt` transcript goes to `📁︱ticket-transcripts` and the member's DMs, then the channel is deleted. One open ticket each, 5 min cooldown. Slash: `/ticket` `/close`, staff `/ticket-add` `/ticket-remove`. In game: `/ticket <message>` for linked players. |
| Private tickets (1.8.0) | "Report a staff member" and staff applications: only Admin and Owner can see the channel, @Admin is pinged, and the transcript goes to `channels.private-transcripts` (admin-chat). |
| Transcripts (1.8.0) | Screenshots are uploaded again next to the transcript (files over the bot's upload limit are listed as not kept). The channel is only deleted once the transcript is saved. Appeal tickets of linked players show their last 5 `/punish` entries, without the staff name. |
| Reports (1.8.0) | `/report`, `/helpop` and now `/appeal` posts have **I'm on it**, **Done** and **Nothing to do**. The player gets a line in game. |
| Warnings (1.8.0) | Staff `/warn member reason` (saved in warnings.yml, posted in `channels.mod-log`, sent to the member) and `/warnings member` (with in-game punishments if linked). Never punishes by itself. |
| Staff commands (1.8.0) | Hidden from anyone who can't time members out. Change it in Server Settings > Integrations. The role check stays. |
| Giveaways | Staff `/giveaway start prize duration [winners] [note]` posts in `🎁︱giveaways` and pings @Giveaways. Members press **🎉 Enter** (again to leave); entry count updates live. At the end winners are drawn at random, the post is updated and winners are pinged to claim with a ticket. `/giveaway end`, `/giveaway reroll`, `/giveaway list`. Saved in giveaways.yml, so restarts keep entries. Optional `giveaways.require-linked`. |
| Changelog | After every restart, any plugin or Minecraft version change is posted in `📝︱changelog` and published to following servers. Notes come from a `## <version>` section in `plugins/<Plugin>/CHANGELOG.md` or `plugins/EvadeDiscord/changelog/<Plugin>.md`. The first boot only records versions. Staff can post by hand: `/changelog changes:"a; b; c" [title]`. |
| Member role (1.8.3) | Everyone except Admins, Owners (`roles.admins`) and bots gets `roles.member` on joining, checked again every 30 min. Never removed. |
| Store rank roles (1.9.0) | Linked players get the role of their highest `storeRanks()` level in EvadeHCF (2.5.0+): 1 Raider, 2 Warlord, 3 Evader (`hcf-roles.*-name`). Evaders also get `roles.game-chat`. Checked every 5 min and right after linking; taken away when it ends or they unlink, but only if the bot gave it. A missing rank role is made: no permissions, not pingable, above Member. Older EvadeHCF: does nothing. Kept in `store-rank-roles.yml`. |
| Game chat from Discord (1.9.0) | Everyone but staff must be linked, and not muted or banned in LibertyBans, or their message stays out of the game (they get a short answer that deletes itself). `/verify` = `/link`. |
| Events (1.7.0) | Reads `plugins/EvadeHCF/discord-feed.json` every 15 s. `🎉︱events`: one live board (on now, next, last winners) plus one post per big event that goes from "coming up" to "live" to the result. Pings only @Events, only once enough players are on for it to start (since 1.8.2), once per 3 h at most, never between midnight and 9 AM ET. Winners also go to `showcase`. Without the feed file nothing is posted. Settings: `events:`. |
| Leaderboards (1.7.0) | `/leaderboard board:hcf, kitpvp or duels`, and a Kit PvP top 5 in `kitpvp-info` once there are kills. |
| Finding people (1.7.0) | `/lfg` for a duel, a 2v2 or a team, with an optional note, posts a call with **I'm in** and **Close**, says it in game, and closes after an hour. One call per person, 10 min cooldown, @Duels Pings at most once an hour. Settings: `lfg:`. |
| Stats dashboard | The status embed and `/player` read live server data directly; no JSON file needed. |

Not done on purpose: FakePlayerPlugin (fake players mislead people about the player count), GSMC
(replaced by our slash commands), GriefPrevention/Vault/economy bridge (EvadeHCF has its own claims and money).

## Install
1. `EvadeDiscord-1.8.1.jar` into `plugins/` next to DiscordSRV, restart.
2. Give the Staff rank `evadediscord.staff` (sees /helpop in game, gets the Discord Staff role once linked).
3. `/evadediscord test` checks every channel id and posts a test line in `server-alerts`.

Optional: apply `patches/evadehcf-rankup-to-discord.patch` to EvadeHCF so playtime rank-ups post in milestones.

## Build
`mvn package` (paper-api 1.21.11, DiscordSRV 1.29.0, both `provided`). Output: `target/EvadeDiscord-1.8.1.jar`.

## Commands
`/helpop <msg>` · `/ticket <msg>` · `/evadediscord [status|reload|test|backup [note]|notify <text>|milestone <player> <text>]` (op).
