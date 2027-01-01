package com.evaderaid.guard;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 3.5.0: what Staff HQ shows from EvadeHCF when that plugin is there: the /goto places, which events are live or next,
 * and the open reports. Read only, by name, so EvadeAC has no link to EvadeHCF at build time: without it (or with a
 * version that looks different) every list is empty and the buttons aren't shown. Main thread only.
 */
final class HcfLink {
    /** dim: o = overworld, n = Nether, e = End. */
    record Place(String id, String name, Material icon, char dim, int x, int z, String line) {}

    /** secs: until the next start, -1 = no set time. at: null when the spot isn't known or is secret. */
    record Ev(String id, String name, Material icon, long secs, boolean live, Location at) {}

    record Report(String id, String who, String by, String why, long at, String claimed) {}

    private final EvadeGuard g;
    private final Set<String> warned = new HashSet<>();
    private List<Place> places;
    private Plugin placesOf;
    private List<Ev> events = List.of();
    private long eventsAt;

    HcfLink(EvadeGuard g) {
        this.g = g;
    }

    private static Plugin hcf() {
        Plugin p = Bukkit.getPluginManager().getPlugin("EvadeHCF");
        return p != null && p.isEnabled() ? p : null;
    }

    /** Is this a command of EvadeHCF right now? */
    static boolean has(String command) {
        Plugin p = hcf();
        PluginCommand c = p == null ? null : Bukkit.getPluginCommand(command);
        return c != null && c.getPlugin() == p;
    }

    /** /goto and everything like it is for EvadeHCF's own staff permission, not for everyone who may look at Staff HQ. */
    static boolean mayGo(Player p) {
        return p.hasPermission("evadehcf.admin") && has("goto");
    }

    private void warn(String what, Throwable t) {
        if (warned.add(what)) g.getLogger().info("Staff HQ can't read " + what + " from this EvadeHCF version (" + t + "). That part stays hidden.");
    }

