# DiscordSRV settings for Evade Network

Hub, HCF and Kit PvP (with duels) are **one server** (separate worlds), so there is **one** DiscordSRV
install and one `plugins/DiscordSRV/config.yml`. EvadeHCF sends each player's chat to their realm's
channel (`hub`, `hcf`, `kitpvp` below) by the world they're in.

Turn on **Message Content Intent** and **Server Members Intent** for the Evade Network bot in the
Developer Portal first. Paste the bot token yourself; never share it in chat.

## config.yml
```yaml
BotToken: "PASTE-THE-EVADE-NETWORK-BOT-TOKEN"
Channels: {"global": "1582087748951613682", "hub": "1582087748951613682", "hcf": "1582087751694684243", "kitpvp": "1582087762314666085", "staff": "1582262804558254230"}
DiscordConsoleChannelId: "1582087857256792146"
DiscordInviteLink: https://discord.gg/awtakx6Bhy

# Account linking (/discord link in game, DM the code to the bot)
MinecraftDiscordAccountLinkedRoleNameToAddUserTo: "Linked"
MinecraftDiscordAccountLinkedUsePM: true
MinecraftDiscordAccountLinkedMessageDeleteSeconds: 0
```

- `staff` is `🛰️︱staff-alerts` (Staff section): EvadeHCF reports and anti-cheat alerts. People can't type there, so nothing leaks into game chat.
- `Channels` links each realm's game chat to its Discord channel. `global` is the fallback (Hub).
  Messages typed in a Discord game-chat channel show in game for everyone (there is no separate chat plugin).
- `DiscordConsoleChannelId` mirrors the console to `🖥️︱console` (Developer and Admin only).
- The old `hub-console`, `kitpvp-console`, `practice-console` and `practice-chat` channels are hidden in
  `🗄️ Archive`; nothing uses them now.

## Role sync
- **Linked**: DiscordSRV adds it when someone links (setting above).
- **Staff**: EvadeDiscord gives it to linked players who have `evadediscord.staff` in game
  (give that permission to the Staff rank). It never removes roles by itself.
- If LuckPerms groups are added later, DiscordSRV's `synchronization.yml` can mirror more:
  `GroupRoleSynchronizationGroupsAndRolesToSync: {"staff": "1582242852346536077"}`.

## EvadeDiscord (our own plugin, free)
Drop `EvadeDiscord-1.2.0.jar` next to DiscordSRV. Its `config.yml` already has every channel and role id.
See `evade-network/evadediscord/README.md`.
