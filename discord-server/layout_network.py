"""Evade Network: the Discord for the Minecraft network at play.evadeclient.com.

Build:  SERVER=network python3 setup_rest.py <GUILD_ID> [--update]   (through Fish's AI)

Laid out like the big Minecraft network Discords: an information hub up top, a section per
realm (Hub, HCF, Kit PvP, Practice) each with its own in-game chat channel linked by
DiscordSRV, then community, support, voice, staff and logs.

No verification step: anyone who joins can read and chat right away. Ranks shown in game
(Owner, Admin, Mod...) mirror the staff roles here.
"""

CLIENT = {
    "name": "Evade Network",
    "short": "EvadeNet",
    "site": "",
    "download_url": "",
    "minecraft": "1.21.11",
    "loader": "",
    "java": "",
    "menu_key": "",
    "version": "",
    "color": 0xE5383B,
    "ip": "play.evadeclient.com",
}
BOT_NAME = "Evade Network"
ICON_PATH = ""

SECURITY = {
    "min_account_age_days": 7,
    "verify_fail_cooldown": 60,
    "raid_joins": 10,
    "raid_window": 30,
    "nuke_actions": 3,
    "nuke_window": 60,
    "max_open_tickets": 1,
    "ticket_cooldown": 300,
    "members_can_invite": True,      # let players invite friends to the network's Discord
    "verification_level": "low",     # verified email, no waiting
    "verify_mode": "none",           # no Verify step
}

_BASE = [
    "view_channel", "send_messages", "send_messages_in_threads", "create_public_threads",
    "read_message_history", "add_reactions", "embed_links", "attach_files",
    "use_external_emojis", "use_external_stickers", "use_application_commands",
    "connect", "speak", "stream", "use_voice_activation", "use_embedded_activities",
    "change_nickname", "request_to_speak", "create_instant_invite",
]
_HELPER = ["moderate_members", "manage_messages", "manage_threads", "move_members", "mute_members"]
_MOD = _HELPER + ["kick_members", "manage_nicknames", "deafen_members", "view_audit_log"]
_SRMOD = _MOD + ["ban_members"]
_ADMIN = _SRMOD + ["manage_channels", "manage_roles", "manage_guild", "manage_webhooks", "manage_expressions",
                   "create_expressions", "manage_events", "create_events", "mention_everyone", "priority_speaker"]

ROLES = [
    {"key": "owner", "name": "Owner", "color": 0xE5383B, "hoist": True, "admin": True},
    {"key": "admin", "name": "Admin", "color": 0xFF6B6B, "hoist": True, "perms": _ADMIN},
    {"key": "developer", "name": "Developer", "color": 0xB197FC, "hoist": True, "perms": ["priority_speaker"]},
    {"key": "srmod", "name": "Sr. Mod", "color": 0x4DABF7, "hoist": True, "perms": _SRMOD},
    {"key": "mod", "name": "Mod", "color": 0x74C0FC, "hoist": True, "perms": _MOD},
    {"key": "helper", "name": "Helper", "color": 0x63E6BE, "hoist": True, "perms": _HELPER},
    {"key": "builder", "name": "Builder", "color": 0xFFA94D, "hoist": True},
    {"key": "media", "name": "Media", "color": 0xF783AC, "hoist": True},
    {"key": "bot", "name": "Bot", "color": 0x95A5A6, "hoist": True,
     "perms": ["view_channel", "send_messages", "embed_links", "attach_files", "read_message_history",
               "add_reactions", "use_external_emojis", "manage_webhooks"]},
    {"key": "member", "name": "Player", "color": 0x99AAB5, "perms": _BASE},
    # Ping roles: no permissions, anyone can @mention them.
    {"key": "ping-announce", "name": "Announcements", "color": 0xE5383B, "mentionable": True},
    {"key": "ping-events", "name": "Events", "color": 0xFFD43B, "mentionable": True},
    {"key": "ping-giveaways", "name": "Giveaways", "color": 0xF06595, "mentionable": True},
    {"key": "ping-hcf", "name": "HCF Pings", "color": 0xFF922B, "mentionable": True},
    {"key": "ping-kitpvp", "name": "Kit PvP Pings", "color": 0x51CF66, "mentionable": True},
    {"key": "ping-practice", "name": "Practice Pings", "color": 0x339AF0, "mentionable": True},
]
# Everyone gets the player basics straight away (no verification).
EVERYONE_PERMS = _BASE

