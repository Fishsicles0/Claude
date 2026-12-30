"""Checks for the help channels' texts, forum tags and ticket forms. Needs no network."""
import re
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import layout_evade as layout  # noqa: E402
import support  # noqa: E402

KEYS = {c["key"] for cat in layout.CATEGORIES for c in cat["channels"]}
MINE = ["faq", "install-guide", "known-issues", "download-help", "support", "bug-reports", "suggestions"]


class Texts(unittest.TestCase):
    def test_fit_and_links(self):
        for key in MINE:
            for spec in layout.POSTS[key]:
                text = spec["description"].format(**layout.CLIENT)
                self.assertLessEqual(len(text) + len(spec["title"]), 4000, spec["title"])
                self.assertEqual(text.count("**") % 2, 0, spec["title"])
                self.assertEqual(text.count("```") % 2, 0, spec["title"])
                self.assertNotRegex(text, r"/[a-z]+#", "a link's #part could turn into a channel mention")
                for ref in re.findall(r"#([a-z][a-z0-9-]+)", text):
                    self.assertIn(ref, KEYS, spec["title"])


class Forums(unittest.TestCase):
    def test_layout(self):
        for key in support.FORUMS:
            spec = support.spec_of(key)
            self.assertLessEqual(len(spec["topic"]), 4096)
            self.assertLessEqual(len(spec["tags"]), 20)
            for t in spec["tags"]:
                self.assertLessEqual(len(t), 20)
                self.assertIn(t, layout.TAG_EMOJI)

    def test_tags_keep_ids_and_strangers(self):
        spec = {"key": "x", "topic": "t", "tags": ["Crash", "Fixed"]}
        have = [{"id": "1", "name": "Fixed", "moderated": False, "emoji_name": None, "emoji_id": None},
                {"id": "2", "name": "By hand", "moderated": False, "emoji_name": None, "emoji_id": None}]
        out = support.wanted_tags(spec, have)
        self.assertEqual([t["name"] for t in out], ["Crash", "Fixed", "By hand"])
        self.assertEqual(out[1]["id"], "1")
        self.assertTrue(out[1]["moderated"])
        self.assertFalse(out[0]["moderated"])

    def test_second_run_changes_nothing(self):
        spec = support.spec_of("support")
        tags = [{**t, "id": str(i)} for i, t in enumerate(support.wanted_tags(spec, []))]
        ch = {"topic": spec["topic"], "available_tags": tags, "flags": 16, "default_auto_archive_duration": 10080}
        self.assertEqual(support.forum_changes(spec, ch), {})


class Inbox(unittest.TestCase):
    def test_waiting(self):
        m = lambda who, bot=False: {"author": {"id": who, "bot": bot}}
        self.assertTrue(support.waiting([m("member")], "member", {"staff"}))
        self.assertFalse(support.waiting([m("staff"), m("member")], "member", {"staff"}))
        self.assertTrue(support.waiting([m("bot", True), m("member"), m("staff")], "member", {"staff"}))
        self.assertTrue(support.waiting([m("staff")], "staff", {"staff"}))   # a staff member's own report still needs a look
        self.assertFalse(support.waiting([], "member", {"staff"}))


class Tickets(unittest.TestCase):
    def test_forms_fit_discord(self):
        for t in layout.TICKET_TYPES:
            qs = t.get("questions", [])
            self.assertLessEqual(len(qs), 5)
            self.assertEqual(len({q["id"] for q in qs}), len(qs))
            for q in qs:
                self.assertLessEqual(len(q["label"]), 45, q["label"])
                self.assertLessEqual(len(q.get("placeholder", "")), 100)


if __name__ == "__main__":
    unittest.main()
