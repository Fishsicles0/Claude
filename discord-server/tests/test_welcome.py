"""Checks for the welcome texts, ping roles, weekly question and the bot's buttons. Needs no network (node for the bot)."""
import datetime as dt
import json
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(HERE))

import layout_evade as layout  # noqa: E402
import sync_site  # noqa: E402
import welcome  # noqa: E402

KEYS = {c["key"] for cat in layout.CATEGORIES for c in cat["channels"]}
HIDDEN = set(welcome.RESTING)
UTC = dt.timezone.utc


class Texts(unittest.TestCase):
    def test_links_go_to_channels_members_can_see(self):
        texts = [*layout.WELCOME_LINES, *layout.VERIFIED_LINES, *layout.WEEKLY["questions"]]
        texts += [p["description"] for k in ("rules", "welcome", "announcements", "socials", "general", "media", "hud-setups", "fps", "lfg")
                  for p in layout.POSTS[k]]
        for t in texts:
            self.assertEqual(t.count("**") % 2, 0, t)
            for ref in re.findall(r"(?<![/\w])#([a-z][a-z0-9-]+)", t):
                self.assertIn(ref, KEYS, t)
                self.assertNotIn(ref, HIDDEN, t)

    def test_resting(self):
        self.assertEqual(HIDDEN, {"off-topic", "bot-commands", "room-3", "room-4", "room-5"})


class FakeApi:
    def __init__(self, msgs):
        self.msgs, self.posted = msgs, []

    def __call__(self, method, path, body=None):
        if method == "POST":
            self.posted.append(body)
            return {"id": "1"}
        return self.msgs


def bot(when, foot=""):
    return {"id": "9", "author": {"id": "me", "bot": True}, "timestamp": when.isoformat(), "embeds": [{"footer": {"text": foot}}]}


def person(when):
    return {"id": "8", "author": {"id": "p"}, "timestamp": when.isoformat(), "embeds": []}


class Channels:
    """Discord with two news channels: messages per channel id, and what was posted where."""
    def __init__(self, msgs):
        self.msgs, self.posted = msgs, []

    def __call__(self, method, path, body=None):
        ch = path.split("/")[2]
        if method == "POST" and path.endswith("/messages"):
            self.posted.append((ch, body))
            return {"id": "1"}
        return self.msgs.get(ch, [])


class NewRelease(unittest.TestCase):
    """John, Dec 31 2026: changelogs go in #changelog and nowhere else."""
    def release(self, new, msgs):
        s = sync_site.Sync.__new__(sync_site.Sync)
        s.api, s.dry, s.me, s.changes = Channels(msgs), False, "me", []
        s.channels = {"announcements": "10", "changelog": "20"}
        s.state = {"roles": {"ping-updates": 5}}
        s.announce([{"id": f"v{v}", "version": f"Evade {v}", "bullets": ["secret detail"], "summary": ""} for v in new])
        return s.api.posted

    def old(self, v):
        return bot(dt.datetime(2026, 12, 31, tzinfo=UTC), f"Evade · {sync_site.MARKER}release:v{v}")

    def test_only_in_changelog_without_the_notes_again(self):
        posted = self.release(["3.11.0", "3.10.0"], {"10": [self.old("3.10.0")]})
        self.assertEqual([ch for ch, _ in posted], ["20"])
        self.assertEqual(posted[0][1]["allowed_mentions"], {"roles": ["5"]})
        self.assertNotIn("secret detail", json.dumps(posted))

    def test_not_twice_and_not_for_small_ones(self):
        self.assertEqual(self.release(["3.11.0", "3.10.0"], {"10": [self.old("3.10.0")], "20": [self.old("3.11.0")]}), [])
        self.assertEqual(self.release(["3.10.1", "3.10.0"], {"10": [self.old("3.10.0")]}), [])


