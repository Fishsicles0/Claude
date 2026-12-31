"""Discord server layout for a Minecraft PvP / performance client.

Fill in CLIENT and SECURITY, then run setup_server.py (builds the server) and bot.py
(verification, tickets, logs, anti-raid). Everything below is matched by its "key", so
you can rename channels or change emojis and re-run with --update.

Security model
--------------
* @everyone can see nothing except #rules and #verify. Pressing Verify gives the Member
  role, which unlocks the member channels. New channels are hidden by default.
* Only Founder and Owner have Administrator. Admin gets the specific permissions it needs,
  so a compromised Admin account can't take over the server.
* Bans, role management, webhooks and invites are restricted to Admin and above.
* Every restricted area also lists Admin explicitly, since Admin has no Administrator.
"""

# ── Your client ───────────────────────────────────────────────────────────────
CLIENT = {
    "name": "Evade Client",               # shown in posts and the server name (--name)
    "short": "Client",                    # one word, used for AutoMod rule names
    "site": "https://evadeclient.com",    # website (no trailing slash)
    "download_url": "https://evadeclient.com/download",
    "minecraft": "1.21.11",
    "versions": "26.3 and 1.21.11",       # every supported version; the hourly sync reads it from version.json
    "loader": "Fabric",
    "java": "21",
    "menu_key": "Right Shift",
    "version": "2.1.0",                   # bump and run setup_rest.py --update after a release
    "color": 0x5865F2,                    # brand colour for embeds
}
BOT_NAME = "Evade Client"   # the bot/app name, used on its Terms and Privacy pages
ICON_PATH = str(__import__("pathlib").Path(__file__).with_name("assets") / "bot-avatar.png")   # path to a PNG/JPG for the server icon, or leave empty

# ── Security settings (used by setup_server.py and bot.py) ───────────────────
SECURITY = {
    "min_account_age_days": 7,        # younger Discord accounts can't self-verify; staff can /verify them
    "verify_fail_cooldown": 60,       # seconds to wait after a wrong verification answer
    "raid_joins": 10,                 # this many joins ...
    "raid_window": 30,                # ... within this many seconds turns on raid mode
    "nuke_actions": 3,                # one person deleting/banning this many things ...
    "nuke_window": 60,                # ... within this many seconds triggers an anti-nuke alert
    "max_open_tickets": 1,            # per member
    "ticket_cooldown": 300,           # seconds between tickets from the same member
    "members_can_invite": False,      # let Members create invite links
    "verification_level": "low",     # no 10-minute wait: people just press Verify     # Discord's own gate: low | medium | high | highest
}

# ── Roles ─────────────────────────────────────────────────────────────────────
# Highest first. "admin" grants Administrator (keep this to Founder and Owner).
_MEMBER_PERMS = [
    "view_channel", "send_messages", "send_messages_in_threads", "create_public_threads",
    "read_message_history", "add_reactions", "embed_links", "attach_files",
    "use_external_emojis", "use_external_stickers", "use_application_commands",
    "connect", "speak", "stream", "use_voice_activation", "use_embedded_activities",
    "change_nickname", "request_to_speak",
]
_MOD_PERMS = [
    "kick_members", "moderate_members", "manage_messages", "manage_threads", "manage_nicknames",
    "mute_members", "deafen_members", "move_members", "view_audit_log", "create_instant_invite",
]
_ADMIN_PERMS = _MOD_PERMS + [
    "ban_members", "manage_channels", "manage_roles", "manage_guild", "manage_webhooks",
    "manage_expressions", "create_expressions", "manage_events", "create_events",
    "mention_everyone", "priority_speaker", "view_guild_insights",
]

ROLES = [
    {"key": "founder", "name": "Founder", "color": 0xF1C40F, "hoist": True, "admin": True},
    {"key": "owner", "name": "Owner", "color": 0xE74C3C, "hoist": True, "admin": True},
    {"key": "admin", "name": "Admin", "color": 0xE67E22, "hoist": True, "perms": _ADMIN_PERMS},
    {"key": "bot", "name": "Bot", "color": 0x95A5A6, "hoist": True,
     "perms": ["view_channel", "send_messages", "embed_links", "attach_files", "read_message_history",
               "add_reactions", "use_external_emojis"]},
    {"key": "developer", "name": "Developer", "color": 0x9B59B6, "hoist": True,
     "perms": ["create_instant_invite", "priority_speaker"]},
    {"key": "mod", "name": "Mod", "color": 0x3498DB, "hoist": True, "perms": _MOD_PERMS},
    {"key": "beta", "name": "Beta Tester", "color": 0x2ECC71, "hoist": True},
    {"key": "member", "name": "Member", "color": 0x99AAB5,
     "perms": _MEMBER_PERMS + (["create_instant_invite"] if SECURITY["members_can_invite"] else [])},
    {"key": "server-chat", "name": "Server Chat", "color": 0x57F287},   # opened 🎮︱server-chat, now hidden
    # Members give themselves these in #roles (PING_ROLES below). No permissions, and only staff and the bot can ping them.
    {"key": "ping-updates", "name": "Update Pings"},
    {"key": "ping-events", "name": "Event Pings"},
]
# The buttons in #roles and in the message people get after verifying. "ping" = what they'd be pinged for.
PING_ROLES = [
    {"key": "ping-updates", "label": "Update Pings", "emoji": "🚀", "ping": "a big Evade release comes out"},
    {"key": "ping-events", "label": "Event Pings", "emoji": "🎉", "ping": "there's a game night, event or giveaway"},
]
RELEASE_PING = "ping-updates"   # sync_site.py pings this role in #changelog for a bigger release
# @everyone (unverified) gets nothing at server level; the gate channels allow what they need.
EVERYONE_PERMS = ["read_message_history", "use_application_commands"]

# Groups used below and by bot.py (role keys).
ADMINS = ["admin"]                       # Founder/Owner have Administrator and see everything
STAFF = ["mod", "developer", *ADMINS]
TICKET_STAFF = ["mod", *ADMINS]

# ── Permission presets ────────────────────────────────────────────────────────
def _see(*roles, send=True):
    return {r: {"view_channel": True, **({} if send else {"send_messages": False})} for r in roles}

_HIDE = {"@everyone": {"view_channel": False}, "member": {"view_channel": False}}

GATE = {"@everyone": {"view_channel": True, "send_messages": False, "add_reactions": False,
                      "create_public_threads": False, "create_private_threads": False},
        "member": {"view_channel": False}}
GATE_RULES = {**GATE, "member": {"view_channel": True, "send_messages": False}}
MEMBER = {"@everyone": {"view_channel": False}, "member": {"view_channel": True}}
MEMBER_RO = {"@everyone": {"view_channel": False},
             "member": {"view_channel": True, "send_messages": False, "create_public_threads": False,
                        "send_messages_in_threads": False},
             "developer": {"send_messages": True}, "admin": {"send_messages": True}}
