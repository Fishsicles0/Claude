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
    private final Map<UUID, F> frozen = new HashMap<>();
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
            "omnisprint", "webspeed", "speed", "fly", "groundspoof", "timer", "noslow", "criticals");

    void onAlert(UUID id, String check, String detail) {
        if (!on() || !triggers(check)) return;
        PData pd = g.data(id);
        if (pd != null && !pd.nativeClient && PHYSICS.contains(check.toLowerCase(Locale.ROOT))
                && g.getConfig().getBoolean("freeze.native-only-physics", true)) return;
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(g, () -> onAlert(id, check, detail));
            return;
        }
        Player p = Bukkit.getPlayer(id);
        if (p == null || frozen.containsKey(id)) return;
        if (p.hasPermission("evadeguard.bypass") || p.hasPermission("evadeac.freeze.exempt")) return;
        long now = System.currentTimeMillis();
        if (now - cooldown.getOrDefault(id, 0L) < g.getConfig().getLong("freeze.cooldown-seconds", 60) * 1000L) return;
        freeze(p, check, detail, g.getConfig().getLong("freeze.seconds", 5) * 1000L, null);
    }

    /** "1 day", "3 days", "12 hours"... read from the logout command, or null when it doesn't ban. */
    private String banLength() {
        String cmd = g.getConfig().getString("freeze.logout.command", "");
        if (cmd == null || cmd.isBlank()) return null;
        var m = java.util.regex.Pattern.compile("\\b(\\d+)([smhdw])\\b").matcher(cmd);
        if (!m.find()) return "a ban";
        int n = Integer.parseInt(m.group(1));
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
        boolean kill = g.getConfig().getBoolean("freeze.logout.kill", true);
        String ban = banLength();
        if (kill && ban != null) return "kills you and bans you for " + ban;
        if (kill) return "kills you";
        if (ban != null) return "bans you for " + ban;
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
        if (c == PlayerTeleportEvent.TeleportCause.ENDER_PEARL || c == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) e.setCancelled(true);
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
        String m = e.getMessage().toLowerCase(Locale.ROOT);
        for (String ok : g.getConfig().getStringList("freeze.allowed-commands")) if (m.startsWith("/" + ok)) return;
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
        String how = e.getReason() == PlayerQuitEvent.QuitReason.DISCONNECTED ? "logged out" : "left (" + e.getReason().name().toLowerCase(Locale.ROOT) + ")";
        boolean kill = g.getConfig().getBoolean("freeze.logout.kill", true);
        if (kill && !p.isDead()) p.setHealth(0); // drops their items where they stood
        String cmd = g.getConfig().getString("freeze.logout.command", "ban {player} 1d EvadeAC: logged out while frozen ({check})");
        if (cmd != null && !cmd.isBlank()) {
            String run = cmd.replace("{player}", p.getName()).replace("{check}", f.check());
            Bukkit.getScheduler().runTaskLater(g, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), run), 2L);
        }
        staff(Alerts.c("&4&lFREEZE &8» &f" + p.getName() + " &c" + how + " while frozen &7(" + f.check() + ")"
                + (kill ? ": killed" : "") + (cmd != null && !cmd.isBlank() ? (kill ? " and" : ":") + " banned " + banLength() : "") + ". &8False alarm? &f/unban " + p.getName()));
        write(f.name(), f.check(), f.detail(), how + " while frozen -> " + (kill ? "killed + " : "") + "ran: " + cmd);
    }

    // ---------------------------------------------------------------- staff + log

    private void staff(Component line) {
        for (Player s : Bukkit.getOnlinePlayers()) {
            if (!EvadeGuard.staff(s)) continue;
            s.sendMessage(line);
            s.playSound(s.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 0.7f);
        }
        Bukkit.getConsoleSender().sendMessage(line);
    }

    private void write(String name, String check, String detail, String outcome) {
        recent.addLast(new Entry(System.currentTimeMillis(), name, check, detail, outcome));
        while (recent.size() > 200) recent.pollFirst();
        String line = LocalDateTime.now(Alerts.ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).substring(0, 19) + " ET " + name + " | " + check + " | " + outcome + " | " + detail + "\n";
        Bukkit.getScheduler().runTaskAsynchronously(g, () -> {
            synchronized (log) {
                try (FileWriter w = new FileWriter(log, true)) {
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
