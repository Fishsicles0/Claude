"""Tempest Return: a competitive Minecraft factions team (no verification step).

Build:  SERVER=tempest python3 setup_rest.py 1579834325749469327 [--update]

Security model
--------------
* No verification step: anyone who joins sees #welcome, #rules, #recruitment and #apply-and-contact
  straight away, and can open an application. Everything else needs the **Member** role.
* Faction channels need **Recruit** or higher. Base coordinates, wall checks and raid alerts need
  **Member** or higher, so trial recruits and allies never see where the base is.
* Only Leader has Administrator. Co-Leader gets specific permissions; Officers moderate.
* Nobody below Co-Leader can create invites.
"""

CLIENT = {
    "name": "Tempest Return",
    "short": "Tempest",
    "site": "",
    "download_url": "",
    "minecraft": "",
    "loader": "",
    "java": "",
    "menu_key": "",
    "version": "",
    "color": 0x3E7BFA,     # storm blue
}
BOT_NAME = "Fish's AI"
ICON_PATH = ""   # keep the server's own icon

SECURITY = {
    "min_account_age_days": 14,
    "verify_fail_cooldown": 60,
    "raid_joins": 8,
    "raid_window": 30,
    "nuke_actions": 3,
    "nuke_window": 60,
    "max_open_tickets": 1,
    "ticket_cooldown": 600,
    "members_can_invite": False,
    "verification_level": "low",    # verified email only, no waiting
    "verify_mode": "none",          # no Verify step: new people see the public channels straight away
}

_BASE = [
    "view_channel", "send_messages", "send_messages_in_threads", "create_public_threads",
    "read_message_history", "add_reactions", "embed_links", "attach_files",
    "use_external_emojis", "use_external_stickers", "use_application_commands",
    "connect", "speak", "stream", "use_voice_activation", "use_embedded_activities",
    "change_nickname", "request_to_speak",
]
_OFFICER = [
    "kick_members", "moderate_members", "manage_messages", "manage_threads", "manage_nicknames",
    "mute_members", "deafen_members", "move_members", "view_audit_log",
]
_COLEADER = _OFFICER + [
    "ban_members", "manage_channels", "manage_roles", "manage_guild", "manage_webhooks",
    "manage_expressions", "create_expressions", "manage_events", "create_events",
    "mention_everyone", "priority_speaker", "create_instant_invite",
]

ROLES = [
    {"key": "leader", "name": "Leader", "color": 0x3E7BFA, "hoist": True, "admin": True},
    {"key": "admin", "name": "Co-Leader", "color": 0x6C9BFF, "hoist": True, "perms": _COLEADER},
    {"key": "bot", "name": "Bot", "color": 0x95A5A6, "hoist": True,
     "perms": ["view_channel", "send_messages", "embed_links", "attach_files", "read_message_history", "add_reactions"]},
    {"key": "mod", "name": "Officer", "color": 0x8FD3FF, "hoist": True, "perms": _OFFICER},
    {"key": "member", "name": "Member", "color": 0xE8E8E8, "hoist": True, "perms": _BASE},
    {"key": "recruit", "name": "Recruit", "color": 0x9E9E9E, "hoist": True},
    {"key": "ally", "name": "Ally", "color": 0x3BA55D, "hoist": True},
    # Ping roles: no permissions, anyone can @mention them.
    {"key": "ping-raid", "name": "Raid Alerts", "color": 0xFF4D4D, "mentionable": True},
    {"key": "ping-br", "name": "Battle Royale", "color": 0xFFA94D, "mentionable": True},
    {"key": "ping-warden", "name": "Warden", "color": 0x2FB5A3, "mentionable": True},
    {"key": "ping-crates", "name": "Loot Crates", "color": 0xFFD43B, "mentionable": True},
    {"key": "ping-koth", "name": "KOTH", "color": 0xB197FC, "mentionable": True},
    {"key": "ping-megakoth", "name": "Mega KOTH", "color": 0x9775FA, "mentionable": True},
]
EVERYONE_PERMS = ["read_message_history", "use_application_commands"]

ADMINS = ["admin"]               # Leader has Administrator anyway
STAFF = ["mod", *ADMINS]
TICKET_STAFF = ["mod", *ADMINS]


def _see(*roles, send=True):
    return {r: {"view_channel": True, **({} if send else {"send_messages": False})} for r in roles}


_HIDE = {"@everyone": {"view_channel": False}}
GATE = {"@everyone": {"view_channel": True, "send_messages": False, "add_reactions": False,
                      "create_public_threads": False, "create_private_threads": False}}