BETA = {**_HIDE, **_see("beta", *STAFF)}
BETA_RO = {**_HIDE, **_see("beta", "mod", send=False), **_see("developer", "admin")}
STAFF_ONLY = {**_HIDE, **_see(*STAFF)}
STAFF_RO = {**_HIDE, **_see("mod", "developer", send=False), **_see("admin")}
DEV_ONLY = {**_HIDE, **_see("developer", *ADMINS)}
ADMIN_ONLY = {**_HIDE, **_see(*ADMINS)}
TICKETS = {**_HIDE, **_see(*TICKET_STAFF)}
RESTING = {**_HIDE}   # hidden while the server is small (Founder/Owner still see it); give it back its category's perms to reopen
LOG_ADMIN = {**_HIDE, **_see(*ADMINS, send=False)}
LOG_STAFF = {**_HIDE, **_see("mod", *ADMINS, send=False)}

# ── Channels ──────────────────────────────────────────────────────────────────
# Text channels are named "<emoji>︱<name>", voice channels "<emoji> <name>".
# type: text | news | forum | voice. news/forum need Community enabled (else plain text).
N = CLIENT["name"]
CATEGORIES = [
    {"key": "gate", "name": "✅ Start Here", "perms": GATE, "channels": [
        {"key": "rules", "emoji": "📖", "name": "rules", "perms": GATE_RULES,
         "topic": "Read the rules, then verify in #verify."},
        {"key": "verify", "emoji": "✅", "name": "verify", "topic": "Press Verify to unlock the server."},
    ]},
    {"key": "info", "name": "📌 Info & Announcements", "perms": MEMBER_RO, "channels": [
        {"key": "welcome", "emoji": "👋", "name": "welcome", "topic": "New here? What to do first, and where everything is."},
        {"key": "roles", "emoji": "🔔", "name": "roles", "topic": "Choose what you get pinged for. Press again to stop."},
        {"key": "announcements", "emoji": "📢", "name": "announcements", "type": "news"},
        {"key": "changelog", "emoji": "📝", "name": "changelog", "type": "news",
         "topic": "What changed in each version."},
        {"key": "faq", "emoji": "❓", "name": "faq"},
        {"key": "socials", "emoji": "📱", "name": "socials"},
        {"key": "giveaways", "emoji": "🎁", "name": "giveaways"},
    ]},
    {"key": "download", "name": f"⬇️ Download {N}", "perms": MEMBER_RO, "channels": [
        {"key": "download", "emoji": "⬇️", "name": "download",
         "topic": "Official downloads only."},
        {"key": "install-guide", "emoji": "📘", "name": "install-guide"},
        {"key": "known-issues", "emoji": "⚠️", "name": "known-issues"},
        {"key": "download-help", "emoji": "🙋", "name": "download-help", "perms": MEMBER, "slowmode": 10,
         "topic": "Quick install questions. Longer problem? Post in the support forum. Private? Open a ticket."},
    ]},
    {"key": "community", "name": "💬 Hangout", "perms": MEMBER, "channels": [
        {"key": "general", "emoji": "💬", "name": "general", "slowmode": 3,
         "topic": "Talk about anything: Evade, Minecraft, or your day. New here? Say hi."},
        {"key": "media", "emoji": "📸", "name": "media", "topic": "Screenshots, clips and montages."},
        {"key": "hud-setups", "emoji": "🖥️", "name": "hud-setups", "topic": "Show your HUD, menu theme and profile code."},
        {"key": "cosmetics", "emoji": "👕", "name": "cosmetics", "topic": "Every Evade cosmetic is free: open the Wardrobe in game. Browse them in 3D at evadeclient.com/shop."},
        {"key": "fps", "emoji": "⚡", "name": "fps-and-performance", "topic": "FPS tips and .bench results. Say what PC you have."},
        {"key": "lfg", "emoji": "🤝", "name": "looking-for-group", "topic": "Find people to play with: say the server, mode and time."},
        {"key": "off-topic", "emoji": "🎲", "name": "off-topic", "slowmode": 3, "perms": RESTING},
        {"key": "bot-commands", "emoji": "🤖", "name": "bot-commands", "perms": RESTING},
    ]},
    {"key": "support", "name": "🎫 Support", "perms": MEMBER, "channels": [
        {"key": "create-ticket", "emoji": "🎫", "name": "create-ticket", "perms": MEMBER_RO,
         "topic": "Open a private ticket with the team."},
        {"key": "support", "emoji": "🛠️", "name": "support", "type": "forum",
         "topic": "Get help with Evade. Check known-issues first, then make one post per problem.\n\n"
                  "Include:\n• Windows, Mac or Linux\n• Your Minecraft version\n• What you were doing and what happened\n"
                  "• Your log: Evade Launcher → Game → Logs → Share log, then paste it here\n\n"
                  "Private problem? Open a ticket instead. Never share your password or login codes.",
         "tags": ["Install", "Crash", "Performance", "Mods", "Cosmetics", "Account", "Launcher", "Clips", "Solved"]},
        {"key": "bug-reports", "emoji": "🐛", "name": "bug-reports", "type": "forum",
         "topic": "Evade did something wrong? One bug per post, and search first.\n\n"
                  "Include:\n• What happened, and what you expected\n• The steps to make it happen again\n"
                  "• Your Minecraft version, and Windows, Mac or Linux\n"
                  "• Your log: Evade Launcher → Game → Logs → Share log, then paste it here\n• A screenshot or clip if you can\n\n"
                  "Need help getting Evade to work? Use the support channel.",
         "tags": ["Crash", "HUD", "Mods", "Performance", "Cosmetics", "Launcher", "Clips",
                  "Needs Info", "Confirmed", "Fixed", "Duplicate"]},
        {"key": "suggestions", "emoji": "💡", "name": "suggestions", "type": "forum", "slowmode": 60, "reaction": "👍",
         "topic": "One idea per post, and search first.\n\nSay what it does in one sentence and when you'd use it. "
                  "It has to be fair on servers: no combat or movement advantages.\n\nReact 👍 to ideas you want.",
         "tags": ["Mod", "HUD", "Performance", "Cosmetic", "QoL", "Launcher", "Clips", "Planned", "Added", "Declined"]},
    ]},
    {"key": "voice", "name": "🔊 Voice Channels", "perms": MEMBER, "channels": [
        {"key": "lounge", "emoji": "🛋️", "name": "Lounge", "type": "voice"},
        {"key": "room-1", "emoji": "🎮", "name": "Room 1", "type": "voice", "user_limit": 2},
        {"key": "room-2", "emoji": "🎮", "name": "Room 2", "type": "voice", "user_limit": 3},
        {"key": "room-3", "emoji": "🎮", "name": "Room 3", "type": "voice", "user_limit": 4, "perms": RESTING},
        {"key": "room-4", "emoji": "🎮", "name": "Room 4", "type": "voice", "user_limit": 5, "perms": RESTING},
        {"key": "room-5", "emoji": "🎮", "name": "Room 5", "type": "voice", "user_limit": 6, "perms": RESTING},
        {"key": "room-6", "emoji": "🎮", "name": "Room 6", "type": "voice", "user_limit": 10},
        {"key": "afk", "emoji": "💤", "name": "AFK", "type": "voice",
         "perms": {**MEMBER, "member": {"view_channel": True, "speak": False}}},
    ]},
    {"key": "join", "name": "🎮 Play on Evade Network", "perms": {
        "@everyone": {"view_channel": True, "send_messages": False, "add_reactions": False,
                      "create_public_threads": False, "create_private_threads": False}}, "channels": [
        {"key": "java", "emoji": "☕", "name": "java", "topic": "How to join Evade Network: play.evadenetwork.com · Java 1.7 to 26.4 (best on 1.21.11)"},
    ]},
    {"key": "beta", "name": "🧪 Beta Testing", "perms": BETA, "channels": [
        {"key": "beta-announcements", "emoji": "📢", "name": "beta-announcements", "perms": BETA_RO},
        {"key": "beta-downloads", "emoji": "📦", "name": "beta-downloads", "perms": BETA_RO,
         "topic": "Pre-release builds. Never share them outside this channel."},
        {"key": "beta-chat", "emoji": "💬", "name": "beta-chat"},
        {"key": "beta-bugs", "emoji": "🐞", "name": "beta-bugs", "type": "forum",
         "topic": "One bug per post. Include the build, what happened, steps to reproduce, your OS and GPU, "
                  "and your latest.log or crash report. Say if it also happens on the release version.",
         "tags": ["Crash", "Visual", "Performance", "Regression", "Fixed"]},
        {"key": "beta-feedback", "emoji": "🗳️", "name": "beta-feedback"},
        {"key": "beta-voice", "emoji": "🔊", "name": "Beta Testing", "type": "voice"},
    ]},
    {"key": "tickets", "name": "🎫 Open Tickets", "perms": TICKETS, "channels": []},
    {"key": "staff", "name": "🛡️ Staff", "perms": STAFF_ONLY, "channels": [
        {"key": "staff-announcements", "emoji": "📢", "name": "staff-announcements", "perms": STAFF_RO},
        {"key": "staff-handbook", "emoji": "📕", "name": "staff-handbook", "perms": STAFF_RO},
        {"key": "staff-chat", "emoji": "💬", "name": "staff-chat"},
        {"key": "staff-commands", "emoji": "🤖", "name": "staff-commands",
         "topic": "Run moderation and bot commands here."},
        {"key": "reports", "emoji": "🚩", "name": "reports", "topic": "Discuss user reports and evidence."},
        {"key": "appeals", "emoji": "⚖️", "name": "appeals"},
        {"key": "staff-voice", "emoji": "🔊", "name": "Staff Lounge", "type": "voice"},
    ]},
    {"key": "dev", "name": "🔧 Development", "perms": DEV_ONLY, "channels": [
        {"key": "dev-chat", "emoji": "💻", "name": "dev-chat"},
        {"key": "github-feed", "emoji": "🐙", "name": "github-feed",
         "topic": "Commits and releases (an Admin adds the GitHub webhook)."},
        {"key": "build-status", "emoji": "🏗️", "name": "build-status"},
        {"key": "release-planning", "emoji": "🗓️", "name": "release-planning"},
        {"key": "dev-voice", "emoji": "🔊", "name": "Dev Voice", "type": "voice"},
    ]},
    {"key": "management", "name": "👑 Management", "perms": ADMIN_ONLY, "channels": [
        {"key": "admin-chat", "emoji": "👑", "name": "admin-chat"},
        {"key": "server-chat", "emoji": "🎮", "name": "server-chat",
         "perms": {**_HIDE, "admin": {"view_channel": False},   # Founder/Owner only
                   "server-chat": {"view_channel": False}},
         "topic": "Old Evade Network game chat, hidden since Dec 30, 2026. The Evade Network Discord has its own."},
        {"key": "server-changelog", "emoji": "🛠️", "name": "server-changelog",
         "perms": {**_HIDE, "admin": {"view_channel": False}},   # Founder/Owner only (Administrator)
         "topic": "Evade Network server changes: plugins, configs, restarts. Owner only."},
        {"key": "staff-applications", "emoji": "📋", "name": "staff-applications"},
        {"key": "management-voice", "emoji": "🔊", "name": "Management", "type": "voice"},
    ]},
    {"key": "logs", "name": "📜 Logs", "perms": LOG_ADMIN, "channels": [
        {"key": "security-alerts", "emoji": "🚨", "name": "security-alerts",
         "topic": "Raids, nukes, webhook and permission changes. Admins are pinged here."},
        {"key": "mod-log", "emoji": "🔨", "name": "mod-log", "perms": LOG_STAFF,
         "topic": "Bans, kicks, timeouts and AutoMod hits."},
        {"key": "message-log", "emoji": "✏️", "name": "message-log", "perms": LOG_STAFF},
        {"key": "member-log", "emoji": "👥", "name": "member-log", "perms": LOG_STAFF},
        {"key": "ticket-transcripts", "emoji": "🗂️", "name": "ticket-transcripts", "perms": LOG_STAFF},
        {"key": "role-log", "emoji": "🏷️", "name": "role-log"},
        {"key": "server-log", "emoji": "⚙️", "name": "server-log"},
    ]},
]

