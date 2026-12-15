# EvadeHCF 1.58.0: server-list voting (Dec 15 2026)

John picked "build it in EvadeHCF" and set the reward: **each site vote = 1 KitPvP Common Key** (no coins, nothing on HCF). Messages say "KitPvP Common Key" (updated 06:12 UTC).

## What's in it
- **New `Votes.java`**: NuVotifier hook (moved out of KpExtras, which used to give a key + 25 coins).
  - 1 Common Key per site vote, once per site per 20 h (a site that sends a vote twice pays once). `votes.coins-per-vote` defaults to 0.
  - A vote for a name that never joined waits in votes.yml `pending` and pays on their first join. There's no Mojang lookup on the main thread and no blank player entries.
  - Names that aren't valid Minecraft names are ignored.
- **`/vote`**: clickable links to each site, with ✔/✘ for today, a "again in" timer, streak, this month's and all-time count, and vote party progress. It also mentions a running poll.
  - `/vote <number>` still votes in community polls.
  - `/vote top` shows the month's top 10 and last month's winner.
- **Owner (evadehcf.admin or console):**
  - `/vote setlink <site> <https url>` (no url removes it) and `/vote links`. Site ids: mcmp, mcso, mcsl, pmc, topg, mcsn, tmcs, buzz. A site only shows in /vote once it has a link.
  - `/vote test <player> [site]` gives a real key.
- **Vote party**: every 50 votes server-wide, each online player gets 1 Common Key 10 s later (one per IP, so alts don't stack).
- **Reminder**: 15 s after join, and hourly for anyone with 0 votes today. It only runs once at least one link is set.
- **Cosmetic titles** in KitPvP /titles: Voter (25 votes), Loyal Voter (100), Top Voter (last month's #1, moves on the 1st, America/New_York). The /titles menu now lists owned titles first, so earned ones never fall off the full page.
- **Fixes**:
  - /vote and /poll were blocked in the hub and KitPvP. Both are allowed now.
  - The Guide now points rule votes to /poll.
- **Other changes**:
  - SelfTest has 7 new checks: site-name matching (TopMinecraftServers is not MinecraftServers) and that the module is running.
  - Config: a `votes:` block appended to config.yml. All keys are optional, and the defaults are in code.

## Tests (Paper 1.21.11 build 133, NuVotifier 3.3.6, FAWE 2.16.3, mineflayer bots, offline mode)
- `/hcf selftest`: 556 passed / 44 failed vs 549 / 44 on plain 1.57.1. The 44 failures are the same list on both (test environment: no NPC plugins, fresh world).
- Real v1 (RSA) and v2 (token) votes:
  - 2 sites gave 2 keys, and a repeat on the same site was skipped.
  - A vote for a name that had never joined paid when that player joined.
  - A bad name was ignored.
  - A party with the goal set to 3 fired and gave keys.
- /vote, /vote top, /vote 1 (poll), and /vote in the hub and KitPvP all worked. Month roll (votes.yml set to last month) picked the winner. The Top Voter title showed in /titles, could be worn, and showed in KitPvP chat.
- The patch applies cleanly to evadehcf-src-1.57.1.zip (`patch -p3 --binary`). It touches small parts of EvadeHCF, KitPvp, Hub, KpExtras, KpAchievements, Community, Guide, SelfTest, config.yml and plugin.yml. If staff tools or anything else lands first, re-apply the diff; it's small.

## To go live
1. Apply `votes-on-1.57.1.diff` (or use the test jar if the live plugin is still exactly 1.57.1). Restart.
2. Install NuVotifier (see ../README.md). Use an Apex extra port.
3. After John lists the server, run `/vote setlink <site> <vote page url>` for each site.
4. EvadeDiscord: keep `votes.reward-commands: []`, or players get paid twice.
