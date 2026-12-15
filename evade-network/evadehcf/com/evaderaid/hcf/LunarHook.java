package com.evaderaid.hcf;

import com.lunarclient.apollo.Apollo;
import com.lunarclient.apollo.common.icon.ItemStackIcon;
import com.lunarclient.apollo.common.location.ApolloBlockLocation;
import com.lunarclient.apollo.common.location.ApolloLocation;
import com.lunarclient.apollo.module.cooldown.Cooldown;
import com.lunarclient.apollo.module.cooldown.CooldownModule;
import com.lunarclient.apollo.module.team.TeamMember;
import com.lunarclient.apollo.module.team.TeamModule;
import com.lunarclient.apollo.module.waypoint.Waypoint;
import com.lunarclient.apollo.module.waypoint.WaypointModule;
import com.lunarclient.apollo.player.ApolloPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.awt.Color;
import java.time.Duration;
import java.util.*;

/**
 * Lunar Client extras through Apollo (only loaded when the Apollo-Bukkit plugin is on the server):
 * waypoints to spawn, the events and your team home, teammates marked on screen, and pearl and class cooldowns on the HUD.
 * Players on other clients see nothing different.
 */
final class LunarHook {
    private final EvadeHCF hcf;
    private final Map<UUID, String> sent = new HashMap<>(); // last waypoint set sent to each player
    private final Set<UUID> teamShown = new HashSet<>();
    private int tick;

    LunarHook(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 4L);
    }

    /** True when Apollo is on the server and its API classes can be reached. */
    static boolean available() {
        if (Bukkit.getPluginManager().getPlugin("Apollo-Bukkit") == null) return false;
        try {
            Class.forName("com.lunarclient.apollo.Apollo");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Optional<ApolloPlayer> lunar(Player p) {
        try {
            return Apollo.getPlayerManager().getPlayer(p.getUniqueId());
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    int lunarPlayers() {
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (lunar(p).isPresent()) n++;
        return n;
    }

    private void tick() {
        tick++;
        try {
            for (Player p : Bukkit.getOnlinePlayers()) {
                Optional<ApolloPlayer> ap = lunar(p);
                if (ap.isEmpty()) {
                    sent.remove(p.getUniqueId());
                    teamShown.remove(p.getUniqueId());
                    continue;
                }
                if (tick % 10 == 0) waypoints(p, ap.get());
                teamView(p, ap.get());
            }
        } catch (Throwable t) {
            if (tick % 750 == 1) hcf.getLogger().warning("Lunar hook: " + t);
        }
    }

    // ---------------------------------------------------------------- waypoints

    private void waypoints(Player p, ApolloPlayer ap) {
        List<EvadeClientHook.Wp> l = EvadeClientHook.waypointsFor(hcf, p);
        StringBuilder sig = new StringBuilder();
        for (EvadeClientHook.Wp w : l) sig.append(w.name()).append(w.at().getBlockX()).append(',').append(w.at().getBlockY()).append(',').append(w.at().getBlockZ()).append(';');
        if (sig.toString().equals(sent.get(p.getUniqueId()))) return;
        sent.put(p.getUniqueId(), sig.toString());
        WaypointModule m = Apollo.getModuleManager().getModule(WaypointModule.class);
        m.resetWaypoints(ap);
        for (EvadeClientHook.Wp w : l)
            m.displayWaypoint(ap, Waypoint.builder()
                    .name(w.name())
                    .location(ApolloBlockLocation.builder().world(w.at().getWorld().getName())
                            .x(w.at().getBlockX()).y(w.at().getBlockY()).z(w.at().getBlockZ()).build())
                    .color(w.color())
                    .preventRemoval(false)
                    .hidden(false)
                    .build());
    }

    // ---------------------------------------------------------------- team view

    private void teamView(Player p, ApolloPlayer ap) {
        TeamModule m = Apollo.getModuleManager().getModule(TeamModule.class);
        Team t = hcf.team(p);
        if (t == null || !hcf.inMap(p.getLocation())) {
            if (teamShown.remove(p.getUniqueId())) m.resetTeamMembers(ap);
            return;
        }
        List<TeamMember> members = new ArrayList<>();
        for (UUID u : t.members.keySet()) {
            Player o = Bukkit.getPlayer(u);
            if (o == null || o == p || !o.getWorld().equals(p.getWorld())) continue;
            Location l = o.getLocation();
            members.add(TeamMember.builder()
                    .playerUuid(u)
                    .markerColor(new Color(0x55FF55))
                    .location(ApolloLocation.builder().world(l.getWorld().getName()).x(l.getX()).y(l.getY()).z(l.getZ()).build())
                    .build());
        }
        if (members.isEmpty()) {
            if (teamShown.remove(p.getUniqueId())) m.resetTeamMembers(ap);
            return;
        }
        teamShown.add(p.getUniqueId());
        m.updateTeamMembers(ap, members);
    }

    // ---------------------------------------------------------------- cooldowns

    /** Show a cooldown on a Lunar player's HUD. item is a Minecraft item id like ENDER_PEARL. */
    void cooldown(Player p, String name, long millis, String item) {
        try {
            Optional<ApolloPlayer> ap = lunar(p);
            if (ap.isEmpty() || millis <= 0) return;
            Apollo.getModuleManager().getModule(CooldownModule.class).displayCooldown(ap.get(), Cooldown.builder()
                    .name(name)
                    .duration(Duration.ofMillis(millis))
                    .icon(ItemStackIcon.builder().itemName(item).build())
                    .build());
        } catch (Throwable ignored) {
        }
    }
}
