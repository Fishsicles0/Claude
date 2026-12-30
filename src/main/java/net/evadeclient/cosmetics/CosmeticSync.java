package net.evadeclient.cosmetics;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import net.evadeclient.social.SocialClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cosmetics in real time over the socket Friends already keeps open: tells evadeclient.com who is near you (only their
 * UUIDs, never where you are), and is told when one of them changes what they wear or plays an emote. Without the socket
 * nothing breaks: loadouts are still looked up every minute ({@link PlayerCosmetics}) and emotes stay on your own screen.
 *
 * <p>Everything received is checked again here: a player you aren't near, an item that isn't in the catalog, or one from
 * another slot is dropped.
 */
public final class CosmeticSync {
    private static final int MAX = 64;
    private static final long GAP_MS = 2_000;

    private static Set<UUID> watching = Set.of();
    private static long sentAt;
    private static boolean live;
    private static final Map<UUID, Remote> EMOTES = new ConcurrentHashMap<>();

    /** Another player's emote, and where they stood when it began (it ends here as soon as they move). */
    private static final class Remote {
        final CosmeticItem item;
        final Vec3 at;
        Emotes.Playing playing;      // from the first frame its animation is loaded
        Remote(CosmeticItem item, Vec3 at) { this.item = item; this.at = at; }
    }

    /** Why the last one ended (tests). */
    public static String lastEnd = "";

    private CosmeticSync() {}

    /** Whether changes are pushed to us (then a loadout's copy may be kept for longer). */
    static boolean live() { return live; }

    /** Every second while others' cosmetics are shown. */
    public static void tick(Minecraft mc, double range) {
        if (test) return;
        if (!SocialClient.connected()) { forget(); return; }
        if (mc.level == null || mc.player == null) return;
        Set<UUID> near = new HashSet<>();
        double r2 = range * range;
        for (Player p : mc.level.players()) {
            if (p != mc.player && near.size() < MAX && p.distanceToSqr(mc.player) <= r2) near.add(p.getUUID());
        }
        EMOTES.keySet().retainAll(near);
        long now = System.currentTimeMillis();
        if (near.equals(watching) || now - sentAt < GAP_MS) return;
        sentAt = now;
        watching = near;
        JsonObject m = new JsonObject();
        m.addProperty("ids", pack(near));
        SocialClient.call("cos.watch", m).whenComplete((r, err) -> mc.execute(() -> {
            live = err == null;                              // an older server answers "not found": lookups carry on alone
            if (err != null) { watching = Set.of(); sentAt = System.currentTimeMillis() + 60_000; }
        }));
    }

    /** 16 bytes per UUID, in base64: 64 players fit in 1,368 characters. */
    static String pack(Set<UUID> ids) {
        ByteBuffer b = ByteBuffer.allocate(ids.size() * 16);
        for (UUID u : ids) b.putLong(u.getMostSignificantBits()).putLong(u.getLeastSignificantBits());
        return Base64.getEncoder().encodeToString(b.array());
    }

    /** The socket closed, or you left the world. */
    public static void forget() {
        watching = Set.of();
        live = false;
        EMOTES.clear();
    }

    /** Your emote started ({@code item}) or ended (null). */
    static void sendEmote(CosmeticItem item) {
        if (!live || watching.isEmpty()) return;
        JsonObject m = new JsonObject();
        if (item == null) m.add("emote", JsonNull.INSTANCE); else m.addProperty("emote", item.id);
        SocialClient.call("cos.emote", m).exceptionally(e -> null);
    }

    /** "cos.worn" and "cos.emote" from the socket. Any thread. */
    public static void receive(String type, JsonObject o) {
        Minecraft.getInstance().execute(() -> apply(type, o));
    }

    static void apply(String type, JsonObject o) {
        UUID who = uuid(o);
        Minecraft mc = Minecraft.getInstance();
        if (who == null || !watching.contains(who) || mc.level == null) return;
        if (type.equals("cos.worn")) {
            PlayerCosmetics.pushed(who, Loadout.fromJson(o.get("equipped")));
            return;
        }
        Player p = mc.level.getPlayerByUUID(who);
        CosmeticItem item = o.has("id") && o.get("id").isJsonPrimitive() ? CosmeticsCatalog.get(o.get("id").getAsString()) : null;
        if (p == null || item == null || item.slot != Slot.EMOTE) { EMOTES.remove(who); return; }
        CosmeticAssets.request(item);
        EMOTES.put(who, new Remote(item, p.position()));
    }

    private static UUID uuid(JsonObject o) {
        String s = o.has("uuid") && o.get("uuid").isJsonPrimitive() ? o.get("uuid").getAsString() : "";
        if (!s.matches("[0-9a-f]{32}")) return null;
        return new UUID(Long.parseUnsignedLong(s.substring(0, 16), 16), Long.parseUnsignedLong(s.substring(16), 16));
    }

    /** The emote {@code p} is playing, or null. Render thread. */
    static Emotes.Playing emoteOf(Player p) {
        if (EMOTES.isEmpty()) return null;
        Remote r = EMOTES.get(p.getUUID());
        if (r == null) return null;
        if (p.position().distanceToSqr(r.at) > 0.15 * 0.15 || p.hurtTime > 0) {
            lastEnd = p.hurtTime > 0 ? "hurt" : "moved from " + r.at + " to " + p.position();
            EMOTES.remove(p.getUUID());
            return null;
        }
        if (r.playing == null) {
            if (r.item.emote() == null) { lastEnd = "still loading"; return null; }
            r.playing = new Emotes.Playing(r.item, r.item.emote(), Emotes.clock());
        }
        if (r.playing.time(Emotes.clock()) >= 0) return r.playing;
        lastEnd = "finished";
        EMOTES.remove(p.getUUID());
        return null;
    }

    /** Tests: as if the server had confirmed this watch list. */
    public static void watchForTest(Set<UUID> ids) { watching = ids; live = test = !ids.isEmpty(); }
    private static boolean test;

    /** Tests: one event, applied at once (client thread). */
    public static void receiveForTest(String type, JsonObject o) { apply(type, o); }
}
