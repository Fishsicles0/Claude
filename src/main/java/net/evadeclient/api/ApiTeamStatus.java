package net.evadeclient.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * How your own team mates are doing ({@code team.status}), for the Team HUD, the Minimap and the World Map: health,
 * ping, a word the server picks ("Bard", "Dead") and, when it wants to share them, where they are.
 *
 * <p>All of it comes from the server, which knows who your team is and decides what you may see; Evade never measures
 * another player's health and never passes anything between players itself. It arrives on the game's own connection,
 * which an online-mode server encrypts. The server repeats the message (about once a second); a list it stops
 * repeating goes away after {@link #KEEP_MS}, so nothing old stays on screen.
 */
public final class ApiTeamStatus {
    /** One team mate. {@code health} is -1 and {@code ping} -1 when the server left them out, {@code at} null likewise. */
    public record Mate(UUID id, String name, float health, float max, float absorption, int ping, String note, Vec3 at, String dimension) {
        /** Their share of full health, 0 to 1. */
        public float part() { return max <= 0 ? 0 : Mth.clamp(health / max, 0f, 1f); }
    }

    static final int MAX = 16;
    /** A list the server stopped repeating is dropped after this long. */
    public static final long KEEP_MS = 10_000;

    private static List<Mate> mates = List.of();
    private static long at;
    private static int color = 0xFF3BE37A;
    private static double range;

    private ApiTeamStatus() {}

    static boolean handle(JsonObject o) {
        JsonElement list = o.get("members");
        if (list == null || !list.isJsonArray()) return false;
        List<Mate> out = new ArrayList<>();
        for (JsonElement e : (JsonArray) list) {
            if (out.size() >= MAX) break;
            if (!e.isJsonObject()) continue;
            JsonObject m = e.getAsJsonObject();
            UUID id;
            try {
                id = UUID.fromString(ApiJson.str(m, "id", "", 36));
            } catch (IllegalArgumentException ex) {
                continue; // not a player
            }
            String name = ApiJson.str(m, "name", "", 16);
            if (name.isEmpty()) continue;
            float max = (float) Mth.clamp(ApiJson.num(m, "max", 20), 1, 1024);
            float health = m.has("health") ? (float) Mth.clamp(ApiJson.num(m, "health", 0), 0, max) : -1;
            out.add(new Mate(id, name, health, max, (float) Mth.clamp(ApiJson.num(m, "absorption", 0), 0, 1024),
                    (int) Mth.clamp(ApiJson.num(m, "ping", -1), -1, 9999), ApiJson.str(m, "note", "", 16),
                    ApiJson.hasPos(m) ? new Vec3(ApiJson.num(m, "x", 0), ApiJson.num(m, "y", 0), ApiJson.num(m, "z", 0)) : null,
                    ApiJson.dimension(m, "dimension")));
        }
        mates = List.copyOf(out);
        color = ApiJson.color(o, "color", 0xFF3BE37A) | 0xFF000000;
        range = Mth.clamp(ApiJson.num(o, "range", 0), 0, 1000);
        at = System.currentTimeMillis();
        if (!mates.isEmpty()) ServerLook.offer();
        return true;
    }

    /** The team as last sent, in the server's order; empty when there is none or the server went quiet. */
    public static List<Mate> mates() {
        if (!mates.isEmpty() && System.currentTimeMillis() - at > KEEP_MS) mates = List.of();
        return mates;
    }

    public static int color() { return color; }

    /** How far your own class's effects reach team mates, in blocks; 0 when the server says nothing about it. */
    public static double range() { return range; }

    /**
     * Where {@code m} is now: the player themselves when they are loaded near you (smooth), else where the server last
     * said. Null when the server shares no place, or it's in another dimension.
     */
    public static Vec3 position(Mate m, float td) {
        Minecraft mc = Minecraft.getInstance();
        if (m.at == null || mc.level == null) return null;
        if (m.dimension != null && !m.dimension.equals(mc.level.dimension().identifier().toString())) return null;
        Player p = mc.level.getPlayerByUUID(m.id);
        return p != null && !p.isRemoved() ? p.getPosition(td) : m.at;
    }

    static void clear() {
        mates = List.of();
        range = 0;
    }
}
