package net.evadeclient.cosmetics;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Item files: the bundled starter set is read from the jar, anything else downloads from the item's assets base on
 * evadeclient.com into config/evade/cosmetics-cache/. Every file must match the sha256 the catalog lists before it is
 * used (bundled ones too), so a broken download or a tampered cache never reaches the renderer. Textures are
 * registered with the game's texture manager on the render thread.
 */
public final class CosmeticAssets {
    public enum State { LOADING, READY, FAILED }

    /** Files an item can have; nothing else is ever requested or written. */
    public static final Set<String> FILES = Set.of("item.json", "model.json", "texture.png", "emissive.png", "thumb.png",
            "thumb-hd.png", "thumb-anim.png");
    /** Sharper card pictures some items list (512 px a frame): the Wardrobe draws them instead of the 128-256 px thumb.png. */
    private static final List<String> THUMBS = List.of("thumb-anim.png", "thumb-hd.png", "thumb.png");
    private static final long MAX_FILE = 2 * 1024 * 1024;
    private static final String HOST = "https://evadeclient.com/";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    private static final class Loaded {
        final State state;
        final CosmeticModel model;
        final Identifier thumb;
        final String error;
        final int thumbFrames;
        /** Memory its pictures take, main and graphics memory together. */
        final long bytes;
        /** When something last asked for it (Util.getMillis). */
        long used = Util.getMillis();
        final long since = used;

        Loaded(State state, CosmeticModel model, Identifier thumb, String error, int thumbFrames, long bytes) {
            this.state = state; this.model = model; this.thumb = thumb; this.error = error; this.thumbFrames = thumbFrames; this.bytes = bytes;
        }

        Loaded(State state, CosmeticModel model, Identifier thumb, String error) { this(state, model, thumb, error, 1, 0); }
    }

    /**
     * What items may keep in memory. The whole catalogue unpacks to several gigabytes, so items nobody has
     * looked at for a moment are let go past this (they come back from the jar or the cache folder when needed again).
     */
    static final long BUDGET = 384L << 20;
    /** How long unused before it may go: briefly kept for scrolling back, much less once well past the budget. */
    private static final long UNUSED_MS = 3_000, UNUSED_PRESSED_MS = 150;
    /** Items loading at once for things being drawn: cards scrolled past quickly are then never loaded at all. */
    private static final int MAX_LOADING = 4;
    /** Render thread. Counted apart, so slow downloads never hold up the items inside the jar. */
    private static int loading, loadingBundled;
    /** Unpacks the jar's items (its own quiet thread: downloads can keep the shared ones waiting for seconds). */
    private static final java.util.concurrent.Executor BUNDLED = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Evade cosmetics");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static long budget = BUDGET;
    private static final long RETRY_MS = 2 * 60_000;
    private static long retryMs = RETRY_MS;

    private static final Map<String, Loaded> LOADED = new ConcurrentHashMap<>();
    /** The item instance whose item.json data each loaded id was read into (the catalog can replace instances). */
    private static final Map<String, CosmeticItem> SOURCE = new ConcurrentHashMap<>();

    private CosmeticAssets() {}

