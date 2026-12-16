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
final class Alerts {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    static final ZoneId ZONE = ZoneId.of("America/New_York");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    record Flag(long at, UUID id, String name, String check, String detail, double vl) {}

    private final EvadeGuard g;
    final Set<UUID> muted = new HashSet<>(); // staff who turned alerts off
    /** newest last; the last 2000 flags for the whole server */
    final ArrayDeque<Flag> recent = new ArrayDeque<>();
    private final ConcurrentLinkedQueue<String> toWrite = new ConcurrentLinkedQueue<>();
    private final Map<String, Long> discordAt = new HashMap<>();
    final File logDir;
    long total;

    Alerts(EvadeGuard g) {
        this.g = g;
        logDir = new File(g.getDataFolder(), "flags");
        logDir.mkdirs();
        Bukkit.getScheduler().runTaskTimerAsynchronously(g, this::writeLog, 40L, 40L);
    }

    static Component c(String s) {
        return LEGACY.deserialize(s);
    }

    /**
     * Records a flag. vlAdd is how much it counts. Staff are alerted once the check's alert-vl is reached.
     * Returns the check's new violation level.
     */
    double flag(PData d, String check, String detail, double vlAdd) {
        long now = System.currentTimeMillis();
        double v = d.vl.merge(check, vlAdd, Double::sum);
        d.lastFlag.put(check, now);
        total++;
        Flag f = new Flag(now, d.id, d.name, check, detail, v);
        recent.addLast(f);
        while (recent.size() > 2000) recent.pollFirst();
        toWrite.add(LocalDateTime.now(ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 19) + " " + d.name + " " + check
                + " vl=" + String.format(Locale.ROOT, "%.1f", v) + " " + detail);
        debug(d, "&e" + check + " &7" + detail + " &8(vl " + String.format(Locale.ROOT, "%.1f", v) + ")");
        double at = g.getConfig().getDouble("checks." + check + ".alert-vl", 3);
        if (v >= at) alert(f, now);
        return v;
    }

    /** A flag that came from somewhere else (Matrix). Always alerts, because Matrix already decided it's worth it. */
    void external(PData d, String source, String detail) {
        long now = System.currentTimeMillis();
        double v = d.vl.merge(source, 1.0, Double::sum);
        d.lastFlag.put(source, now);
        Flag f = new Flag(now, d.id, d.name, source, detail, v);
        recent.addLast(f);
        while (recent.size() > 2000) recent.pollFirst();
        toWrite.add(LocalDateTime.now(ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 19) + " " + d.name + " " + source + " (external) " + detail);
        Long last = d.lastAlert.get(source);
        if (last != null && now - last < 15_000) return;
        d.lastAlert.put(source, now);
        Player op = Bukkit.getPlayer(d.id);
        if (g.review != null && op != null && !source.startsWith("EvadeAC")) g.review.external(op, source, detail);
        Component line = c("&b&lGUARD &8» &f" + d.name + " &7flagged by &b" + source + (detail.isEmpty() ? "" : " &8(" + detail + ")"));
        send(withButtons(line, d.name), null);
        if (g.freeze != null) g.freeze.onAlert(d.id, source, detail);
    }

    private void alert(Flag f, long now) {
        PData d = g.data(f.id());
        if (d == null) return;
        long cd = g.getConfig().getLong("alerts.cooldown-seconds", 3) * 1000L;
        Long last = d.lastAlert.get(f.check());
        if (last != null && now - last < cd) return;
        d.lastAlert.put(f.check(), now);
        Player p = Bukkit.getPlayer(f.id());
        String ping = p == null ? "" : " &8| " + p.getPing() + " ms";
        Component line = c("&c&lGUARD &8» " + tier(f.check()) + " &f" + f.name() + " &7failed &c" + nice(f.check()) + " &8(vl " + (int) Math.floor(f.vl()) + ping + ")")
                .hoverEvent(HoverEvent.showText(c((PROOF.contains(f.check()) ? "&4PROOF: &7the game can never do this, so it's a cheat" : "&eCHECK: &7a pattern fair players can rarely show too; watch before acting") + "\n&7" + f.detail() + "\n&8" + LocalDateTime.now(ZONE).format(TIME) + " ET\n&7Click for this player's flags")))
                .clickEvent(ClickEvent.runCommand("/guard info " + f.name()));
        send(withButtons(line, f.name()), Sound.BLOCK_NOTE_BLOCK_BASS);
        discord(f);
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
        String text = (PROOF.contains(f.check()) ? ":red_circle: PROOF " : ":yellow_circle: CHECK ") + "**" + f.name() + "** failed **" + nice(f.check()) + "** (vl " + (int) f.vl() + "): " + f.detail();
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
    static final java.util.Set<String> PROOF = java.util.Set.of("killaura", "superkb", "misscooldown", "reach", "wallhit",
            "nuker", "noclose", "baitore", "placewhiledig");

    static String tier(String check) {
        return PROOF.contains(check) ? "&4[PROOF]" : "&e[CHECK]";
    }

    static String nice(String check) {
        return switch (check) {
            case "manual" -> "Staff freeze";
            case "triggerbot" -> "Trigger Bot";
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
            default -> check;
        };
    }

    /** Every minute: each check without a new flag that minute loses its decay. */
    void decay() {
        long now = System.currentTimeMillis();
        for (PData d : g.all()) {
            for (Iterator<Map.Entry<String, Double>> it = d.vl.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Double> e = it.next();
                if (now - d.lastFlag.getOrDefault(e.getKey(), 0L) < 60_000) continue;
                double nv = e.getValue() - g.getConfig().getDouble("checks." + e.getKey() + ".decay", 1);
                if (nv <= 0) it.remove();
                else e.setValue(nv);
            }
        }
    }

    private void writeLog() {
        if (toWrite.isEmpty()) return;
        File f = new File(logDir, LocalDate.now(ZONE) + ".log");
        try (FileWriter w = new FileWriter(f, true)) {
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
