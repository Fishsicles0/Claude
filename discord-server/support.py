#!/usr/bin/env python3
"""The Evade Client Discord's help forums (#support, #bug-reports, #suggestions).

    python support.py setup [--dry-run]   # guidelines, tags and the pinned "Read first" thread of each forum
    python support.py inbox [--days N]    # list open posts and tickets that still wait for an answer (reads only)

Setup is safe to re-run: it writes only what differs, never deletes a post or a tag, and keeps no state (the pinned
thread is found by the marker in its embed footer). Texts live in layout_evade.py. Standard library only.
"""

from __future__ import annotations

import re
import sys
import time

import layout
from sync_site import MARKER, NAME, Sync, norm_embed

FORUMS = ["support", "bug-reports", "suggestions"]
PINNED, REQUIRE_TAG = 1 << 1, 1 << 4
WEEK = 10080            # minutes: posts stay listed for a week without replies
CLOSED_TAGS = {"Solved", "Fixed", "Duplicate", "Added", "Declined", "Planned"}


def spec_of(key: str) -> dict:
    return next(c for cat in layout.CATEGORIES for c in cat["channels"] if c["key"] == key)


def wanted_tags(spec: dict, have: list[dict]) -> list[dict]:
    """The layout's tags in order, keeping ids (and so the posts that use them); tags added by hand stay at the end."""
    by = {t["name"]: t for t in have}
    out = []
    for name in spec["tags"]:
        tag = {"name": name, "moderated": name in layout.STAFF_TAGS, "emoji_id": None, "emoji_name": layout.TAG_EMOJI.get(name)}
        if name in by:
            tag["id"] = by[name]["id"]
        out.append(tag)
    out += [t for t in have if t["name"] not in spec["tags"]]
    if len(out) > 20:
        sys.exit(f"#{spec['key']}: Discord allows 20 tags, this makes {len(out)}")
    return out


def _tag_key(tags: list[dict]) -> list[tuple]:
    return [(t["name"], bool(t.get("moderated")), t.get("emoji_name"), t.get("emoji_id")) for t in tags]


def forum_changes(spec: dict, ch: dict) -> dict:
    body = {}
    if (ch.get("topic") or "") != spec["topic"]:
        body["topic"] = spec["topic"]
    tags = wanted_tags(spec, ch.get("available_tags") or [])
    if _tag_key(tags) != _tag_key(ch.get("available_tags") or []):
        body["available_tags"] = tags
    if not ch.get("flags", 0) & REQUIRE_TAG:
        body["flags"] = ch.get("flags", 0) | REQUIRE_TAG
    if ch.get("default_auto_archive_duration") != WEEK:
        body["default_auto_archive_duration"] = WEEK
    return body


def threads(s: Sync, key: str) -> list[dict]:
    cid = s.channels[key]
    active = [t for t in s.api("GET", f"/guilds/{s.state['guild_id']}/threads/active")["threads"] if t["parent_id"] == cid]
    return active + s.api("GET", f"/channels/{cid}/threads/archived/public?limit=100")["threads"]


def guide_thread(s: Sync, key: str):
    """(thread, first message) of our pinned guide, or (None, None)."""
    for t in threads(s, key):
        if t.get("owner_id") != s.me:
            continue
        msg = s.api("GET", f"/channels/{t['id']}/messages/{t['id']}")   # a forum post's first message has the thread's id
        foot = ((msg.get("embeds") or [{}])[0].get("footer") or {}).get("text", "")
        if foot.endswith(f"{MARKER}{key}:0"):
            return t, msg
    return None, None