class Weekly(unittest.TestCase):
    FRI = dt.datetime(2027, 1, 1, 22, 13, tzinfo=UTC)

    def ask(self, now, msgs):
        s = sync_site.Sync.__new__(sync_site.Sync)
        s.api, s.dry, s.me, s.changes = FakeApi(msgs), False, "me", []
        s.channels = {k: str(i) for i, k in enumerate(sorted(KEYS))}
        s.weekly(now)
        return s.api.posted

    def test_when(self):
        talk, day = [person(self.FRI - dt.timedelta(days=3))], dt.timedelta(days=1)
        old = bot(self.FRI - 7 * day, "x server-setup:weekly:3")
        self.assertEqual(len(self.ask(self.FRI, talk)), 1)                              # first one ever
        self.assertEqual(len(self.ask(self.FRI, talk + [old])), 1)                      # somebody talked since the last
        self.assertEqual(self.ask(self.FRI, [old] + talk), [])                          # nobody did
        self.assertEqual(self.ask(self.FRI, [person(self.FRI), bot(self.FRI, "x server-setup:weekly:4")]), [])   # already asked
        self.assertEqual(self.ask(self.FRI, []), [])                                    # empty channel
        self.assertEqual(self.ask(self.FRI - dt.timedelta(hours=1), talk), [])          # too early
        self.assertEqual(self.ask(self.FRI + 2 * day, talk), [])                        # not the day

    def test_no_ping_and_new_question_each_week(self):
        a, b = (self.ask(self.FRI + dt.timedelta(days=d), [person(self.FRI)])[0] for d in (0, 7))
        self.assertNotIn("content", a)
        self.assertNotEqual(a["embeds"][0]["description"], b["embeds"][0]["description"])


class Order(unittest.TestCase):
    def test_order(self):
        have = [{"id": "1", "position": 0}, {"id": "2", "position": 1}]
        self.assertEqual(welcome.order(have, ["1", "2"]), [])
        self.assertEqual(welcome.order(have, ["2", "1"]), [{"id": "2", "position": 0}, {"id": "1", "position": 1}])

    def test_hide_keeps_other_permissions(self):
        ow = [{"id": "e", "type": 0, "allow": "0", "deny": "2048"}, {"id": "b", "type": 1, "allow": "1024", "deny": "0"}]
        out = welcome.view_changes(ow, ["e", "m"])
        self.assertEqual({o["id"]: (o["allow"], o["deny"]) for o in out}, {"e": ("0", "3072"), "b": ("1024", "0"), "m": ("0", "1024")})
        self.assertIsNone(welcome.view_changes(out, ["e", "m"]))


BOT_TEST = r"""
const calls = [], kv = new Map();
globalThis.fetch = async (url, o) => { calls.push([o.method, url.split("/v10")[1], o.body && JSON.parse(o.body)]); return new Response("{}", { status: 200 }); };
const keys = await crypto.subtle.generateKey({ name: "Ed25519" }, true, ["sign", "verify"]);
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");
CONFIG.public_key = hex(await crypto.subtle.exportKey("raw", keys.publicKey));
const env = { DISCORD_TOKEN: "t", KV: { get: async (k) => kv.get(k) ?? null, put: async (k, v) => void kv.set(k, v), delete: async (k) => void kv.delete(k) } };
const id = (ms) => String(BigInt(ms - 1420070400000) << 22n);
export async function press(custom_id, roles, age = 100) {
  calls.length = 0;
  const waits = [], body = JSON.stringify({ type: 3, guild_id: CONFIG.guild_id, data: { custom_id }, member: { roles, user: { id: id(Date.now() - age * 86400000 - (Date.now() % 1000)), username: "new" } } });
  const sig = hex(await crypto.subtle.sign("Ed25519", keys.privateKey, new TextEncoder().encode("1" + body)));
  const res = await worker.fetch(new Request("https://x/interactions", { method: "POST", body, headers: { "X-Signature-Ed25519": sig, "X-Signature-Timestamp": "1" } }), env, { waitUntil: (p) => waits.push(p) });
  const out = await res.json(); await Promise.all(waits);
  return { out, calls: structuredClone(calls) };
}
const r = CONFIG.roles, out = { panels: panels() };
out.on = await press("role:ping-updates", [r.member]);
out.off = await press("role:ping-updates", [r.member, r["ping-updates"]]);
out.evil = await press("role:founder", [r.member]);
out.unverified = await press("role:ping-updates", []);
out.young = await press("verify:start", [], 2);
out.young2 = await press("verify:start", [], 2);
const uid = id(Date.now() - 8640000000 - (Date.now() % 1000)), nonce = Date.now().toString(36);
const start = await press("verify:start", []);
out.code = start.out.data.embeds[0].description.match(/\d/g).join("");
out.buttons = start.out.data.components[0].components;
out.verified = await press(out.buttons.find((b) => b.label === out.code).custom_id, []);
console.log(JSON.stringify(out));
"""


