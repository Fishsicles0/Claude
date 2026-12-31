#!/usr/bin/env python3
"""Keep the Discord in step with evadeclient.com. Safe to run as often as you like.

    python sync_site.py            # update anything that changed
    python sync_site.py --dry-run  # say what would change, touch nothing

It compares every bot post (download, changelog, FAQ, guides...) with what it should say given
the live version.json and changelog, edits only the ones that differ, and posts a short line in
#changelog for each bigger release (pinging only the people who picked Update Pings), plus one question a week in
#general (WEEKLY in the layout). It keeps no state of its own: what's already in Discord is the record.
Prints one line per change, or "No changes." Exits 1 if the website or Discord can't be reached.
"""

from __future__ import annotations

import datetime as dt
import re
import sys

import layout
import site_content
from common import load_state
from discord_api import MARKER, Discord

NAME = layout.CLIENT["name"]


def norm_embed(e: dict) -> tuple:
    """The parts of an embed we control, for comparing what's posted with what should be."""
    fields = tuple((f.get("name", ""), f.get("value", ""), bool(f.get("inline"))) for f in e.get("fields") or [])
    return (e.get("title", ""), e.get("description", ""), fields, (e.get("footer") or {}).get("text", ""))


def is_big(version: str) -> bool:
    """x.y.0 (or x.y) is a bigger release; x.y.1 and up are patch releases."""
    parts = vkey(version)
    return len(parts) < 3 or parts[2] == 0


def vkey(version: str) -> tuple:
    return tuple(int(x) for x in re.findall(r"\d+", version)[:3])