# Forum tag icons, and the tags only staff can set (support.py applies them).
TAG_EMOJI = {"Install": "⬇️", "Crash": "💥", "Performance": "⚡", "Mods": "🧩", "Mod": "🧩", "Cosmetics": "👕", "Cosmetic": "👕",
             "Account": "👤", "Launcher": "🚀", "Clips": "🎬", "HUD": "🖥️", "QoL": "✨", "Solved": "✅", "Needs Info": "🔎",
             "Confirmed": "✅", "Fixed": "🔧", "Duplicate": "♻️", "Planned": "🗓️", "Added": "🎉", "Declined": "🚫"}
STAFF_TAGS = ["Needs Info", "Confirmed", "Fixed", "Duplicate", "Planned", "Added", "Declined"]

# Channels the bot uses (channel keys).
# Shown on invites and in Server Discovery (Community servers only).
DESCRIPTION = ("The official Discord for Evade Client, the free Minecraft Java client for clean, fast play: "
               "downloads, help, updates and free cosmetics.")
# Community: the screen Discord shows when someone joins (channel keys must be visible before verifying).
WELCOME_SCREEN = {
    "description": "Evade Client: the free Minecraft Java client for clean, fast play.",
    "channels": [("verify", "Press Verify to unlock the server", "✅"), ("rules", "Read the rules first", "📖")],
}
SAFETY_ALERTS_CHANNEL = "security-alerts"
SYSTEM_CHANNEL = "member-log"       # Discord's own join/boost messages (kept out of public chat)
RULES_CHANNEL = "rules"             # Community servers only
UPDATES_CHANNEL = "security-alerts" # Community servers only: Discord's notices to staff
AFK_CHANNEL = "afk"
AUTOMOD_ALERT_CHANNEL = "mod-log"
LOCKDOWN_CATEGORIES = ["community", "support", "download", "voice"]  # muted by /lockdown