class Bot(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        roles = {r["key"]: str(100 + i) for i, r in enumerate(layout.ROLES)}
        cfg = {"name": "Evade Client", "color": 1, "site": "https://evadeclient.com", "app_id": "5", "guild_id": "1", "roles": roles,
               "channels": {k: str(1000 + i) for i, k in enumerate(sorted(KEYS))}, "categories": {}, "security": layout.SECURITY,
               "admins": layout.ADMINS, "tickets": layout.TICKET_TYPES, "ticket_ping": layout.TICKET_PING,
               "welcome_lines": layout.WELCOME_LINES, "welcome_ask": layout.WELCOME_ASK, "welcome_channel": layout.WELCOME_CHANNEL,
               "verified_lines": layout.VERIFIED_LINES, "ping_roles": layout.PING_ROLES, "roles_panel": layout.ROLES_PANEL,
               "verify_note": layout.VERIFY_NOTE}
        src = (HERE / "worker/bot.js").read_text().replace("/*CONFIG*/ {}", json.dumps(cfg), 1).replace("export default {", "const worker = {", 1)
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "t.mjs"
            # Freeze the clock so the same "person" presses every button.
            f.write_text("const T = Date.now(); Date.now = () => T;\n" + src + BOT_TEST)
            res = subprocess.run(["node", str(f)], capture_output=True, text=True)
        if res.returncode:
            raise AssertionError(res.stderr[-2000:])
        cls.o, cls.cfg = json.loads(res.stdout.strip().splitlines()[-1]), cfg

    def test_role_buttons(self):
        want = f"/roles/{self.cfg['roles']['ping-updates']}"
        for name, method in (("on", "PUT"), ("off", "DELETE")):
            (call,) = self.o[name]["calls"]
            self.assertEqual(call[0], method)
            self.assertTrue(call[1].endswith(want))
        self.assertEqual(self.o["evil"]["calls"], [])
        self.assertEqual(self.o["unverified"]["calls"], [])

    def test_young_account_pings_staff_once(self):
        first, second = self.o["young"]["calls"][0][2], self.o["young2"]["calls"][0][2]
        self.assertIn(f"<@&{self.cfg['roles']['owner']}>", first["content"])
        self.assertEqual(first["allowed_mentions"], {"roles": [self.cfg["roles"]["owner"]]})
        self.assertNotIn("content", second)
        self.assertNotIn("role", json.dumps([c[1] for c in self.o["young"]["calls"]]))

    def test_verified_message_and_card(self):
        data = self.o["verified"]["out"]["data"]
        self.assertIn("You're in", data["embeds"][0]["title"])
        self.assertEqual([b["custom_id"] for b in data["components"][0]["components"]], ["role:ping-updates", "role:ping-events"])
        card = next(c for c in self.o["verified"]["calls"] if c[1] == f"/channels/{self.cfg['channels']['general']}/messages")
        self.assertIn(layout.WELCOME_ASK, card[2]["embeds"][0]["description"])

    def test_panels(self):
        self.assertEqual(set(self.o["panels"]), {"verify", "ticket", "roles"})
        self.assertIn("Roblox", self.o["panels"]["verify"]["embeds"][0]["description"])


if __name__ == "__main__":
    unittest.main()
