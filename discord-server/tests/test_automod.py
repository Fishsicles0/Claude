"""AutoMod patterns of the Evade Network Discord, tried on scams and on normal chat. Discord uses Rust regex; these
patterns only use parts that Python reads the same way."""
import os, re, sys, unittest
from pathlib import Path

os.environ["SERVER"] = "network"
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import layout_network as L


def keyword(words, text):
    """Discord keywords: * is a wildcard at either end, otherwise whole words; case doesn't matter."""
    for w in words:
        core = re.escape(w.strip("*"))
        if re.search(("" if w.startswith("*") else r"\b") + core + ("" if w.endswith("*") else r"\b"), text, re.I):
            return True
    return False


def hits(text):
    out = set()
    if keyword(L.SCAM_KEYWORDS, text) or any(re.search(p, text) for p in L.SCAM_REGEX):
        out.add("scam")
    for name, pats, allow in (("risky", L.RISKY_REGEX, L.RISKY_ALLOW), ("invite", L.INVITE_REGEX, L.INVITE_ALLOW)):
        for p in pats:
            if any(not keyword(allow, m.group(0)) for m in re.finditer(p, text)):
                out.add(name)
    return out


class AutoMod(unittest.TestCase):
    def test_scams(self):
        for t in ["FREE NITRO for everyone", "https://dlscord.gift/abc", "gift: https://discord-nitro.com/x", "https://discrod-app.com/login",
                  "https://steamcommunlty.com/gift/1", "https://stearncommunity.ru/x", "https://steamcomunity.com/tradeoffer",
                  "[https://steamcommunity.com/gift](https://evil.example/x)", "[discord.com/nitro](<https://evil.example>)",
                  "claim your free discord nitro", "@everyone 50$ gift https://t.example/a", "MrBeast new crypto casino code BEAST",
                  "look https://grabify.link/ABC", "https://iplogger.org/x"]:
            self.assertIn("scam", hits(t), t)

    def test_blocked_without_a_timeout(self):
        for t, rule in [("https://files.example/setup.exe", "risky"), ("https://cdn.example/ghost-client.jar?x=1", "risky"), ("https://bit.ly/3abc", "risky"),
                        ("can you test my new game pls", "risky"), ("try out my first game", "risky"), ("discord.gg/abcdef", "invite"),
                        ("DISCORD . GG / abcdef", "invite"), ("https://discord.com/invite/abc", "invite"), ("join play.otherserver.net", "invite"),
                        ("mc.other-pvp.gg is better", "invite")]:
            self.assertEqual({rule}, hits(t), t)

    def test_normal_chat_goes_through(self):
        for t in ["IP is play.evadenetwork.com", "discord.gg/KPJ3TwpQdm", "https://discord.gg/BxXAv6kvtw", "https://evadeclient.com/Evade-Installer.exe",
                  "https://cdn.modrinth.com/data/AANobbMI/versions/x/sodium.jar", "https://steamcommunity.com/id/someone", "https://discord.com/channels/1/2",
                  "https://www.youtube.com/watch?v=x", "https://discord.js.org/docs", "anyone wanna play hcf", "good game", "try my base", "check my f who",
                  "can someone help, my discord won't open", "@everyone koth at 8", "we need one more for koth, 5 man", "what's my rank", "I play on 1.8.9",
                  "nitro boost gives a nicer banner", "my new base is at 1.2.3", "[clip](https://medal.tv/x)", "https://cdn.discordapp.com/attachments/1/2/a.png",
                  "https://media.discordapp.net/attachments/1/2/a.png", "gg", "who wants to play a game of boxing", "claim your free kit with /reclaim"]:
            self.assertEqual(set(), hits(t), t)

    def test_discords_limits(self):
        for pats in (L.SCAM_REGEX, L.RISKY_REGEX, L.INVITE_REGEX):
            self.assertLessEqual(len(pats), 10)
            for p in pats:
                self.assertLessEqual(len(p), 260, p)
        for words in (L.SCAM_KEYWORDS, L.PROFILE_KEYWORDS, L.RISKY_ALLOW, L.INVITE_ALLOW):
            self.assertLessEqual(len(words), 100)
            self.assertLessEqual(max(map(len, words)), 60)


if __name__ == "__main__":
    unittest.main()