# ── Tickets ───────────────────────────────────────────────────────────────────
# Who can see each ticket type besides the opener (role keys).
# "questions" replace the plain Subject + Details form (at most 5; the first answer becomes the ticket's title).
_PC = {"id": "pc", "label": "Minecraft version, and Windows, Mac or Linux", "max": 100, "placeholder": "1.21.11 on Windows 11"}
TICKET_PING = ["owner"]   # roles told about a new ticket; without this nobody hears about it
TICKET_TYPES = [
    {"key": "install", "label": "Download / install help", "emoji": "⬇️", "staff": TICKET_STAFF, "questions": [
        {"id": "step", "label": "Where are you stuck?", "max": 100, "placeholder": "Download, opening it, Install, Play or in game"},
        {"id": "error", "label": "What does the error say?", "long": True, "required": False,
         "placeholder": "Copy the words here. You can add a screenshot in the ticket."},
        _PC]},
    {"key": "support", "label": "Technical support", "emoji": "🛠️", "staff": TICKET_STAFF, "questions": [
        {"id": "problem", "label": "What's wrong, in one line?", "max": 100},
        {"id": "details", "label": "What were you doing when it happened?", "long": True,
         "placeholder": "Add your log in the ticket: Evade Launcher, Game, Logs, Share log"},
        _PC]},
    {"key": "bug", "label": "Bug report", "emoji": "🐛", "staff": [*TICKET_STAFF, "developer"], "questions": [
        {"id": "bug", "label": "What goes wrong, in one line?", "max": 100},
        {"id": "steps", "label": "How can we make it happen?", "long": True, "placeholder": "Step by step, and what you expected instead"},
        _PC]},
    {"key": "account", "label": "Account help", "emoji": "👤", "staff": ADMINS},
    {"key": "report", "label": "Report a user", "emoji": "🚩", "staff": TICKET_STAFF},
    {"key": "appeal", "label": "Appeal a punishment", "emoji": "⚖️", "staff": ADMINS},
    {"key": "other", "label": "Something else", "emoji": "💬", "staff": TICKET_STAFF},
]

# ── Bot text ──────────────────────────────────────────────────────────────────
# The welcome card goes in #general, so people can answer it. #welcome is the guide to the server.
WELCOME_CHANNEL = "general"
WELCOME_ASK = "What do you mostly play?"
WELCOME_LINES = [
    "⬇️ Get Evade in #download",
    "🧭 See what's where in #welcome",
    "🙋 Stuck? Ask in #download-help",
]
# What people see (only them) right after they verify, above the buttons.
VERIFIED_LINES = [
    "**1.** Get Evade in #download. It's free.",
    "**2.** Say hi in #general and tell us what you play.",
    "**3.** Want to hear about new releases or events? Pick your pings below.",
    "",
    "Stuck? #known-issues has the common fixes, and you can ask in #download-help.",
]
ROLES_PANEL = {"title": "🔔 Pick Your Pings", "text": "You only get pinged for what you choose here. Press a button to turn it on, press it again to turn it off."}
HELP_LINES = ["Download: #download · Install help: #install-guide · Rules: #rules"]
# Extra line on the Verify panel, the first thing new people see.
VERIFY_NOTE = "This is the Discord for **Evade Client**, the free Minecraft Java client. It isn't the Roblox game."
# One question a week in #general, posted by the hourly sync_site.py. It waits until a person has written something since the
# last question, so unanswered questions never pile up. Weekday 4 = Friday; the hour is UTC (22 = 5 PM Eastern in winter).
WEEKLY = {"channel": "general", "weekday": 4, "hour": 22, "questions": [
    "What did you play most this week, and on which server?",
    "Show us your HUD! Post a screenshot and your profile code in #hud-setups.",
    "Which Evade mod could you not play without?",
    "What's your best clip or screenshot from this week? Post it in #media.",
    "Run `.bench` and post your result and your PC in #fps. Who gets the most frames?",
    "What are you wearing from the Wardrobe? Show us in #cosmetics.",
    "What's one thing you'd change in Evade? Make it a post in #suggestions so others can vote.",
    "Which Minecraft version do you play, and why that one?",
    "1.8 combat or 1.9+ combat? Defend your answer.",
    "What's the best Minecraft server you've ever played on?",
    "What's the dumbest way you've ever died in Minecraft?",
    "Who wants to play this weekend? Say when and what in #lfg.",
]}
LEGAL_PAGES = True   # serve /terms and /privacy from worker/legal/
LEGAL_NOTE = "Terms & privacy: fish-claude-bot.pages.dev/terms"

# ── AutoMod ───────────────────────────────────────────────────────────────────
_n = CLIENT["name"].lower()
SCAM_KEYWORDS = [
    "*free nitro*", "*nitro for free*", "*discord.gift*", "*steamcommunity.ru*", "*grabify*",
    "*iplogger*", f"*cracked {_n}*", f"*{_n} crack*", "*free minecraft account*",
    "*alt generator*", "*free capes*", "*cape generator*", "*token grabber*",
]
# Blocks people whose username, nickname or bio pretends to be staff or advertises scams.
PROFILE_KEYWORDS = [
    "*evade staff*", "*evade support*", "*evade admin*", "*evade mod*", "*discord staff*",
    "*discord support*", "*free nitro*", "*nitro giveaway*", "*steam gift*", "*dm for nitro*",
]
INVITE_REGEX = [r"(discord\.gg|discord(app)?\.com/invite|dsc\.gg)/\S+"]

# ── Starter posts ─────────────────────────────────────────────────────────────
# One or more embeds per channel, posted once, pinned, and kept up to date with --update.
# {placeholders} are CLIENT keys. #key becomes a clickable link to that channel.
# Facts here come from evadeclient.com (download page, FAQ, changelog); update them on each release.

SITE = CLIENT["site"]
DL = SITE + "/downloads"


def _p(title, description, fields=()):
    return {"title": title, "description": description, "fields": list(fields)}


