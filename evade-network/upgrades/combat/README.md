# Combat (workstream 2): 1.8 combat feel for Evade Network (Dec 15 2026)

Tested on a private local copy only: Paper 1.21.11 build 133, OldCombatMechanics 2.8.1 with the **live** OCM config,
ViaVersion 5.13.0 + ViaBackwards 5.13.0 + ViaRewind 4.2.1, EvadeHCF 1.55.0 built from `evadehcf-src-1.55.0.zip`,
mineflayer bots on 1.8.9 and 1.21.11. Matrix is not on the rig (paid licence), so anti-cheat flags were not tested.
Nothing here touches the live server. The server thread deploys it.

## What to deploy (3 things)

1. **EvadeHCF patch `x60-sword-block-fix-on-1.55.0.patch`** (adds `SwordBlockFix.java`, one register line in
   `EvadeHCF.java`, `OldCombatMechanics` added to `softdepend` in plugin.yml). Applies clean to 1.55.0 and to snapshot
   20261215T025212. Touches none of the 1.56.0 files (EventIslands, KitPvp, SpawnPaste, SelfTest, KpExtras, config.yml,
   WorldTools). `patch -p1 < x60-sword-block-fix-on-1.55.0.patch` from the source root. Optional config key
   `legacy-block-fix: false` turns it off (default on; no config.yml edit needed).
2. **OCM config**: replace `plugins/OldCombatMechanics/config.yml` with `ocm-config-recommended.yml` (made from the
   live file, so everything else is identical; see `ocm-config.diff`), then `/ocm reload`.
3. Bump the EvadeHCF version yourself.

## Findings

### X60 block-hitting (sword-blocking is already ON in the live config)
- Our shield ban (`disabled-items: shield`, offhand block, `disable-crafting: shield`) does **not** strip OCM's
  temporary shield. 1.8.9 clients block: 7 damage -> 4, iron axe 6 -> 3.5. 1.21.11 clients block the same amounts.
- **Bug found (live today):** a 1.8 client who blocks takes **no knockback at all** (vanilla sees a full shield
  block), while a 1.21 client blocking the same hit takes normal 1.8 knockback. And an **axe hit breaks a 1.8 client's
  block for 5 s** (shield cooldown), which never happened in 1.8 and doesn't happen to 1.21 clients.
- `SwordBlockFix` gives old-client blockers OCM's own knockback (same formula, numbers read from OCM's config) and
  cancels the shield-disable only for OCM's marked temporary shield. After the fix: 1.8 blocker gets knockback on
  12/12 blocked hits, axes no longer break the block, damage unchanged (results/block-hitting.txt).
- Temporary shield never leaked: checked after death, world change and quit + rejoin (no shield in inventory).
- 1.7 clients: mineflayer can't connect as 1.7, so not bot-tested. ViaRewind treats 1.7 like 1.8 and OCM gives every
  client older than 1.20.5 the same shield path, so the fix covers them. One real 1.7.10 check is still worth doing.

### X44 pot throwing (old-potion-throwing is already ON)
- Live values (speed 0.5, pitch offset -20, gravity 0.05, no inherited player motion) are the 1.8 numbers. Thrown
  straight down while sprinting, the pot lands under the throw point, not in front (1.21: 0.0-0.3 blocks; heal
  intensity 0.9-1.0 for the thrower). Same launch on 1.8.9 and 1.21.11 clients. **No change needed.**

### Projectiles (new): 3 OCM 1.8 modules were in `disabled_modules`
- Today a sprinting player's snowball/pearl flies ~19% faster (1.50 -> 1.79) and an arrow 3.0 -> 3.28: that's 1.9+
  "inherit shooter motion". With `relative-projectile-velocity` + `old-projectile-trajectory` + `projectile-shoot-offset`
  in the old modeset, sprint throws match standing throws (1.50 / 3.00), as in 1.8. Both clients the same.
- **Heads-up for John:** this makes sprint-pearls in HCF ~16% shorter than now. It's the real 1.8 behaviour.

### X46/X61 knockback A/B at ~20, ~85 and ~160 ms ping
Lag added with a per-port delay proxy (rig/lagproxy.js) instead of netem, so one fight can mix pings (measured ping on
the server: 7-20, 79-90, 139-146 ms). Bare-hand bot 1v1s, ~10 CPS, W-tap after each hit.

| | Profile A (live, vanilla 1.8) | Profile B (0.35 / 0.35 / 0.4 / 0.425 / 0.085) |
|---|---|---|
| Trade fights, hits per pair per minute (20 / 80 / 150 ms) | 125 / 101 / 101 | 150 / 120 / 133 |
| Hits per 5 s engagement on a still target (20 / 80 / 150 ms) | 7.8 / 6.5 / 7.5 | 9.3 / 7.8 / 9.3 |
| Knockback travel per hit (20 ms, 0.5 s after the hit) | 4.6-5.4 blocks | 3.4-3.6 blocks |
| 20 ms vs 150 ms trade | 51-51 | 60-60 |

**Pick: profile B** (better at every ping, more combo room, shorter knockback, the research thread's pick too).
High-ping players were not combo'd unfairly: mixed 20 vs 150 trades came out exactly even with both profiles.
Raw numbers: results/knockback-trades.txt, results/knockback-combos.txt.
Limits: bots aim perfectly and don't strafe, so this measures pace and distance, not how it *feels*. A 10-minute
test with John's tester on the test server (Boxing / NoDebuff) before locking it is still the right last step.

### X62 KnockbackSync
- Its newest build (1.3.6-dev-b143, Oct 18 2026) does list 1.21.11, but it is an **alpha dev build**.
- On the rig it loads next to OCM, and knockback was not doubled (same knockback values as B alone). It made a 20 ms
  attacker land more hits on a 150 ms target (8.4 vs 5.4-6.7 per engagement) and changed nothing else.
- X61 found no high-ping unfairness, so per the plan: **don't install it on live.** Not included in the deploy.

### Other OCM notes
- `update-checker.auto-update` was `true`: OCM could update itself on restart and change combat without anyone
  choosing it. Set to `false` in the recommended config.
- Left alone on purpose: `attack-frequency playerDelay 18` (1.8 was 20; 18 is the usual practice-server value),
  `disable-offhand` (kept off: EvadeHCF blocks the offhand itself, and OCM's module would fight the block-hit shield),
  Strength 0.52 nerf, gapple cooldowns 0 (EvadeHCF owns them).

### Also found while testing (not changed)
- HcfPlus anti-clean cancels hits on a second opponent for 45 s after a fight, even if the first fight has ended.
  That's working as designed, but it confused the first test, so mention it to anyone testing PvP with alts.

## Re-running the tests
`rig/`: start.sh (fifo console), cmd.sh, build.sh, Probe.java (logs hits, velocity, launches, splashes, per-tick
state), t_block2.js (block-hit), t_leak.js (shield leaks), t_pot.js, t_proj.js, t_fight.js + run_ab.sh / run_combo.sh
+ setkb.sh (knockback A/B), lagproxy.js (ports 25600/25605/25635/25665 = +0/5/35/65 ms each way), parse_*.py.
Gotchas: 1.8 bots fall through the void below y=0 (ViaBackwards), so fight on a platform at y=99; reuse bot names and
HCF state can stop them fighting, so use fresh names per run; 1.21.11 mineflayer bots ignore knockback client-side,
so measure knockback with 1.8.9 bots.
