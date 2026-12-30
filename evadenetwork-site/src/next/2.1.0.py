#!/usr/bin/env python3
"""NOT LIVE YET. Website text for EvadeHCF 2.1.0 (2.0.8, 2.0.10, 2.0.11 and 2.1.0 go in together).
Run ONLY once 2.1.0 is confirmed live, AFTER src/next/2.0.7.3.py has been applied, from evadenetwork-site:
    python3 src/next/2.1.0.py 2026-12-30 [--stats]        (the install day, US Eastern)
Add --stats only if https://evadenetwork.com/leaderboards answers 200: it is 404 until the game server sends numbers.
Then build-pages.py, build-voice.py site, worker/pack.py site, check, commit, deploy, and delete this file.
It stops without changing anything if a sentence it replaces is no longer there."""
import json, pathlib, sys, datetime
day = datetime.date.fromisoformat(sys.argv[1]).isoformat()
STATS = '--stats' in sys.argv
ROOT = pathlib.Path(__file__).resolve().parents[2]
EDITS = {
 'src/hcf-body.html': [
  ('or use <code>/lff</code> to look for a team.', 'or type <code>/f find</code> to see every team with room.'),
  ('<p><code>/f claim</code> gives you a wand. Click two corners', '<p><code>/f land</code> points you to the closest free land, and <code>/f claim here</code> claims the square around you. To pick your own shape, <code>/f claim</code> gives you a wand: click two corners'),
  ('hold the top alone for 60 seconds. Needs 4 players online.', 'hold the top alone for 60 seconds. One player on the map is enough to start it.'),
  ('The team that breaks it the most wins. Needs 4 players online.', 'The team that breaks it the most wins. One player on the map is enough to start it.'),
  ('A slot is skipped if too few players are online or another event is running.', 'A slot is skipped if too few players are online or another event is running. If nobody could have fought you for it, you win a smaller prize: a Common key and 10 shards, up to 3 a day.'),
  ('Three new missions every day. Each pays shards, and finishing all three gives a crate key.', 'Four new missions every day. Each pays shards, and any three give a Common key.'),
  ('Find them all for the Treasure Hunter title.</dd></div>', 'Find them all for the Treasure Hunter title.</dd></div>\n    <div><dt>Hub Dash <code>/dash</code></dt><dd>A timed run past six places in the Hub. The best three times hang on a board.</dd></div>'),
 ],
 'src/kitpvp-body.html': [
  ('<div><dt>Kill effects</dt>', '<div><dt>Crate armor</dt><dd>It is stronger than any kit, so you can wear one piece at a time.</dd></div>\n    <div><dt>Kill effects</dt>'),
 ],
 'site/index.html': [
  ('Hold the top of the tower for 60 seconds. Needs 4 online.', 'Hold the top of the tower for 60 seconds.'),
 ],
 'site/assets/schedule.js': [
  ("times:every2h(0), need:'4 players online'", "times:every2h(0), need:'1 player on HCF'"),
  ("times:every2h(1), need:'4 players online'", "times:every2h(1), need:'1 player on HCF'"),
 ],
}
REL = {
 "id": "network-2-1-0", "version": "Network 2.1.0", "date": day, "mode": "Network",
 "title": "Easier to start on HCF, and more to do when it's quiet",
 "home": ["/f find shows every team with room, and /f land leads you to free land", "HCF events run with fewer players on", "Hub Dash: a timed run round the Hub"],
 "groups": [
  {"name": "New to HCF", "items": [
   "<b>/f find</b> shows every team with room. Click one to ask if you can join. It works from the Hub and KitPvP too.",
   "<b>/f land</b> points an arrow at the closest free land. When you get there, <b>/f claim here</b> shows the square around you and asks before it claims.",
   "First Steps tells you what comes next, with a button. <b>/f</b> shows the few commands you need right now, and <b>/f help all</b> has the rest.",
   "Your PvP timer warns you 5 minutes and 1 minute before it ends, and your first death explains what happens next."]},
  {"name": "When it's quiet", "items": [
   "Stairway to Heaven and Destroy the Core start with one player on the map. Minigames start with two. KOTH still needs its usual number.",
   "You get the full prize if someone could have fought you for it. If you had the map to yourself, you get a Common key and 10 shards, up to 3 a day.",
   "Skydrops, Egg Hunt and the Warzone Boss grow with the number of players, so two of you can finish them.",
   "Open <b>/events</b> and click <b>Today</b> to see what you can still do today.",
   "There are four daily missions, and any three give the Common key.",
   "Care packages also land with fewer than four players on, about every two hours, with Common keys only.",
   "Nether wart picked in the Nether now counts for the team quest. Ore mined with Silk Touch no longer counts for missions."]},
  {"name": "HCF rewards", "items": [
   "KOTH pays every winner 50 shards (was 25), Conquest 75 (was 50) and the Citadel 100 (was 75).",
   "The Merchant and the Black Market want 8 blaze rods (was 4) or 4 ender pearls (was 2) for each step of their price, so events pay better than standing at a spawner.",
   "Emeralds you get from villagers are for trading with villagers. The shops buy the ones you mine.",
   "Two accounts per connection can claim the free daily key.",
   "Ability items are off close to every live capture event: the Stairway, the Core, the Payload, the Hot Zone and the Totem too.",
   "The Black Market could sell you the wrong item if it restocked while you had it open, and a refunded ender pearl could vanish when your inventory was full. Both are fixed."]},
  {"name": "KitPvP", "items": [
   "Your sidebar shows where you are, like Crystals, Lake or North-West Tower, so your team can call out a fight.",
   "You can wear one piece of crate armor at a time. A full set was too strong against the free kits. Extra pieces stay in your inventory.",
   "Staying on top of the King of the Stairs tower for 20 seconds makes you glow until you leave. It doesn't count during the event itself.",
   "The target of a Bounty Hunt no longer keeps glowing after staff stop it."]},
  {"name": "Hub", "items": [
   "The Hub Dash is a timed run past six places and back to the square. Click the sign beside where you arrive, or type <b>/dash</b>. A gold trail shows the way.",
   "The best three times hang on a board, and <b>/dash top</b> shows ten. Double jump and flying are off during a run."]},
  {"name": "On the Evade client", "items": [
   "Kits, classes, shops, crates, events and warps open as real screens instead of chests. Prices, cooldowns and odds are the same for everyone.",
   "See a full kit on your own character before you take it, and the exact chance of every crate prize.",
   "Prefer the chests? Turn off <b>Server Menus</b> in the client's settings."]},
 ]}
if STATS:
    REL["groups"].append({"name": "On the website", "items": ["<a href=\"/leaderboards\">Leaderboards</a>, and a page for every player and HCF team. <b>/webstats off</b> in game takes your name off."]})
out = {}
for f, eds in EDITS.items():
    t = (ROOT/f).read_text()
    for a, b in eds:
        assert t.count(a) == 1, f'{f}: found {t.count(a)} times: {a[:70]}'
        t = t.replace(a, b)
    out[f] = t
u = json.loads((ROOT/'src/updates.json').read_text()); ids = [r['id'] for r in u['releases']]
assert REL['id'] not in ids, 'already added'
assert 'network-2-0-7-3' in ids, 'run 2.0.7.3.py first'
u['releases'].insert(0, REL); out['src/updates.json'] = json.dumps(u, ensure_ascii=False, indent=1) + '\n'
for f, t in out.items(): (ROOT/f).write_text(t)
print('2.1.0 text added for', day, '(with website stats)' if STATS else '(no website stats)', '- now build, check and deploy')