    private static Object field(Object o, String name) throws ReflectiveOperationException {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static Object call(Object o, String name) throws ReflectiveOperationException {
        Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(o);
    }

    /** Every /goto place, in its own order. */
    List<Place> places() {
        Plugin p = hcf();
        if (p == null || !has("goto")) return List.of();
        if (places != null && placesOf == p) return places;
        List<Place> out = new ArrayList<>();
        try {
            Field f = p.getClass().getClassLoader().loadClass("com.evaderaid.hcf.StaffGoto").getDeclaredField("PLACES");
            f.setAccessible(true);
            for (Object o : (List<?>) f.get(null))
                out.add(new Place((String) call(o, "id"), (String) call(o, "name"), (Material) call(o, "icon"), (char) call(o, "dim"), (int) call(o, "x"), (int) call(o, "z"), (String) call(o, "line")));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
            warn("the /goto places", t);
            out.clear();
        }
        places = List.copyOf(out);
        placesOf = p;
        return places;
    }

    /** EvadeHCF's own /events list (live first, then by time), asked at most once a second. */
    List<Ev> events() {
        Plugin p = hcf();
        if (p == null) return List.of();
        long now = System.currentTimeMillis();
        if (now - eventsAt < 1000) return events;
        eventsAt = now;
        List<Ev> out = new ArrayList<>();
        try {
            Object board = field(p, "eventBoard");
            if (board != null) for (Object o : (List<?>) call(board, "list")) {
                Location at = (Location) call(o, "at");
                out.add(new Ev((String) call(o, "id"), (String) call(o, "name"), (Material) call(o, "icon"), (long) call(o, "secs"), (boolean) call(o, "live"), at == null || at.getWorld() == null ? null : at.clone()));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
            warn("the events", t);
            out.clear();
        }
        events = List.copyOf(out);
        return events;
    }

    List<Ev> live() {
        return events().stream().filter(Ev::live).toList();
    }

    /** Open player reports, oldest first. Null when EvadeHCF doesn't keep them. */
    List<Report> reports() {
        Plugin p = hcf();
        if (p == null) return null;
        try {
            Object sp = field(p, "staffPlus");
            if (sp == null) return null;
            ConfigurationSection open = ((ConfigurationSection) field(sp, "reports")).getConfigurationSection("open");
            List<Report> out = new ArrayList<>();
            if (open != null) for (String id : open.getKeys(false)) {
                ConfigurationSection r = open.getConfigurationSection(id);
                if (r != null) out.add(new Report(id, r.getString("who", "?"), r.getString("by", "?"), r.getString("why", ""), r.getLong("at"), r.getString("claimed")));
            }
            out.sort(java.util.Comparator.comparingLong(Report::at));
            return out;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
            warn("the open reports", t);
            return null;
        }
    }

    /** Is there a Hub to go to? */
    boolean hub() {
        Plugin p = hcf();
        if (p == null) return false;
        try {
            Object hub = field(p, "hub");
            return hub != null && (boolean) call(hub, "ready");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
            warn("the Hub", t);
            return false;
        }
    }

    /** Standing in the Hub? Nothing to watch there. */
    boolean inHub(Player t) {
        Plugin p = hcf();
        if (p == null) return false;
        try {
            Object hub = field(p, "hub");
            if (hub == null) return false;
            Method m = hub.getClass().getDeclaredMethod("in", Player.class);
            m.setAccessible(true);
            return (boolean) m.invoke(hub, t);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            warn("who is in the Hub", e);
            return false;
        }
    }

    // ================================================================ getting there

    private static char dim(World w) {
        return switch (w.getEnvironment()) { case NETHER -> 'n'; case THE_END -> 'e'; default -> 'o'; };
    }

    /** The /goto place that belongs to this spot (within 48 blocks), or null. Only in the worlds /goto goes to. */
    Place near(Location at) {
        if (at == null) return null;
        Place best = null;
        double d = 48 * 48;
        for (Place p : places()) {
            if (p.dim() != dim(at.getWorld())) continue;
            double dx = p.x() - at.getX(), dz = p.z() - at.getZ(), dd = dx * dx + dz * dz;
            if (dd <= d) {
                d = dd;
                best = p;
            }
        }
        return best;
    }

    /** A spot with floor and two free blocks at or round this one, never in lava, fire or a portal. Null if there is none. */
    static Location stand(Location at) {
        World w = at.getWorld();
        int ax = at.getBlockX(), ay = at.getBlockY(), az = at.getBlockZ();
        for (int r = 0; r <= 12; r += 2)
            for (int dx = -r; dx <= r; dx += Math.max(1, r))
                for (int dz = -r; dz <= r; dz += Math.max(1, r)) {
                    if (!w.isChunkLoaded((ax + dx) >> 4, (az + dz) >> 4)) continue;
                    for (int i = 0; i <= 48; i++) {
                        int y = ay + (i % 2 == 0 ? i / 2 : -(i + 1) / 2);
                        if (ok(w, ax + dx, y, az + dz)) return new Location(w, ax + dx + 0.5, y, az + dz + 0.5, at.getYaw(), 0);
                    }
                }
        return null;
    }

    private static boolean ok(World w, int x, int y, int z) {
        if (y <= w.getMinHeight() || y + 1 >= w.getMaxHeight()) return false;
        if (w.getEnvironment() == World.Environment.NETHER && y > 120) return false;
        Material under = w.getBlockAt(x, y - 1, z).getType();
        if (!under.isSolid() || under == Material.MAGMA_BLOCK || under == Material.CAMPFIRE || under == Material.SOUL_CAMPFIRE || under == Material.CACTUS) return false;
        return free(w.getBlockAt(x, y, z)) && free(w.getBlockAt(x, y + 1, z));
    }

    private static boolean free(Block b) {
        Material m = b.getType();
        return !m.isSolid() && !b.isLiquid() && m != Material.FIRE && m != Material.SOUL_FIRE && m != Material.END_PORTAL && m != Material.NETHER_PORTAL
                && m != Material.END_GATEWAY && m != Material.POWDER_SNOW && m != Material.COBWEB && m != Material.SWEET_BERRY_BUSH;
    }
}
