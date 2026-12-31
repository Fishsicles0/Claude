package net.evadeclient.api;

import com.google.gson.JsonObject;
import net.evadeclient.module.visuals.Waypoints;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Waypoints a server adds ({@code waypoint.add / remove / clear}). They are drawn by the Waypoints mod next to the
 * player's own points (box, beam, label, off-screen arrow, Direction HUD and Minimap), but are kept here, apart from
 * the player's saved points: never written to disk, never touched by {@code .waypoint} commands, gone when the player
 * leaves the server. Servers that use Apollo instead are read by {@link ApolloWaypoints} and kept here too.
 */
public final class ApiWaypoints {
    /**
     * One server waypoint. {@code dim} is a dimension id, or null for "whatever dimension the player is in";
     * {@code color} is ARGB.
     */
    public record ServerWaypoint(String id, String name, int x, int y, int z, int color, String dim, boolean beam) {}

    static final int MAX = 256;

    private static final Map<String, ServerWaypoint> points = new LinkedHashMap<>();
    /** Waypoints read by {@link ApolloWaypoints}, by name. {@code world} is the server's own name for a world. */
    private record Apollo(ServerWaypoint point, String world, boolean hidden) {}

    private static final Map<String, Apollo> apollo = new LinkedHashMap<>();
    /** The world the server says the player is in, or null when it never said. */
    private static String apolloWorld;
    /** The server uses the Evade Server API for waypoints: then the Apollo ones (the same points again) aren't shown. */
    private static boolean evadeUsed;
    /** What {@link #all} returns: {@link #points}, then the Apollo ones of this world. */
    private static List<ServerWaypoint> shown = List.of();
    /** Bumped on every change, so the Waypoints mod knows to rebuild its list. */
    private static int version;

    private ApiWaypoints() {}

    /** The server's waypoints, in the order they were added. Render/client thread only. */
    public static Collection<ServerWaypoint> all() { return shown; }

    /** Changes on every add, remove or clear. */
    public static int version() { return version; }

    static boolean handle(String type, JsonObject o) {
        switch (type) {
            case "waypoint.add" -> {
                String id = ApiJson.id(o);
                if (id == null || !ApiJson.hasPos(o)) return false;
                if (!points.containsKey(id) && points.size() >= MAX) return false;
                String name = ApiJson.str(o, "name", id, ApiJson.MAX_NAME);
                if (name.isEmpty()) name = id;
                points.put(id, new ServerWaypoint(id, name,
                        (int) Math.floor(ApiJson.num(o, "x", 0)), (int) Math.floor(ApiJson.num(o, "y", 0)),
                        (int) Math.floor(ApiJson.num(o, "z", 0)),
                        ApiJson.color(o, "color", Waypoints.DEFAULT_COLOR) | 0xFF000000,
                        ApiJson.dimension(o, "dimension"), ApiJson.bool(o, "beam", true)));
            }
            case "waypoint.remove" -> {
                String id = ApiJson.id(o);
                if (id == null || points.remove(id) == null) return false;
            }
            case "waypoint.clear" -> points.clear();
            default -> { return false; }
        }
        evadeUsed = true;
        changed();
        return true;
    }

    static void clear() {
        points.clear();
        changed();
    }

    /** A new connection: nothing from Apollo is known, nor which of the two APIs this server uses. */
    public static void newConnection() {
        evadeUsed = false;
        apolloWorld = null;
        apollo.clear();
        changed();
    }

    private static void changed() {
        List<ServerWaypoint> l = new ArrayList<>(points.values());
        if (!evadeUsed)
            for (Apollo a : apollo.values())
                if (!a.hidden() && (apolloWorld == null || a.world().isEmpty() || a.world().equals(apolloWorld))) l.add(a.point());
        shown = Collections.unmodifiableList(l);
        version++;
    }

    // ------------------------------------------------------------------ Apollo

    /** Adds one, or replaces the one with the same name. */
    static boolean addApollo(String name, String world, int x, int y, int z, int color, boolean hidden, boolean beam) {
        if (!apollo.containsKey(name) && apollo.size() >= MAX) return false;
        apollo.put(name, new Apollo(new ServerWaypoint("apollo:" + name, ApiJson.clean(name, ApiJson.MAX_NAME), x, y, z, color, null, beam), world, hidden));
        changed();
        return true;
    }

    static void removeApollo(String name) {
        if (apollo.remove(name) != null) changed();
    }

    static void hideApollo(String name, boolean hide) {
        if (apollo.computeIfPresent(name, (k, a) -> new Apollo(a.point(), a.world(), hide)) != null) changed();
    }

    static void clearApollo() {
        if (apollo.isEmpty()) return;
        apollo.clear();
        changed();
    }

    static void apolloWorld(String world) {
        apolloWorld = world.isEmpty() ? null : world;
        if (!apollo.isEmpty()) changed();
    }
}
