# EvadeDiscord

Evade Network's own Discord bridge (free, our code). It runs on **DiscordSRV's bot connection**, so it is
the same Evade Network bot and needs no second token. Built from John's "Minecraft Server + Discord
Integration Guide" (Dec 15 2026).

| Guide item | What EvadeDiscord does |
|---|---|
| Link accounts | DiscordSRV `/discord link`; the **Linked** role is added on link. Linked staff (`evadediscord.staff`) get **Staff**. |
| Bot commands (GSMC) | Slash commands, guild-only: `/status` `/online` `/player <name>` `/link` for everyone; `/say` and `/whitelist add/remove/list` for Staff, Developer, Admin, Owner. |
| Monitoring | `🟢︱server-status` embed edited every minute (players per realm, TPS, uptime) + live count in the Important category name. `📈︱server-alerts`: started, stopping, TPS < 15 (twice in a row) and recovery with per-world entity/chunk counts, `/evadediscord backup [note]`. |
| Milestones | `🎖️︱milestones`: first joins (player #N), playtime ranks (needs the 3-line EvadeHCF patch in `patches/`), votes. |
| Vote rewards | Hooks NuVotifier if installed (free). Announces votes; `votes.reward-commands` is empty by default (keep any reward cosmetic, never pay-to-win). |
| Staff alerts | `/helpop <msg>` (60 s cooldown) and a copy of EvadeHCF's `/report` go to `🚨︱reports` with realm + coordinates and ping @Staff. |
| Tickets | `🎫︱create-ticket` panel with a menu: Support, Report a player, Appeal, Bug report, Staff application, Other. Opens a private channel in `🎫 Tickets` (member + Staff/Dev/Admin/Owner), pings @Staff, asks that type's questions, shows the linked Minecraft name. **Claim** (staff) and **Close** buttons; on close a `.txt` transcript goes to `📁︱ticket-transcripts` and the member's DMs, then the channel is deleted. One open ticket each, 5 min cooldown. Slash: `/ticket` `/close`, staff `/ticket-add` `/ticket-remove`. In game: `/ticket <message>` for linked players. |
| Giveaways | Staff `/giveaway start prize duration [winners] [note]` posts in `🎁︱giveaways` and pings @Giveaways. Members press **🎉 Enter** (again to leave); entry count updates live. At the end winners are drawn at random, the post is updated and winners are pinged to claim with a ticket. `/giveaway end`, `/giveaway reroll`, `/giveaway list`. Saved in giveaways.yml, so restarts keep entries. Optional `giveaways.require-linked`. |
| Changelog | After every restart, any plugin or Minecraft version change is posted in `📝︱changelog` and published to following servers. Notes come from a `## <version>` section in `plugins/<Plugin>/CHANGELOG.md` or `plugins/EvadeDiscord/changelog/<Plugin>.md`. The first boot only records versions. Staff can post by hand: `/changelog changes:"a; b; c" [title]`. |
| Stats dashboard | The status embed and `/player` read live server data directly; no JSON file needed. |

Not done on purpose: FakePlayerPlugin (fake players mislead people about the player count), GSMC
(replaced by our slash commands), GriefPrevention/Vault/economy bridge (EvadeHCF has its own claims and money).

## Install
1. `EvadeDiscord-1.2.0.jar` into `plugins/` next to DiscordSRV, restart.
2. Give the Staff rank `evadediscord.staff` (sees /helpop in game, gets the Discord Staff role once linked).
3. `/evadediscord test` checks every channel id and posts a test line in `server-alerts`.

Optional: apply `patches/evadehcf-rankup-to-discord.patch` to EvadeHCF so playtime rank-ups post in milestones.

## Build
`mvn package` (paper-api 1.21.11, DiscordSRV 1.29.0, both `provided`). Output: `target/EvadeDiscord-1.2.0.jar`.

## Commands
`/helpop <msg>` · `/ticket <msg>` · `/evadediscord [status|reload|test|backup [note]|notify <text>|milestone <player> <text>]` (op).