POSTS = {
    "java": [_p("➡️ Joining on Java", (
        "**1.** Open your Java Minecraft launcher and head to **Multiplayer**.\n"
        "**2.** Click **Add Server**, then enter `Evade Network` for the **Server Name** and `play.evadenetwork.com` "
        "for the **Server Address**.\n"
        "**3.** Click **Done**, then double-click **Evade Network** in your server list to join.\n\n"
        "**Which version?**\n"
        "Any Java version from **1.7** up to **26.4** can join. The server runs **1.21.11**, so that's the "
        "smoothest version to play on. On older versions, newer blocks show as the closest older block. "
        "Versions before 1.7 can't join.\n\n"
        "Want the client too? Grab it in #download."))],
    # ── Start Here ──
    "rules": [_p("Server Rules", (
        "**1. Be respectful.** No harassment, slurs, hate speech or personal attacks.\n\n"
        "**2. No cheating.** Evade is a quality-of-life client with no combat or movement cheats. Don't ask for, "
        "share or advertise hacked clients, cheat mods or anti-cheat bypasses, and follow the rules of every server you play on.\n\n"
        "**3. Official downloads only.** Only download Evade from **evadeclient.com** or #download. "
        "No re-uploads or \"cracked\" versions.\n\n"
        "**4. Staff will never DM you first** with a download, a link or a request for your Minecraft, Microsoft "
        "or Discord login. Anyone who does is a scammer: report them with a ticket.\n\n"
        "**5. No spam, advertising or invite links.**\n\n"
        "**6. Keep it SFW**, including names, avatars and bios.\n\n"
        "**7. Use the right channel.** Install questions in #download-help, problems in #support or a ticket, "
        "bugs in #bug-reports.\n\n"
        "**8. Don't leak beta builds.**\n\n"
        "**9. Follow Discord's Terms of Service and Community Guidelines.**\n\n"
        "Staff have the final say. Punishments range from a warning to a permanent ban.\n\n"
        "When you're ready, head to #verify."))],

    # ── Info & Announcements ──
    "welcome": [_p("👋 Welcome to Evade Client", (
        "Evade is a free Minecraft Java client: mods, a custom HUD, free cosmetics and a clip recorder in one launcher.\n\n"
        "**Do this first**\n"
        "1. Get Evade in #download. #install-guide shows every step.\n"
        "2. Say hi in #general and tell us what you play.\n"
        "3. Pick what you get pinged for in #roles.\n\n"
        "**Hang out**\n"
        "• #media: your clips and screenshots\n"
        "• #hud-setups: HUD layouts you can copy\n"
        "• #cosmetics: what everyone is wearing\n"
        "• #lfg: find people to play with\n\n"
        "**Get help**\n"
        "• #known-issues: fixes for common problems\n"
        "• #download-help: quick questions\n"
        "• #create-ticket: anything private\n\n"
        "**Shape Evade**\n"
        "• #suggestions: post an idea, or vote on one\n"
        "• #bug-reports: tell us what's broken\n\n"
        "We're a small server, so an answer can take a while."))],
    "announcements": [
        _p("📢 Announcements", "Big news and events land here. Want a ping for them? Pick one in #roles.\n\n"
           "New versions and what changed in them go in #changelog.")],
    "changelog": [
        _p("📝 Changelog", f"Every release, newest at the bottom. The full history is at {SITE}/changelog."),
        _p("v2.0.0 · 23 Nov 2026", (
            "• New look: rounded shapes, soft shadows, sharp Inter text and animations throughout the menu.\n"
            "• **FPS Mode:** Max FPS, Balanced or Quality, plus Unlock FPS and Render Distance Cap.\n"
            "• `.bench` benchmark, minimap (terrain only), about 1,050 settings, Evade icons in the tab list.\n"
            "• Servers can switch off any Evade mod for their players.")),
        _p("v2.0.1 · 23 Nov 2026", (
            "• The installer updates itself.\n"
            "• Evade Clips updates even while it's open.\n"
            "• Removed Nametags (not allowed on many servers).\n"
            "• Fullbright tells you when shaders are on.")),
        _p("v2.1.0 · 24 Nov 2026", (
            "• **Evade Launcher:** the installer is now a full launcher with Evade Clips built in: home screen, "
            "instances, mod browser, and Clips' library, recorder and editor. It updates itself.\n"
            "• **Mod Browser** in game and in the launcher: install Fabric mods from Modrinth in one click.\n"
            "• **Hypixel:** Quick Play menu, BedWars and SkyWars stats in the tab list, BedWars helper.\n"
            "• **New mods:** Snaplook, Text Hotkeys, Totem Counter, Day Counter, Menu Blur, Evade title screen, pack favourites, Discord status.\n"
            "• **Evade Server API:** servers can show waypoints, cooldowns, titles and more to Evade players, and switch mods off."))],
    "giveaways": [_p("🎁 Giveaways", (
        "Giveaways and events are posted here. Only staff can post.\n\n"
        "**How it works:** react or press the button on a giveaway post to enter. Winners are picked at random and "
        "announced here. Staff will contact winners in a ticket, never by DMing you first.\n\n"
        "Anyone DMing you about a prize you didn't enter is a scammer."))],
    "socials": [_p("📱 Evade Online", (
        f"**Website:** {SITE}\n"
        f"**Download:** {SITE}/download\n"
        f"**Docs:** {SITE}/docs\n"
        f"**Changelog:** {SITE}/changelog\n"
        f"**Evade Clips:** {SITE}/clips\n"
        f"**For server owners:** {SITE}/servers\n"
        f"**Discord invite:** {SITE}/discord (the only official invite)\n"
        "**Email:** privacy@evadeclient.com\n\n"
        "These are the only official links. More socials will be added here as they launch."))],
    "faq": [
        _p("❓ FAQ: The Basics", (
            "**Is it free?**\nYes, completely: every mod, every cosmetic, Evade Clips and the launcher. No account or licence key.\n\n"
            "**Which versions?**\nMinecraft Java {versions}, with {loader}. Pick one on the launcher's **Versions** page and it sets up the rest.\n\n"
            "**Do I need to own Minecraft?**\nYes. Evade starts through the official Minecraft Launcher, which signs you in with your "
            "Microsoft account. Evade never sees your password.\n\n"
            "**Bedrock, Xbox, PlayStation or phone?**\nNo, and it isn't possible: Bedrock is a closed platform.\n\n"
            "**Can I use it inside Lunar, Badlion or Feather?**\nNo. Those are separate clients. Close them and start **Evade Client** instead.\n\n"
            "**What data does Evade collect?**\nVery little: your settings, worlds and clips stay on your PC unless you share them. "
            f"Everything it sends is listed at {SITE}/privacy")),
        _p("🎮 FAQ: Playing", (
            "**Can I get banned for it?**\nEvade has no combat or movement cheats, ESP or x-ray, and most servers allow clients like it. "
            "A few ban every modified client, so always check the server's own rules.\n\n"
            "**How do I open the menu?**\nPress **Right Shift** in a world. Start typing to search every mod.\n\n"
            "**Can I add my own mods?**\nYes: launcher → **Mods** → **Browse Modrinth**, or drop a Fabric mod onto the launcher window. "
            "It has to be made for the same Minecraft version.\n\n"
            "**Can friends see my cosmetics?**\nOnly players who use Evade can. Wear them from the **Wardrobe**.\n\n"
            "**Will updating reset my settings?**\nNo. To be safe, open **Profiles** in the menu and copy your profile's code.\n\n"
            "**How do I use voice chat?**\nPress **V**. It works on servers that run Simple Voice Chat, and in worlds you host.")),
        _p("🙋 FAQ: Getting Help", (
            "**Something is broken. Where do I go?**\n"
            "• Known fix: #known-issues\n"
            "• Quick install question: #download-help\n"
            "• Problem that needs a look: #support\n"
            "• Evade does something wrong: #bug-reports\n"
            "• Idea for Evade: #suggestions\n"
            "• Private, or about a person: #create-ticket\n\n"
            "**How do I send my log?**\nEvade Launcher → **Game** → **Logs** → **Share log**, then paste it in your post. "
            "It hides sign-in tokens, IP addresses and your names first, but still shows game chat. Discord may turn a long log into a text file, which is fine.\n\n"
            f"More answers: {SITE}/faq · How everything works: {SITE}/docs"))],

    # ── Download ──
    "download": [_p("⬇️ Download Evade v{version}", (
        "**Evade Launcher (recommended)**\n"
        f"🪟 **Windows 10/11:** [Evade-Installer.exe]({DL}/Evade-Installer.exe) · 4.6 MB\n"
        f"🍎 **macOS** / 🐧 **Linux:** [EvadeInstaller.jar]({DL}/EvadeInstaller.jar) · 4.5 MB · needs Java 17+\n\n"
        "The launcher installs Evade, keeps it up to date and starts it through the official Minecraft Launcher, "
        "which signs you in. It never sees your password. Evade Clips is built in.\n\n"
        "**Just the mod (advanced)**\n"
        f"[evade-client-latest.jar]({DL}/evade-client-latest.jar) · 3.4 MB: put it in your mods folder with "
        "Fabric API for {minecraft}.\n\n"
        f"Download page: {SITE}/download · Install steps: #install-guide\n\n"
        "⚠️ Only download from evadeclient.com or this channel. If anyone sends you a file anywhere else, don't run it."),
        fields=[("Minecraft", "Java {minecraft}", True), ("Loader", "{loader}", True), ("Released", "24 Nov 2026", True),
                ("SHA-256 checksums", "Installer .exe `fe9450616e73…ba779`\nInstaller .jar `0a92b57eeae7…0f5`\n"
                 "Mod jar `a93040edef71…1b6`\nFull values on the download page.", False)])],
    "install-guide": [
        _p("📘 Installing Evade", (
            "**Before you start:** you need Minecraft Java Edition and the official [Minecraft Launcher](https://www.minecraft.net/download).\n\n"
            "**1. Download the launcher** from #download: the **.exe** on Windows, the **.jar** on macOS and Linux. "
            "The .jar needs Java; install Java 21 from [adoptium.net](https://adoptium.net).\n\n"
            "**2. Open it and press Install.** The first time, it sets up Fabric, Fabric API, Evade and, if you "
            "leave them on, the FPS mods and voice chat, all in their own folder. Your normal Minecraft isn't touched.\n\n"
            "**3. Press Play.** The Minecraft Launcher opens with **Evade Client** selected. Press its Play button too "
            "(sign in once if it asks).\n\n"
            "**4. Join a world and press Right Shift** to open the Evade menu.\n\n"
            "**Windows shows \"Windows protected your PC\", or nothing opens?** See #known-issues."),
            fields=[("Keys", "**Right Shift** menu · **Z** zoom · **Left Alt** freelook · **V** voice chat · **F8** save a clip · `.help` chat commands", False)]),
        _p("Updating, settings and uninstalling", (
            "**Update:** open the Evade Launcher and press **Play**. It updates Evade first, and asks before it updates itself. Your settings are kept.\n\n"
            "**Change Minecraft version:** launcher → **Versions**. Each version gets its own setup.\n\n"
            "**Settings file:** `.minecraft/evade/config/evade/config.json`. Back it up to keep your layout and keybinds.\n\n"
            "**Extra mods:** launcher → **Mods** → **Browse Modrinth**, or drop the file onto the launcher window.\n\n"
            "**Uninstall:** quit the Evade Launcher (right-click its tray icon, Quit), then follow the list at "
            f"[evadeclient.com/faq]({SITE}/faq). It covers every folder. Extra setups keep their worlds in "
            "`.minecraft/evade-instances`, so back up what you want to keep.\n\n"
            "Stuck? See #known-issues, ask in #download-help, or open a ticket in #create-ticket."))],
    "known-issues": [
        _p("⚠️ Fixes: Opening the Launcher", (
            "**\"Windows protected your PC\"**\nThe launcher isn't code-signed yet, so Windows doesn't know it. If you downloaded it from "
            "evadeclient.com, click **More info**, then **Run anyway**. To check your file first, open a terminal in your Downloads folder, run "
            "`certutil -hashfile Evade-Installer.exe SHA256` and compare the result with #download.\n\n"
            "**\"Windows cannot access the specified device, path, or file\"**\nWindows or your antivirus is blocking the file. Right-click it → "
            "**Properties** → tick **Unblock** if it's there → OK, then check your antivirus history. On a school or work PC, only the person who "
            "manages it can allow it.\n\n"
            "**\"Evade Launcher did not find Java\"**\nIn the Minecraft Launcher, play Minecraft 1.21.11 once and close it, then open Evade again. "
            "Or install Java 21 from [adoptium.net](https://adoptium.net). The Java on java.com is Java 8, which is too old.\n\n"
            "**The Mac/Linux .jar won't open**\nInstall Java 21 from [adoptium.net](https://adoptium.net), then double-click the jar or run "
            "`java -jar EvadeInstaller.jar`. If it still fails, an older Java is opening it: right-click the jar → Open with your newer Java.")),
        _p("⚠️ Fixes: Starting the Game", (
            "**\"Get the Minecraft Launcher first\"**\nEvade starts through the official Minecraft Launcher. Install it from "
            "[minecraft.net](https://www.minecraft.net/download), sign in, then press Play in Evade again.\n\n"
            "**Another client or normal Minecraft opened**\nClose Lunar, Badlion or Feather. In the Minecraft Launcher, pick **Evade Client** "
            "in the list next to Play.\n\n"
            "**Evade Client isn't in the Minecraft Launcher**\nClose and reopen the Minecraft Launcher. If you chose a different Minecraft "
            "folder in Evade, it has to be the one your Minecraft Launcher uses.\n\n"
            "**The game crashes or never reaches the title screen**\n"
            "1. Look at the Evade Launcher: it names the likely cause and often has a one-click fix.\n"
            "2. Launcher → **Instances** → **More** → **Start in safe mode**. If that works, turn mods back on one at a time.\n"
            "3. Added your own mods? Switch them off on the **Mods** page and try again.\n"
            "4. Launcher → **Instances** → **Repair**, then Play. It downloads Evade's files again and keeps your worlds and settings.\n\n"
            "Still crashing? Post in #support with your log.")),
        _p("⚠️ Fixes: In the Game", (
            "**Freelook does nothing on Hypixel**\nThat's on purpose: Hypixel forbids it, so Evade switches it off there.\n\n"
            "**\"Disabled by this server\"**\nServers can switch off Evade mods for their players. The mod comes back when you leave.\n\n"
            "**A mod says \"Turned off after an error\"**\nEvade switched off that one mod instead of crashing. Turn it back on from the menu. "
            "If it happens again, tell us in #bug-reports.\n\n"
            "**Low FPS**\nMenu → **Performance** → **FPS Mode** → **Max FPS**, and leave shaders off. On a laptop, plug it in and set Windows "
            "power mode to **Best performance**. More tips in #fps.\n\n"
            "**A clip has no sound**\nKeep Evade Clips running while you play. Without it, the game's own recorder saves video only.\n\n"
            "**Friends can't see my cosmetics**\nThey need Evade too, with **Cosmetics** switched on.\n\n"
            "**None of this helped?** Post in #support, or open a ticket in #create-ticket."))],
    "download-help": [_p("🙋 Download Help", (
        "Quick questions about downloading, installing or updating Evade go here.\n\n"
        "**Check #known-issues first.** It has the fix for most install problems.\n\n"
        "**Still stuck? Copy this and fill it in:**\n"
        "```\nWindows, Mac or Linux:\nWhere I'm stuck (download, opening it, Install, Play, in game):\nWhat the error says:\n```\n"
        "Add a screenshot of the error if you can.\n\n"
        "Needs more than a few messages? Make a post in #support. Private? Open a ticket in #create-ticket.\n\n"
        "Never share your Microsoft password or login codes, here or in DMs. Staff will never ask."))],

    # ── Support ──
    # The three forums can't hold a normal post: support.py keeps these as a pinned, locked thread in each one.
    "support": [_p("📌 Read first: get help fast", (
        "**1. Look in #known-issues.** Most install, crash and FPS problems have a fix there.\n\n"
        "**2. Search this channel.** Someone may have had the same problem.\n\n"
        "**3. Make one post per problem**, with a title that says what's wrong, like \"Game closes when I join a server\". Include:\n"
        "```\nWindows, Mac or Linux:\nMinecraft version:\nWhat I was doing:\nWhat happened:\nMods I added myself:\n```\n"
        "**4. Add your log.** Evade Launcher → **Game** → **Logs** → **Share log**, then paste it in your post. It hides sign-in tokens, "
        "IP addresses and your names first, but it still shows game chat, so have a quick look before you post.\n"
        "No launcher? Attach `logs/latest.log` from your game folder.\n\n"
        "**5. Fixed?** Add the **Solved** tag and say what worked, so the next person finds it.\n\n"
        "Problems with your account, or about another person, go in a private ticket: #create-ticket."))],
    "bug-reports": [_p("📌 Read first: report a bug", (
        "Post here when Evade does something wrong. Need help getting it to work? Use #support.\n\n"
        "**One bug per post. Copy this:**\n"
        "```\nWhat happened:\nWhat I expected:\nHow to make it happen again:\n1.\n2.\nHow often (always, sometimes, once):\n"
        "Minecraft version:\nWindows, Mac or Linux:\nServer or singleplayer:\nMods I added myself:\n```\n"
        "**Add your log and a screenshot or clip.** Log: Evade Launcher → **Game** → **Logs** → **Share log**, then paste it.\n"
        "Clips problem? Evade Clips → **Settings** → **Open logs folder** and attach `clips.log`. Look through it first: it can show your PC's user name.\n\n"
        "**What the tags mean**\n"
        "🔎 **Needs Info:** we asked you something, please reply\n"
        "✅ **Confirmed:** we can make it happen too\n"
        "🔧 **Fixed:** the fix is in the version named in the post\n"
        "♻️ **Duplicate:** already reported, follow the linked post\n\n"
        "Found a way to cheat, or a security problem? Don't post it here. Open a ticket in #create-ticket."))],
    "suggestions": [_p("📌 Read first: suggest something", (
        "Ideas for mods, HUD elements, cosmetics, the launcher or Evade Clips. One idea per post, and search first.\n\n"
        "**Make it a good one:**\n"
        "```\nThe idea, in one sentence:\nWhen I'd use it:\nSeen it somewhere else? (link or screenshot):\n```\n"
        "**React 👍 to the ideas you want.** Popular ones get looked at first.\n\n"
        "**What we can't add:** anything that gives an unfair advantage, such as aim help, extra reach, x-ray or getting past an anti-cheat.\n\n"
        "**What the tags mean**\n"
        "🗓️ **Planned:** we want to build it\n"
        "🎉 **Added:** it's in Evade now\n"
        "🚫 **Declined:** not for Evade, with the reason in the post"))],

    # ── Hangout ──
    "general": [_p("💬 General", (
        "The main chat. Talk about anything: Evade, Minecraft, or your day.\n\n"
        "**New here?** Tell us what you play and how you found Evade.\n\n"
        "Keep it friendly and follow #rules. Help questions go in #download-help or #support so they don't get lost."))],
    "media": [_p("📸 Media", (
        "Show off screenshots, clips and montages.\n\n"
        "**Tip:** Evade Clips (built into the Evade Launcher) clips kills, totem pops and wins automatically, and its "
        "share links play right inside Discord. Press your clip key in game or type `.clips`.\n\n"
        "No NSFW, gore or reposting other people's work as your own."))],
    "hud-setups": [_p("🖥️ HUD Setups", (
        "Share your HUD layout, menu style and theme.\n\n"
        "**Share your setup as a code:** open the menu, go to **Profiles** and press **Copy code**. Paste it here with a screenshot so others "
        "can import it in one click.\n\n"
        "Edit your own HUD with **Edit HUD Layout** in the menu: drag to move, scroll to resize."))],
    "cosmetics": [_p("👕 Cosmetics: All Free", (
        "Every Evade cosmetic is **free**. In Evade, open the **Wardrobe** and wear anything; browse them in 3D at "
        "evadeclient.com/shop.\n\n"
        "⚠️ Anyone selling Evade cosmetics, or asking for your login to \"unlock\" them, is a scammer. "
        "Report them in #create-ticket."))],
    "fps": [_p("⚡ FPS & Performance", (
        "Tips, benchmarks and help getting more frames.\n\n"
        "**Quick wins**\n"
        "• Keep the launcher's **FPS mods** on (Sodium, Lithium, FerriteCore and more).\n"
        "• Menu → Performance → **FPS Mode**: Max FPS, Balanced (default) or Quality. **Unlock FPS** removes the frame cap.\n"
        "• Type `.bench` to measure your average FPS and 1% low, then compare settings.\n"
        "• Shaders cost a lot of FPS; leave them off on weaker PCs.\n\n"
        "**Laptops**\n"
        "• Plug in, and set Windows → System → Power → **Best performance**.\n"
        "• Update your graphics driver. With built-in graphics, use Balanced or Max FPS.\n\n"
        "Post your `.bench` results with your specs so others can compare."))],
    "lfg": [_p("🤝 Looking for Group", (
        "Find people to play with.\n\n"
        "**Post like this:**\n"
        "```\nServer / mode:\nRegion:\nLooking for: (duo, team, practice partner)\nWhen:\n```\n"
        "Then meet in a voice Room. Post the server's address, not a Discord invite: AutoMod blocks invite links."))],
    "off-topic": [_p("🎲 Off-Topic", "Anything that isn't Minecraft. Keep it SFW and follow #rules.")],
    "bot-commands": [_p("🤖 Bot Commands", (
        "Use bots here so other channels stay clean.\n\n"
        "**Evade bot:** `/help` lists everything, `/ticket` opens a ticket. To report a message or person, long-press "
        "(or right-click) it → **Apps** → **Report**."))],

    # ── Beta ──
    "beta-announcements": [_p("Welcome, Beta Testers", (
        "New test builds are posted in #beta-downloads. Report crashes in #beta-bugs and everything else in #beta-feedback. "
        "Back up `.minecraft/evade/config` before testing.\n\n"
        "**Beta builds are confidential.** Leaking one loses you the role."))],
    "beta-downloads": [_p("📦 Beta Downloads", (
        "Pre-release builds are posted here by the developers. Each post says what to test.\n\n"
        "**Installing a beta:** replace the Evade jar in `.minecraft/evade/mods` with the beta jar. To go back, reinstall "
        "with the Evade Launcher.\n\n"
        "Don't share these files outside this channel."))],
    "beta-chat": [_p("💬 Beta Chat", "Talk about the current beta with other testers and the devs. Spoilers stay in the Beta channels.")],
    "beta-bugs": [_p("🐞 Beta Bugs", (
        "Crashes and bugs in beta builds. One bug per post.\n\n"
        "```\nBuild:\nWhat happened:\nSteps to reproduce:\nOS / GPU:\n```\n"
        "Attach `latest.log` or the crash report. Say if it also happens on the release version."))],
    "beta-feedback": [_p("🗳️ Beta Feedback", (
        "Not a bug, but not right? Tell us here: confusing settings, things that feel slow, wording, ideas for the build "
        "you're testing. Be specific, screenshots help."))],

    # ── Staff ──
    "staff-announcements": [_p("📢 Staff Announcements", "Notices for the whole team from Admins. Read everything posted here.")],
    "staff-handbook": [_p("Staff Handbook", (
        "**Security**\n"
        "• Two-factor authentication is required for all staff.\n"
        "• Never run files, scan QR codes or log in through links from anyone, even other staff.\n"
        "• If your account is compromised, tell an Admin immediately from another device.\n\n"
        "**Moderation**\n"
        "• Warn, then timeout, then kick. Bans are Admin-only: bring evidence to #reports.\n"
        "• Every action is logged in #mod-log, and the member gets a DM with your reason.\n"
        "• Handle reports and appeals through tickets, never DMs.\n\n"
        "**Tickets**\n"
        "• Press **Claim** before replying so two people don't answer at once.\n"
        "• Close it when solved; the transcript is saved to #ticket-transcripts.\n\n"
        "**Bugs and suggestions**\n"
        "• New bug: try it yourself, then tag it **Confirmed**, or ask a question and tag it **Needs Info**.\n"
        "• Tag **Fixed** only once the fix is released, and name the version in the post.\n"
        "• Idea: tag **Planned**, **Added** or **Declined**, and always say why when you decline.\n\n"
        "**Commands** (`/help` any time)\n"
        "Mods: `/warn` `/warnings` `/timeout` `/kick` `/userinfo` `/slowmode` `/purge` `/lockdown` `/unlock` "
        "`/raidmode` `/verify` `/ticket-add` `/ticket-remove`\n"
        "Admins: `/ban` `/unban` `/announce` `/panels`, and clearing warnings"))],
    "staff-chat": [_p("💬 Staff Chat", "Day-to-day talk for the team. Keep member details and evidence in #reports, not here.")],
    "staff-commands": [_p("🤖 Staff Commands", (
        "Run moderation commands here so they don't clutter public channels. Replies are private to you.\n\n"
        "`/userinfo` before acting · `/warnings` to see history · `/lockdown` + `/raidmode on` if a raid starts, then "
        "check #member-log and undo with `/unlock` and `/raidmode off`."))],
    "reports": [_p("🚩 Reports", (
        "Discuss member reports and evidence here.\n\n"
        "**For each case:** who, what happened, links to messages or screenshots, and what you recommend. "
        "An Admin decides on bans. Report tickets from members arrive in Open Tickets; summarise them here."))],
    "appeals": [_p("⚖️ Appeals", (
        "Discuss punishment appeals. Members appeal through an **Appeal** ticket.\n\n"
        "The staff member who gave the punishment shouldn't decide the appeal alone. Post the outcome and reason so the "
        "team stays consistent."))],

    # ── Development ──
    "dev-chat": [_p("💻 Dev Chat", "Development talk: features, code, design decisions. Releases are planned in #release-planning.")],
    "github-feed": [_p("🐙 GitHub Feed", (
        "Commits, releases and pull requests from the Evade repo.\n\n"
        "**Set up (Admin):** this channel → Edit Channel → Integrations → Webhooks → New Webhook → copy URL. In the "
        "GitHub repo: Settings → Webhooks → add the URL with `/github` on the end, content type `application/json`."))],
    "build-status": [_p("🏗️ Build Status", "Build and in-game test results. Post CI or `runClientGameTest` results here before a release.")],
    "release-planning": [_p("🗓️ Release Checklist", (
        "1. Bump `mod_version` in `gradle.properties`.\n"
        "2. Run the game tests (`xvfb-run ./gradlew runClientGameTest`).\n"
        "3. Run `scripts/build-site.sh` to build the launcher and jar and update `version.json`.\n"
        "4. Update the changelog on the site and in #changelog.\n"
        "5. Deploy the site. The new version is posted in #changelog by itself, never in #announcements.\n"
        "6. Update #download (run the Discord setup with `--update`)."))],

    # ── Management ──
    "admin-chat": [_p("👑 Admin Chat", "Private channel for Admins, Owner and Founder: staffing, bans, server settings and anything sensitive.")],
    "staff-applications": [_p("📋 Staff Applications", (
        "Review staff applications here.\n\n"
        "**Look for:** time in the server, a clean warning history (`/warnings`), helpfulness in #download-help and "
        "#support, and 2FA on their account. Note your decision and who approved it."))],

    # ── Logs (the bot and Discord post here) ──
    "security-alerts": [_p("🚨 Security Alerts", "Raid mode, lockdowns and anything urgent. Admins are pinged here. Check it whenever you're pinged.")],
    "mod-log": [_p("🔨 Mod Log", "Every warning, timeout, kick, ban, purge and AutoMod hit, with who did it and why.")],
    "message-log": [_p("✏️ Message Log", "Deleted and edited messages, when message logging is running.")],
    "member-log": [_p("👥 Member Log", "Joins, leaves and verifications, including new accounts that need a manual `/verify`.")],
    "ticket-transcripts": [_p("🗂️ Ticket Transcripts", "Every ticket's opening and its full transcript when closed.")],
    "role-log": [_p("🏷️ Role Log", "Role changes: who gave or removed which role.")],
    "server-log": [_p("⚙️ Server Log", "Channel, invite and server setting changes.")],
}
