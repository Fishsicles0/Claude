#!/usr/bin/env python3
"""The safety settings of a server, and nothing else: AutoMod, its log channel, the verification level, the spare Bot
role, and the safety and staff posts. Everything comes from the layout file, so setup_rest.py --update agrees with it.

    SERVER=network python3 safety.py --dry-run     lists the changes, touches nothing
    SERVER=network python3 safety.py
    SERVER=network python3 safety.py --posts reports,create-ticket    only those channels' posts
"""
import argparse

import layout
from common import all_channels, channel_name, load_state, permissions, save_state
from discord_api import Discord
from safe_apply import SafeApply
from setup_rest import Setup
from setup_server import VERIFICATION

POSTS = {"rules", "staff-chat"}


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--posts", help="only these channels' posts, separated by commas")
    args = ap.parse_args()
    state = load_state()
    api = SafeApply(Discord("proxy-injected"), args.dry_run)
    s = Setup(api, state["guild_id"], True, False, None)
    s.me = api("GET", "/users/@me")
    s.guild = api("GET", f"/guilds/{s.gid}")
    s.community = True
    s.roles = {k: str(v) for k, v in state["roles"].items()} | {"@everyone": str(s.gid)}
    live = {c["id"]: c for c in api("GET", f"/guilds/{s.gid}/channels")}
    s.channels = {k: live[str(v)] for k, v in state["channels"].items() if str(v) in live}
    if args.posts:
        s.posts(set(args.posts.split(",")))
    else:
        specs = {c["key"]: (cat, c) for cat, c in all_channels()}
        log = layout.AUTOMOD_ALERT_CHANNEL
        if log not in s.channels:
            cat, spec = specs[log]
            made = next((c for c in live.values() if c["name"] == channel_name(spec)), None)   # from a run that stopped halfway
            s.channels[log] = made or api("POST", f"/guilds/{s.gid}/channels", {
                "name": channel_name(spec), "type": 0, "parent_id": str(state["categories"][cat["key"]]),
                "topic": spec["topic"], "permission_overwrites": s.overwrites(spec["perms"])})
            s.state["channels"][log] = s.channels[log]["id"] if args.dry_run else int(s.channels[log]["id"])
        api("PATCH", f"/channels/{s.channels['bug-reports']['id']}", {"topic": s.mention(specs["bug-reports"][1]["topic"])})
        bot = next(r for r in layout.ROLES if r["key"] == "bot")
        api("PATCH", f"/guilds/{s.gid}/roles/{s.roles['bot']}", {"permissions": str(permissions(bot["perms"]).value)})
        api("PATCH", f"/guilds/{s.gid}", {"verification_level": VERIFICATION[layout.SECURITY["verification_level"]].value})
        s.automod()
        s.posts(POSTS)
    if not args.dry_run:
        save_state(s.state)
    print(f"\n{'Would make' if args.dry_run else 'Made'} {len(api.log)} changes:\n  " + "\n  ".join(api.log or ["none"]))
    if s.warnings:
        raise SystemExit("Warnings:\n  " + "\n  ".join(s.warnings))


if __name__ == "__main__":
    main()
