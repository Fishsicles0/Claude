package com.evaderaid.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Violation levels, staff alerts, the flag log, Discord posts and the per-player flag history. */
public final class Alerts {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    /** 3.1.0: time-zone in config.yml (it used to be US Eastern for everybody). Empty = the server's own. Read once at startup. */
    static final ZoneId ZONE = zone();
    private static final String TZ = " " + ZONE.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US);

    public static ZoneId zone() {
        try {
            String z = org.bukkit.plugin.java.JavaPlugin.getPlugin(EvadeGuard.class).getConfig().getString("time-zone", "");
            return z == null || z.isBlank() ? ZoneId.systemDefault() : ZoneId.of(z.trim());
        } catch (Exception e) {
            return ZoneId.systemDefault();
        }
    }

    /** The zone's short name with a space in front, for after a time. */
    public static String tz() {
        return TZ;
    }
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    record Flag(long at, UUID id, String name, String check, String detail, double vl) {}

    private final EvadeGuard g;
    final Set<UUID> muted = java.util.concurrent.ConcurrentHashMap.newKeySet(); // staff who turned alerts off
    /** newest last; the last 2000 flags for the whole server */
    final ArrayDeque<Flag> recent = new ArrayDeque<>();
    private final ConcurrentLinkedQueue<String> toWrite = new ConcurrentLinkedQueue<>();
    private final Map<String, Long> discordAt = new java.util.concurrent.ConcurrentHashMap<>();
    private final Object writeLock = new Object();
    /** 1.6.0: alerts held back by the cooldown, counted so the next line can say "x3". */
    private final Map<String, Integer> suppressed = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 1.6.0: text that came from a client or a command (client brand/channels, /guard external, Matrix lines) is
     * cleaned before it reaches chat, the log files or Discord: no line breaks or control characters (forged log
     * lines), no legacy colour codes, and a length cap.
     */
    static String clean(String s) {
        if (s == null) return "";
        String x = s.replaceAll("[\\p{Cntrl}\u2028\u2029]", " ").replaceAll("(?i)[&\u00a7][0-9a-fk-orx]", "");
        return x.length() > 300 ? x.substring(0, 300) + "..." : x;
    }

    /** Called on quit: forget per-player throttles (1.6.0: discordAt used to grow forever). */
    void forget(UUID id) {
        String p = id + "|";
        discordAt.keySet().removeIf(k -> k.startsWith(p));
        suppressed.keySet().removeIf(k -> k.startsWith(p));
    }
    final File logDir;
    long total;

    Alerts(EvadeGuard g) {
        this.g = g;
        logDir = new File(g.getDataFolder(), "flags");
        logDir.mkdirs();
        Bukkit.getScheduler().runTaskTimerAsynchronously(g, this::writeLog, 40L, 40L);
        // 1.8.1: flag logs are deleted after alerts.keep-days (they grew forever)
        Bukkit.getScheduler().runTaskTimerAsynchronously(g, () -> Logs.prune(g, logDir, ".log", g.cl("alerts.keep-days", 90)), 240L, 6 * 72_000L);
    }

    static Component c(String s) {
        return LEGACY.deserialize(s);
    }

    /**
     * Records a flag. vlAdd is how much it counts. Staff are alerted once the check's alert-vl is reached.
     * Returns the check's new violation level.
     */
    double flag(PData d, String check, String detail0, double vlAdd) {
        if (!Bukkit.isPrimaryThread()) { // 1.6.0: never touch Bukkit or the flag history off the main thread
            Bukkit.getScheduler().runTask(g, () -> flag(d, check, detail0, vlAdd));
            return d.vl.getOrDefault(check, 0.0);
        }
        String detail1 = clean(detail0);
        long now = System.currentTimeMillis();
        // 3.1.0: one flooding cheater must not push everybody else out of the history or fill the disk: at most 20 lines per
        // check in 10 seconds, the rest is counted on the next line
        long[] rate = d.flagRate.computeIfAbsent(check, k -> new long[]{now, 0, 0});
        if (now - rate[0] > 10_000) {
            rate[0] = now;
            rate[1] = 0;
        }
        boolean keep = ++rate[1] <= 20;
        String detail = keep && rate[2] > 0 ? detail1 + " (+" + rate[2] + " more like it)" : detail1;
        rate[2] = keep ? 0 : rate[2] + 1;
        double cap = g.cd("vl-cap", 50);
        double v = d.vl.merge(check, vlAdd, (a, b) -> Math.min(cap, a + b));
        d.lastFlag.put(check, now);
        total++;
        Flag f = new Flag(now, d.id, d.name, check, detail, v);
        if (keep) {
            recent.addLast(f);
            while (recent.size() > 2000) recent.pollFirst();
            toWrite.add(LocalDateTime.now(ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 19) + " " + d.name + " " + check
                    + " vl=" + String.format(Locale.ROOT, "%.1f", v) + " " + detail);
        }
        debug(d, "&e" + check + " &7" + detail + " &8(vl " + String.format(Locale.ROOT, "%.1f", v) + ")");
        double at = g.getConfig().getDouble("checks." + check + ".alert-vl", 3);
        if (v >= at) alert(d, f, now);
        return v;
    }

    /** A flag that came from somewhere else (Matrix). Always alerts, because Matrix already decided it's worth it. */
    void external(PData d, String source0, String detail0) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(g, () -> external(d, source0, detail0));
            return;
        }
        String source = clean(source0), detail = clean(detail0);
        long now = System.currentTimeMillis();
        double v = d.vl.merge(source, 1.0, (a, b) -> Math.min(50.0, a + b)); // 1.8.3: Grim/Matrix spam can't grow it forever
        d.lastFlag.put(source, now);
        Flag f = new Flag(now, d.id, d.name, source, detail, v);
        recent.addLast(f);
        while (recent.size() > 2000) recent.pollFirst();
        toWrite.add(LocalDateTime.now(ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 19) + " " + d.name + " " + source + " (external) " + detail);
        d.evidence.put(source, now);
        Long last = d.lastAlert.get(source);
        if (last != null && now - last < 15_000) return;
        d.lastAlert.put(source, now);
        Player op = Bukkit.getPlayer(d.id);
        if (g.review != null && op != null && !source.startsWith("EvadeAC")) g.review.external(op, source, detail);
        Component line = c("&4&lEvadeAC &8» &3EXT &f" + d.name + " &7flagged by &3" + source).append(detail.isEmpty() ? Component.empty()
                : Component.text(" (" + detail + ")", net.kyori.adventure.text.format.NamedTextColor.DARK_GRAY));
        send(withButtons(line, d.name), null);
        if (g.hq != null) g.hq.anticheat(d, source, detail);
        if (g.freeze != null) g.freeze.onAlert(d.id, source, detail);
    }

    /** Works for someone who is already gone too: the server kicks for some of these packets before staff could be told why. */
    private void alert(PData d, Flag f, long now) {
        d.evidence.put(f.check(), now);
        boolean proofNow = isProof(d, f.check(), now);
        long cd = g.getConfig().getLong("alerts.cooldown-seconds", 3) * 1000L;
        Long last = d.lastAlert.get(f.check());
        String sk = f.id() + "|" + f.check();
        if (last != null && now - last < cd) {
            suppressed.merge(sk, 1, Integer::sum);
            return;
        }
        d.lastAlert.put(f.check(), now);
        Integer skipped = suppressed.remove(sk);
        Player p = Bukkit.getPlayer(f.id());
        // 1.6.0 unified format: tier, threshold, repeat count, ping, TPS when low, client tag (UI-NOTES 3.1)
        double conf = confidence(d, now);
        String tier = proofNow || conf >= 0.9 ? "&4&lCRIT" : conf >= 0.75 ? "&cHIGH" : conf >= 0.5 ? "&6MED" : "&eLOW";
        String tc = proofNow || conf >= 0.9 ? "&4" : conf >= 0.75 ? "&c" : conf >= 0.5 ? "&6" : "&e";
        int pingMs = p == null ? -1 : p.getPing();
        double tps = Bukkit.getTPS()[0];
        String meta = (pingMs < 0 ? "" : " &8| " + (pingMs >= 400 ? "&c" : pingMs >= 200 ? "&6" : "&8") + pingMs + "ms")
                + (tps < 19.5 ? " &8| " + (tps < 17 ? "&c" : "&6") + String.format(Locale.ROOT, "%.1f TPS", tps) : "")
                + (d.versionKnown && d.legacyClient ? " &8| &61.8" : "") + (d.bedrock ? " &8| &bBR" : "");
        double at = g.getConfig().getDouble("checks." + f.check() + ".alert-vl", 3);
        String ping = meta;
        Component line = c("&4&lEvadeAC &8» " + tier + (proofNow ? " &4PROOF" : "") + " &f" + f.name() + " &7failed " + tc + nice(f.check())
                + " &8(" + String.format(Locale.ROOT, "%.1f", f.vl()) + "&7/" + (int) Math.ceil(at) + "&8 | " + Math.round(conf * 100) + "%)"
                + (skipped != null && skipped > 0 ? " &8x" + (skipped + 1) : "") + ping)
                .hoverEvent(HoverEvent.showText(c((proofNow ? "&4PROOF: &7the game can never do this, so it's a cheat" : "&eCHECK: &7a pattern fair players can rarely show too; watch before acting") + "\n&7Client: &f" + d.clientVersion + (d.bedrock ? " (Bedrock)" : "") + "\n").append(Component.text(f.detail(), net.kyori.adventure.text.format.NamedTextColor.GRAY)).append(c("\n&8" + LocalDateTime.now(ZONE).format(TIME) + " ET\n&7Click to open their page"))))
                .clickEvent(ClickEvent.runCommand("/guard menu " + f.name()));
        // 1.6.0: sound only from alerts.sound-min-tier up (default high), so a big fight isn't constant noise
        String min = g.cs("alerts.sound-min-tier", "high").toLowerCase(Locale.ROOT);
        int rank = proofNow || conf >= 0.9 ? 3 : conf >= 0.75 ? 2 : conf >= 0.5 ? 1 : 0;
        int need = switch (min) { case "low", "all" -> 0; case "med", "medium" -> 1; case "crit", "critical" -> 3; default -> 2; };
        send(withButtons(line, f.name()), rank >= need ? Sound.BLOCK_NOTE_BLOCK_BASS : null);
        discord(f);
        if (g.hq != null) g.hq.anticheat(d, f.check(), f.detail());
        if (g.review != null && p != null) g.review.external(p, nice(f.check()), f.detail());
        if (g.freeze != null) g.freeze.onAlert(f.id(), f.check(), f.detail());
    }

    private Component withButtons(Component line, String name) {
        if (!g.getConfig().getBoolean("alerts.buttons", true)) return line;
        boolean hcf = Bukkit.getPluginManager().isPluginEnabled("EvadeHCF");
        Component b = line.append(c(" &8[&eTP&8]").clickEvent(ClickEvent.runCommand("/tp " + name)).hoverEvent(HoverEvent.showText(c("&7Teleport to " + name))));
        if (hcf) {
            b = b.append(c("&8[&dReplay&8]").clickEvent(ClickEvent.runCommand("/replay " + name)).hoverEvent(HoverEvent.showText(c("&7Watch their last saved fight"))))
                    .append(c("&8[&bLookup&8]").clickEvent(ClickEvent.runCommand("/lookup " + name)).hoverEvent(HoverEvent.showText(c("&7Staff card: team, K/D, alts, history"))));
        }
        return b;
    }

    private void send(Component line, Sound sound) {
        boolean ding = sound != null && g.getConfig().getBoolean("alerts.sound", true);
        for (Player s : Bukkit.getOnlinePlayers()) {
            if (!EvadeGuard.staff(s) || muted.contains(s.getUniqueId())) continue;
            s.sendMessage(line);
            if (ding) s.playSound(s.getLocation(), sound, 0.3f, 1.6f);
        }
        Bukkit.getConsoleSender().sendMessage(line);
    }

    /** Sends a debug line to any staff member watching this player with /guard debug. */
    void debug(PData d, String text) {
        if (g.getConfig().getBoolean("debug-console", false)) g.getLogger().info("[dbg " + d.name + "] " + text.replaceAll("&[0-9a-fk-or]", ""));
        for (PData w : g.all()) {
            if (!w.debugTo || !d.id.equals(w.debugTarget)) continue;
            Player s = Bukkit.getPlayer(w.id);
            if (s != null) s.sendMessage(c("&8[dbg " + d.name + "] " + text));
        }
    }

    private void discord(Flag f) {
        String ch = g.getConfig().getString("discord.channel", "");
        if (ch == null || ch.isBlank() || !Bukkit.getPluginManager().isPluginEnabled("DiscordSRV")) return;
        long now = System.currentTimeMillis();
        String k = f.id() + "|" + f.check();
        if (now - discordAt.getOrDefault(k, 0L) < g.getConfig().getLong("discord.cooldown-minutes", 5) * 60_000L) return;
        discordAt.put(k, now);
        String text = (PROOF.contains(f.check()) ? ":red_circle: PROOF " : ":yellow_circle: CHECK ") + "**" + DiscordHook.escape(f.name()) + "** failed **" + nice(f.check()) + "** (vl " + (int) f.vl() + "): " + DiscordHook.escape(f.detail());
        try {
            DiscordHook.send(ch, text);
        } catch (Throwable ignored) {
            // DiscordSRV missing or its bot is offline: alerts in game still work
        }
    }

    /**
     * 1.4.5: checks that look for something the real game can never send. A PROOF alert is a cheat; a CHECK alert
     * is a pattern that a fair player can rarely show too, so staff should watch before acting.
     */
    static final java.util.Set<String> PROOF = java.util.Set.of("killaura", "superkb",
            "nuker", "noclose", "baitore", "placewhiledig", "badpackets", "noswing", "aimdup", "aimwrap",
            "multimove", "slotswap", "crash", "clientscan", "screenact", "faststab");

    /** 1.5.0: how much one alerting check says "this is a cheat" on its own (0..1). Unlisted pattern checks count 0.35. */
    private static final java.util.Map<String, Double> WEIGHT = java.util.Map.ofEntries(
            java.util.Map.entry("reach", 0.5), java.util.Map.entry("multiaura", 0.55), java.util.Map.entry("clicks", 0.5),
            java.util.Map.entry("speed", 0.5), java.util.Map.entry("fly", 0.5), java.util.Map.entry("timer", 0.5),
            java.util.Map.entry("triggerbot", 0.5), java.util.Map.entry("aimassist", 0.7), java.util.Map.entry("scaffold", 0.5),
            java.util.Map.entry("fastbreak", 0.5), java.util.Map.entry("wallhit", 0.45), java.util.Map.entry("step", 0.5),
            java.util.Map.entry("jesus", 0.5), java.util.Map.entry("phase", 0.45), java.util.Map.entry("noslow", 0.45),
            java.util.Map.entry("autoblock", 0.5), java.util.Map.entry("blockreach", 0.4), java.util.Map.entry("fastuse", 0.45),
            java.util.Map.entry("ghost", 0.6), java.util.Map.entry("groundspoof", 0.45), java.util.Map.entry("hitbox", 0.3),
            java.util.Map.entry("aim", 0.3), java.util.Map.entry("velocity", 0.3), java.util.Map.entry("kbverify", 0.35),
            java.util.Map.entry("criticals", 0.3), java.util.Map.entry("jumpreset", 0.25), java.util.Map.entry("wtap", 0.2),
            java.util.Map.entry("fakelag", 0.15), java.util.Map.entry("clientspoof", 0.15), java.util.Map.entry("invalidsprint", 0.4),
            java.util.Map.entry("cheststeal", 0.4), java.util.Map.entry("fastplace", 0.4),
            java.util.Map.entry("aimsnap", 0.3), java.util.Map.entry("fastladder", 0.4),
            // 1.7.0 combat AI: already buffered (4 confident windows), so they count like a strong pattern check
            java.util.Map.entry("aiaura", 0.6), java.util.Map.entry("aitrigger", 0.55), java.util.Map.entry("aiassist", 0.5),
            java.util.Map.entry("blockaim", 0.5), java.util.Map.entry("aimgrid", 0.55), java.util.Map.entry("hover", 0.45), java.util.Map.entry("aimtrack", 0.6),
            java.util.Map.entry("motion", 0.55), java.util.Map.entry("gravity", 0.55),
            java.util.Map.entry("elytra", 0.55), java.util.Map.entry("packetorder", 0.55), java.util.Map.entry("spoof", 0.6), java.util.Map.entry("multibreak", 0.55), java.util.Map.entry("vehicle", 0.45),
            java.util.Map.entry("anchoraura", 0.55), java.util.Map.entry("surround", 0.5), java.util.Map.entry("airplace", 0.45), java.util.Map.entry("badface", 0.4), java.util.Map.entry("pingspoof", 0.3), java.util.Map.entry("slowtimer", 0.2), java.util.Map.entry("crystalaura", 0.5), java.util.Map.entry("nojumpdelay", 0.5));

    static double weight(String check) {
        if (PROOF.contains(check)) return 0.9;
        String c = check.toLowerCase(Locale.ROOT);
        if (c.startsWith("matrix")) return 0.4;
        if (c.startsWith("evadeac")) return 0.45;
        return WEIGHT.getOrDefault(check, 0.35);
    }

    /** Confidence 0..1 that this player is cheating: independent checks that alerted recently combine like odds. */
    double confidence(PData d, long now) {
        double window = g.getConfig().getLong("confidence.window-seconds", 120) * 1000.0;
        double keep = 1;
        for (var e : d.evidence.entrySet()) if (now - e.getValue() < window) keep *= 1 - weight(e.getKey());
        return 1 - keep;
    }

    /**
     * 1.8.1: the same score, but only from the checks that pass the filter. Freezes use it so that alert-only checks
     * (freeze.except, freeze: false) can never add up to a freeze through the "several checks agree" rule.
     */
    double confidence(PData d, long now, java.util.function.Predicate<String> counts) {
        double window = g.getConfig().getLong("confidence.window-seconds", 120) * 1000.0;
        double keep = 1;
        for (var e : d.evidence.entrySet()) if (now - e.getValue() < window && counts.test(e.getKey())) keep *= 1 - weight(e.getKey());
        return 1 - keep;
    }

    int evidenceCount(PData d, long now, java.util.function.Predicate<String> counts) {
        long window = g.getConfig().getLong("confidence.window-seconds", 120) * 1000L;
        int n = 0;
        for (var e : d.evidence.entrySet()) if (now - e.getValue() < window && counts.test(e.getKey())) n++;
        return n;
    }

    int evidenceCount(PData d, long now) {
        long window = g.getConfig().getLong("confidence.window-seconds", 120) * 1000L;
        int n = 0;
        for (var e : d.evidence.entrySet()) if (now - e.getValue() < window) n++;
        return n;
    }

    /** Called right before a flag that is blatant (outside anything lag explains): counts as proof for 3 s. */
    void markProof(PData d, String check) {
        d.proofAt.put(check, System.currentTimeMillis());
    }

    boolean isProof(PData d, String check, long now) {
        if (PROOF.contains(check)) return true;
        Long t = d == null ? null : d.proofAt.get(check);
        return t != null && now - t < 3000;
    }

    static String tier(String check) {
        return PROOF.contains(check) ? "&4[PROOF]" : "&e[CHECK]";
    }

    static String risk(double conf) {
        if (conf >= 0.9) return "&4&lCERTAIN";
        if (conf >= 0.75) return "&c&lHIGH";
        if (conf >= 0.5) return "&6MEDIUM";
        if (conf > 0.0) return "&eLOW";
        return "&aCLEAN";
    }

    static String nice(String check) {
        return switch (check) {
            case "manual" -> "Staff freeze";
            case "triggerbot" -> "Trigger Bot";
            case "aiaura" -> "AI: Kill Aura";
            case "aitrigger" -> "AI: Trigger Bot";
            case "aiassist" -> "AI: Aim Assist";
            case "noswing" -> "No Swing";
            case "aimdup" -> "Duplicate Look";
            case "aimwrap" -> "Yaw Wrap";
            case "blockaim" -> "Block Aim";
            case "aimgrid" -> "Aim Grid";
            case "aimtrack" -> "Aim Tracking";
            case "autorespawn" -> "Auto Respawn";
            case "autoarmor" -> "Auto Armor";
            case "autofish" -> "Auto Fish";
            case "motion" -> "Motion";
            case "gravity" -> "Gravity";
            case "multimove" -> "Multi Move (packet hack)";
            case "slotswap" -> "Slot Swap in one tick";
            case "crash" -> "Crash / Exploit Packet";
            case "spoof" -> "False Claim";
            case "multibreak" -> "Multi Break";
            case "elytra" -> "Elytra";
            case "vehicle" -> "Vehicle";
            case "airplace" -> "Air Place";
            case "badface" -> "Hidden Face Click";
            case "pingspoof" -> "Ping Spoof";
            case "slowtimer" -> "Slow Timer";
            case "crystalaura" -> "Crystal Aura";
            case "screenact" -> "Hits With Chest Open";
            case "anchoraura" -> "Anchor Aura";
            case "surround" -> "Auto Surround";
            case "faststab" -> "Fast Spear Stab";
            case "nojumpdelay" -> "No Jump Delay";
            case "packetorder" -> "Packet Order";
            case "clientscan" -> "Cheat Client (join scan)";
            case "hover" -> "Hover (still in mid-air)";
            case "aimassist" -> "Aim Assist (lure)";
            case "kbverify" -> "Velocity (ping-timed)";
            case "hitbox" -> "HitBox (grown hitbox)";
            case "jumpreset" -> "Jump Reset (velocity)";
            case "wtap" -> "W-Tap (machine timing)";
            case "autopot" -> "Auto Pot";
            case "superkb" -> "Super Knockback (packet order)";
            case "inventorymove" -> "Inventory Move";
            case "autototem" -> "Auto Totem / Armour";
            case "baitore" -> "X-Ray (bait ores)";
            case "reach" -> "Reach";
            case "aim" -> "Aim (hit without looking)";
            case "multiaura" -> "Multi Aura";
            case "wallhit" -> "Hit Through Wall";
            case "criticals" -> "Criticals";
            case "clicks" -> "Clicks";
            case "speed" -> "Speed";
            case "fly" -> "Fly";
            case "groundspoof" -> "No Fall";
            case "velocity" -> "Velocity";
            case "timer" -> "Timer";
            case "fastbreak" -> "Fast Break";
            case "nuker" -> "Nuker";
            case "fastplace" -> "Fast Place";
            case "scaffold" -> "Scaffold";
            case "cheststeal" -> "Chest Stealer";
            case "ghost" -> "Ghost (kill aura)";
            case "keepsprint" -> "Keep Sprint";
            case "omnisprint" -> "Omni Sprint";
            case "noclose" -> "No Screen Close";
            case "placewhiledig" -> "Place While Breaking";
            case "webspeed" -> "No Web Slowdown";
            case "fakelag" -> "Fake Lag / Blink";
            case "clientspoof" -> "Client Brand Spoof";
            case "misscooldown" -> "No Miss Cooldown";
            case "killaura" -> "Kill Aura (packet order)";
            case "step" -> "Step / High Jump";
            case "jesus" -> "Jesus (water walk)";
            case "phase" -> "Phase / NoClip";
            case "noslow" -> "No Slow (item use)";
            case "invalidsprint" -> "Invalid Sprint";
            case "fastuse" -> "Fast Eat / Fast Bow";
            case "blockreach" -> "Block Reach";
            case "autoblock" -> "Attack While Using Item";
            case "badpackets" -> "Bad Packets";
            case "aimsnap" -> "Aim Snap";
            case "fastladder" -> "Fast Ladder";
            default -> check;
        };
    }

    /** Every minute: each check without a new flag that minute loses its decay. */
    void decay() {
        long now = System.currentTimeMillis();
        for (PData d : g.all()) {
            // 1.6.0: runs every 20 s and takes a third of the per-minute decay, after 30 s without a flag (was: the whole
            // amount once a minute after 60 s), so levels fall smoothly instead of in steps
            for (Iterator<Map.Entry<String, Double>> it = d.vl.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Double> e = it.next();
                if (now - d.lastFlag.getOrDefault(e.getKey(), 0L) < g.cl("vl-decay-quiet-seconds", 30) * 1000L) continue;
                double nv = e.getValue() - g.cd("checks." + e.getKey() + ".decay", 1) / 3.0;
                if (nv <= 0) it.remove();
                else e.setValue(nv);
            }
        }
    }

    private void writeLog() {
        synchronized (writeLock) { // 1.6.0: the async timer and onDisable's flush() no longer write at the same time
            writeLog0();
        }
    }

    private void writeLog0() {
        if (toWrite.isEmpty()) return;
        // 1.6.0: if the disk is failing, don't grow forever
        while (toWrite.size() > 20_000) toWrite.poll();
        File f = new File(logDir, LocalDate.now(ZONE) + ".log");
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(f, true), java.nio.charset.StandardCharsets.UTF_8)) {
            String s;
            while ((s = toWrite.poll()) != null) w.write(s + "\n");
        } catch (IOException e) {
            g.getLogger().warning("Couldn't write " + f + ": " + e.getMessage());
        }
    }

    void flush() {
        writeLog();
    }

    /** Flags of one player from the last few days' log files (works for offline players too). */
    List<String> fromLogs(String name, int days, int max) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            File f = new File(logDir, LocalDate.now(ZONE).minusDays(i) + ".log");
            if (!f.exists()) continue;
            try {
                List<String> lines = java.nio.file.Files.readAllLines(f.toPath());
                for (int j = lines.size() - 1; j >= 0 && out.size() < max; j--) {
                    String[] parts = lines.get(j).split(" ", 3);
                    if (parts.length > 1 && parts[1].equalsIgnoreCase(name)) out.add(lines.get(j));
                }
            } catch (IOException ignored) {
            }
        }
        return out;
    }
}




