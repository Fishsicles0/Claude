# Evade Network (play.evadeclient.com)

Server-side work for Evade Network, kept next to the Discord bot in `discord-server/`.

- `evadehcf/` - EvadeHCF plugin source (Hub, HCF, KitPvP), snapshot 1.55.0.
- `upgrades/` - patches made on 1.55.0 that are not in this snapshot yet:
  - `hcf/` former-member raid flag (X63)
  - `kitpvp/` KitPvP plus
  - `plugins/` guide plugin upgrades
- `spawn-decor/` - spawn decor tools, decor patch schematics and scan reports.

The live server runs on Apex Hosting; nothing here deploys it. Secrets (Discord bot token,
FTP password) are never stored here.
