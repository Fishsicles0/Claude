package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.awt.Color;
import java.lang.reflect.Method;
import java.util.*;

/**
 * C1: the same HUD extras Lunar players get through Apollo, for Evade Client players through the Evade Server API
 * (waypoints to spawn, the events and your team home, teammates marked on screen, pearl/gapple/class cooldowns).
 * Reached by reflection, so EvadeHCF still loads without EvadeServerAPI. Players on other clients see nothing different.
 */
final class EvadeClientHook {
    record Wp(String name, Location at, Color color) {
    }

    private final EvadeHCF hcf;
    private final Method isEvade, sendWaypoint, clearWaypoints, setCooldown, setTeamPlayers, clearTeam;
    private final Map<UUID, String> sent = new HashMap<>(), teamSig = new HashMap<>();
    private final Map<UUID, Boolean> isEvadeCache = new HashMap<>();
    private int tick, errors, logged;

    private EvadeClientHook(EvadeHCF hcf, Class<?> api) throws ReflectiveOperationException {
        this.hcf = hcf;
        isEvade = api.getMethod("isEvade", Player.class);
        sendWaypoint = api.getMethod("sendWaypoint", Player.class, String.class, String.class, Location.class, int.class);
        clearWaypoints = api.getMethod("clearWaypoints", Player.class);
        setCooldown = api.getMethod("setCooldown", Player.class, String.class, String.class, String.class, double.class);
        setTeamPlayers = api.getMethod("setTeamPlayers", Player.class, Collection.class, int.class);
        clearTeam = api.getMethod("clearTeam", Player.class);
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 4L);
    }

    /** Null when EvadeServerAPI isn't on the server or its API changed. */
    static EvadeClientHook load(EvadeHCF hcf) {
        // found by its name, or failing that by its main class, so a renamed jar still works
        org.bukkit.plugin.Plugin pl = Bukkit.getPluginManager().getPlugin("EvadeServerAPI");
        if (pl == null) for (org.bukkit.plugin.Plugin x : Bukkit.getPluginManager().getPlugins())
            if (x.getClass().getName().startsWith("net.evadeclient.server.")) pl = x;
        if (pl == null || !pl.isEnabled()) {
            hcf.getLogger().info("Evade Server API not found: Evade Client HUD extras are off.");
            return null;
        }
        try {
            Class<?> api = Class.forName("net.evadeclient.server.EvadeApi", true, pl.getClass().getClassLoader());
            return new EvadeClientHook(hcf, api);
        } catch (Throwable t) {
            hcf.getLogger().warning("EvadeServerAPI is installed but its API could not be reached: " + t);
            return null;
        }
    }

    private Object call(Method m, Object... args) {
        try {
            return m.invoke(null, args);
        } catch (Throwable t) {
            if (errors++ % 500 == 0) hcf.getLogger().warning("Evade Client hook: " + t);
            return null;
        }
    }

    /** Cached per player until they quit; a "no" is re-asked every 5 s for the first minute, since the client hello can arrive after join. */
    boolean evade(Player p) {
        Boolean b = isEvadeCache.get(p.getUniqueId());
        if (b != null && (b || p.getTicksLived() > 1200 || tick % 25 != 0)) return b;
        b = Boolean.TRUE.equals(call(isEvade, p));
        isEvadeCache.put(p.getUniqueId(), b);
        return b;
    }

    int evadePlayers() {
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (evade(p)) n++;
        return n;
    }

    private void tick() {
        tick++;
        if (tick % 150 == 0) isEvadeCache.keySet().removeIf(u -> Bukkit.getPlayer(u) == null); // quitters
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!evade(p)) {
                sent.remove(p.getUniqueId());
                teamSig.remove(p.getUniqueId());
                continue;
            }
            if (tick % 10 == 0) waypoints(p);
            teamView(p);
        }
    }

    /** The waypoints a player should see right now (shared with the Lunar hook). */
    static List<Wp> waypointsFor(EvadeHCF hcf, Player p) {
        List<Wp> l = new ArrayList<>();
        if (!hcf.inMap(p.getLocation())) return l;
        l.add(new Wp("Spawn", hcf.hcfSpawn(), new Color(0x55FF55)));
        org.bukkit.World w = hcf.world();
        org.bukkit.World pw = p.getWorld();
        for (Koth.Zone z : hcf.koth.zoneList()) // every KOTH in the player's own dimension, Nether and End ones included
            if (z.world().equals(pw.getName()))
                l.add(new Wp("KOTH " + z.name(), new Location(pw, (z.x1() + z.x2()) / 2.0, z.y1() + 1, (z.z1() + z.z2()) / 2.0), new Color(0x5555FF)));
        Koth.Zone c = hcf.community.citadel;
        if (c != null && w != null) l.add(new Wp("Citadel", new Location(w, (c.x1() + c.x2()) / 2.0, c.y1() + 1, (c.z1() + c.z2()) / 2.0), new Color(0xAA0000)));
        Koth.Zone s = hcf.eventsPlus.summit;
        if (s != null && w != null) l.add(new Wp("Stairway", new Location(w, (s.x1() + s.x2()) / 2.0, s.y1(), (s.z1() + s.z2()) / 2.0), new Color(0x55FFFF)));
        List<Integer> core = hcf.getConfig().getIntegerList("dtc.site");
        if (core.size() == 3 && w != null) l.add(new Wp("Core Sanctum", new Location(w, core.get(0) + 0.5, core.get(1), core.get(2) + 0.5), new Color(0xAA00AA)));
        if (!hcf.conquest.points().isEmpty() && w != null)
            l.add(new Wp("Conquest", new Location(w, hcf.getConfig().getInt("conquest.x", 0) + 0.5, hcf.shaper.floor() + 1, hcf.getConfig().getInt("conquest.z", 232) + 0.5), new Color(0xFFAA00)));
        if (hcf.plus != null && hcf.plus.meteorAt != null) l.add(new Wp("Meteor", hcf.plus.meteorAt, new Color(0xFF7700)));
        Team t = hcf.team(p);
        if (t != null && t.home != null) l.add(new Wp("Home", t.home, new Color(0xFFAA00)));
        Additions.Rally r = hcf.additions.rally(t);
        if (r != null) l.add(new Wp("Rally (" + r.by() + ")", r.at(), new Color(0xFFFF55)));
        l.removeIf(x -> x.at() == null || x.at().getWorld() == null || !x.at().getWorld().equals(pw)); // never overworld coordinates in the Nether or End
        return l;
    }

    private void waypoints(Player p) {
        List<Wp> l = waypointsFor(hcf, p);
        StringBuilder sig = new StringBuilder();
        for (Wp w : l) sig.append(w.name()).append(w.at().getBlockX()).append(',').append(w.at().getBlockY()).append(',').append(w.at().getBlockZ()).append(';');
        if (sig.toString().equals(sent.get(p.getUniqueId()))) return;
        sent.put(p.getUniqueId(), sig.toString());
        call(clearWaypoints, p);
        for (Wp w : l)
            call(sendWaypoint, p, "evade_" + w.name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_"), w.name(), w.at(), w.color().getRGB() & 0xFFFFFF);
    }

    private void teamView(Player p) {
        Team t = hcf.team(p);
        List<Player> mates = new ArrayList<>();
        if (t != null && hcf.inMap(p.getLocation()))
            for (UUID u : t.members.keySet()) {
                Player o = Bukkit.getPlayer(u);
                if (o != null && o != p && o.getWorld().equals(p.getWorld())) mates.add(o);
            }
        StringBuilder sig = new StringBuilder();
        for (Player o : mates) sig.append(o.getUniqueId()).append(';');
        String old = teamSig.get(p.getUniqueId());
        if (sig.toString().equals(old)) return;
        teamSig.put(p.getUniqueId(), sig.toString());
        if (mates.isEmpty()) call(clearTeam, p);
        else call(setTeamPlayers, p, mates, 0x55FF55);
    }

    /** A HUD cooldown; item is a Minecraft item id like ENDER_PEARL. */
    void cooldown(Player p, String name, long millis, String item) {
        if (millis <= 0 || !evade(p)) return;
        String icon = "minecraft:" + item.toLowerCase(Locale.ROOT);
        Object ok = call(setCooldown, p, "evade_" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_"), name, icon, millis / 1000.0);
        if (logged < 20) { // so the icon format can be checked against what the client shows
            logged++;
            hcf.getLogger().info("Evade HUD cooldown -> " + p.getName() + ": " + name + " icon=" + icon + " " + (millis / 1000.0) + "s sent=" + ok);
        }
    }
}
