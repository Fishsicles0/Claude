package com.evaderaid.guard;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.8.0 staff spectate (the idea of Grim's /grim spectate): staff switch to spectator next to a suspect and come
 * back to exactly where they were, in the game mode they had. Logging out while spectating puts them back first,
 * so nobody is ever left in spectator mode by it.
 */
final class Spectate implements Listener {
    private final EvadeGuard g;
    private final Map<UUID, Location> backAt = new ConcurrentHashMap<>();
    private final Map<UUID, GameMode> backMode = new ConcurrentHashMap<>();

    Spectate(EvadeGuard g) {
        this.g = g;
    }

    boolean watching(Player staff) {
        return backAt.containsKey(staff.getUniqueId());
    }

    String start(Player staff, Player target) {
        if (staff.equals(target)) return "You can't spectate yourself.";
        if (!watching(staff)) {
            backAt.put(staff.getUniqueId(), staff.getLocation().clone());
            backMode.put(staff.getUniqueId(), staff.getGameMode());
        }
        staff.setGameMode(GameMode.SPECTATOR);
        staff.teleport(target.getLocation().clone().add(0, 1.5, 0).add(target.getLocation().getDirection().multiply(-3)));
        g.getLogger().info(staff.getName() + " is spectating " + target.getName());
        // 1.8.1: spectator mode can see into chests and bases, so every use is on record in Staff HQ
        if (g.hq != null) g.hq.add(StaffHQ.Kind.NOTE, target.getUniqueId(), target.getName(), staff.getName() + " spectated them (/guard spectate)", staff.getName());
        return "Spectating &f" + target.getName() + "&7. &f/guard spectate &7again takes you back to where you were.";
    }

    String stop(Player staff) {
        Location l = backAt.remove(staff.getUniqueId());
        GameMode m = backMode.remove(staff.getUniqueId());
        if (l == null) return null;
        staff.teleport(l);
        staff.setGameMode(m == null ? GameMode.SURVIVAL : m);
        return "Back where you were, in " + staff.getGameMode().name().toLowerCase(java.util.Locale.ROOT) + ".";
    }

    void stopAll() {
        for (UUID id : backAt.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) stop(p);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        stop(e.getPlayer());
    }
}
