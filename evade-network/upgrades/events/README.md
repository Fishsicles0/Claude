# Events 2.0 for EvadeHCF (Dec 15 2026)

Patch: events-2-on-1.51.0-20261215T014523.patch, against evadehcf-src-latest-20261215T014523-7c13.zip (EvadeHCF 1.51.0); applies with no fuzz and compiles. (Also events-2-on-1.50.0-...patch for the 00:44 snapshot.)
Apply from the source root (the folder holding com/ and config.yml): `patch -p1 < events-2-on-1.51.0-20261215T014523.patch`.
Full patched 1.51.0 source: evadehcf-src-1.51.0-events2.zip. plugin.yml unchanged (bump the version yourself).
Compiled clean against paper-api 1.21.11, FAWE/WorldEdit 7.3, PlaceholderAPI, Apollo 1.3.0, DiscordSRV.

What it adds
- EventsMax.java (new): event record per map / week / all time; /events top|players|me|recent; /kpevent top|week|recent|me;
  Discord post on every HCF event win; 5 shards for taking part (2+ min at the event, not AFK, one per IP, not the winners);
  Citadel treasury (Palace idea): siege winners own the treasury chests all week, daily restock 18:00 ET, only holders open,
  unbreakable, no hoppers/explosions; staff: /events treasury add|remove|list|restock|holder <team|none>
  (look at a chest; put them in the hidden chamber or towers, never on the cap floor);
  weekly recap Sunday 23:00 ET in game + Discord.
- Koth.java: OPTIONAL (events-max.koth-longest-takes-over, default false, waits for John): when the capper is knocked off, whoever has stood in the zone longest takes over (off = first in the player list, as before);
  ticking countdown at 30, 15, 10..1 s for players at the KOTH. Cap stays 2 min. H102 majority turnover NOT included.
- KpExtras.java: vote for the next arena event 90 s before it (3 options from the rotation, last 2 played excluded, kill
  events skipped under 4 fighters); every arena event winner recorded. BUG FIX: the FFA "is open: [JOIN]" line was sent
  every time the events board refreshed (about every 30 s) because FfaEvent's constructor broadcast it; moved to begin().
- Hooks: Conquest, Citadel, Stairway, DTC, Treasure Hunt, Faction Tournament, Practice Cup record their winners.
- SelfTest: 4 new checks. config.yml: new events-max section (all switchable).

Tested on a private local Paper 1.21.11 server with 5 mineflayer bots (bot-playtest.log): KOTH handover went to the
longer-standing player, KOTH win recorded, 1 player paid for taking part, /events top|me|recent|players, treasury holder
opened it / non-holder refused, /kpevent vote picked Hardpoint 2-0, FFA spam gone after the fix (0 lines in 75 s, was 2 per 30 s).
Not tested in game: a KitPvP arena event win being recorded (bots couldn't score), Discord posts (no DiscordSRV locally).

Purge (added 02:05 UTC, John picked "Only once, the day before EOTW" on the card)
- EventsMax purgeTick + Team.purge flag: Team.raidable() is true for every team while the Purge runs; DTR, claims and
  deathbans are untouched, so it all goes back when it ends. Starts events-max.purge.hours-before-eotw (24) before the
  scheduled eotw-schedule.at, lasts events-max.purge.minutes (60), once per map, warnings at 10/5/1 min (+ Discord at 10).
  No EOTW scheduled = no Purge. /events purge (status), staff: /events purge start confirm | stop. Survives a restart.
- Tested with a bot: warning 1 min before, start, /f who showed RAIDABLE at full DTR, ended on time, DTR display normal
  again, "already happened this map" afterwards.
