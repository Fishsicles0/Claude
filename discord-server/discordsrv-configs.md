# DiscordSRV settings for each Evade Network realm

Install DiscordSRV on **each** backend server (Hub, HCF, Kit PvP, Practice), not on the proxy.
All four use the **same bot token** (the Evade Network bot). In each server's
`plugins/DiscordSRV/config.yml`, set these four lines, then restart that server.

Turn on **Message Content Intent** and **Server Members Intent** for the bot in the Developer Portal first.

## Hub
```yaml
BotToken: "PASTE-THE-EVADE-NETWORK-BOT-TOKEN"
Channels: {"global": "1582087748951613682"}
DiscordConsoleChannelId: "1582087854287487057"
DiscordInviteLink: https://discord.gg/awtakx6Bhy
```

## HCF
```yaml
BotToken: "PASTE-THE-EVADE-NETWORK-BOT-TOKEN"
Channels: {"global": "1582087751694684243"}
DiscordConsoleChannelId: "1582087857256792146"
DiscordInviteLink: https://discord.gg/awtakx6Bhy
```

## Kit PvP
```yaml
BotToken: "PASTE-THE-EVADE-NETWORK-BOT-TOKEN"
Channels: {"global": "1582087762314666085"}
DiscordConsoleChannelId: "1582087858674466889"
DiscordInviteLink: https://discord.gg/awtakx6Bhy
```

## Practice
```yaml
BotToken: "PASTE-THE-EVADE-NETWORK-BOT-TOKEN"
Channels: {"global": "1582087776889737268"}
DiscordConsoleChannelId: "1582087863414296586"
DiscordInviteLink: https://discord.gg/awtakx6Bhy
```

`Channels` links that realm's game chat to its own Discord channel, both ways.
`DiscordConsoleChannelId` mirrors the server console to a staff-only channel (Developer and Admin only); leave it as `""` to turn that off.
