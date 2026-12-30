package net.evadeclient.cosmetics;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Other Capes: shows the capes players got elsewhere (OptiFine capes, and MinecraftCapes) on players who have no
 * Minecraft cape, so you see what they see in other clients. Opt-in (Cosmetics, Other Capes), because it asks those
 * public cape services about the players you meet: OptiFine by name, MinecraftCapes by UUID. Nothing about you is sent.
 *
 * <p>Images are only taken from the two fixed hosts, at most 64 KB and 512 px each, two look-ups at a time, kept while
 * you still see the player (a player without one is asked again after 30 minutes).
 */
public final class OtherCapes {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final int MAX_BYTES = 64 * 1024, MAX_PX = 512;
    private static final long RETRY_MS = 30 * 60_000L;

    /** Capes kept loaded; past this, those of players not seen for a minute go (and are asked for again if they return). */
    private static final int MAX_LOADED = 200;
    private static final long UNSEEN_MS = 60_000;

    private static final class Entry {
        final Identifier tex;
        final long at;
        volatile long seen;
        Entry(Identifier tex, long at) { this.tex = tex; this.at = this.seen = at; }
    }

    private static final Map<UUID, Entry> CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> LOOKING = new ConcurrentHashMap<>();
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();
    private static int seq;
    public static volatile boolean enabled;

    private OtherCapes() {}

    /** {@code original} with a cape from another service when the player has none (and one was found). */
    public static PlayerSkin apply(UUID id, String name, PlayerSkin original) {
        if (!enabled || original == null || id == null || original.cape() != null) return original;
        Entry e = CACHE.get(id);
        if (e == null || (e.tex == null && System.currentTimeMillis() - e.at > RETRY_MS)) {
            look(id, name);
            return original;
        }
        if (e.tex == null) return original;
        e.seen = System.currentTimeMillis();
        ClientAsset.Texture t = new ClientAsset.ResourceTexture(e.tex, e.tex);
        return new PlayerSkin(original.body(), t, original.elytra() != null ? original.elytra() : t, original.model(), original.secure());
    }

    private static void look(UUID id, String name) {
        if (LOOKING.putIfAbsent(id, true) != null) return;
        if (IN_FLIGHT.get() >= 2) { LOOKING.remove(id); return; }
        IN_FLIGHT.incrementAndGet();
        CACHE.put(id, new Entry(null, System.currentTimeMillis())); // no new look-up while this one runs
        Thread.startVirtualThread(() -> {
            try {
                byte[] png = null;
                if (name != null && name.matches("[A-Za-z0-9_]{1,16}")) png = get("http://s.optifine.net/capes/" + URLEncoder.encode(name, StandardCharsets.UTF_8) + ".png");
                if (png == null) {
                    byte[] json = get("https://api.minecraftcapes.net/profile/" + id.toString().replace("-", ""));
                    if (json != null) {
                        JsonObject o = JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();
                        boolean animated = o.has("animatedCape") && o.get("animatedCape").getAsBoolean();
                        if (!animated && o.has("cape_url") && !o.get("cape_url").isJsonNull()) {
                            String u = o.get("cape_url").getAsString();
                            if (URI.create(u).getHost() != null && URI.create(u).getHost().endsWith("minecraftcapes.net")) png = get(u);
                        }
                    }
                }
                if (png != null) upload(id, png);
            } catch (Exception ex) {
                EvadeClient.LOG.debug("Other Capes: look-up failed: {}", ex.toString());
            } finally {
                IN_FLIGHT.decrementAndGet();
                LOOKING.remove(id);
            }
        });
    }

    private static byte[] get(String url) throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                .header("user-agent", "EvadeClient/" + EvadeClient.VERSION).GET().build();
        HttpResponse<byte[]> res = HTTP.send(r, HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() != 200 || res.body().length == 0 || res.body().length > MAX_BYTES) return null;
        return res.body();
    }

    /** Puts the cape into the 64 x 32 layout the game expects (OptiFine's are 46 x 22, or a multiple) and uploads it. */
    static void upload(UUID id, byte[] png) throws Exception {
        if (png.length < 8 || png[1] != 'P') return; // not a PNG
        NativeImage src = NativeImage.read(png);
        int w = src.getWidth(), h = src.getHeight();
        if (w > MAX_PX || h > MAX_PX || w < 22 || h < 11) { src.close(); return; }
        int k = (w % 46 == 0 && h % 22 == 0) ? w / 46 : Math.max(1, w / 64);
        NativeImage out = new NativeImage(64 * k, 32 * k, true);
        out.fillRect(0, 0, 64 * k, 32 * k, 0);
        for (int y = 0; y < Math.min(h, 32 * k); y++) for (int x = 0; x < Math.min(w, 64 * k); x++) out.setPixel(x, y, src.getPixel(x, y));
        src.close();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            Identifier t = Identifier.fromNamespaceAndPath("evade", "other_capes/" + (++seq));
            mc.getTextureManager().register(t, new DynamicTexture(() -> "Evade other cape", out));
            CACHE.put(id, new Entry(t, System.currentTimeMillis()));
            trim(System.currentTimeMillis());
        });
    }

    /** Render thread, between frames. */
    private static void trim(long now) {
        if (CACHE.size() <= MAX_LOADED) return;
        CACHE.values().removeIf(e -> {
            if (now - e.seen <= (e.tex == null ? RETRY_MS : UNSEEN_MS)) return false;
            if (e.tex != null) Minecraft.getInstance().getTextureManager().release(e.tex);
            return true;
        });
    }

    /** Forgets every cape (when the setting is switched off), freeing the textures. */
    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        for (Entry e : CACHE.values()) if (e.tex != null) mc.execute(() -> mc.getTextureManager().release(e.tex));
        CACHE.clear();
    }

    /** Test hook: pretend a cape was found for {@code id}. */
    public static void putForTests(UUID id, byte[] png) throws Exception { upload(id, png); }
}
