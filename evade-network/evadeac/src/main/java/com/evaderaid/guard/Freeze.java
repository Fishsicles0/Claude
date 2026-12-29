package com.evaderaid.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.*;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * John's rule (Dec 15): the anti-cheat never bans by itself. When a check alerts, the player is frozen for a few
 * seconds (can't move, can't take damage, can't hit back) and staff are told at once. Logging out while frozen
 * kills the player (items drop) and runs the logout command (a 1 day LibertyBans ban by default).
 * Every freeze is written to freezes.log so staff can see it and undo a ban that was a false alarm.
 */
final class Freeze implements Listener {
    record F(UUID id, String name, String check, String detail, long until, Location anchor) {}
    record Entry(long at, String name, String check, String detail, String outcome) {}

    private final EvadeGuard g;
    private final Map<UUID, F> frozen = new java.util.concurrent.ConcurrentHashMap<>(); // 1.6.0: read on the network thread
    private final Map<UUID, Long> cooldown = new HashMap<>();
    final ArrayDeque<Entry> recent = new ArrayDeque<>();
    private final File log;

    Freeze(EvadeGuard g) {
        this.g = g;
        log = new File(g.getDataFolder(), "freezes.log");
        Bukkit.getScheduler().runTaskTimer(g, this::tick, 1L, 1L);
    }

    boolean isFrozen(UUID id) {
        return frozen.containsKey(id);
    }

    private boolean on() {
        return g.getConfig().getBoolean("freeze.enabled", true);
    }

    /** Does an alert from this check freeze? "evadeac" = John's engine checks; Matrix only when listed. */
    private boolean triggers(String check) {
        List<String> list = g.getConfig().getStringList("freeze.checks");
        String c = check.toLowerCase(Locale.ROOT);
        if (g.getConfig().getStringList("freeze.except").contains(c)) return false;
        if (!g.getConfig().getBoolean("checks." + c + ".freeze", true)) return false; // 1.2.0: alert-only checks // switched off per check in the menu
        if (list.contains("all") && !c.startsWith("matrix")) return true;
        for (String s : list) {
            s = s.toLowerCase(Locale.ROOT);
            if (c.equals(s) || c.startsWith(s + " ")) return true;
        }
        return false;
    }

    /** Called for every staff alert. Safe from any thread. */
    /** Movement-physics checks are tuned on the server version; through ViaVersion they alert but never freeze. */
    private static final java.util.Set<String> PHYSICS = java.util.Set.of("velocity", "kbverify", "keepsprint", "jumpreset",
            "omnisprint", "webspeed", "speed", "fly", "groundspoof", "timer", "noslow", "criticals", "step", "jesus", "phase", "invalidsprint");

    void onAlert(UUID id, String check, String detail) {
        if (!Bukkit.isPrimaryThread()) { // 1.6.0: hop first, before touching the config
            Bukkit.getScheduler().runTask(g, () -> onAlert(id, check, detail));
            return;
        }
        if (!on()) return;
        String mode = g.getConfig().getString("freeze.mode", "smart").toLowerCase(Locale.ROOT);
        if (mode.equals("off")) return;
        PData pd = g.data(id);
        Player p = Bukkit.getPlayer(id);
        if (pd == null || p == null || frozen.containsKey(id)) return;
        long now = System.currentTimeMillis();
        String lc = check.toLowerCase(Locale.ROOT);
        boolean physics = PHYSICS.contains(lc) && !pd.nativeClient && g.getConfig().getBoolean("freeze.native-only-physics", true);
        // 1.6.1: freeze.seconds 0 or except "all" = never freeze (the live alert-only setup). "strong" (several checks
        // agreeing) used to freeze even checks in freeze.except, so alert-only checks could still freeze players.
        if (g.getConfig().getLong("freeze.seconds", 5) <= 0) return;
        java.util.List<String> except = g.getConfig().getStringList("freeze.except");
        if (except.contains("all") || except.contains(lc) || !g.getConfig().getBoolean("checks." + lc + ".freeze", true)) return;
        boolean direct = triggers(check) && !physics;
        boolean proof = g.alerts.isProof(pd, check, now);
        boolean go;
        String why = detail;
        switch (mode) {
            case "all" -> go = direct;
            case "proof" -> go = direct && proof;
            default -> { // smart: proof from the game itself, or several independent checks agreeing
                // 1.8.1: only checks that may freeze count here. Before, alert-only checks (the Combat AI, aim, the
                // packet rules...) still added to this score, so two of them plus one freezing check could freeze.
                java.util.function.Predicate<String> mayFreeze = k -> {
                    String x = k.toLowerCase(Locale.ROOT);
                    return !except.contains(x) && g.getConfig().getBoolean("checks." + x + ".freeze", true)
                            && !(PHYSICS.contains(x) && !pd.nativeClient && g.getConfig().getBoolean("freeze.native-only-physics", true))
                            && (!x.startsWith("matrix") && !x.startsWith("grim ") || triggers(k));
                };
                double conf = g.alerts.confidence(pd, now, mayFreeze);
                int n = g.alerts.evidenceCount(pd, now, mayFreeze);
                boolean strong = conf >= g.getConfig().getDouble("freeze.min-confidence", 0.8)
                        && n >= g.getConfig().getInt("freeze.min-checks", 2);
                go = (direct && proof) || (strong && !physics);
                if (go && !proof) why = Math.round(conf * 100) + "% sure from " + n + " different checks. " + detail;
            }
        }
        if (!go) return;
        // never freeze somebody whose connection is the likelier culprit
        if (g.lagging() || p.getPing() > g.getConfig().getInt("freeze.max-ping", 250) || pd.unstable(now, 3000)) return;
        if (p.hasPermission("evadeguard.bypass") || p.hasPermission("evadeac.freeze.exempt")) return;
        if (now - cooldown.getOrDefault(id, 0L) < g.getConfig().getLong("freeze.cooldown-seconds", 60) * 1000L) return;
        freeze(p, check, why, g.getConfig().getLong("freeze.seconds", 5) * 1000L, null);
    }

    /** "1 day", "3 days", "12 hours"... read from the logout command, or null when it doesn't ban. */
    private String banLength() {
        String cmd = g.getConfig().getString("freeze.logout.command", "");
        if (cmd == null || cmd.isBlank() || !cmd.toLowerCase(Locale.ROOT).contains("ban")) return null; // 1.8.1: a jail/kick command isn't "a ban"
        var m = java.util.regex.Pattern.compile("\\b(\\d+)([smhdw])\\b").matcher(cmd);
        if (!m.find()) return "a ban";
        long n;
        try {
            n = Long.parseLong(m.group(1));
        } catch (NumberFormatException ex) {
            return "a ban";
        }
        String u = switch (m.group(2)) {
            case "s" -> "second";
            case "m" -> "minute";
            case "h" -> "hour";
            case "w" -> "week";
            default -> "day";
        };
        return n + " " + u + (n == 1 ? "" : "s");
    }

    void freeze(Player p, String check, String detail, long millis, String by) {
        millis = Math.max(1000L, Math.min(600_000L, millis)); // 1.6.0: 1 s .. 10 min
        detail = Alerts.clean(detail);
        long now = System.currentTimeMillis();
        String nice = Alerts.nice(check);
        frozen.put(p.getUniqueId(), new F(p.getUniqueId(), p.getName(), nice, detail, now + millis, p.getLocation().clone()));
        cooldown.put(p.getUniqueId(), now);
        p.setVelocity(new Vector());
        long secs = Math.round(millis / 1000.0);
        p.showTitle(Title.title(Alerts.c("&c&lFROZEN"), Alerts.c("&7The anti-cheat is checking you (" + secs + " s). &cDon't log out."),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(millis), Duration.ofMillis(300))));
        p.sendMessage(Alerts.c("&c&lEvadeAC &8» &7You're frozen for &f" + secs + " s &7while staff take a look (&f" + nice + "&7). "
                + "You can't be hurt meanwhile. &cLogging out now " + logoutText() + "."));
        p.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.6f, 0.6f);
        Component line = Alerts.c("&4&lFREEZE &8» &f" + p.getName() + " &7frozen " + secs + " s for &c" + nice
                        + (by != null ? " &8(by " + by + ")" : "") + " &8| " + p.getPing() + " ms")
                .hoverEvent(HoverEvent.showText(Alerts.c("&7" + detail + "\n&7Click to watch them")))
                .clickEvent(ClickEvent.runCommand("/tp " + p.getName()))
                .append(Alerts.c(" &8[&aUnfreeze&8]").clickEvent(ClickEvent.runCommand("/guard unfreeze " + p.getName()))
                        .hoverEvent(HoverEvent.showText(Alerts.c("&7Let them go now"))));
        staff(line);
        write(p.getName(), nice, detail, "frozen " + secs + " s" + (by != null ? " by " + by : ""));
    }

    private String logoutText() {
        boolean kill = g.getConfig().getBoolean("freeze.logout.kill", false); // 1.8.1: same default as onQuit
        String ban = banLength();
        if (kill && ban != null) return "kills you and bans you for " + ban;
        if (kill) return "kills you";
        if (ban != null) return "bans you for " + ban;
        String cmd = g.getConfig().getString("freeze.logout.command", "");
        if (cmd != null && !cmd.isBlank()) return "is punished by staff rules";
        return "is logged for staff";
    }

    /** Lets a frozen player go early (staff button). */
    boolean release(Player p, String by) {
        F f = frozen.remove(p.getUniqueId());
        if (f == null) return false;
        p.clearTitle();
        p.sendMessage(Alerts.c("&a&lEvadeAC &8» &7You're free to go."));
        write(f.name(), f.check(), f.detail(), "released early by " + by);
        return true;
    }

    private void tick() {
        if (frozen.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Iterator<F> it = frozen.values().iterator(); it.hasNext(); ) {
            F f = it.next();
            Player p = Bukkit.getPlayer(f.id());
            if (p == null) {
                it.remove();
                continue;
            }
            if (now >= f.until()) {
                it.remove();
                p.sendActionBar(Alerts.c("&aUnfrozen. Staff were told."));
                write(f.name(), f.check(), f.detail(), "released after the freeze");
                continue;
            }
            p.setVelocity(new Vector());
            p.setFallDistance(0);
            long left = (f.until() - now + 999) / 1000;
            p.sendActionBar(Alerts.c("&cFrozen by the anti-cheat: &f" + left + " s"));
        }
    }

    // ---------------------------------------------------------------- what a frozen player can't do

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        F f = frozen.get(e.getPlayer().getUniqueId());
        if (f == null) return;
        Location to = e.getTo(), a = f.anchor();
        if (!to.getWorld().equals(a.getWorld()) || to.distanceSquared(a) > 1e-4) {
            Location back = a.clone();
            back.setYaw(to.getYaw()); // looking around is fine
            back.setPitch(to.getPitch());
            e.setTo(back);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!frozen.containsKey(e.getPlayer().getUniqueId())) return;
        var c = e.getCause();
        // 1.6.0: portals and gateways too (they moved the freeze anchor to another world)
        if (c == PlayerTeleportEvent.TeleportCause.ENDER_PEARL || c == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT
                || c == PlayerTeleportEvent.TeleportCause.NETHER_PORTAL || c == PlayerTeleportEvent.TeleportCause.END_PORTAL
                || c == PlayerTeleportEvent.TeleportCause.END_GATEWAY) e.setCancelled(true);
    }

    // 1.6.0: a frozen player can't stash or hand off items, use buckets, open containers or ride away
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(org.bukkit.event.player.PlayerDropItemEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInvOpen(org.bukkit.event.inventory.InventoryOpenEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInvClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (frozen.containsKey(e.getWhoClicked().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwap(org.bukkit.event.player.PlayerSwapHandItemsEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(org.bukkit.event.player.PlayerInteractEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractEntity(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(org.bukkit.event.player.PlayerBucketEmptyEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketFill(org.bukkit.event.player.PlayerBucketFillEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMount(org.bukkit.event.vehicle.VehicleEnterEvent e) {
        if (e.getEntered() instanceof Player p && frozen.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    /** Staff (or a plugin) moved them on purpose: the freeze stays, at the new spot. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleported(PlayerTeleportEvent e) {
        F f = frozen.get(e.getPlayer().getUniqueId());
        if (f != null) frozen.put(f.id(), new F(f.id(), f.name(), f.check(), f.detail(), f.until(), e.getTo().clone()));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && frozen.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHit(EntityDamageByEntityEvent e) {
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
        if (d instanceof Player p && frozen.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Player p && frozen.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!frozen.containsKey(e.getPlayer().getUniqueId())) return;
        // 1.6.0: match the whole command label. "r" used to allow /rtp, /repair, /region... (startsWith)
        String first = e.getMessage().trim().toLowerCase(Locale.ROOT).split("\\s+", 2)[0];
        if (first.startsWith("/")) first = first.substring(1);
        int colon = first.indexOf(':');
        if (colon >= 0) first = first.substring(colon + 1); // minecraft:msg -> msg
        for (String ok : g.getConfig().getStringList("freeze.allowed-commands"))
            if (first.equals(ok.trim().toLowerCase(Locale.ROOT).replaceFirst("^/", ""))) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(Alerts.c("&cYou can't use commands while frozen."));
    }

    // ---------------------------------------------------------------- logging out while frozen

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        cooldown.remove(p.getUniqueId());
        F f = frozen.remove(p.getUniqueId());
        if (f == null || Bukkit.isStopping()) return;
        boolean chose = e.getReason() == PlayerQuitEvent.QuitReason.DISCONNECTED;
        String how = chose ? "logged out" : "left (" + e.getReason().name().toLowerCase(Locale.ROOT) + ")";
        // 1.6.0: off by default (EvadeAC never punishes by itself), and when turned on only a normal disconnect counts.
        // Kicks, time-outs and protocol errors (ViaVersion) are logged for staff, never punished.
        boolean kill = chose && g.getConfig().getBoolean("freeze.logout.kill", false);
        if (kill && !p.isDead()) p.setHealth(0); // drops their items where they stood
        String cmd = chose ? g.getConfig().getString("freeze.logout.command", "") : "";
        if (cmd != null && !cmd.isBlank() && EvadeGuard.VALID_NAME.matcher(p.getName()).matches()) {
            String run = cmd.replace("{player}", p.getName()).replace("{check}", f.check());
            Bukkit.getScheduler().runTaskLater(g, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), run), 2L);
        }
        // 1.6.0: a frozen player leaving is ALWAYS logged and shown to staff with the quit reason, even with
        // kill and command off (and even to staff who muted alerts), so they can decide what to do themselves.
        String reason = e.getReason().name();
        boolean ran = cmd != null && !cmd.isBlank();
        String ban = ran ? banLength() : null;
        boolean banned = ban != null;
        String outcome = kill || ran ? (kill ? "killed" : "") + (kill && ran ? " and " : "") + (banned ? "banned " + ban : ran ? "logout command run" : "")
                : "no punishment (freeze.logout is off)";
        staff(Alerts.c("&4&lFREEZE &8» &f" + p.getName() + " &c" + how + " while frozen &7(" + Alerts.clean(f.check())
                + ", quit reason: " + reason + ")&8: &f" + outcome
                + (banned ? ". &8False alarm? &f/unban " + p.getName() : ".")), true);
        write(f.name(), f.check(), f.detail(), how + " while frozen [quit reason " + reason + "] -> " + outcome + (ran ? " (ran: " + cmd + ")" : ""));
    }

    // ---------------------------------------------------------------- staff + log

    private void staff(Component line) { staff(line, false); }

    /** @param always true = also staff who muted alerts (a frozen player logging out must always be seen) */
    private void staff(Component line, boolean always) {
        for (Player s : Bukkit.getOnlinePlayers()) {
            if (!EvadeGuard.staff(s) || (!always && g.alerts.muted.contains(s.getUniqueId()))) continue; // 1.6.0: respect /guard alerts
            s.sendMessage(line);
            s.playSound(s.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 0.7f);
        }
        Bukkit.getConsoleSender().sendMessage(line);
    }

    private void write(String name, String check, String detail, String outcome) {
        recent.addLast(new Entry(System.currentTimeMillis(), name, check, detail, outcome));
        while (recent.size() > 200) recent.pollFirst();
        String line = LocalDateTime.now(Alerts.ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 19) + Alerts.tz() + " " + name + " | " + Alerts.clean(check) + " | " + Alerts.clean(outcome) + " | " + Alerts.clean(detail) + "\n";
        Bukkit.getScheduler().runTaskAsynchronously(g, () -> {
            synchronized (log) {
                try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(log, true), java.nio.charset.StandardCharsets.UTF_8)) {
                    w.write(line);
                } catch (IOException ignored) {
                }
            }
        });
    }

    void clear() {
        frozen.clear();
    }
}