ADMINS = ["admin"]
STAFF = ["helper", "mod", "srmod", "developer", *ADMINS]
TICKET_STAFF = ["helper", "mod", "srmod", *ADMINS]


def _see(*roles, send=True):
    return {r: {"view_channel": True, **({} if send else {"send_messages": False})} for r in roles}


_HIDE = {"@everyone": {"view_channel": False}}
PUBLIC = {"@everyone": {"view_channel": True}}
PUBLIC_RO = {"@everyone": {"view_channel": True, "send_messages": False, "create_public_threads": False,
                           "send_messages_in_threads": False, "add_reactions": True},
             **_see("srmod", "admin")}
# Game chat channels: everyone reads and talks; DiscordSRV relays both ways.
GAME_CHAT = {"@everyone": {"view_channel": True}}
STAFF_ONLY = {**_HIDE, **_see(*STAFF)}
STAFF_RO = {**_HIDE, **_see("helper", "mod", "developer", send=False), **_see("srmod", "admin")}
ADMIN_ONLY = {**_HIDE, **_see(*ADMINS)}
CONSOLE = {**_HIDE, **_see("developer", *ADMINS)}
LOGS = {**_HIDE, **_see("mod", "srmod", *ADMINS, send=False)}

CATEGORIES = [
    {"key": "info", "name": "📌 Information", "perms": PUBLIC_RO, "channels": [
        {"key": "welcome", "emoji": "👋", "name": "welcome"},
        {"key": "rules", "emoji": "📖", "name": "rules"},
        {"key": "announcements", "emoji": "📢", "name": "announcements", "topic": "Network news. Ping: @Announcements"},
        {"key": "changelog", "emoji": "📝", "name": "changelog", "topic": "Every update to the network."},
        {"key": "events", "emoji": "🎉", "name": "events", "topic": "Tournaments, KOTHs and events. Ping: @Events"},
        {"key": "giveaways", "emoji": "🎁", "name": "giveaways", "topic": "Ping: @Giveaways"},
        {"key": "status", "emoji": "🟢", "name": "server-status", "topic": "Is the network up? Restarts and maintenance."},
    ]},
    {"key": "join", "name": "📊 How to Join", "perms": PUBLIC_RO, "channels": [
        {"key": "java", "emoji": "☕", "name": "java",
         "topic": "play.evadeclient.com · Java 1.7 to 26.3 (best on 1.21.11)"},
    ]},
    {"key": "hub", "name": "🏰 Hub", "perms": PUBLIC, "channels": [
        {"key": "hub-chat", "emoji": "💬", "name": "hub-chat", "perms": GAME_CHAT, "slowmode": 2,
         "topic": "Linked to Hub chat in game. What you say here shows up in game, and the other way round."},
    ]},
    {"key": "hcf", "name": "⚔️ HCF", "perms": PUBLIC, "channels": [
        {"key": "hcf-chat", "emoji": "💬", "name": "hcf-chat", "perms": GAME_CHAT, "slowmode": 2,
         "topic": "Linked to HCF chat in game, both ways."},
        {"key": "hcf-info", "emoji": "📜", "name": "hcf-info", "perms": PUBLIC_RO,
         "topic": "Map info, rules, team size, border, SOTW and EOTW times."},
        {"key": "hcf-announcements", "emoji": "📢", "name": "hcf-announcements", "perms": PUBLIC_RO,
         "topic": "SOTW, EOTW, KOTHs and map resets. Ping: @HCF Pings"},
        {"key": "faction-recruitment", "emoji": "🤝", "name": "faction-recruitment", "slowmode": 300,
         "topic": "Recruit for your faction or find one. One post every 5 minutes."},
        {"key": "hcf-clips", "emoji": "🎬", "name": "hcf-clips", "topic": "Raids, fights and KOTH caps."},
    ]},
    {"key": "kitpvp", "name": "🗡️ Kit PvP", "perms": PUBLIC, "channels": [
        {"key": "kitpvp-chat", "emoji": "💬", "name": "kitpvp-chat", "perms": GAME_CHAT, "slowmode": 2,
         "topic": "Linked to Kit PvP chat in game, both ways."},
        {"key": "kitpvp-info", "emoji": "📜", "name": "kitpvp-info", "perms": PUBLIC_RO,
         "topic": "Kits, killstreaks, events and updates. Ping: @Kit PvP Pings"},
    ]},
    {"key": "practice", "name": "🥊 Practice", "perms": PUBLIC, "channels": [
        {"key": "practice-chat", "emoji": "💬", "name": "practice-chat", "perms": GAME_CHAT, "slowmode": 2,
         "topic": "Linked to Practice chat in game, both ways."},
        {"key": "practice-info", "emoji": "📜", "name": "practice-info", "perms": PUBLIC_RO,
         "topic": "Ladders, ranked, tournaments and updates. Ping: @Practice Pings"},
        {"key": "duels", "emoji": "⚔️", "name": "find-a-duel", "topic": "Looking for a 1v1, 2v2 or practice partner?"},
    ]},
    {"key": "community", "name": "💬 Community", "perms": PUBLIC, "channels": [
        {"key": "general", "emoji": "💬", "name": "general", "slowmode": 2},
        {"key": "media", "emoji": "📸", "name": "media", "topic": "Screenshots, clips and videos from the network."},
        {"key": "suggestions", "emoji": "💡", "name": "suggestions", "slowmode": 60,
         "topic": "Ideas for the network. One idea per message; react 👍 or 👎."},
        {"key": "off-topic", "emoji": "🎲", "name": "off-topic", "slowmode": 2},
        {"key": "bot-commands", "emoji": "🤖", "name": "bot-commands"},
    ]},
    {"key": "support", "name": "🛠️ Support", "perms": PUBLIC, "channels": [
        {"key": "support", "emoji": "🆘", "name": "support", "slowmode": 30,
         "topic": "Need help? Post your IGN, which realm, and what happened. Staff will reply."},
        {"key": "bug-reports", "emoji": "🐛", "name": "bug-reports", "slowmode": 60,
         "topic": "Realm, what happened, how to reproduce it, and a screenshot or clip."},
        {"key": "player-reports", "emoji": "🚩", "name": "player-reports", "slowmode": 60,
         "topic": "Report a rule-breaker: their IGN, the realm, what they did, and proof (clip or screenshot)."},
        {"key": "appeals", "emoji": "⚖️", "name": "ban-appeals", "slowmode": 600,
         "topic": "Appeal a ban or mute: your IGN, the punishment, and why it should be lifted."},
        {"key": "apply", "emoji": "📋", "name": "staff-applications", "perms": PUBLIC_RO,
         "topic": "How to apply for Helper, Builder or Media."},
    ]},
    {"key": "voice", "name": "🔊 Voice", "perms": PUBLIC, "channels": [
        {"key": "lounge", "emoji": "🛋️", "name": "Lounge", "type": "voice"},
        {"key": "hcf-1", "emoji": "⚔️", "name": "HCF Team 1", "type": "voice", "user_limit": 6},
        {"key": "hcf-2", "emoji": "⚔️", "name": "HCF Team 2", "type": "voice", "user_limit": 6},
        {"key": "hcf-3", "emoji": "⚔️", "name": "HCF Team 3", "type": "voice", "user_limit": 6},
        {"key": "duel-1", "emoji": "🥊", "name": "Duel 1", "type": "voice", "user_limit": 2},
        {"key": "duel-2", "emoji": "🥊", "name": "Duel 2", "type": "voice", "user_limit": 2},
        {"key": "duos", "emoji": "🗡️", "name": "Duos", "type": "voice", "user_limit": 2},
        {"key": "afk", "emoji": "💤", "name": "AFK", "type": "voice",
         "perms": {"@everyone": {"view_channel": True, "speak": False}}},
    ]},
    {"key": "staff", "name": "🛡️ Staff", "perms": STAFF_ONLY, "channels": [
        {"key": "staff-announcements", "emoji": "📢", "name": "staff-announcements", "perms": STAFF_RO},
        {"key": "staff-chat", "emoji": "💬", "name": "staff-chat"},
        {"key": "reports-review", "emoji": "🚩", "name": "reports-review"},
        {"key": "punishments", "emoji": "🔨", "name": "punishments",
         "topic": "Log every ban and mute: IGN, realm, reason, length, proof."},
        {"key": "staff-voice", "emoji": "🔊", "name": "Staff", "type": "voice"},
    ]},
    {"key": "console", "name": "🖥️ Console", "perms": CONSOLE, "channels": [
        {"key": "hub-console", "emoji": "🖥️", "name": "hub-console", "topic": "DiscordSRV console for Hub."},
        {"key": "hcf-console", "emoji": "🖥️", "name": "hcf-console", "topic": "DiscordSRV console for HCF."},
        {"key": "kitpvp-console", "emoji": "🖥️", "name": "kitpvp-console", "topic": "DiscordSRV console for Kit PvP."},
        {"key": "practice-console", "emoji": "🖥️", "name": "practice-console", "topic": "DiscordSRV console for Practice."},
    ]},
    {"key": "management", "name": "👑 Management", "perms": ADMIN_ONLY, "channels": [
        {"key": "admin-chat", "emoji": "👑", "name": "admin-chat"},
        {"key": "server-changelog", "emoji": "🛠️", "name": "server-changelog",
         "topic": "Internal notes on server changes: plugins, configs, restarts."},
    ]},
    {"key": "logs", "name": "📜 Logs", "perms": LOGS, "channels": [
        {"key": "mod-log", "emoji": "🔨", "name": "mod-log", "topic": "AutoMod alerts."},
        {"key": "member-log", "emoji": "👥", "name": "member-log", "topic": "Joins and leaves."},
    ]},
]

