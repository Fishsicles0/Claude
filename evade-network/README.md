# Evade Network (play.evadeclient.com)

Server-side work for Evade Network, kept next to the Discord bot in `discord-server/`.

- `evadehcf/` - EvadeHCF plugin source (Hub, HCF, KitPvP), 1.58.0 (voting; 1.57.0 (live, self-test 425 passed). The patches in upgrades/ were made on older versions; most are already in 1.57.0.
- `upgrades/` - patches made on 1.55.0 that are not in this snapshot yet:
  - `hcf/` former-member raid flag (X63)
  - `kitpvp/` KitPvP plus
  - `plugins/` guide plugin upgrades
  - `combat/` sword-block fix (X60) and recommended OldCombatMechanics config, with test rig
  - `events/` Events 2.0 (made on 1.51.0)
- `evadediscord/` - EvadeDiscord, our own DiscordSRV add-on.
- `spawn-decor/` - spawn decor tools, decor patch schematics (incl. lamp post fix and warzone) and scan reports.

The live server runs on Apex Hosting; nothing here deploys it. Secrets (Discord bot token,
FTP password) are never stored here.
- `voting/` - server-list voting kit (site list, listing text, banners, NuVotifier steps) and EvadeHCF 1.58.0 voting notes.
