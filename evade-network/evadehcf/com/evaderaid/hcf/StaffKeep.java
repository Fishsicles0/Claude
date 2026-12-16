package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 1.60.6 (John, Dec 16): "when I join worlds or other staff members and there in /fly or another game mode it takes us
 * out ... when we log on it takes us out so we die of fall damage".
 * Realm code (hub, KitPvP), Multiverse and others reset game mode and flight on world change and join. For staff
 * (evadehcf.admin) this remembers game mode + fly before a cross-world teleport and on quit, puts them back a moment
 * after the change/join (after everything else has run), and gives staff no fall damage for 15 s after either.
 * Skipped while the staff member is in a duel, party fight, LMS or spawn duel (those set survival on purpose).
 */
final class StaffKeep implements Listener {
    record State(GameMode mode, boolean allow, boolean flying) {
    }

    private final EvadeHCF hcf;
    private final File file;
    private final Map<UUID, State> saved = new HashMap<>();
    private final Map<UUID, Long> safeUntil = new HashMap<>();

    StaffKeep(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "staffkeep.yml");
    }

    private static State of(Player p) {
        return new State(p.getGameMode(), p.getAllowFlight(), p.isFlying());
    }

    private boolean busy(Player p) {
        return hcf.kitpvp != null && hcf.kitpvp.busy(p) || hcf.districts != null && hcf.districts.inFight(p);
    }

    private void restoreSoon(Player p, State s) {
        safeUntil.put(p.getUniqueId(), System.currentTimeMillis() + 15_000L);
        p.setFallDistance(0);
        if (s == null) return;
        for (long delay : new long[]{2L, 10L}) // twice: some resets (Multiverse, realm arrive) run a tick or more later
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (!p.isOnline() || !EvadeHCF.staff(p) || busy(p)) return;
                if (p.getGameMode() != s.mode()) p.setGameMode(s.mode());
                if (s.allow() && !p.getAllowFlight()) p.setAllowFlight(true);
                if (s.flying() && p.getAllowFlight() && !p.isFlying()) p.setFlying(true);
                p.setFallDistance(0);
            }, delay);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (e.getTo() == null || e.getFrom().getWorld() == e.getTo().getWorld() || !EvadeHCF.staff(p)) return;
        saved.put(p.getUniqueId(), of(p));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (!EvadeHCF.staff(p)) return;
        restoreSoon(p, saved.remove(p.getUniqueId()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!EvadeHCF.staff(p)) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        String k = p.getUniqueId().toString();
        y.set(k + ".mode", p.getGameMode().name());
        y.set(k + ".allow", p.getAllowFlight());
        y.set(k + ".flying", p.isFlying());
        try {
            y.save(file);
        } catch (Exception ignored) {
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!EvadeHCF.staff(p)) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        String k = p.getUniqueId().toString();
        State s = null;
        if (y.isConfigurationSection(k)) {
            try {
                s = new State(GameMode.valueOf(y.getString(k + ".mode", "SURVIVAL")), y.getBoolean(k + ".allow"), y.getBoolean(k + ".flying"));
            } catch (IllegalArgumentException ignored) {
            }
        }
        State fs = s;
        // after the hub / realm join handlers (they run a few ticks after join)
        Bukkit.getScheduler().runTaskLater(hcf, () -> restoreSoon(p, fs), 10L);
        safeUntil.put(p.getUniqueId(), System.currentTimeMillis() + 15_000L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.FALL || !(e.getEntity() instanceof Player p)) return;
        Long until = safeUntil.get(p.getUniqueId());
        if (until != null && until > System.currentTimeMillis() && EvadeHCF.staff(p)) e.setCancelled(true);
    }
}
