#!/usr/bin/env python3
"""What a new member of the Evade Client Discord sees: channel order, ping roles, resting channels.

    python welcome.py [--dry-run]        # order, names, topics, ping roles; #roles is made but stays hidden
    python welcome.py open [--dry-run]   # show #roles to members (after the bot with the role buttons is deployed)

Touches only the categories and channels below, writes only what differs, never deletes anything, and leaves
forums, tickets and posts to support.py, deploy_worker.py and sync_site.py. Everything comes from layout_evade.py.
"""

from __future__ import annotations

import sys

import layout
from common import all_channels, channel_name, save_state
from sync_site import Sync

CATEGORIES = ["gate", "info", "community", "voice", "join"]     # whose channels are ordered and checked here
RESTING = [c["key"] for _, c in all_channels() if c.get("perms") is getattr(layout, "RESTING", None)]
VIEW = 1 << 10


def view_changes(overwrites: list[dict], hidden: list[str]) -> list[dict] | None:
    """The same overwrites with viewing denied to these role ids, or None if they already are."""
    out, changed = [dict(o) for o in overwrites], False
    for rid in hidden:
        o = next((x for x in out if x["id"] == rid), None)
        if o is None:
            o = {"id": rid, "type": 0, "allow": "0", "deny": "0"}
            out.append(o)
        allow, deny = int(o["allow"]) & ~VIEW, int(o["deny"]) | VIEW
        if (str(allow), str(deny)) != (o["allow"], o["deny"]):
            o["allow"], o["deny"], changed = str(allow), str(deny), True
    return out if changed else None


def order(items: list[dict], ids: list[str]) -> list[dict]:
    """[{id, position}] that puts these in this order, or [] when they already are."""
    pos = {c["id"]: c["position"] for c in items}
    have = sorted(ids, key=lambda i: (pos[i], int(i)))
    return [] if have == ids else [{"id": i, "position": n} for n, i in enumerate(ids)]


def setup(s: Sync) -> None:
    gid, st = s.state["guild_id"], s.state
    roles = {r["name"]: r for r in s.api("GET", f"/guilds/{gid}/roles")}
    for spec in layout.PING_ROLES:
        name = next(r["name"] for r in layout.ROLES if r["key"] == spec["key"])
        role = roles.get(name) or s.write(f"new role {name}", "POST", f"/guilds/{gid}/roles",
                                          {"name": name, "permissions": "0", "hoist": False, "mentionable": False})
        if role:
            st["roles"][spec["key"]] = int(role["id"])

    chans = s.api("GET", f"/guilds/{gid}/channels")
    by_id = {c["id"]: c for c in chans}
    specs = {c["key"]: (cat, c) for cat, c in all_channels()}
    cat, spec = specs["roles"]
    ch = by_id.get(s.channels.get("roles", "")) or next((c for c in chans if c["name"] == channel_name(spec)), None)
    if ch is None:
        # Same permissions as #announcements next to it, but hidden from members until "open".
        like = by_id[s.channels["announcements"]]["permission_overwrites"]
        member = str(st["roles"]["member"])
        ch = s.write("new channel #roles (hidden)", "POST", f"/guilds/{gid}/channels", {
            "name": channel_name(spec), "type": 0, "topic": spec["topic"], "parent_id": str(st["categories"]["info"]),
            "permission_overwrites": view_changes(like, [member]) or like})
        if ch:
            chans.append(ch)
    if ch:
        s.channels["roles"], st["channels"]["roles"] = ch["id"], int(ch["id"])

    everyone, member = str(gid), str(st["roles"]["member"])
    for cat in layout.CATEGORIES:
        if cat["key"] not in CATEGORIES:
            continue
        c = by_id[str(st["categories"][cat["key"]])]
        if c["name"] != cat["name"]:
            s.write(f"category {c['name']} -> {cat['name']}", "PATCH", f"/channels/{c['id']}", {"name": cat["name"]})
        for spec in cat["channels"]:
            c = by_id.get(s.channels.get(spec["key"], ""))
            if not c:
                continue
            body = {}
            if c["type"] != 2 and (c.get("topic") or "") != spec.get("topic", ""):
                body["topic"] = spec.get("topic", "")
            if spec["key"] in RESTING:
                ow = view_changes(c["permission_overwrites"], [everyone, member])
                if ow:
                    body["permission_overwrites"] = ow
            if body:
                s.write(f"#{spec['key']}: {', '.join('hidden' if k == 'permission_overwrites' else k for k in body)}", "PATCH", f"/channels/{c['id']}", body)
        ids = [s.channels[x["key"]] for x in cat["channels"] if x["key"] in s.channels]
        # Discord lists voice channels after text ones, so mixed categories aren't a case here.
        move = order(chans, ids)
        if move:
            s.write(f"channel order in {cat['name']}", "PATCH", f"/guilds/{gid}/channels", move)
    move = order(chans, [str(st["categories"][c["key"]]) for c in layout.CATEGORIES])
    if move:
        s.write("category order", "PATCH", f"/guilds/{gid}/channels", move)
    if not s.dry:
        save_state(st)


def open_roles(s: Sync) -> None:
    ch = s.api("GET", f"/channels/{s.channels['roles']}")
    if not any(m["author"]["id"] == s.me and m.get("components") for m in s.api("GET", f"/channels/{ch['id']}/messages?limit=20")):
        sys.exit("#roles has no buttons yet: deploy the bot and run deploy_worker.py panels first.")
    want = s.api("GET", f"/channels/{s.channels['announcements']}")["permission_overwrites"]
    key = lambda ow: sorted((o["id"], o["allow"], o["deny"]) for o in ow)
    if key(ch["permission_overwrites"]) != key(want):
        s.write("#roles: shown to members", "PATCH", f"/channels/{ch['id']}", {"permission_overwrites": want})


def main() -> None:
    if layout.SERVER != "evade":
        sys.exit("This tool is for the Evade Client Discord only.")
    s = Sync("--dry-run" in sys.argv)
    (open_roles if "open" in sys.argv else setup)(s)
    print("\n".join([("Would change:" if s.dry else "Changed:"), *("  " + c for c in s.changes)]) if s.changes else "No changes.")


if __name__ == "__main__":
    main()