GATE_RULES = GATE
# Everyone (no verification) can read #recruitment and use #apply-and-contact.
GUEST_RO = {"@everyone": {"view_channel": True, "send_messages": False, "create_public_threads": False,
                          "send_messages_in_threads": False},
            **_see("mod", "admin")}
# Everything else needs the Member role (or Officer and up).
FACTION = {**_HIDE, **_see("member", "mod", "admin")}
FACTION_RO = {**_HIDE, **_see("member", send=False), **_see("mod", "admin")}
MEMBERS = {**_HIDE, **_see("member", "mod", "admin")}
ALLIES = {**_HIDE, **_see("ally", "member", "mod", "admin")}
OFFICERS = {**_HIDE, **_see("mod", "admin")}
LEADERS = {**_HIDE, **_see("admin")}
TICKETS = {**_HIDE, **_see("mod", "admin")}
LOG_LEAD = {**_HIDE, **_see("admin", send=False)}
LOG_OFF = {**_HIDE, **_see("mod", "admin", send=False)}

CATEGORIES = [
    {"key": "gate", "name": "✅ Start Here", "perms": GATE, "channels": [
        {"key": "welcome", "emoji": "👋", "name": "welcome", "perms": GATE_RULES,
         "topic": "Start here: who we are, how to get in, and where everything is."},
        {"key": "rules", "emoji": "📖", "name": "rules", "perms": GATE_RULES, "topic": "Read the rules, then check #recruitment."},
    ]},
    {"key": "public", "name": "⛈️ Tempest Return", "perms": FACTION_RO, "channels": [
        {"key": "about", "emoji": "⛈️", "name": "about-tempest"},
        {"key": "announcements", "emoji": "📢", "name": "announcements", "type": "news"},
        {"key": "wins", "emoji": "🏆", "name": "wins-and-ftop", "topic": "Raids, F-Top placements and season results."},
        {"key": "recruitment", "emoji": "📝", "name": "recruitment", "perms": GUEST_RO, "topic": "Requirements and how to apply."},
        {"key": "create-ticket", "emoji": "🎫", "name": "apply-and-contact", "slowmode": 60,
         "perms": {**GUEST_RO, "@everyone": {"view_channel": True, "send_messages": True}},
         "topic": "Apply to join, request an alliance, or contact leadership."},
        {"key": "lobby", "emoji": "💬", "name": "lobby", "perms": FACTION, "slowmode": 3,
         "topic": "Chat for Tempest Return members."},
    ]},
    {"key": "faction", "name": "⚔️ Faction", "perms": FACTION, "channels": [
        {"key": "faction-rules", "emoji": "📜", "name": "faction-rules", "perms": FACTION_RO},
        {"key": "roster", "emoji": "👥", "name": "roster", "perms": FACTION_RO},
        {"key": "general", "emoji": "💬", "name": "general"},
        {"key": "raid-planning", "emoji": "🗺️", "name": "raid-planning"},
        {"key": "cannoning", "emoji": "💣", "name": "cannoning"},
        {"key": "grinding", "emoji": "💰", "name": "grinding-and-money"},
        {"key": "loot-log", "emoji": "📦", "name": "loot-log"},
        {"key": "clips", "emoji": "🎬", "name": "clips"},
        {"key": "schematics", "emoji": "📐", "name": "schematics"},
    ]},
    {"key": "base", "name": "🔒 Base", "perms": MEMBERS, "channels": [
        {"key": "base-coords", "emoji": "📍", "name": "base-coords", "topic": "Members only. Never screenshot or share outside."},
        {"key": "wall-checks", "emoji": "🧱", "name": "wall-checks"},
        {"key": "alerts", "emoji": "🚨", "name": "raid-alerts", "topic": "We're being raided / walls breached. Everyone online, get on."},
    ]},
    {"key": "allies", "name": "🤝 Allies", "perms": ALLIES, "channels": [
        {"key": "ally-chat", "emoji": "🤝", "name": "ally-chat"},
        {"key": "diplomacy", "emoji": "🕊️", "name": "diplomacy", "perms": OFFICERS,
         "topic": "Truces, allies, enemies and deals. Leadership only."},
        {"key": "ally-voice", "emoji": "🔊", "name": "Ally Comms", "type": "voice"},
    ]},
    {"key": "voice", "name": "🔊 Voice", "perms": FACTION, "channels": [
        {"key": "lobby-voice", "emoji": "🛋️", "name": "Lobby", "type": "voice"},
        {"key": "raid-1", "emoji": "⚔️", "name": "Raid 1", "type": "voice"},
        {"key": "raid-2", "emoji": "⚔️", "name": "Raid 2", "type": "voice"},
        {"key": "defense", "emoji": "🛡️", "name": "Defense", "type": "voice"},
        {"key": "grind", "emoji": "💰", "name": "Grind", "type": "voice"},
        {"key": "afk", "emoji": "💤", "name": "AFK", "type": "voice",
         "perms": {**FACTION, "member": {"view_channel": True, "speak": False}}},
    ]},
    {"key": "tickets", "name": "🎫 Open Tickets", "perms": TICKETS, "channels": []},
    {"key": "leadership", "name": "👑 Leadership", "perms": OFFICERS, "channels": [
        {"key": "leaders-chat", "emoji": "👑", "name": "leaders-chat"},
        {"key": "applications-review", "emoji": "📋", "name": "applications-review"},
        {"key": "punishments", "emoji": "⚖️", "name": "punishments"},
        {"key": "co-leaders", "emoji": "🗝️", "name": "co-leaders", "perms": LEADERS},
        {"key": "leaders-voice", "emoji": "🔊", "name": "Leadership", "type": "voice"},
    ]},
    {"key": "logs", "name": "📜 Logs", "perms": LOG_LEAD, "channels": [
        {"key": "security-alerts", "emoji": "🚨", "name": "security-alerts"},
        {"key": "mod-log", "emoji": "🔨", "name": "mod-log", "perms": LOG_OFF},
        {"key": "member-log", "emoji": "👥", "name": "member-log", "perms": LOG_OFF},
        {"key": "ticket-transcripts", "emoji": "🗂️", "name": "ticket-transcripts", "perms": LOG_OFF},
        {"key": "message-log", "emoji": "✏️", "name": "message-log", "perms": LOG_OFF},
        {"key": "role-log", "emoji": "🏷️", "name": "role-log"},
        {"key": "server-log", "emoji": "⚙️", "name": "server-log"},
    ]},
]

