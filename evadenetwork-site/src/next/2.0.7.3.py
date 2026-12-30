#!/usr/bin/env python3
"""NOT LIVE YET. Website text for EvadeHCF 2.0.7.3 (2.0.4 to 2.0.7.3 go in together).
Run ONLY once 2.0.7.3 is confirmed live, from evadenetwork-site:
    python3 src/next/2.0.7.3.py 2026-12-30        (the install day, US Eastern)
then build-pages.py, build-voice.py site, worker/pack.py site, check, commit, deploy, and delete this file.
It stops without changing anything if a sentence it replaces is no longer there.
Left out on purpose: /ignore (needs the essentials.ignore permission first), and how the mob loot bug worked."""
import json, pathlib, sys, datetime
day = datetime.date.fromisoformat(sys.argv[1]).isoformat()
SRC = pathlib.Path(__file__).resolve().parents[1]
EDITS = {
 'kitpvp-body.html': [
  ('choose one, and jump down into the Agora.</p>', 'choose one, and jump down into the Agora. You land on one of 12 spots away from other fighters, and nobody can hit you for 3 seconds unless you hit first.</p>'),
  ('8 Healing II, Speed II', '5 Healing II, Speed II'),
  ('>Strength I, 2 golden apples<', '>1 Strength I potion, 2 golden apples<'),
  ('<dd>Challenge a player. Add a kit, then 1, 3 or 5 rounds</dd></div>', '<dd>Challenge a player. Add a kit and an arena, or pick both in the menu</dd></div>\n    <div><dt>/2v2</dt><dd>Find a partner and two opponents, or bring your own partner</dd></div>\n    <div><dt>/arenas</dt><dd>See all 10 arenas and who is fighting where, or walk round an empty one</dd></div>'),
 ],
 'hcf-body.html': [
  ('<code>/schedule</code> shows the times in game.</p>', '<code>/events</code> opens a menu with every event. Click one and an arrow leads you there.</p>'),
  ('<div><dt>/schedule</dt><dd>Event times</dd></div>', '<div><dt>/events</dt><dd>What\'s on, what\'s next, where it is and what you win</dd></div>\n    <div><dt>/way</dt><dd>An arrow to a place: /way home, /way spawn, /way koth or /way 300 -40. /way off hides it</dd></div>\n    <div><dt>/claim</dt><dd>Collect rewards that came while you were away, at spawn or in your claim</dd></div>'),
 ],
 'events-body.html': [
  ('<code>/schedule</code> shows the times in game.', '<code>/events</code> shows them all in game.'),
  ('On HCF, <code>/coords</code> tells you where every event is.', 'On HCF, type <code>/events</code> and click one: an arrow leads you there.'),
 ],
}
REL = {
 "id": "network-2-0-7-3", "version": "Network 2.0.7.3", "date": day, "mode": "Network",
 "title": "Your items stay safe, every event in one menu, and 2v2 duels",
 "home": ["Logging out on HCF no longer puts your items at risk", "/events shows every event, with an arrow that leads you there", "/2v2 finds you a partner and two opponents"],
 "groups": [
  {"name": "Fixed first", "items": [
   "Logging out while standing on the HCF map could wipe what you carried. Your items, XP and effects are now kept when you log out, lose connection or the server restarts.",
   "If the server ever crashes, the HCF items you put away in the Hub, in KitPvP or for a minigame are no longer lost."]},
  {"name": "HCF", "items": [
   "<b>/events</b> opens a menu with every event: what's on, what comes next, where it is, how to win and what you get. Click one and an arrow at the top of your screen leads you there.",
   "<b>/way</b> points you anywhere: <b>/way home</b>, <b>/way spawn</b>, <b>/way koth</b> or a spot like <b>/way 300 -40</b>. <b>/way off</b> hides the arrow.",
   "HCF rewards always reach your HCF inventory. If you're somewhere else, they wait for you: type <b>/claim</b> at spawn or in your claim.",
   "Anti-clean, which stops a third team joining a fight between two others, is off near a running event. Two teams could use it to hold a KOTH without being hit.",
   "The Nether KOTH pays once: one Nether Key for everyone on the team who fought for it. It used to pay twice.",
   "Loot from some mobs could pay more than it should. That's fixed."]},
  {"name": "KitPvP and duels", "items": [
   "Jumping into the hole lands you on one of 12 spots, away from other fighters. Nobody can hit you for 3 seconds, unless you hit first.",
   "Pick your arena when you duel someone. <b>/arenas</b> shows all 10 and who is fighting where.",
   "<b>/2v2</b> finds you a partner and two opponents. You can also bring your own partner in a party of two.",
   "Ender pearls have a 16-second cooldown in the arena, the same as in duels and on HCF. They can't land on the temple and tower roofs any more.",
   "Potter carries 5 healing potions instead of 8. Berserker gets one Strength potion per life, not one per kill.",
   "The gaps in the cliffs that dropped you under the map are filled in.",
   "You're no longer kicked for being AFK in the middle of a fight, and hits count right away at the start of a duel."]},
  {"name": "Hub", "items": [
   "HCF and KitPvP stand in big letters over their fighters, and the compass shows who is playing and which event is next.",
   "Leaderboards in the Hub show the top HCF teams and the top KitPvP kills.",
   "Every Hub Hunt chest can be reached now. The ones that couldn't have moved, and you keep what you found.",
   "Click the sign at the tower door to ride up to a terrace over the square."]},
  {"name": "Everywhere", "items": ["The server does less needless work, and the small stutter once a minute is gone."]},
 ]}
out = {}
for f, eds in EDITS.items():
    t = (SRC/f).read_text()
    for a, b in eds:
        assert t.count(a) == 1, f'{f}: found {t.count(a)} times: {a[:70]}'
        t = t.replace(a, b)
    out[f] = t
u = json.loads((SRC/'updates.json').read_text()); assert all(r['id'] != REL['id'] for r in u['releases']), 'already added'
u['releases'].insert(0, REL); out['updates.json'] = json.dumps(u, ensure_ascii=False, indent=1) + '\n'
for f, t in out.items(): (SRC/f).write_text(t)
print('2.0.7.3 text added for', day, '- now build, check and deploy')