SYSTEM_CHANNEL = "member-log"
RULES_CHANNEL = "rules"
UPDATES_CHANNEL = "mod-log"
NO_BOT = True   # no always-on bot here: DiscordSRV does the game chat, AutoMod the moderation
AFK_CHANNEL = "afk"
AUTOMOD_ALERT_CHANNEL = "mod-log"
LOCKDOWN_CATEGORIES = ["community", "hub", "hcf", "kitpvp", "practice"]

TICKET_TYPES = [{"key": "support", "label": "Support", "emoji": "🆘", "staff": TICKET_STAFF}]
WELCOME_LINES = []
HELP_LINES = []
LEGAL_PAGES = False
LEGAL_NOTE = ""

SCAM_KEYWORDS = [
    "*free nitro*", "*nitro for free*", "*discord.gift*", "*steamcommunity.ru*", "*grabify*",
    "*iplogger*", "*free minecraft account*", "*alt generator*", "*free rank*", "*rank generator*",
    "*token grabber*",
]
PROFILE_KEYWORDS = ["*evade staff*", "*evade admin*", "*discord staff*", "*free nitro*"]
INVITE_REGEX = [r"(discord\.gg|discord(app)?\.com/invite|dsc\.gg)/\S+"]


def _p(title, description, fields=()):
    return {"title": title, "description": description, "fields": list(fields)}


