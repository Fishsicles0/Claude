package com.evaderaid.guard;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginEnableEvent;

/**
 * 3.1.0: joins, quits and plugins that start later. In a class of its own that never mentions packetevents: Bukkit
 * could not register these on EvadeGuard itself when packetevents was missing, so no check ran at all there.
 */
final class Doors implements Listener {
    private final EvadeGuard g;

    Doors(EvadeGuard g) {
        this.g = g;
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent e) {
        g.onPluginEnable(e);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        g.onJoin(e);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        g.onQuit(e);
    }
}
