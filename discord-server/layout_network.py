"""Evade Network: the Discord for the Minecraft network at play.evadenetwork.com.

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
    "ip": "play.evadenetwork.com",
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
    "verification_level": "medium",  # the Discord account must be 5 minutes old; stops throwaway raid accounts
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
    # In-game Staff rank (mods). DiscordSRV's role sync can hand it out from the game.
    {"key": "staff", "name": "Staff", "color": 0x4DABF7, "hoist": True, "perms": _MOD},
    {"key": "builder", "name": "Builder", "color": 0xFFA94D, "hoist": True},
    {"key": "media", "name": "Media", "color": 0xF783AC, "hoist": True},
    {"key": "bot", "name": "Bot", "color": 0x95A5A6, "hoist": True,
     "perms": ["view_channel", "send_messages", "embed_links", "attach_files", "read_message_history",
               "add_reactions", "use_external_emojis"]},
    # Discord's own role for boosters. Only its place in the order is ours: right above Member.
    {"key": "booster", "name": "Server Booster", "managed": True},
    # HCF's store ranks: EvadeDiscord gives and takes them for linked players. Colors match the game (gradients are set in Discord).
    # Evader also gets Game Chat from the bot.
    {"key": "evader", "name": "Evader", "color": 0xFF4A4A},
    {"key": "warlord", "name": "Warlord", "color": 0xFF55FF},
    {"key": "raider", "name": "Raider", "color": 0x4D9DFF},
    # Everyone except Admins and Owners has this, from the moment they join (the join question gives it).
    {"key": "member", "name": "Member", "color": 0x99AAB5, "perms": _BASE},
    # Unlocks the 🎮 Game Chat category (linked in-game chats). EvadeDiscord gives it to Evaders.
    {"key": "game-chat", "name": "Game Chat", "color": 0xC92A2A},
    # Given by DiscordSRV when someone links their Minecraft account (/discord link in game).
    {"key": "linked", "name": "Linked", "color": 0xFFA8A8},
    # Ping roles: no permissions, anyone can @mention them.
    {"key": "ping-announce", "name": "Announcements", "color": 0xE5383B, "mentionable": True},
    {"key": "ping-events", "name": "Events", "color": 0xFFD43B, "mentionable": True},
    {"key": "ping-giveaways", "name": "Giveaways", "color": 0xF06595, "mentionable": True},
    {"key": "ping-hcf", "name": "HCF Pings", "color": 0xFF922B, "mentionable": True},
    {"key": "ping-kitpvp", "name": "Kit PvP Pings", "color": 0xFA5252, "mentionable": True},
    {"key": "ping-practice", "name": "Duels Pings", "color": 0x339AF0, "mentionable": True},
]
# Everyone gets the player basics straight away (no verification).
EVERYONE_PERMS = _BASE

ADMINS = ["admin"]
STAFF = ["staff", "developer", *ADMINS]
TICKET_STAFF = [*ADMINS]


def _see(*roles, send=True):
    return {r: {"view_channel": True, **({} if send else {"send_messages": False})} for r in roles}


_HIDE = {"@everyone": {"view_channel": False}}
PUBLIC = {"@everyone": {"view_channel": True}}
PUBLIC_RO = {"@everyone": {"view_channel": True, "send_messages": False, "create_public_threads": False,
                           "send_messages_in_threads": False, "add_reactions": True},
             **_see("admin")}
# Game chat channels: only the Game Chat rank (plus staff and bots) can see them;
# DiscordSRV relays both ways.
GAME_CHAT = {**_HIDE, **_see("game-chat", "bot", *STAFF)}
STAFF_ONLY = {**_HIDE, **_see(*STAFF)}
STAFF_RO = {**_HIDE, **_see("staff", "developer", send=False), **_see("admin")}
ADMIN_ONLY = {**_HIDE, **_see(*ADMINS)}
CONSOLE = {**_HIDE, **_see("developer", *ADMINS)}


CATEGORIES = [
    # The network's own section, top of the list: start-here info, then Discord's join messages.
    {"key": "welcome", "name": "🔴 EVADE", "perms": PUBLIC_RO, "channels": [
        {"key": "information", "type": "news", "emoji": "📌", "name": "information",
         "topic": "Start here: how to join, link your account, rules, website and store. · play.evadenetwork.com"},
        {"key": "welcome", "emoji": "👋", "name": "welcome", "topic": "Say hi to everyone who just joined Evade Network! · play.evadenetwork.com"},
    ]},
    {"key": "gamechat", "name": "🎮 Game Chat", "perms": GAME_CHAT, "channels": [
        {"key": "hub-chat", "emoji": "💬", "name": "hub-chat", "live_topic": True, "perms": GAME_CHAT, "slowmode": 2,
         "topic": "Linked to Hub chat in game. What you say here shows up in game, and the other way round. · play.evadenetwork.com"},
        {"key": "hcf-chat", "emoji": "💬", "name": "hcf-chat", "perms": GAME_CHAT, "slowmode": 2,
         "topic": "Linked to HCF chat in game, both ways. · play.evadenetwork.com"},
        {"key": "kitpvp-chat", "emoji": "💬", "name": "kitpvp-chat", "perms": GAME_CHAT, "slowmode": 2,
         "topic": "Linked to Kit PvP chat in game, both ways. · play.evadenetwork.com"},
    ]},
    {"key": "join", "name": "📊 How to Join", "perms": PUBLIC_RO, "channels": [
        {"key": "java", "emoji": "☕", "name": "java",
         "topic": "play.evadenetwork.com · Java 1.7 to 26.4 (best on 1.21.11)"},
        {"key": "link", "emoji": "🔗", "name": "link-your-account",
         "topic": "Link your Minecraft account: type /verify in game, then type /verify and the code here on Discord."},
    ]},
    {"key": "info", "name": "📌 Important", "dynamic": True, "perms": PUBLIC_RO, "channels": [
        {"key": "rules", "emoji": "📖", "name": "rules", "topic": "IP: play.evadenetwork.com · Java 1.7–26.4"},
        {"key": "announcements", "type": "news", "emoji": "📢", "name": "announcements", "topic": "Network news. Ping: @Announcements · play.evadenetwork.com"},
        {"key": "changelog", "type": "news", "emoji": "📝", "name": "changelog", "topic": "Every update to the network. · play.evadenetwork.com"},
        {"key": "status", "emoji": "🔴", "name": "server-status", "topic": "Restarts, maintenance and downtime. · play.evadenetwork.com"},
        {"key": "faq", "emoji": "❓", "name": "faq", "topic": "Answers to the questions everyone asks. · play.evadenetwork.com"},
    ]},
    {"key": "misc", "name": "✨ Miscellaneous", "perms": PUBLIC_RO, "channels": [
        {"key": "events", "type": "news", "emoji": "🎉", "name": "events", "topic": "What's on now, what's next and who won. Ping: @Events · play.evadenetwork.com"},
        {"key": "giveaways", "emoji": "🎁", "name": "giveaways", "topic": "Ping: @Giveaways · play.evadenetwork.com"},
        {"key": "polls", "emoji": "📊", "name": "polls", "perms": PUBLIC_RO, "topic": "Vote on what comes next. · play.evadenetwork.com"},
        {"key": "showcase", "emoji": "🏆", "name": "showcase", "topic": "Big wins, KOTH caps, tournament results and builds. · play.evadenetwork.com"},
        {"key": "milestones", "emoji": "🎖️", "name": "milestones",
         "topic": "Posted by the server: new players, playtime ranks and votes. · play.evadenetwork.com"},
        # Made by EvadeDiscord 1.5.0 (HcfFeed), which finds it by the ID in its config, so renaming is safe.
        {"key": "faction-top", "emoji": "🥇", "name": "faction-top", "plugin_made": True,
         "topic": "The HCF Faction Top, live: points, kills and KOTH wins. Updated every 5 minutes."},
    ]},
    {"key": "support", "name": "🛠️ Support & Suggestions", "perms": PUBLIC, "channels": [
        {"key": "create-ticket", "emoji": "🎫", "name": "create-ticket", "perms": PUBLIC_RO,
         "topic": "Open a private ticket with staff: support, reports, appeals, bugs, staff applications."},
        {"key": "support", "emoji": "🆘", "name": "support", "slowmode": 30,
         "topic": "Need help? Post your IGN, which realm, and what happened. · play.evadenetwork.com"},
        {"key": "bug-reports", "type": "forum", "emoji": "🐛", "name": "bug-reports", "slowmode": 60,
         "tags": ["Hub", "HCF", "Kit PvP", "Duels", "Discord", "Fixed"], "renamed_tags": {"Practice": "Duels"},
         "topic": ("One bug per post. Tag the realm.\n\n**IGN:**\n**What happened:**\n**How to make it happen again:**\n"
                   "Add a screenshot or clip. Dupes and exploits go in a private ticket instead (#create-ticket), so nobody copies them. "
                   "Using a bug instead of reporting it breaks the rules.")},
        {"key": "suggestions", "type": "forum", "emoji": "💡", "name": "suggestions", "slowmode": 60, "reaction": "👍",
         "tags": ["Hub", "HCF", "Kit PvP", "Duels", "Discord", "Accepted", "Denied"], "renamed_tags": {"Practice": "Duels"},
         "topic": ("One idea per post, tagged with the realm. Search first so it's not a repeat.\n"
                   "React 👍 on the ideas you want; the most wanted get looked at first.")},
    ]},
    {"key": "community", "name": "💬 Global", "perms": PUBLIC, "channels": [
        {"key": "general", "emoji": "💬", "name": "general", "slowmode": 2, "topic": "Chat about anything Evade Network · play.evadenetwork.com"},
        {"key": "off-topic", "emoji": "🎲", "name": "off-topic", "slowmode": 2, "topic": "play.evadenetwork.com"},
        {"key": "media", "emoji": "📸", "name": "media", "topic": "Screenshots, raid and KOTH clips, montages. · play.evadenetwork.com"},
        {"key": "bot-commands", "emoji": "🤖", "name": "bot-commands",
         "topic": "Try /status, /online, /leaderboard and /player <name> with the Evade Network bot. · play.evadenetwork.com"},
    ]},
    {"key": "hcf", "name": "⚔️ HCF", "perms": PUBLIC, "channels": [
        {"key": "hcf-announcements", "type": "news", "emoji": "📢", "name": "hcf-announcements", "perms": PUBLIC_RO,
         "topic": "SOTW, EOTW, KOTHs and map resets. Ping: @HCF Pings · play.evadenetwork.com"},
        {"key": "hcf-info", "emoji": "📜", "name": "hcf-info", "perms": PUBLIC_RO,
         "topic": "Map info, rules, team size, border, SOTW and EOTW times. · play.evadenetwork.com"},
        {"key": "hcf-general", "emoji": "💬", "name": "hcf-general", "slowmode": 2, "topic": "Talk HCF: maps, factions, raids. · play.evadenetwork.com"},
        {"key": "faction-recruitment", "type": "forum", "emoji": "🤝", "name": "faction-recruitment", "slowmode": 300,
         "tags": ["Recruiting", "Looking for a faction", "Looking for allies"],
         "topic": ("One post per faction or player; bump it by replying, not by reposting.\n\n"
                   "**Faction / IGN:**\n**Looking for:** members, a faction, or allies\n**Timezone:**\n**What you bring:**")},
    ]},
    {"key": "kitpvp", "name": "🗡️ Kit PvP & Duels", "perms": PUBLIC, "channels": [
        {"key": "kitpvp-info", "emoji": "📜", "name": "kitpvp-info", "perms": PUBLIC_RO,
         "topic": "Kits, killstreaks, duels, events and updates. Ping: @Kit PvP Pings · play.evadenetwork.com"},
        {"key": "kitpvp-general", "emoji": "💬", "name": "kitpvp-general", "slowmode": 2, "topic": "Talk Kit PvP and duels. · play.evadenetwork.com"},
        {"key": "duels", "emoji": "⚔️", "name": "find-a-duel", "topic": "Looking for a 1v1 or 2v2? Type /lfg here. In game: /duels · play.evadenetwork.com"},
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
    {"key": "staffcat", "name": "🛡️ Staff", "perms": STAFF_ONLY, "channels": [
        {"key": "staff-chat", "emoji": "🛡️", "name": "staff-chat", "topic": "Staff only: Staff, Developer, Admin, Owner."},
        {"key": "reports", "emoji": "🚨", "name": "reports",
         "topic": "In-game /report, /helpop and /appeal land here with the player's realm and location."},
        {"key": "server-alerts", "emoji": "📈", "name": "server-alerts",
         "topic": "Server started / stopping, lag (TPS) warnings and backup notices."},
        # DiscordSRV's "staff" game channel (EvadeHCF reports, anti-cheat alerts). Read-only for people, so nothing
        # typed here is relayed into game chat.
        {"key": "anticheat", "emoji": "🛰️", "name": "staff-alerts", "perms": STAFF_RO,
         "topic": "Reports and anti-cheat alerts from the server (DiscordSRV channel \"staff\"). Read-only."},
        {"key": "automod-log", "emoji": "🧹", "name": "automod-log", "perms": STAFF_RO,
         "topic": "Every message AutoMod blocked: who, where and which rule. No pings. Read-only."},
        {"key": "ticket-transcripts", "emoji": "📁", "name": "ticket-transcripts", "perms": STAFF_RO,
         "topic": "A transcript of every closed ticket."},
    ]},
    # Ticket channels are made here by EvadeDiscord, one per ticket, visible to its member and staff only.
    {"key": "tickets", "name": "🎫 Tickets", "perms": STAFF_ONLY, "channels": []},
    {"key": "console", "name": "🖥️ Console", "perms": CONSOLE, "channels": [
        {"key": "hcf-console", "emoji": "🖥️", "name": "console", "live_topic": True,
         "topic": "DiscordSRV console for the whole server (Hub, HCF and Kit PvP are one server)."},
    ]},
    {"key": "management", "name": "👑 Management", "perms": ADMIN_ONLY, "channels": [
        {"key": "admin-chat", "emoji": "👑", "name": "admin-chat"},
        {"key": "server-changelog", "emoji": "🛠️", "name": "server-changelog",
         "topic": "Internal notes on server changes: plugins, configs, restarts."},
    ]},
    # Old channels from before Practice joined Kit PvP and the realms became one server.
    # Hidden, not deleted, so nothing is lost; delete them by hand once you're sure.
    {"key": "practice", "name": "🗄️ Archive", "perms": ADMIN_ONLY, "channels": [
        {"key": "sneak-peeks", "type": "news", "emoji": "👀", "name": "sneak-peeks", "perms": ADMIN_ONLY, "topic": "Archived."},
        {"key": "hcf-patch-notes", "type": "news", "emoji": "📝", "name": "hcf-patch-notes", "perms": ADMIN_ONLY, "topic": "Archived: updates go in #changelog."},
        {"key": "hcf-clips", "emoji": "🎬", "name": "hcf-clips", "perms": ADMIN_ONLY, "topic": "Archived: clips go in #media."},
        {"key": "practice-chat", "emoji": "💬", "name": "practice-chat", "perms": ADMIN_ONLY, "topic": "Archived."},
        {"key": "practice-info", "emoji": "📜", "name": "practice-info", "perms": ADMIN_ONLY, "topic": "Archived."},
        {"key": "practice-general", "emoji": "💬", "name": "practice-general", "perms": ADMIN_ONLY, "topic": "Archived."},
        {"key": "hub-console", "emoji": "🖥️", "name": "hub-console", "perms": ADMIN_ONLY, "topic": "Archived."},
        {"key": "kitpvp-console", "emoji": "🖥️", "name": "kitpvp-console", "perms": ADMIN_ONLY, "topic": "Archived."},
        {"key": "practice-console", "emoji": "🖥️", "name": "practice-console", "perms": ADMIN_ONLY, "topic": "Archived."},
    ]},
]

SYSTEM_CHANNEL = "welcome"     # Discord's own join messages ("Glad you're here, ...") land in #welcome
RULES_CHANNEL = "rules"
UPDATES_CHANNEL = "admin-chat"
SAFETY_ALERTS_CHANNEL = "admin-chat"
DESCRIPTION = ("Evade Network is a Minecraft PvP server with Hardcore Factions, Kit PvP and duels, "
               "all free to play.")
WELCOME_SCREEN = {
    "description": "HCF and Kit PvP with duels. Join at play.evadenetwork.com (Java 1.7–26.4).",
    "channels": [
        ("java", "How to join the server", "☕"),
        ("rules", "Read the rules", "📖"),
        ("announcements", "Network news", "📢"),
        ("general", "Say hi", "💬"),
        ("support", "Get help", "🆘"),
    ],
}
# Discord's join questions. Picking a realm shows its channels and gives its ping role.
ONBOARDING = {
    "default": ["information", "faction-top", "welcome", "rules", "java", "announcements", "changelog", "status", "faq", "events",
                "giveaways", "polls", "showcase", "support", "create-ticket", "bug-reports", "suggestions",
                "general", "off-topic", "media", "bot-commands", "lounge", "link", "milestones"],
    "prompts": [
        {"title": "Which realms do you play?", "required": True, "options": [
            {"title": "HCF", "description": "Factions, raiding and KOTHs", "emoji": "⚔️", "roles": ["member", "ping-hcf"],
             "channels": ["hcf-announcements", "hcf-info", "hcf-general", "faction-recruitment",
                          "hcf-1", "hcf-2", "hcf-3"]},
            {"title": "Kit PvP", "description": "Grab a kit, fight and duel", "emoji": "🗡️", "roles": ["member", "ping-kitpvp"],
             "channels": ["kitpvp-info", "kitpvp-general", "duels", "duos", "duel-1", "duel-2"]},
        ]},
        {"title": "What do you want to be pinged for?", "options": [
            {"title": "Announcements", "description": "Big network news", "emoji": "📢", "roles": ["ping-announce"]},
            {"title": "Events", "description": "Tournaments, KOTHs and events", "emoji": "🎉", "roles": ["ping-events"]},
            {"title": "Duels", "description": "Someone wants a 1v1 or 2v2", "emoji": "⚔️", "roles": ["ping-practice"]},
            {"title": "Giveaways", "description": "Never miss a giveaway", "emoji": "🎁", "roles": ["ping-giveaways"]},
        ]},
    ],
}
COMMUNITY = True  # forums, news channels, onboarding, welcome screen
NO_BOT = True   # no always-on bot here: DiscordSRV does the game chat, AutoMod the moderation
AFK_CHANNEL = "afk"
AUTOMOD_ALERT_CHANNEL = "automod-log"  # staff can see what was blocked and undo a mistake
LOCKDOWN_CATEGORIES = ["community", "gamechat", "hcf", "kitpvp"]

TICKET_TYPES = [{"key": "support", "label": "Support", "emoji": "🆘", "staff": TICKET_STAFF}]
WELCOME_LINES = []
HELP_LINES = []
LEGAL_PAGES = False
LEGAL_NOTE = ""

# AutoMod never bans. Scams and mention raids: message blocked + 10 minute timeout. Everything else: blocked only.
# Limits: 10 patterns of 260 characters per rule, Rust regex (no lookahead, and no big {0,300} counts: Discord says the pattern is too big). tests/test_automod.py runs every pattern
# against scams it must catch and normal chat it must leave alone; add a line there when you change one.
SCAM_KEYWORDS = [
    "*free nitro*", "*nitro for free*", "*discord.gift*", "*steamcommunity.ru*", "*grabify*",
    "*iplogger*", "*iplis.ru*", "*2no.co*", "*yip.su*", "*02ip.ru*", "*blasze.tk*",
    "*free minecraft account*", "*alt generator*", "*free rank*", "*rank generator*", "*token grabber*",
]
_TLD = r"\.(com|gg|gift|gifts|ru|org|net|info|app|xyz|click|site|online|top|link|shop|pro|club)\b"
SCAM_REGEX = [
    # Look-alike Discord and Steam addresses
    r"(?i)\b(dlscord|dlsc[o0]rd|d1sc[o0]rd|discrod|disocrd|discorcl|dicsord|diskord|discorb|disc0rd|discord-?(gift|nitro|promo|event|free|claim)s?)[a-z0-9-]*" + _TLD,
    r"(?i)\b(stearn|steamcomm?un?n?lt|steamcomnun|steamcomunn?it|steamncommun|sleamcommun|steamcommunnit|steamconmunit)[a-z0-9-]*" + _TLD,
    # A link that shows one address and opens another
    r"(?i)\[\s*(https?://|www\.|steamcommunity\.|discord\.)[^\]]*\]\(\s*<?https?://",
    r"(?i)\bclaim\s+(your\s+)?(free\s+)?(discord\s+)?nitro\b",
    # Hacked accounts posting a link to everyone
    r"(?i)@(everyone|here)\b[\s\S]*https?://",
    r"(?i)\b(mr\s?beast|elon\s?musk)\b[\s\S]*\b(casino|crypto|btc|bitcoin)\b",
]
# Blocked without a timeout, because an honest player could post one.
RISKY_REGEX = [
    r"(?i)https?://\S+\.(exe|scr|bat|cmd|msi|vbs|ps1|jar)\b",                                          # straight to a program
    r"(?i)\b(bit\.ly|tinyurl\.com|shorturl\.at|is\.gd|cutt\.ly|rb\.gy|goo\.su|rebrand\.ly|adf\.ly|linkvertise\.com)/\S+",  # hidden address
    r"(?i)\b(try|test|play|check)\s+(out\s+)?(my|our)\s+(new\s+|indie\s+|first\s+)*game\b",            # how account stealers are spread
]
RISKY_ALLOW = ["*evadeclient.com*", "*evadenetwork.com*", "*modrinth.com*"]
PROFILE_KEYWORDS = ["*evade staff*", "*evade admin*", "*evade owner*", "*evade support*", "*evade network*", "*discord staff*",
                    "*discord support*", "*modmail*", "*free nitro*", "*discord.gg/*"]
INVITE_REGEX = [
    r"(?i)(discord\s?\.\s?gg|discord(app)?\.com/invite|dsc\.gg|invite\.gg|discord\.me)\s?/\s?\S+",
    r"(?i)\b(play|mc|join|hub|pvp)\.[a-z0-9-]+\.(net|com|org|gg|club|fun|xyz|me|us|eu|lol|pro)\b",      # other servers' addresses (rule 3)
]
# Our own invites and addresses. Evade Network: KPJ3TwpQdm, awtakx6Bhy. Evade Client: BxXAv6kvtw.
INVITE_ALLOW = ["*discord.gg/kpj3twpqdm*", "*discord.gg/awtakx6bhy*", "*discord.gg/bxxav6kvtw*", "*evadenetwork.com*", "*evadeclient.com*"]


IMG = ("https://raw.githubusercontent.com/fishsicles0/claude/cd42250f2dc25dba08f7b9a7cdff1b9137b0d7ab"
       "/discord-server/assets/network/headers/")
ROLES_HINT = "Pick it in **Channels & Roles** at the top of the channel list."


def _p(title, description, fields=(), image=None):
    post = {"title": title, "description": description, "fields": list(fields)}
    if image:
        post["image"] = IMG + image + ".jpg"
    return post


IP = CLIENT["ip"]
SITE = "https://evadenetwork.com"
INFO_BANNER = ("https://raw.githubusercontent.com/fishsicles0/claude/cd42250f2dc25dba08f7b9a7cdff1b9137b0d7ab"
               "/discord-server/assets/network/headers/information.png")
POSTS = {
    # Start-here hub: a banner, one card, and buttons. "#key" in a button opens that channel.
    "information": [{
        "card": True,
        "title": "Welcome to the official Evade Network Discord! <:evade:1588056631927636043>",
        "description": (
            "Evade Network is a Minecraft PvP network with **HCF** and **Kit PvP & Duels**, and more on the way. "
            "This is your go-to channel for everything you need: how to join the server, linking your Minecraft "
            "account to get your rank here, the rules, and the official Evade Network website and store.\n\n"
            "Staff support is only given here on our official Discord. Need help? Open a ticket in #create-ticket.\n\n"
            "Welcome to Evade Network. See you in game."),
        "lines": [f"**IP** `{IP}` · Java 1.7 to 26.4"],
        "banner": INFO_BANNER,
        "buttons": [
            [("How to Play", "🎮", "#java"), ("Link Account", "🔗", "#link"), ("Rules", "📖", "#rules")],
            [("Website", "🌐", SITE), ("Store", "🛒", SITE + "/store"), ("FAQ", "❓", "#faq")],
        ]}],
    # #welcome is Discord's join-message feed (SYSTEM_CHANNEL); the start-here card lives in #information.
    "rules": [_p("Evade Network Rules", (
        "These apply in game and on Discord.\n\n"
        "**1. Be respectful.** No harassment, slurs, threats or hate speech.\n\n"
        "**2. No cheating.** No hacked clients, x-ray, macros, auto-clickers, or exploiting bugs. "
        "Report bugs in #bug-reports instead of using them.\n\n"
        "**3. No advertising** other servers or Discords, in game or here.\n\n"
        "**4. No spam,** including chat floods, caps spam and repeated messages.\n\n"
        "**5. Keep it SFW** in chat, names, skins and builds.\n\n"
        "**6. No ban or mute evasion** on alts.\n\n"
        "**7. Follow Discord's Terms of Service.**\n\n"
        "**On HCF:** teams of 5 at most, no teaming with other teams, and no logging out to dodge a fight. More in #hcf-info.\n\n"
        "**Seen a cheater?** `/report <name> <why>` in game, or a ticket in #create-ticket with a clip.\n"
        "**Punished unfairly?** `/appeal` in game or an appeal ticket. Someone who wasn't involved reads it."), image="rules"),
        _p("🔒 Keep your account safe", (
            "• **Staff never DM you first** or ask for your password, email or a login code. The only messages you get from us are from "
            "the Evade Network bot, like the copy of a closed ticket.\n"
            "• **Real staff have the Staff, Admin or Owner role here.** Click their name to check.\n"
            "• **Free Nitro, free ranks, \"test my game\" and QR codes** are how accounts get stolen. If a friend sends one, "
            "their account may be hacked.\n"
            "• **Never run a mod or program** a stranger sends you.\n"
            "• **Turn on two-factor authentication** on Discord and on your Microsoft account.\n\n"
            "**Clicked something bad?** Change your Discord password, which signs everyone else out. Then open a ticket in #create-ticket.\n"
            "**Message blocked by mistake?** Tell us in a ticket too."))],
    "announcements": [_p("📢 Announcements", "Network news and big updates. Want a ping? " + ROLES_HINT)],
    "changelog": [_p("📝 Changelog", "Every update to Evade Network is posted here, automatically after each server update. "
                      "Follow this channel to get updates in your own server.")],
    "events": [_p("🎉 Events", (
        "The board below shows what's on now, what's next and who won last. The bigger events get their own post, "
        "which turns into the result when it's over. Best wins also go in #showcase.\n\n"
        "In game, `/events` leads you to each one. Want a ping? " + ROLES_HINT), image="events")],
    "giveaways": [_p("🎁 Giveaways", "Giveaways are posted here. Press **🎉 Enter** on one to join, press it again to leave. "
                      "Winners are drawn at random when time's up and announced here; claim your prize with a ticket in #create-ticket.\n\n"
                      "Want a ping for new ones? " + ROLES_HINT + "\nNobody will ever DM you first about a prize.")],
    "status": [_p("🔴 Server Status", (
        f"**IP:** `{IP}`\n\nRestarts, maintenance and downtime are posted here. "
        "If you can't connect, check here first, then ask in #support."), image="status")],
    "link": [_p("🔗 Link your Minecraft account", (
        "**1.** Join `" + IP + "` and type `/verify`.\n"
        "**2.** You get a 4-digit code. Type `/verify` and the code in any channel here. Only you see the answer.\n"
        "**3.** Done. You get the **Linked** role, and if you own Raider, Warlord or Evader, that role too.\n\n"
        "Unlink any time with `/discord unlink` in game. The code only proves the account is yours: "
        "nobody will ever ask for your password or email.\n\n"
        "**Bot commands** (best in #bot-commands)\n"
        "`/status` network status and TPS · `/online` who's on, by realm · `/player <name>` someone's stats\n"
        "`/leaderboard` the best on HCF, Kit PvP and duels · `/lfg` find a duel, a 2v2 partner or an HCF team"))],
    "milestones": [_p("🎖️ Milestones", "The server posts here by itself: new players joining for the first time, "
                      "playtime ranks reached, and votes. Say congrats in #general!")],
    "staff-chat": [_p("🛡️ Staff guide", (
        "**Tickets**\n"
        "• Press **Claim** before you answer, so two people don't reply at once.\n"
        "• **Close** saves a transcript to #ticket-transcripts and sends the member a copy.\n"
        "• Reports about staff and staff applications only reach Admins and the Owner.\n"
        "• Never take reports or appeals in DMs. If you gave the punishment, let someone else read the appeal.\n\n"
        "**Punishments**\n"
        "• In game, use `/punish <player>`: it picks the right step and keeps the history.\n"
        "• On Discord: `/warn` first, then time out, then kick. Bans are for Admins. `/warnings` shows what someone already got.\n"
        "• The anti-cheat only raises alerts. Watch the player before you act.\n\n"
        "**AutoMod**\n"
        "• It blocks slurs, spam, scams, invites and other servers' addresses. Each one is in #automod-log.\n"
        "• Scams and mention raids also get a 10 minute timeout. It never bans. If it got one wrong, right-click the member and remove the timeout.\n\n"
        "**Hacked account or raid**\n"
        "• Someone suddenly posts scam links? Time them out for a day and delete the messages. Don't ban: the owner usually gets the account back.\n"
        "• Lots of new accounts at once? An Admin can pause invites in Server Settings > Safety Setup.\n\n"
        "**Bot commands**\n"
        "`/warn` `/warnings` · `/ticket-add` `/ticket-remove` `/close` · `/giveaway start` · `/poll` · `/changelog` · `/say`\n\n"
        "**Your account**\n"
        "• Turn on two-factor authentication.\n"
        "• Never run a file, scan a QR code or log in through a link someone sends you, staff included."))],
    "reports": [_p("🚨 Reports", "Every in-game `/report`, `/helpop` and `/appeal` lands here with the player's realm and "
                   "coordinates, and pings @Staff.\n\nPress **I'm on it** before you start, so nobody doubles up, then **Done** or "
                   "**Nothing to do**. The player gets a short message in game, but never what you decided.\n\n"
                   "If you gave the punishment, let someone else read the appeal.")],
    "server-alerts": [_p("📈 Server Alerts", "The server posts here when it starts or stops, when TPS drops below 15 "
                         "(and when it recovers), and when a backup finishes.")],
    "java": [_p("➡️ Joining on Java", (
        "**1.** Open your Java Minecraft launcher and head to **Multiplayer**.\n"
        f"**2.** Click **Add Server**, then enter `Evade Network` for the **Server Name** and `{IP}` "
        "for the **Server Address**.\n"
        "**3.** Click **Done**, then double-click **Evade Network** in your server list to join.\n\n"
        "**Which version?**\n"
        "Any Java version from **1.7** up to **26.4** can join. The server runs **1.21.11**, so that's the "
        "smoothest version to play on. On older versions, newer blocks show as the closest older block. "
        "Versions before 1.7 can't join.\n\n"
        "In the **Hub**, pick a realm to play: HCF or Kit PvP (duels are inside Kit PvP)."), image="java")],
    "hub-chat": [_p("💬 Hub Chat", "This channel is **linked to Hub chat in game**. Messages here appear in game, and game chat appears here. Game rules apply.")],
    "hcf-chat": [_p("💬 HCF Chat", "This channel is **linked to HCF chat in game**, both ways. Game rules apply.")],
    "kitpvp-chat": [_p("💬 Kit PvP Chat", "This channel is **linked to Kit PvP chat in game**, both ways. Game rules apply.")],
    # Numbers come from EvadeHCF's config.yml (2.0.1.1). SOTW and EOTW have no dates yet; /schedule shows them once set.
    "hcf-info": [
        _p("⚔️ How HCF works", (
            "Make a team, claim land, build a base and raid everyone else's.\n\n"
            "**Your first 10 minutes**\n"
            "**1.** You get a starter kit when you arrive. Type `/reclaim` for a free pack on top.\n"
            "**2.** `/f create <name>`, or find a team in #faction-recruitment. `/lff` in game or `/lfg` here tells teams you're looking.\n"
            "**3.** Walk out along one of the four roads and claim past the warzone, 500 blocks from spawn, with `/f claim`.\n"
            "**4.** `/f sethome`, then build. New players can't be hurt for their first hour, or until `/pvp enable`.\n\n"
            "Stuck? `/guide` opens the full help menu."), fields=[
            ("Team size", "5 players", True),
            ("Claim", "1 per team, up to 32 × 32", True),
            ("Deathban", "5 minutes", True),
            ("Map", "The border is 1750 blocks from spawn. `/worldmap` shows all of it.", False),
            ("DTR", "5 on your own, otherwise 2 per member (10 at most). Each death costs 1. At **0** your team is **raidable**: "
                    "anyone can break in and open your chests.", False),
            ("Map kit", "Protection II, Sharpness II, Power III. `/mapkit` lists every limit.", False),
            ("Classes", "Wear a full set to become a Bard, Archer, Rogue, Mage or Miner. `/class`", False),
        ], image="hcf"),
        _p("🏰 HCF events", (
            "All times are Eastern (ET). `/schedule` in game counts down to the next one.\n"
            "KOTH starts when two teams are out on the map. Events wait up to 12 minutes for enough players."), fields=[
            ("Every day", "**KOTH** 2 AM, 8 AM, 2 PM, 8 PM\n**Stairway to Heaven** and **Destroy the Core** take turns every hour at half past\n"
                          "**Gates of Hell** 7:00 to 7:45 PM in the Nether: double mobs, crops, ore and XP, 20 minutes a day each. `/gates`\n"
                          "**Survival Games** 1 PM\n**Skydrops** 4 PM\n**Spleef** 5 PM, then a **Treasure Hunt** at 5:10 PM\n**One in the Chamber** 11 PM", False),
            ("Every week", "**Monday** Warzone Boss 10 PM\n**Tuesday** Egg Hunt 6 PM, Totem 10 PM\n**Wednesday** Kill the King 10 PM\n"
                           "**Thursday** Egg Hunt 6 PM, Warzone Boss 10 PM\n"
                           "**Friday** Kill Confirmed 6 PM, Faction Tournament 9 PM, Hot Zone 10 PM\n"
                           "**Saturday** Citadel 6 PM, Feast 10 PM\n**Sunday** Dragon Fight 3 PM, Conquest 6 PM, Payload 10 PM", False),
            ("Where", "**Citadel** 0, -416\n**Conquest** 0, 408\n**Ember KOTH** 360, -360\n**Obsidian KOTH** -360, 360\n"
                      "**Destroy the Core** -360, -360\n**Stairway to Heaven** 360, 360", False),
            ("Any time", "**The Rift** (`/rift`): a team dungeon you can clear once a day\n**Map Pass** (`/pass`): 50 free tiers every map\n"
                         "**Missions** (`/missions`) and **weekly challenges** (`/challenges`)\n"
                         "**Bunkers** and **Potion Games**: staff start them. Type `/games join` when you see it in chat.", False),
        ]),
        _p("📜 HCF rules", (
            "The rules in #rules, plus:\n\n"
            "• **5 players a team.** No teaming or truces with other teams.\n"
            "• **Don't log out to dodge a fight.** Your body stays for 30 seconds, and if it dies, you die.\n"
            "• **No abusing bugs** to get into a base. Report them in a private ticket.\n\n"
            "Raiding a raidable team is part of the game: check your DTR with `/f who`.")),
    ],
    "hcf-announcements": [_p("📢 HCF Announcements", "SOTW, EOTW, KOTHs and map resets. Want a ping? " + ROLES_HINT)],
    "kitpvp-info": [_p("🗡️ Kit PvP & Duels", (
        "Pick a kit, drop into Agora and build a killstreak. Old 1.8 combat, and your kit is free every life.\n\n"
        "**Get there:** pick Kit PvP in the Hub, or type `/kitpvp`."), fields=[
        ("Kits", "Fighter, Tank, Archer, Scout, Potter, Berserker, Classic and Soup. All free and evenly matched.", False),
        ("Duels", "`/duels` to queue or `/duel <name>` to challenge someone. 15 kits, 8 of them ranked, including NoDebuff, "
                  "Build UHC, Boxing and Sumo. Your rating is in `/elo`.", False),
        ("Every day (ET)", "**8 PM** Golden Hour: 10 minutes of double coins and XP\n**9 PM** Practice Cup: a 1v1 bracket, "
                           "4 players or more. `/ptourney join`", False),
        ("Keys", "Vote with `/vote` for a free Common Key per site.", False),
        ("Pings", ROLES_HINT, False),
    ], image="kitpvp")],
    "duels": [_p("⚔️ Find a Duel", (
        "Looking for someone to fight? Type `/lfg`, pick a duel or 2v2, and add your kit and region if you like. "
        "It shows here and in game, others press **I'm in**, and it closes after an hour.\n\n"
        "Want a ping when someone's looking? " + ROLES_HINT))],
    "support": [_p("🆘 Support", (
        "Need help? Post here with:\n• Your **IGN**\n• Which **realm** (Hub, HCF or Kit PvP)\n"
        "• What happened, with a screenshot if you can\n\n"
        "Private or about another player? Open a ticket in #create-ticket instead.\n\n"
        "Nobody from Evade Network will ever ask for your password."), image="support")],
    "faq": [_p("❓ Frequently Asked Questions", "", fields=[
        ("What's the IP?", f"`{IP}`", False),
        ("Which versions can join?", "Java **1.7 to 26.4**. The server runs **1.21.11**, so that version plays best. "
         "Versions before 1.7 can't join.", False),
        ("How do I get to a realm?", "You spawn in the **Hub**. Pick HCF or Kit PvP there. Duels are inside Kit PvP (`/duels`).", False),
        ("Why can't I see the HCF or Kit PvP channels?",
         "Pick your realms in **Channels & Roles** at the top of the channel list.", False),
        ("How do I get pinged for events or giveaways?", ROLES_HINT, False),
        ("Is the server down?", "Check #server-status. Restarts and downtime are posted there. The **Online** counter at the top of the channel list shows how many are playing.", False),
        ("How do I vote, and what do I get?", "Type `/vote` in game. Each site gives you a free Kit PvP Common Key, once a day.", False),
        ("What's the store?", "Nothing in it costs real money. Win HCF events or finish in a map's top 3 factions and you get gift card "
         "credit. Spend it at evadenetwork.com/store on books, ability items, keys, looks and ranks.", False),
        ("What are Raider, Warlord and Evader?", "HCF ranks from the store, for looks and fun only. Link your account with `/verify` "
         "and you get your rank's role here. Evader also opens the game chat channels.", False),
        ("I died on HCF and can't join", "That's a deathban. It lasts 5 minutes, or 10 if you die again within half an hour.", False),
        ("How do I link my Minecraft account?", "Type `/verify` in game, then type `/verify` and the 4-digit code here. "
         "You get the **Linked** role and your rank shows here.", False),
        ("How do I talk to staff privately?", "Open a ticket in #create-ticket. Only you and staff see it. "
         "Linked players can also type `/ticket <message>` in game.", False),
        ("I found a bug / have an idea", "Make a post in #bug-reports or #suggestions and tag the realm.", False),
        ("Someone DMed me about a prize or a free rank", "It's a scam. Evade Network never DMs you first and "
         "will never ask for your password.", False),
    ])],
}
