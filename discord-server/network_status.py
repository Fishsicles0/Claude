"""Live Evade Network status for Discord (stdlib only, run by the hourly scheduled task).

    SERVER=network python3 network_status.py

Pings play.evadenetwork.com through the public mcsrvstat.us API, then:
  * keeps a live status embed up to date in #server-status (posted once, edited after that)
  * puts the live player count in the "🔴 Online: N" channel at the top
"""
import json
import os
import sys
import time
import urllib.request

os.environ.setdefault("SERVER", "network")
from discord_api import MARKER, Discord  # noqa: E402
from common import load_state  # noqa: E402

HOST = "play.evadenetwork.com"
KEY = "status-live:0"
RED, DARK = 0xE5383B, 0x2B2D31  # Evade red when online; dark grey when offline (no green anywhere)


def ping() -> dict:
    req = urllib.request.Request(f"https://api.mcsrvstat.us/3/{HOST}", headers={"User-Agent": "network-status/1.0"})
    with urllib.request.urlopen(req, timeout=20) as r:
        return json.load(r)


def embed(s: dict) -> dict:
    now = int(time.time())
    if not s.get("online"):
        return {"title": "⚫ Evade Network is offline", "color": DARK,
                "description": f"The network isn't answering right now. It's probably restarting.\n\n"
                               f"Last checked <t:{now}:R>. Updates every hour.",
                "footer": {"text": f"Evade Network · {MARKER}{KEY}"}}
    p = s.get("players", {})
    motd = "\n".join(s.get("motd", {}).get("clean", [])).strip()
    return {
        "title": "🔴 Evade Network is online", "color": RED,
        "description": (f"```\n{motd}\n```" if motd else "") + f"Last checked <t:{now}:R>. Updates every hour.",
        "fields": [
            {"name": "Players", "value": f"**{p.get('online', 0)}** / {p.get('max', '?')}", "inline": True},
            {"name": "IP", "value": f"`{HOST}`", "inline": True},
            {"name": "Versions", "value": "Java 1.7 – 26.4", "inline": True},
        ],
        "footer": {"text": f"Evade Network · {MARKER}{KEY}"},
    }


def main():
    st = load_state()
    api = Discord("proxy-injected")
    me = api("GET", "/users/@me")["id"]
    try:
        s = ping()
    except Exception as e:  # noqa: BLE001
        sys.exit(f"status ping failed, nothing changed: {e}")
    online = bool(s.get("online"))
    count = s.get("players", {}).get("online", 0) if online else 0

    ch = st["channels"]["status"]
    mine = next((m for m in api("GET", f"/channels/{ch}/messages?limit=20")
                 if m["author"]["id"] == me and m.get("embeds")
                 and (MARKER + KEY) in m["embeds"][0].get("footer", {}).get("text", "")), None)
    body = {"embeds": [embed(s)]}
    # EvadeDiscord (the server plugin) edits this same message every minute while the server is up.
    # Leave its fresher, more detailed embed alone; this hourly check only steps in when it goes quiet.
    if mine and online and mine.get("edited_timestamp"):
        from datetime import datetime, timezone
        age = (datetime.now(timezone.utc) - datetime.fromisoformat(mine["edited_timestamp"])).total_seconds()
        if age < 600:
            print(f"status: online, {count} players (live embed kept, EvadeDiscord updated it {int(age)} s ago)")
            return
    if mine:
        api("PATCH", f"/channels/{ch}/messages/{mine['id']}", body)
    else:
        api("POST", f"/channels/{ch}/messages", body)

    # Live count: the locked "🔴 Online: N" voice channel at the very top (EvadeDiscord 1.5.1 renames it too).
    counter = st["channels"].get("online-counter")
    if counter:
        name = f"🔴 Online: {count}" if online else "⚫ Offline"
        if api("GET", f"/channels/{counter}")["name"] != name:  # renames are rate limited: only when it changes
            api("PATCH", f"/channels/{counter}", {"name": name})
    print(f"status: {'online' if online else 'offline'}, {count} players")


if __name__ == "__main__":
    main()
