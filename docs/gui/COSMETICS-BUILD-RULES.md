# Evade v2.3 build — shared rules for every builder

Repo: /home/user/Claude (branch claude/evade-client-minecraft-yt571w). Fabric 1.21.11, Yarn 1.21.11+build.6, Java 21.
Comparison research (read the rows relevant to your area): scratchpad/compare/*.md
(/tmp/claude-0/-home-user-Claude/54a77d6d-2e05-5e76-8bfa-32b97c86ec28/scratchpad/compare/).

## Hard rules
- STRICTLY server-safe. No cheats or unfair advantages: nothing through walls, no entity radar, no info vanilla hides,
  no automation of combat/movement/inventory, no reach/hitbox/velocity changes, no freecam, no chat rewriting, no
  multi-message macros, nothing past the 256-char chat limit. If in doubt, leave it out and say so in your report.
- Banned by the owner, never add: Nametags customisation, Anti-AFK, Breadcrumbs, TargetHUD, PvP Info, auto-join
  servers, cosmetics (later, not now), Microsoft/Azure sign-in in the launcher.
- Never copy code/art/names from other clients (Lunar, Feather, Badlion, Laby, Prism, MultiMC, ATLauncher, Modrinth
  App, Meteor, OptiFine). Build Evade's own version. Never name competitor clients in user-facing text or the site.
- Never bundle/rehost All-Rights-Reserved or custom-licence mods: download from Modrinth at install time only.
- Credit third-party mods with Modrinth links where the site lists them.
- Several builders work IN THE SAME WORKING TREE at once. Only edit the files in your area; put new logic in NEW
  classes and keep edits to shared files (EvadeMenu.java, LauncherView.java, EvadeClient.java module registration,
  evade.mixins.json, EvadeClientGameTest.java) minimal and surgical (Edit tool, small hunks). Re-read a shared file
  right before editing it. If the build breaks in someone else's file, wait a minute and retry; don't "fix" their work.
- Do NOT commit, push, or run scripts/build-site.sh. The lead does the release.
- Gradle: always take the lock: `flock /tmp/evade-gradle.lock ./gradlew <task> --no-daemon -q`
  (compile: `compileJava compileGametestJava`; launcher: `:installer:compileJava`; clips: `:clips:compileJava`).
- Tests: add in-game checks for your features in a NEW class under src/gametest/java/net/evadeclient/gametest/
  (pattern: SocialTest.java, a static run(ctx, sp) method), and add ONE call line to EvadeClientGameTest next to
  `SocialTest.run(ctx, sp);`. Calls into Evade code from the test thread must go through ctx.computeOnClient /
  ctx.runOnClient. The test must still end on the vanilla TitleScreen. You may run the full gametest (slow, ~15 min):
  `flock /tmp/evade-gradle.lock xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew runClientGameTest --no-daemon -q`
  — at least compile it; run it once if time allows, and report PASS count / failures.
- Every new module/setting: good defaults, clear one-line descriptions in plain English (these feed
  site/assets/mods.json via the build), consistent with existing modules' style. New mods: mark "new" the way
  existing code does (check how mods.json "new" is derived) and add the class names to site-src/new.json only if
  your area says so — otherwise list them in your report and the lead will.
- Match the existing code quality: read neighbouring classes first and follow their patterns (settings, HUD widgets,
  GUI primitives in gui/, theme colours, smooth font).
- Final report: what you built (files), settings added, what you tested and results, anything skipped and why.