    public static Path cacheDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("cosmetics-cache");
    }

    /** The item's model when it is ready to draw, else null (and its files start loading). Render thread. */
    public static CosmeticModel model(CosmeticItem item) {
        Loaded l = drawn(item);
        return l != null && l.state == State.READY ? l.model : null;
    }

    /** The thumbnail texture when loaded, else null (and loading starts). Render thread. */
    public static Identifier thumb(CosmeticItem item) {
        Loaded l = drawn(item);
        return l != null && l.state == State.READY ? l.thumb : null;
    }

    /**
     * Where to draw the thumbnail now: {frame a, frame b, blend, frames} for an animated strip (frames > 1), so the
     * Wardrobe grid can show frame a and fade frame b over it. Null when not loaded.
     */
    public static float[] thumbFrame(CosmeticItem item) {
        Loaded l = LOADED.get(item.id);
        if (l == null || l.state != State.READY || l.thumb == null) return null;
        if (l.thumbFrames <= 1) return new float[]{0, 0, 0, 1};
        float[] f = AnimatedTexture.frameAt(item.animation, AnimatedTexture.clockTicks());
        return new float[]{f[0], f[1], f[2], l.thumbFrames};
    }

    public static State state(CosmeticItem item) {
        Loaded l = LOADED.get(item.id);
        return l == null ? null : l.state;
    }

    /** Why an item failed to load (for the Wardrobe and tests), or null. */
    public static String error(CosmeticItem item) {
        Loaded l = LOADED.get(item.id);
        return l == null ? null : l.error;
    }

    /** Starts loading an item's files if that hasn't happened yet. Render thread. */
    public static void request(CosmeticItem item) { load(item); }

    /** For drawing, asked again every frame: waits its turn while many others are loading. */
    private static Loaded drawn(CosmeticItem item) {
        return (item.bundled ? loadingBundled : loading) >= MAX_LOADING && !LOADED.containsKey(item.id) ? null : load(item);
    }

    private static Loaded load(CosmeticItem item) {
        Loaded l = LOADED.get(item.id);
        // A download that failed (the internet dropped, the site was busy) is tried again now and then, not given up on.
        if (l != null && l.state == State.FAILED && !item.bundled && Util.getMillis() - l.since > retryMs) l = null;
        if (l != null) {
            l.used = Util.getMillis();
            // The catalog may have replaced this item with a new instance (start-up merge, reload) for the same files:
            // give it the item.json data the first one was given, or its effects, emote and physics would be missing.
            CosmeticItem src = SOURCE.get(item.id);
            if (src != null && src != item && src.files.equals(item.files)) {
                if (item.fx == null) item.fx = src.fx;
                if (item.emote == null) item.emote = src.emote;
                if (item.animation == null) item.animation = src.animation;
                item.stiffness = src.stiffness; item.lift = src.lift; item.sway = src.sway;
            }
            return l;
        }
        SOURCE.put(item.id, item);
        LOADED.put(item.id, new Loaded(State.LOADING, null, null, null));
        if (item.bundled) {
            try {
                // What it does (emote, effects, physics) is a small file and known at once; the big pictures unpack
                // off the render thread, as they take up to several frames each.
                byte[] json = item.files.containsKey("item.json") ? verified(item, "item.json", readBundled(item.id, "item.json")) : null;
                readData(item, json);
            } catch (Exception e) {
                fail(item, e);
                return LOADED.get(item.id);
            }
            Loaded mine = LOADED.get(item.id);
            loadingBundled++;
            CompletableFuture.supplyAsync(() -> unpackBundled(item), BUNDLED).whenComplete((r, err) ->
                    Minecraft.getInstance().execute(() -> {
                        loadingBundled--;
                        boolean stale = LOADED.get(item.id) != mine;   // loaded another way meanwhile (tests)
                        if (err != null) { if (!stale) fail(item, err.getCause() != null ? err.getCause() : err); return; }
                        try (Pictures pics = r.getValue()) { if (!stale) install(item, r.getKey(), pics); } catch (Exception e) { fail(item, e); }
                    }));
        } else {
            // Read and unpacked off the render thread: a big picture takes long enough to stutter the Wardrobe.
            loading++;
            CompletableFuture.supplyAsync(() -> {
                Map<String, byte[]> files = fetchAll(item);
                try {
                    return Map.entry(files, Pictures.of(files));
                } catch (IOException e) {
                    throw new RuntimeException(e.getMessage(), e);
                }
            }).whenComplete((r, err) ->
                    Minecraft.getInstance().execute(() -> {
                        loading--;
                        if (err != null) { fail(item, err.getCause() != null ? err.getCause() : err); return; }
                        try (Pictures pics = r.getValue()) { install(item, r.getKey(), pics); } catch (Exception e) { fail(item, e); }
                    }));
        }
        return LOADED.get(item.id);
    }

    /** Every client tick, between frames: past the budget, lets go of the items unused the longest. */
    public static void tick() {
        long total = memory();
        if (total <= budget) return;
        long now = Util.getMillis(), unused = total > budget + budget / 4 ? UNUSED_PRESSED_MS : UNUSED_MS;
        List<Map.Entry<String, Loaded>> idle = new java.util.ArrayList<>();
        for (var e : LOADED.entrySet()) {
            Loaded l = e.getValue();
            if (l.bytes > 0 && now - l.used > unused) idle.add(e);
        }
        idle.sort(java.util.Comparator.comparingLong(e -> e.getValue().used));
        var textures = Minecraft.getInstance().getTextureManager();
        for (var e : idle) {
            if (total <= budget) return;
            Loaded l = e.getValue();
            LOADED.remove(e.getKey());
            SOURCE.remove(e.getKey());
            if (l.thumb != null) textures.release(l.thumb);
            if (l.model != null) {
                if (l.model.tex != null) textures.release(l.model.tex.id);
                if (l.model.glow != null) textures.release(l.model.glow.id);
            }
            total -= l.bytes;
        }
    }

    /** What the items in memory take now, in bytes. */
    public static long memory() {
        long total = 0;
        for (Loaded l : LOADED.values()) total += l.bytes;
        return total;
    }

    public static long budget() { return budget; }

    /** Test hook: keep every item loaded (to check them all at once), or go back to the normal limit. */
    public static void keepAllForTest(boolean keep) { budget = keep ? Long.MAX_VALUE : BUDGET; }

    /** An unpacked picture with its raw pixels (null for a thumbnail, which only goes to the graphics card). */
    record Picture(NativeImage img, int[] raw, boolean partialAlpha) {}

    /** An item's unpacked pictures; closing it frees the ones no texture took over. */
    private static final class Pictures implements AutoCloseable {
        private final Map<String, Picture> all = new java.util.HashMap<>();

        /** Any thread. */
        static Pictures of(Map<String, byte[]> files) throws IOException {
            Pictures p = new Pictures();
            try {
                boolean model = files.containsKey("model.json");
                if (model && files.containsKey("texture.png")) {
                    p.all.put("texture.png", AnimatedTexture.unpack(files.get("texture.png")));
                    if (files.containsKey("emissive.png")) p.all.put("emissive.png", AnimatedTexture.unpack(files.get("emissive.png")));
                }
                String thumb = thumbFile(files);
                if (thumb != null) p.all.put(thumb, new Picture(NativeImage.read(files.get(thumb)), null, false));
                return p;
            } catch (IOException | RuntimeException e) {
                p.close();
                throw e;
            }
        }

        /** Hands a picture over: whoever takes it closes it. */
        Picture take(String file) { return all.remove(file); }

        @Override public void close() {
            for (Picture x : all.values()) x.img().close();
            all.clear();
        }
    }

    /** The card picture to use, the sharpest one there is, or null. */
    private static String thumbFile(Map<String, byte[]> files) {
        for (String f : THUMBS) if (files.containsKey(f)) return f;
        return null;
    }

    /** Test hook: how soon a failed download is tried again (-1 = as in the game). */
    public static void retryForTest(long ms) { retryMs = ms < 0 ? RETRY_MS : ms; }

    private static void fail(CosmeticItem item, Throwable e) {
        EvadeClient.LOG.warn("Cosmetics: couldn't load {}: {}", item.id, e.toString());
        LOADED.put(item.id, new Loaded(State.FAILED, null, null, String.valueOf(e.getMessage())));
    }

    /** Any thread. */
    private static Map.Entry<Map<String, byte[]>, Pictures> unpackBundled(CosmeticItem item) {
        try {
            Map<String, byte[]> files = new java.util.HashMap<>();
            for (String f : item.files.keySet()) files.put(f, verified(item, f, readBundled(item.id, f)));
            return Map.entry(files, Pictures.of(files));
        } catch (IOException e) {
            throw new RuntimeException(e.getMessage(), e);
        }
    }

    /** item.json (null = none): the item's effects, emote, animation and physics. Render thread. */
    private static void readData(CosmeticItem item, byte[] itemJson) {
        if (itemJson != null) {
            JsonObject o = JsonParser.parseString(new String(itemJson, StandardCharsets.UTF_8)).getAsJsonObject();
            if (o.has("fx") && o.get("fx").isJsonObject()) item.fx = o.getAsJsonObject("fx");
            if (item.emote == null && o.has("emote") && o.get("emote").isJsonObject()) item.emote = Emotes.Animation.parse(o.getAsJsonObject("emote"));
            item.animation = AnimatedTexture.Spec.parse(o.get("animation"));
            if (o.has("physics") && o.get("physics").isJsonObject()) {
                JsonObject ph = o.getAsJsonObject("physics");
                item.stiffness = CosmeticModel.clamp(CosmeticModel.num(ph, "stiffness", 0.5f), 0f, 1f);
                item.lift = CosmeticModel.clamp(CosmeticModel.num(ph, "lift", 1f), 0f, 2f);
                item.sway = CosmeticModel.clamp(CosmeticModel.num(ph, "sway", 1f), 0f, 2f);
            }
        }
    }

    /** Parses item.json and model.json and registers the textures. Render thread. */
    private static void install(CosmeticItem item, Map<String, byte[]> files, Pictures pics) throws IOException {
        readData(item, files.get("item.json"));
        CosmeticModel model = null;
        if (files.containsKey("model.json") && files.containsKey("texture.png")) {
            Identifier tex = Identifier.fromNamespaceAndPath("evade", "cosmetics/" + item.id);
            JsonObject mo = JsonParser.parseString(new String(files.get("model.json"), StandardCharsets.UTF_8)).getAsJsonObject();
            model = new CosmeticModel(item.id, mo, tex);
            model.bake();
            float aspect = model.texH / (float) model.texW;
            model.tex = new AnimatedTexture(tex, pics.take("texture.png"), item.animation, aspect, "Evade cosmetic " + item.id);
            if (files.containsKey("emissive.png")) {
                Identifier glow = Identifier.fromNamespaceAndPath("evade", "cosmetics/" + item.id + "/emissive");
                model.glow = new AnimatedTexture(glow, pics.take("emissive.png"), item.animation, aspect, "Evade cosmetic glow " + item.id);
                if (model.glow.frameW != model.tex.frameW || model.glow.frameH != model.tex.frameH)
                    throw new IOException("emissive.png must be the same size as texture.png");
            }
        }
        Identifier thumb = null;
        int thumbFrames = 1;
        long bytes = 0;
        String thumbFile = thumbFile(files);
        if (thumbFile != null) {
            thumb = Identifier.fromNamespaceAndPath("evade", "cosmetics/" + item.id + "/thumb");
            // smooth (linear) sampling: a thumbnail is an antialiased render drawn at any card size, so nearest
            // sampling made it blocky when scaled up and jagged when scaled down
            int[] wh = register(thumb, pics.take(thumbFile).img(), "Evade cosmetic thumbnail " + item.id);
            bytes = 4L * wh[0] * wh[1];
            // an animated item's thumbnail may be a strip of the same number of square frames
            if (item.animation != null && item.animation.frames() > 1 && wh[1] == wh[0] * item.animation.frames()) thumbFrames = item.animation.frames();
        }
        if (model != null) bytes += model.tex.bytes() + (model.glow != null ? model.glow.bytes() : 0);
        LOADED.put(item.id, new Loaded(State.READY, model, thumb, null, thumbFrames, bytes));
    }

    private static int[] register(Identifier id, NativeImage img, String name) throws IOException {
        if (img.getWidth() > 2048 || img.getHeight() > 16384) { img.close(); throw new IOException("texture too large"); }
        int[] wh = {img.getWidth(), img.getHeight()};
        DynamicTexture tex = new DynamicTexture(() -> name, img) {
            { sampler = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getClampToEdge(com.mojang.blaze3d.textures.FilterMode.LINEAR); }
        };
        Minecraft.getInstance().getTextureManager().register(id, tex);
        // Uploaded and never changed: the graphics card's copy is all that is needed.
        //#if MC26
        //$$ img.close(); // the texture keeps the emptied picture: without one it can't be closed there, and would never leave the graphics card
        //#else
        tex.setPixels(null);
        //#endif
        return wh;
    }

    // ------------------------------------------------------------------ files

    static byte[] readBundled(String id, String file) throws IOException {
        try (InputStream in = CosmeticAssets.class.getResourceAsStream("/assets/evade/cosmetics/" + id + "/" + file)) {
            if (in == null) throw new IOException("missing bundled file " + id + "/" + file);
            return in.readNBytes((int) MAX_FILE);
        }
    }

    /** The cached copy if it matches, else a fresh download (which must match too). Off-thread. */
    private static Map<String, byte[]> fetchAll(CosmeticItem item) {
        Map<String, byte[]> out = new java.util.HashMap<>();
        for (String f : item.files.keySet()) {
            if (!FILES.contains(f)) continue;
            Path cached = cacheDir().resolve(item.id).resolve(f);
            try {
                if (Files.isRegularFile(cached) && Files.size(cached) <= MAX_FILE) {
                    byte[] b = Files.readAllBytes(cached);
                    if (matches(b, item.files.get(f))) { out.put(f, b); continue; }
                }
                byte[] b = verified(item, f, download(item.base + f));
                Files.createDirectories(cached.getParent());
                Path tmp = cached.resolveSibling(f + ".tmp");
                Files.write(tmp, b);
                Files.move(tmp, cached, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                out.put(f, b);
            } catch (IOException | InterruptedException e) {
                throw new RuntimeException(e.getMessage(), e);
            }
        }
        return out;
    }

    private static byte[] download(String url) throws IOException, InterruptedException {
        if (!url.startsWith(HOST)) throw new IOException("assets must come from evadeclient.com");
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
                .header("user-agent", "EvadeClient/" + EvadeClient.VERSION).GET().build();
        HttpResponse<InputStream> r = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = r.body()) {
            if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " for " + url);
            byte[] b = in.readNBytes((int) MAX_FILE + 1);
            if (b.length > MAX_FILE) throw new IOException("file too large: " + url);
            return b;
        }
    }

    private static byte[] verified(CosmeticItem item, String file, byte[] data) throws IOException {
        if (!matches(data, item.files.get(file))) throw new IOException("sha256 mismatch for " + item.id + "/" + file);
        return data;
    }

    /** Whether {@code data} hashes to {@code sha256} (hex, any case). A missing hash never matches. */
    public static boolean matches(byte[] data, String sha256) {
        return sha256 != null && data != null && sha256(data).equalsIgnoreCase(sha256.trim());
    }

    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every bundled file checked against the bundled index: the files that don't match (empty = all good). */
    public static List<String> verifyBundled() {
        List<String> bad = new java.util.ArrayList<>();
        for (CosmeticItem item : CosmeticsCatalog.all()) {
            if (!item.bundled) continue;
            for (var e : item.files.entrySet()) {
                try {
                    if (!matches(readBundled(item.id, e.getKey()), e.getValue())) bad.add(item.id + "/" + e.getKey());
                } catch (IOException ex) {
                    bad.add(item.id + "/" + e.getKey() + " (" + ex.getMessage() + ")");
                }
            }
        }
        return bad;
    }

    /** Test hook: forget what was loaded (textures stay registered). */
    public static void resetForTest(String id) { LOADED.remove(id); SOURCE.remove(id); }

    /** Loads every bundled item now (tests: the game itself loads each one when it is first shown). Render thread. */
    public static void preloadBundled() {
        for (CosmeticItem item : CosmeticsCatalog.all()) {
            if (!item.bundled) continue;
            State st = state(item);
            if (st == State.READY || st == State.FAILED) { request(item); continue; }
            SOURCE.put(item.id, item);
            LOADED.put(item.id, new Loaded(State.LOADING, null, null, null));
            try {
                var r = unpackBundled(item);
                try (Pictures pics = r.getValue()) { install(item, r.getKey(), pics); }
            } catch (Exception e) {
                fail(item, e);
            }
        }
    }
}