SYSTEM_CHANNEL = "member-log"
RULES_CHANNEL = "rules"
UPDATES_CHANNEL = "security-alerts"
AFK_CHANNEL = "afk"
AUTOMOD_ALERT_CHANNEL = "mod-log"
LOCKDOWN_CATEGORIES = ["public", "faction"]

TICKET_TYPES = [
    {"key": "apply", "label": "Apply to join Tempest Return", "emoji": "📝", "staff": TICKET_STAFF, "questions": [
        {"id": "ign", "label": "Minecraft IGN", "max": 16},
        {"id": "experience", "label": "Factions experience (servers, F-Top, seasons)", "long": True, "max": 600},
        {"id": "skills", "label": "What do you bring? (PvP, cannoning, grinding…)", "long": True, "max": 400},
        {"id": "time", "label": "Timezone and hours you can play", "max": 100},
        {"id": "vouch", "label": "Who referred you / past factions", "required": False, "max": 200},
    ]},
    {"key": "ally", "label": "Alliance or truce request", "emoji": "🤝", "staff": ADMINS, "questions": [
        {"id": "faction", "label": "Your faction name", "max": 50},
        {"id": "leader", "label": "Your leader's IGN", "max": 16},
        {"id": "offer", "label": "What are you proposing?", "long": True, "max": 600},
    ]},
    {"key": "report", "label": "Report someone", "emoji": "🚩", "staff": TICKET_STAFF},
    {"key": "appeal", "label": "Appeal a punishment", "emoji": "⚖️", "staff": ADMINS},
    {"key": "other", "label": "Contact leadership", "emoji": "💬", "staff": TICKET_STAFF},
]

# Welcome cards for newly approved members go in the public lobby; #welcome stays a clean landing page.
WELCOME_CHANNEL = "lobby"
VERIFY_APPROVERS = ["admin"]   # Co-Leader; the Leader, owner and Administrator roles can always approve
BANNER = ""

WELCOME_LINES = [
    "📝 Want in? Read #recruitment and apply in #create-ticket",
    "Accepted applicants get **Member**, which unlocks the rest of the server.",
]
HELP_LINES = ["Rules: #rules · Recruitment: #recruitment · Apply: #create-ticket"]
LEGAL_PAGES = False
LEGAL_NOTE = ""

SCAM_KEYWORDS = [
    "*free nitro*", "*nitro for free*", "*discord.gift*", "*steamcommunity.ru*", "*grabify*",
    "*iplogger*", "*free minecraft account*", "*alt generator*", "*token grabber*",
]
PROFILE_KEYWORDS = ["*tempest leader*", "*tempest staff*", "*discord staff*", "*free nitro*"]
INVITE_REGEX = [r"(discord\.gg|discord(app)?\.com/invite|dsc\.gg)/\S+"]


def _p(title, description, fields=()):
    return {"title": title, "description": description, "fields": list(fields)}


# No bot messages in this server: channel descriptions carry the guidance instead.
POSTS = {}