IP = CLIENT["ip"]
POSTS = {
    "welcome": [_p("Welcome to Evade Network", (
        f"**IP:** `{IP}` · Java **1.7 to 26.3** (best on 1.21.11)\n\n"
        "**Realms**\n"
        "⚔️ **HCF**: factions, raiding, KOTHs and maps that reset\n"
        "🗡️ **Kit PvP**: grab a kit and fight\n"
        "🥊 **Practice**: duels, ladders and ranked\n"
        "🏰 **Hub**: where you land, and how you get to each realm\n\n"
        "**Get started**\n"
        "📖 Read #rules · ☕ How to join: #java · 💬 Say hi in #general\n"
        "Each realm has its own chat channel here that's **linked to the game**: talk in #hcf-chat and players "
        "on HCF see it.\n\n"
        "**Need help?** #support · **Found a bug?** #bug-reports · **Report a player:** #player-reports"))],
    "rules": [_p("Evade Network Rules", (
        "These apply in game and on Discord.\n\n"
        "**1. Be respectful.** No harassment, slurs, threats or hate speech.\n\n"
        "**2. No cheating.** No hacked clients, x-ray, macros, auto-clickers, or exploiting bugs. "
        "Report bugs in #bug-reports instead of using them.\n\n"
        "**3. No advertising** other servers or Discords, in game or here.\n\n"
        "**4. No spam,** including chat floods, caps spam and repeated messages.\n\n"
        "**5. Keep it SFW** in chat, names, skins and builds.\n\n"
        "**6. No ban or mute evasion** on alts.\n\n"
        "**7. Staff decisions are final.** Disagree? Use #ban-appeals.\n\n"
        "**8. Follow Discord's Terms of Service.**\n\n"
        "HCF has extra rules on teaming, allies and raiding in #hcf-info."))],
    "announcements": [_p("📢 Announcements", "Network news and big updates. Get pinged: ask for the **Announcements** role.")],
    "changelog": [_p("📝 Changelog", "Every update to Evade Network is posted here.")],
    "events": [_p("🎉 Events", "Tournaments, KOTHs, giveaways and special events. Get pinged: ask for the **Events** role.")],
    "giveaways": [_p("🎁 Giveaways", "Giveaways are posted here. Staff will never DM you first about a prize.")],
    "status": [_p("🟢 Server Status", (
        f"**IP:** `{IP}`\n\nRestarts, maintenance and downtime are posted here. "
        "If you can't connect, check here first, then ask in #support."))],
    "java": [_p("➡️ Joining on Java", (
        "**1.** Open your Java Minecraft launcher and head to **Multiplayer**.\n"
        f"**2.** Click **Add Server**, then enter `Evade Network` for the **Server Name** and `{IP}` "
        "for the **Server Address**.\n"
        "**3.** Click **Done**, then double-click **Evade Network** in your server list to join.\n\n"
        "**Which version?**\n"
        "Any Java version from **1.7** up to **26.3** can join. The server runs **1.21.11**, so that's the "
        "smoothest version to play on. On older versions, newer blocks show as the closest older block. "
        "Versions before 1.7 can't join.\n\n"
        "In the **Hub**, pick a realm to play: HCF, Kit PvP or Practice."))],
    "hub-chat": [_p("💬 Hub Chat", "This channel is **linked to Hub chat in game**. Messages here appear in game, and game chat appears here. Game rules apply.")],
    "hcf-chat": [_p("💬 HCF Chat", "This channel is **linked to HCF chat in game**, both ways. Game rules apply.")],
    "kitpvp-chat": [_p("💬 Kit PvP Chat", "This channel is **linked to Kit PvP chat in game**, both ways. Game rules apply.")],
    "practice-chat": [_p("💬 Practice Chat", "This channel is **linked to Practice chat in game**, both ways. Game rules apply.")],
    "hcf-info": [_p("⚔️ HCF", (
        "**Team size, border, map start (SOTW) and end (EOTW)** are posted here each map.\n\n"
        "**Basics**\n"
        "• Make or join a faction: `/f create` · `/f invite` · `/f join`\n"
        "• Claim land, build a base, raid other factions when they go raidable.\n"
        "• Cap **KOTHs** for loot. Watch #hcf-announcements for times.\n\n"
        "Looking for a team? #faction-recruitment"))],
    "hcf-announcements": [_p("📢 HCF Announcements", "SOTW, EOTW, KOTHs and map resets. Get pinged: ask for **HCF Pings**.")],
    "faction-recruitment": [_p("🤝 Faction Recruitment", (
        "Recruiting or looking for a faction? Post here (one post every 5 minutes).\n\n"
        "```\nFaction / IGN:\nLooking for: (members, a faction, allies)\nTimezone:\nWhat you bring:\n```"))],
    "kitpvp-info": [_p("🗡️ Kit PvP", "Pick a kit, fight, and build killstreaks. Kit changes and events are posted here. Get pinged: ask for **Kit PvP Pings**.")],
    "practice-info": [_p("🥊 Practice", "Duels, ladders and ranked. Ladder changes, tournaments and leaderboards are posted here. Get pinged: ask for **Practice Pings**.")],
    "duels": [_p("⚔️ Find a Duel", "Looking for someone to fight?\n\n```\nIGN:\nLadder: (NoDebuff, Sumo, BuildUHC...)\nRegion / ping:\n```")],
    "support": [_p("🆘 Support", (
        "Need help? Post here with:\n• Your **IGN**\n• Which **realm** (Hub, HCF, Kit PvP, Practice)\n"
        "• What happened, with a screenshot if you can\n\nStaff will never ask for your password."))],
    "bug-reports": [_p("🐛 Bug Reports", "```\nIGN:\nRealm:\nWhat happened:\nHow to make it happen again:\n```\nAdd a screenshot or clip. Using a bug instead of reporting it breaks the rules.")],
    "player-reports": [_p("🚩 Player Reports", "```\nTheir IGN:\nRealm:\nWhat they did:\nProof (clip or screenshot):\n```\nReports without proof can't be acted on.")],
    "appeals": [_p("⚖️ Ban Appeals", "```\nYour IGN:\nPunishment (ban/mute) and reason:\nWhen:\nWhy it should be lifted:\n```\nOne appeal per punishment. Be honest; staff check the logs.")],
    "apply": [_p("📋 Staff Applications", (
        "We're looking for **Helpers**, **Builders** and **Media** (YouTubers and streamers).\n\n"
        "**Requirements**\n• Active on the network\n• No recent punishments\n• Mature and helpful in chat\n\n"
        "Applications open when this channel says so. Don't ask staff in DMs."))],
    "staff-announcements": [_p("📢 Staff Announcements", "Notices for the whole team.")],
    "punishments": [_p("🔨 Punishments", "```\nIGN:\nRealm:\nPunishment (ban/mute/kick) and length:\nReason:\nProof:\nBy:\n```")],
}
