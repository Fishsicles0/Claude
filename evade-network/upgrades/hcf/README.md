# HCF upgrades from John's guide PDFs (workstream 3)

## X63: "former member" flag in the raid log (betrayal tracking)

**Patch:** `x63-former-member-raidlog-on-1.55.0.patch` (on the EvadeHCF 1.55.0 source zip, apply with `patch -p1` from the source root).
Full new `RaidLog.java` is next to it for reference.

**Files touched:** `RaidLog.java` (most of it), `EvadeHCF.java` (1 line in `noteLeft`), `HcfAlerts.java` (2 lines).
None of the 1.56.0 files (EventIslands, KitPvp, SpawnPaste, SelfTest, KpExtras, config.yml, WorldTools) are touched.
No version bump in plugin.yml, so it rides along with whatever version ships next.

**What it does**
- When a player leaves, is kicked from, or is in a disbanded team, RaidLog remembers it for that team for 48 hours.
  Saved across restarts in `plugins/EvadeHCF/raidlog-former.yml` (new file, cleaned up as entries pass 48 h).
- While that team is raidable, any block the ex-member breaks or places, or container they open, in its claim:
  - `/f raidlog` marks their summary row and each of their lines with **[former member]**.
  - Every online team member gets a chat alert at once (clickable, opens `/f raidlog`, Elder Guardian sound):
    "FORMER MEMBER » Traitor left your team 0:08 ago and is breaking blocks in your claim at 507 -60 507."
    At most one alert per ex-member per minute.
  - Online staff (`evadehcf.admin`) not on that team get a one-line [Staff] note, and the console logs it.
  - The "YOU WERE RAIDED while you were away" summary on join also marks them.
  - The INTRUDER action bar (someone entering your claim) adds [former member] for them.
- No config, no new commands, nothing paid, nothing changed about who can raid (raids stay hand-break only and
  only while raidable, as before). Leaving while standing in your own claim was already blocked.

**Tested** on a local Paper 1.21.11 (build 133) server with the patched jar and 3 mineflayer bots (`test/x63.js`, `test/x63b.js`):
- Leader made team Alpha, claimed 500,500 to 510,510 with the wand, invited Traitor; Traitor joined, walked out, `/f leave`.
- `/hcf setdtr Alpha -1`, Traitor broke a plank and opened a chest in the claim: Leader got the FORMER MEMBER alert, console logged it.
- An unrelated player (Outsider) broke a plank too: logged with no tag (control).
- `/f raidlog` showed Traitor tagged on the summary and both lines, Outsider untagged.
- Restarted the server: `raidlog-former.yml` kept the entry and `/f raidlog` still tagged Traitor.
- Traitor broke another block while Leader was offline; on Leader's next join the away summary said "Traitor [former member]".
- Not tested: the kick path in game (it uses the same `noteLeft` hook as leave), staff note (no staff bot), real ping.

**Deploy:** apply the patch, build, drop the jar in, restart. Rollback = the previous jar; the extra yml file is harmless if left behind.
