"""python3 -m unittest discover -s tests   (no network, no token)"""
import os, sys, unittest
from pathlib import Path

os.environ["SERVER"] = "network"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import safe_apply
import setup_rest
import site_content


class Tags(unittest.TestCase):
    def test_renamed_tag_keeps_its_id_so_old_posts_stay_tagged(self):
        live = [{"id": "1", "name": "HCF"}, {"id": "2", "name": "Practice"}]
        self.assertEqual(setup_rest.merge_tags(live, ["HCF", "Duels"], {"Practice": "Duels"}),
                         [{"id": "1", "name": "HCF"}, {"id": "2", "name": "Duels"}])

    def test_tags_staff_added_by_hand_are_kept_and_missing_ones_added(self):
        live = [{"id": "1", "name": "Custom"}]
        self.assertEqual(setup_rest.merge_tags(live, ["HCF"], {}), [{"id": "1", "name": "Custom"}, {"name": "HCF"}])

    def test_rename_is_skipped_when_the_new_tag_already_exists(self):
        live = [{"id": "1", "name": "Practice"}, {"id": "2", "name": "Duels"}]
        self.assertEqual(setup_rest.merge_tags(live, ["Duels"], {"Practice": "Duels"}), live)


class FakeDiscord:
    def __init__(self, **objects):
        self.objects, self.writes = objects, []

    def __call__(self, method, path, body=None):
        if method == "GET":
            return self.objects[path.strip("/").replace("/", "_")]
        self.writes.append((method, path))
        return {"id": "9"}


class Apply(unittest.TestCase):
    def test_dry_run_never_writes(self):
        d = FakeDiscord(channels_1={"id": "1", "name": "a", "topic": "old"})
        api = safe_apply.SafeApply(d, True)
        api("PATCH", "/channels/1", {"topic": "new"})
        api("POST", "/channels/1/messages", {"content": "x"})
        api("DELETE", "/channels/1")
        self.assertEqual(d.writes, [])
        self.assertEqual(len(api.log), 3)

    def test_a_patch_that_changes_nothing_is_not_sent(self):
        d = FakeDiscord(channels_1={"id": "1", "name": "a", "topic": None, "extra": 5})
        safe_apply.SafeApply(d, False)("PATCH", "/channels/1", {"name": "a", "topic": ""})
        self.assertEqual(d.writes, [])

    def test_a_real_change_is_sent(self):
        d = FakeDiscord(channels_1={"id": "1", "name": "a", "topic": "old"})
        safe_apply.SafeApply(d, False)("PATCH", "/channels/1", {"topic": "new"})
        self.assertEqual(d.writes, [("PATCH", "/channels/1")])

    def test_id_lists_and_permissions_compare_in_any_order(self):
        self.assertFalse(safe_apply.differs(["1", "2"], ["2", "1"]))
        self.assertTrue(safe_apply.differs(["1", "3"], ["2", "1"]))
        a, b = {"id": "1", "allow": 1024, "deny": 0}, {"id": "2", "allow": 0, "deny": 8}
        self.assertFalse(safe_apply.differs([a, b], [{**b, "allow": "0", "deny": "8"}, {**a, "allow": "1024", "deny": "0"}]))


class ReleaseText(unittest.TestCase):
    def test_title_says_evade_once(self):
        for name in ("Evade 3.8.0", "v3.8.0", "3.8.0"):
            self.assertEqual(site_content.release_title(name), "Evade 3.8.0")

    def test_versions_newest_first(self):
        self.assertEqual(site_content.mc_versions({"minecraft": "1.21.11", "versions": {"26.3": {}, "1.8.9": {}}}),
                         ["26.3", "1.21.11", "1.8.9"])


class Topics(unittest.TestCase):
    def test_channel_links_stay_links(self):
        s = setup_rest.Setup.__new__(setup_rest.Setup)
        s.state = {"channels": {"create-ticket": 7}}
        self.assertEqual("In <#7> or #nowhere", s.topic({"topic": "In #create-ticket or #nowhere"}))
        self.assertEqual("", s.topic({}))

    def test_a_redrawn_emoji_is_found_by_its_name(self):
        s = setup_rest.Setup.__new__(setup_rest.Setup)
        s.channels, s.guild = {}, {"emojis": [{"id": "9", "name": "logo", "animated": False}]}
        self.assertEqual("Hi <:logo:9> <:gone:2>", s.mention("Hi <:logo:1> <:gone:2>"))


if __name__ == "__main__":
    unittest.main()