class Sync:
    def __init__(self, dry: bool):
        self.api = Discord("proxy-injected")
        self.dry = dry
        self.state = load_state()
        if not self.state.get("guild_id"):
            sys.exit("state.json is missing; run setup_rest.py first.")
        self.channels = {k: str(v) for k, v in self.state["channels"].items()}
        self.me = self.api("GET", "/users/@me")["id"]
        self.changes: list[str] = []

    def mention(self, text: str) -> str:
        return re.sub(r"#([a-z0-9-]+)", lambda m: f"<#{self.channels[m[1]]}>" if m[1] in self.channels else m[0], text)

    def embed(self, key: str, i: int, spec: dict) -> dict:
        # Layout text has {placeholders}; text from the website is used as-is (it may contain braces).
        fmt = (lambda s: self.mention(s)) if spec.get("raw") else (lambda s: self.mention(s.format(**layout.CLIENT)))
        return {"title": fmt(spec["title"]), "description": fmt(spec["description"]), "color": layout.CLIENT["color"],
                "fields": [{"name": fmt(n), "value": fmt(v), "inline": inl} for n, v, inl in spec.get("fields", [])],
                "footer": {"text": f"{NAME} · {MARKER}{key}:{i}"}}

    def bot_posts(self, channel_id: str) -> dict:
        out = {}
        for m in self.api("GET", f"/channels/{channel_id}/messages?limit=100"):
            foot = ((m.get("embeds") or [{}])[0].get("footer") or {}).get("text", "")
            if m["author"]["id"] == self.me and MARKER in foot:
                out[foot.split(MARKER, 1)[1]] = m
        return out

    def write(self, what: str, method: str, path: str, body=None):
        if self.dry:
            self.changes.append(what)
            return None
        try:
            result = self.api(method, path, body)
        except RuntimeError as e:   # one bad channel shouldn't stop the rest of the sync
            print(f"(couldn't {what}: {str(e)[:120]})")
            return None
        self.changes.append(what)
        return result

    def sync_posts(self, posts: dict) -> None:
        # Forum channels can't hold normal messages; their guidelines are the forum's own post guidelines.
        forums = {c["key"] for cat in layout.CATEGORIES for c in cat["channels"] if c.get("type") == "forum"}
        for key, specs in posts.items():
            ch = self.channels.get(key)
            if not ch or key in forums:
                continue
            try:
                mine = self.bot_posts(ch)
            except RuntimeError as e:   # forum channel, deleted channel or no access: skip it, don't stop the sync
                print(f"(skipped #{key}: {str(e)[:120]})")
                continue
            for i, spec in enumerate(specs):
                want = self.embed(key, i, spec)
                old = mine.get(f"{key}:{i}")
                if old is None:
                    msg = self.write(f"posted #{key} ({spec['title'][:40]})", "POST", f"/channels/{ch}/messages", {"embeds": [want]})
                    if msg and i == 0:
                        self.api("PUT", f"/channels/{ch}/pins/{msg['id']}")
                elif norm_embed(old["embeds"][0]) != norm_embed(want):
                    self.write(f"updated #{key} ({spec['title'][:40]})", "PATCH", f"/channels/{ch}/messages/{old['id']}", {"embeds": [want]})

    def announce(self, entries: list[dict]) -> None:
        """A short "it's out" line for each bigger release, in #changelog only (John, Dec 31 2026)."""
        ch = self.channels.get("changelog")
        if not ch:
            return
        # Releases up to 3.10.0 were posted in #announcements, so look there too or 3.10.0 would be posted again.
        old = [m for c in (ch, self.channels.get("announcements")) if c for m in self.api("GET", f"/channels/{c}/messages?limit=100")]
        posted = set(re.findall(rf"{MARKER}release:(\S+)",
                                " ".join(((m.get("embeds") or [{}])[0].get("footer") or {}).get("text", "")
                                         for m in old if m["author"]["id"] == self.me)))
        newest_posted = max((vkey(v) for v in posted), default=None)
        # Only bigger releases (x.y.0) get the line and the ping; patch releases (x.y.1+) just update the
        # notes and #download. Client releases have ids like "v3.8.0"; launcher, Clips and website entries get none.
        big = [e for e in entries[:10] if re.match(r"v\d+\.\d+", e["id"]) and is_big(e["version"])]
        if newest_posted is None:
            todo = big[:1]   # first run: only announce the latest one, not the whole history
        else:
            todo = [e for e in big if e["id"] not in posted and vkey(e["version"]) > newest_posted]
        for e in reversed(todo):
            spec = site_content.announcement(e)
            embed = self.embed("changelog", 0, spec)
            embed["footer"]["text"] = f"{NAME} · {MARKER}release:{e['id']}"
            embed["url"] = f"{site_content.SITE}/changelog#{e['id']}"
            body = {"embeds": [embed], "components": [{"type": 1, "components": [
                {"type": 2, "style": 5, "label": "Download", "emoji": {"name": "⬇️"}, "url": f"{site_content.SITE}/download"},
                {"type": 2, "style": 5, "label": "Full changelog", "emoji": {"name": "📝"},
                 "url": f"{site_content.SITE}/changelog#{e['id']}"}]}]}
            role = self.state["roles"].get(getattr(layout, "RELEASE_PING", ""))   # opt-in, from #roles
            if role:
                body.update(content=f"<@&{role}>", allowed_mentions={"roles": [str(role)]})
            msg = self.write(f"announced {e['version']}", "POST", f"/channels/{ch}/messages", body)
            if msg:
                try:  # publish to following servers when #changelog is an announcement channel
                    self.api("POST", f"/channels/{ch}/messages/{msg['id']}/crosspost")
                except RuntimeError:
                    pass

    def weekly(self, now: dt.datetime) -> None:
        """One question a week, but only when somebody has talked since the last one."""
        w = getattr(layout, "WEEKLY", None)
        ch = self.channels.get(w["channel"]) if w else None
        if not ch:
            return
        start = weekly_start(now, w)
        if now - start >= dt.timedelta(days=1):
            return   # only on the day itself, so a sync that was off for a while doesn't post on a random day
        before, talked = "", False
        for _ in range(20):
            page = self.api("GET", f"/channels/{ch}/messages?limit=100{before}")
            for m in page:   # newest first
                foot = ((m.get("embeds") or [{}])[0].get("footer") or {}).get("text", "")
                if m["author"]["id"] == self.me and f"{MARKER}weekly:" in foot:
                    if not talked or dt.datetime.fromisoformat(m["timestamp"]) >= start:
                        return
                    page = []
                    break
                talked = talked or not m["author"].get("bot")
            if len(page) < 100:
                break
            before = f"&before={page[-1]['id']}"
        else:
            return   # a very busy week: it doesn't need a question
        if not talked:
            return
        n = (start.date().toordinal() // 7) % len(w["questions"])
        self.write(f"asked the weekly question ({n + 1})", "POST", f"/channels/{ch}/messages", {
            "embeds": [{"title": "💬 Question of the Week", "description": self.mention(w["questions"][n]), "color": layout.CLIENT["color"],
                        "footer": {"text": f"{NAME} · {MARKER}weekly:{n}"}}]})


def weekly_start(now: dt.datetime, w: dict) -> dt.datetime:
    """The latest moment (UTC) a weekly question was due."""
    day = now - dt.timedelta(days=(now.weekday() - w["weekday"]) % 7)
    due = day.replace(hour=w["hour"], minute=0, second=0, microsecond=0)
    return due if due <= now else due - dt.timedelta(days=7)


SHOWCASE = f"{MARKER}cosmetics-showcase"


def refresh_showcase(s: "Sync") -> None:
    """Redraw the #cosmetics showcase image when the shop's lineup changes."""
    import tempfile
    from pathlib import Path
    import showcase
    from discord_api import post_with_file
    ch = s.channels.get("cosmetics")
    if not ch:
        return
    items = site_content.cosmetics_catalog()
    fp = showcase.fingerprint(items)
    old = [m for m in s.api("GET", f"/channels/{ch}/messages?limit=50") if m["author"]["id"] == s.me
           and SHOWCASE in (((m.get("embeds") or [{}])[0].get("footer") or {}).get("text", ""))]
    if any(((m["embeds"][0].get("footer") or {}).get("text", "")).endswith(f"{SHOWCASE}:{fp}") for m in old):
        return
    s.changes.append(f"refreshed the #cosmetics showcase ({len(items)} items)")
    if s.dry:
        return
    with tempfile.TemporaryDirectory() as tmp:
        png = showcase.render(items, Path(tmp) / "showcase.png").read_bytes()
    special = sum(1 for i in items if i.get("rarity") == "special")
    free = showcase.is_free(items)
    title = "✨ Every Evade cosmetic is free" if free else "✨ A first look at the Evade Shop"
    desc = (f"A few of the {len(items)} cosmetics, {special} of them animated. Open the **Wardrobe** in Evade to wear any of them."
            if free else f"The {min(special, 10)} animated **Special** items and a few favourites from "
                         f"{len(items)} cosmetics. Every item can already be previewed in 3D on the shop.")
    post_with_file(ch, {
        "embeds": [{"title": title, "color": layout.CLIENT["color"], "description": desc,
                    "image": {"url": "attachment://cosmetics-showcase.png"},
                    "footer": {"text": f"{NAME} · {SHOWCASE}:{fp}"}}],
        "components": [{"type": 1, "components": [{"type": 2, "style": 5,
                                                   "label": "Browse in 3D" if free else "Preview the shop",
                                                   "emoji": {"name": "🛍️"}, "url": f"{site_content.SITE}/shop"}]}],
    }, "cosmetics-showcase.png", png)
    for m in old:   # remove the outdated image(s) once the new one is up
        s.api("DELETE", f"/channels/{ch}/messages/{m['id']}")


def main() -> None:
    dry = "--dry-run" in sys.argv
    try:
        posts, v, entries = site_content.live_posts()
    except Exception as e:  # noqa: BLE001 - any network/parse failure means "try next hour"
        print(f"Couldn't read evadeclient.com: {e}")
        sys.exit(1)
    s = Sync(dry)
    s.sync_posts(posts)
    s.announce(entries)
    try:
        s.weekly(dt.datetime.now(dt.timezone.utc))
    except RuntimeError as e:   # nice to have; never fail the sync over it
        print(f"(weekly question skipped: {str(e)[:120]})")
    try:
        refresh_showcase(s)
    except Exception as e:  # noqa: BLE001 - the image is a nice-to-have; never fail the sync over it
        print(f"(showcase not refreshed: {e})")
    print(f"Website: v{v['version']} ({v.get('date', '?')}), latest changelog entry {entries[0]['version']}")
    if s.changes:
        print(("Would change" if dry else "Changed") + f" {len(s.changes)}:\n  " + "\n  ".join(s.changes))
    else:
        print("No changes.")


if __name__ == "__main__":
    main()