def setup(dry: bool) -> None:
    s = Sync(dry)
    for key in FORUMS:
        cid, spec, post = s.channels[key], spec_of(key), layout.POSTS[key][0]
        ch = s.api("GET", f"/channels/{cid}")
        want = s.embed(key, 0, post)
        thread, msg = guide_thread(s, key)
        if thread is None:
            thread = s.write(f"#{key}: pinned guide", "POST", f"/channels/{cid}/threads",
                             {"name": post["title"], "auto_archive_duration": WEEK, "message": {"embeds": [want]}})
            if thread:
                s.write(f"#{key}: pin and lock the guide", "PATCH", f"/channels/{thread['id']}", {"flags": PINNED, "locked": True})
        else:
            if norm_embed(msg["embeds"][0]) != norm_embed(want):
                s.write(f"#{key}: guide text", "PATCH", f"/channels/{thread['id']}/messages/{thread['id']}", {"embeds": [want]})
            meta, fix = thread["thread_metadata"], {}
            if thread["name"] != post["title"]:
                fix["name"] = post["title"]
            if not meta.get("locked"):
                fix["locked"] = True
            if meta.get("archived"):
                fix["archived"] = False
            if not thread.get("flags", 0) & PINNED:
                fix["flags"] = thread.get("flags", 0) | PINNED
            if fix:
                s.write(f"#{key}: guide {', '.join(fix)}", "PATCH", f"/channels/{thread['id']}", fix)
        # After the guide, which has no tag: this makes a tag required for new posts.
        body = forum_changes(spec, ch)
        if body:
            s.write(f"#{key}: {', '.join(body)}", "PATCH", f"/channels/{cid}", body)
    print((("Would change" if dry else "Changed") + f" {len(s.changes)}:\n  " + "\n  ".join(s.changes)) if s.changes else "No changes.")


# ── Inbox ─────────────────────────────────────────────────────────────────────

def made_at(snowflake: str) -> float:
    return ((int(snowflake) >> 22) + 1420070400000) / 1000


def waiting(messages: list[dict], author: str, staff: set[str]) -> bool:
    """Newest first: True when nobody from the team wrote after the member's last message."""
    for m in messages:
        if m["author"].get("bot"):
            continue
        return m["author"]["id"] not in staff or m["author"]["id"] == author
    return False


def inbox(days: float) -> None:
    s = Sync(True)
    gid = s.state["guild_id"]
    staff_roles = {str(s.state["roles"][k]) for k in ["founder", "owner", *layout.STAFF]}
    staff = {m["user"]["id"] for m in s.api("GET", f"/guilds/{gid}/members?limit=1000") if staff_roles & set(m["roles"])}
    since, found = time.time() - days * 86400, 0

    def show(kind: str, name: str, cid: str, msgs: list[dict], extra: str) -> None:
        nonlocal found
        found += 1
        print(f"\n[{kind}] {name}{extra}\n  https://discord.com/channels/{gid}/{cid}")
        for m in reversed(msgs[:6]):
            if not m["author"].get("bot"):
                files = "".join(f" [file: {a['filename']}]" for a in m.get("attachments") or [])
                print("  > " + re.sub(r"\s+", " ", m.get("content") or "")[:400] + files)

    for key in FORUMS:
        names = {t["id"]: t["name"] for t in s.api("GET", f"/channels/{s.channels[key]}")["available_tags"]}
        for t in threads(s, key):
            tags = {names.get(i, "?") for i in t.get("applied_tags") or []}
            last = made_at(t.get("last_message_id") or t["id"])
            if t.get("owner_id") == s.me or tags & CLOSED_TAGS or last < since:
                continue
            msgs = s.api("GET", f"/channels/{t['id']}/messages?limit=50")
            if waiting(msgs, t.get("owner_id"), staff):
                show(key, t["name"], t["id"], msgs, f" ({', '.join(sorted(tags))})" if tags else "")
    msgs = [m for m in s.api("GET", f"/channels/{s.channels['download-help']}/messages?limit=50") if made_at(m["id"]) >= since]
    if msgs and waiting(msgs, "", staff):
        show("download-help", "newest question", s.channels["download-help"], msgs, "")
    for c in s.api("GET", f"/guilds/{gid}/channels"):
        m = re.match(r"ticket:(\d+):(\w+):(\d+)", c.get("topic") or "")
        if m:
            # Tickets are private: say that one waits, never what it says.
            msgs = s.api("GET", f"/channels/{c['id']}/messages?limit=50")
            people = [x for x in msgs if not x["author"].get("bot")]
            if not people or waiting(msgs, m[1], staff):
                show("ticket", f"#{m[3]} {m[2]} (private: read it in Discord)", c["id"], [], "")
    print(f"\n{found} waiting for an answer." if found else "Nothing waiting.")


def main() -> None:
    if layout.SERVER != "evade":
        sys.exit("This tool is for the Evade Client Discord only.")
    if "inbox" in sys.argv:
        inbox(float(sys.argv[sys.argv.index("--days") + 1]) if "--days" in sys.argv else 14)
    elif "setup" in sys.argv:
        setup("--dry-run" in sys.argv)
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
