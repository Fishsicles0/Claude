package net.evadeclient.installer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What the launcher's Cosmetics page shows, and how a look picked there reaches the game.
 * <ul>
 * <li><b>Data:</b> {@code /cosmetics/catalog.json} (every item) and {@code /cosmetics/store.json} (collections,
 * bundles, categories, the featured banner and the newest items; written by scripts/build-cosmetics-store.py) from
 * evadeclient.com, cached in the launcher's data folder so the page still opens offline.</li>
 * <li><b>Pictures:</b> each item's thumb.png (a vertical strip of square frames for animated items), checked against
 * the catalogue's SHA-256 and cached on disk. The first frame of every item stays in memory (small); the full
 * animation only for the few items on screen (a small least-recently-used set), so 300+ animated items never sit in
 * memory at once.</li>
 * <li><b>Equip:</b> the launcher can't sign in to evadeclient.com, so it queues the look in each Evade instance's
 * {@code config/evade/wardrobe-queue.json}; the client wears it on start-up and saves it to your account once it has
 * signed in (see the client's Wardrobe.applyLauncherQueue).</li>
 * </ul>
 * {@code -Devade.cosmeticsDir=<folder>} reads a local copy of the cosmetics folder instead (tests and screenshots).
 */
final class CosmeticsStore {
    /** {@code hdSha}: the website's 512 px still (thumb-hd.png, catalogue "thumbHd") where there is one, else null. */
    record Item(String id, String name, String slot, String rarity, String description, String thumbSha, String hdSha) {
        boolean animated() { return "special".equals(rarity); }
    }

    record Collection(String id, String name, String tagline, Color accent, Color top, Color bottom, List<String> hero,
                      List<String> items) {}

    /** {@code art}: the bundle's key art (hero.jpg, card.jpg) by file name -> first 12 hex of its SHA-256, or empty. */
    record Bundle(String id, String name, String collection, String description, List<String> items, Map<String, String> art) {
        boolean hasArt() { return art.containsKey("hero.jpg") && art.containsKey("card.jpg"); }
    }

    record Category(String slot, String name, String description, String icon, int count) {}

    final Map<String, Item> items = new LinkedHashMap<>();
    final List<Collection> collections = new ArrayList<>();
    final List<Bundle> bundles = new ArrayList<>();
    final List<Category> categories = new ArrayList<>();
    final List<String> featured = new ArrayList<>();
    final List<String> newest = new ArrayList<>();

    static final String LOCAL = System.getProperty("evade.cosmeticsDir");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    // ------------------------------------------------------------------ data

    Collection collection(String id) {
        for (Collection c : collections) if (c.id.equals(id)) return c;
        return null;
    }

    Bundle bundle(String id) {
        for (Bundle b : bundles) if (b.id.equals(id)) return b;
        return null;
    }

    Category category(String slot) {
        for (Category c : categories) if (c.slot.equals(slot)) return c;
        return null;
    }

    /** The first collection that holds this item (its backdrop colours), or null. */
    Collection collectionOf(String itemId) {
        for (Collection c : collections) if (c.items.contains(itemId)) return c;
        return null;
    }

    List<Bundle> bundlesWith(String itemId) {
        List<Bundle> out = new ArrayList<>();
        for (Bundle b : bundles) if (b.items.contains(itemId)) out.add(b);
        return out;
    }

    List<Item> inSlot(String slot) {
        List<Item> out = new ArrayList<>();
        for (Item i : items.values()) if (i.slot.equals(slot)) out.add(i);
        return out;
    }

    List<Item> search(String q) {
        q = q.strip().toLowerCase(Locale.ROOT);
        List<Item> out = new ArrayList<>();
        if (q.isEmpty()) return out;
        for (Item i : items.values()) {
            Category c = category(i.slot);
            String hay = (i.name + " " + i.slot.replace('_', ' ') + " " + (c != null ? c.name : "") + " "
                    + (i.animated() ? "animated" : "")).toLowerCase(Locale.ROOT);
            if (hay.contains(q)) out.add(i);
        }
        return out;
    }

    List<Item> resolve(List<String> ids) {
        List<Item> out = new ArrayList<>();
        for (String id : ids) { Item i = items.get(id); if (i != null) out.add(i); }
        return out;
    }

    /** Parses catalog.json and store.json; unknown ids in the store are dropped. */
    static CosmeticsStore parse(JsonObject catalog, JsonObject store) {
        CosmeticsStore s = new CosmeticsStore();
        for (JsonElement e : catalog.getAsJsonArray("items")) {
            JsonObject o = e.getAsJsonObject();
            String sha = null;
            if (o.has("assets") && o.getAsJsonObject("assets").has("files")) {
                JsonObject f = o.getAsJsonObject("assets").getAsJsonObject("files");
                if (f.has("thumb.png")) sha = f.get("thumb.png").getAsString();
            }
            String hd = null;
            if (o.has("thumbHd") && o.get("thumbHd").isJsonObject() && o.getAsJsonObject("thumbHd").has("sha256")
                    && "thumb-hd.png".equals(str(o.getAsJsonObject("thumbHd"), "file")))
                hd = o.getAsJsonObject("thumbHd").get("sha256").getAsString();
            String id = str(o, "id");
            if (id == null || !id.matches("[a-z0-9_]{1,64}")) continue;
            // exclusive items are granted by hand to single accounts and listed in no store
            if (o.has("exclusive") && o.get("exclusive").isJsonPrimitive() && o.get("exclusive").getAsBoolean()) continue;
            s.items.put(id, new Item(id, str(o, "name"), str(o, "slot"), str(o, "rarity"), str(o, "description"), sha, hd));
        }
        for (JsonElement e : arr(store, "collections")) {
            JsonObject o = e.getAsJsonObject();
            JsonArray bd = o.getAsJsonArray("backdrop");
            s.collections.add(new Collection(str(o, "id"), str(o, "name"), str(o, "tagline"), color(str(o, "accent")),
                    color(bd.get(0).getAsString()), color(bd.get(1).getAsString()), ids(s, o, "hero"), ids(s, o, "items")));
        }
        for (JsonElement e : arr(store, "bundles")) {
            JsonObject o = e.getAsJsonObject();
            Map<String, String> art = new HashMap<>();
            if (o.has("art") && o.get("art").isJsonObject())
                for (var a : o.getAsJsonObject("art").entrySet())
                    if ((a.getKey().equals("hero.jpg") || a.getKey().equals("card.jpg")) && a.getValue().isJsonPrimitive() && a.getValue().getAsString().matches("[0-9a-fA-F]{12}"))
                        art.put(a.getKey(), a.getValue().getAsString().toLowerCase(Locale.ROOT));
            String bid = str(o, "id");
            if (bid == null || !bid.matches("[a-z0-9_]{1,64}")) continue;
            s.bundles.add(new Bundle(bid, str(o, "name"), str(o, "collection"), str(o, "description"), ids(s, o, "items"), art));
        }
        for (JsonElement e : arr(store, "categories")) {
            JsonObject o = e.getAsJsonObject();
            String slot = str(o, "slot");
            s.categories.add(new Category(slot, str(o, "name"), str(o, "description"), str(o, "icon"),
                    (int) s.items.values().stream().filter(i -> i.slot.equals(slot)).count()));
        }
        for (JsonElement e : arr(store, "featured")) if (s.collection(e.getAsString()) != null) s.featured.add(e.getAsString());
        for (JsonElement e : arr(store, "newest")) if (s.items.containsKey(e.getAsString())) s.newest.add(e.getAsString());
        return s;
    }

    private static List<String> ids(CosmeticsStore s, JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : arr(o, key)) if (s.items.containsKey(e.getAsString())) out.add(e.getAsString());
        return out;
    }

    private static JsonArray arr(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    static Color color(String hex) {
        try {
            return new Color(Integer.parseInt(hex.replace("#", ""), 16));
        } catch (RuntimeException e) {
            return new Color(0x30343D);
        }
    }

    /** Fetches both files (falling back to the cached copies); throws only when neither is available. */
    static CosmeticsStore load() throws IOException {
        JsonObject cat = json("catalog.json"), store = json("store.json");
        return parse(cat, store);
    }

    private static JsonObject json(String name) throws IOException {
        if (LOCAL != null) return JsonParser.parseString(Files.readString(Paths.get(LOCAL, name))).getAsJsonObject();
        Path cache = cacheDir().resolve(name);
        try {
            byte[] b = get(InstallerCore.SITE + "/cosmetics/" + name + "?t=" + System.currentTimeMillis() / 600_000);
            JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
            Files.createDirectories(cache.getParent());
            InstallerCore.writeAtomic(cache, new String(b, StandardCharsets.UTF_8));
            return o;
        } catch (IOException | RuntimeException e) {
            if (Files.isRegularFile(cache)) return JsonParser.parseString(Files.readString(cache)).getAsJsonObject();
            throw e instanceof IOException io ? io : new IOException(e.getMessage(), e);
        }
    }

    private static byte[] get(String url) throws IOException {
        try {
            HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", LauncherInfo.USER_AGENT)
                    .timeout(Duration.ofSeconds(20)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() != 200) throw new IOException("HTTP " + r.statusCode() + " from " + InstallerCore.host(url));
            return r.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    static Path cacheDir() { return Launcher.dataDir().resolve("cosmetics"); }

    // ------------------------------------------------------------------ pictures

    /** Frames are kept this size (square); big previews scale them up a little. */
    static final int FRAME = 176;
    private static final int LIVE_ITEMS = 32;
    /** Animated thumbnails play at this rate. */
    static final int FPS = 12;

    private final Map<String, BufferedImage> stills = new ConcurrentHashMap<>();
    private final Map<String, BufferedImage[]> live = Collections.synchronizedMap(new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage[]> e) { return size() > LIVE_ITEMS; }
    });
    private final Set<String> pending = ConcurrentHashMap.newKeySet(), failed = ConcurrentHashMap.newKeySet();
    private final ExecutorService pool = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "cosmetic-art");
        t.setDaemon(true);
        return t;
    });
    Runnable onArt = () -> {};

    /**
     * The picture to draw for {@code id} now: an animation frame for animated items when {@code animate} (loading the
     * frames if they aren't in memory), else the first frame. Null until it has loaded.
     */
    BufferedImage art(String id, boolean animate, long nowMs) {
        Item it = items.get(id);
        if (it == null) return null;
        if (animate && it.animated()) {
            BufferedImage[] f = live.get(id);
            if (f != null) return f[(int) ((nowMs * FPS / 1000) % f.length)];
            request(it, true);
        }
        BufferedImage s = stills.get(id);
        if (s == null) request(it, false);
        return s;
    }

    /** What to draw now: frame {@code a}, and for animations the next frame {@code b} to blend in by {@code f}. */
    record Blend(BufferedImage a, BufferedImage b, float f) {}

    /** Like {@link #art}, with the next frame and how far toward it, so previews crossfade instead of stepping. */
    Blend blend(String id, boolean animate, long nowMs) {
        Item it = items.get(id);
        if (it == null) return null;
        if (animate && it.animated()) {
            BufferedImage[] f = live.get(id);
            if (f != null) {
                double p = nowMs * (double) FPS / 1000.0;
                int i = (int) (((long) Math.floor(p)) % f.length);
                return new Blend(f[i], f[(i + 1) % f.length], (float) (p - Math.floor(p)));
            }
        }
        BufferedImage s = art(id, animate, nowMs);
        return s == null ? null : new Blend(s, null, 0f);
    }

    // ---- full-size pictures for the one big preview (the item page): the grid's frames are kept at FRAME px to save
    // memory, which looked soft blown up to the item page's 500+ px. Here: every frame at its full size (animated
    // items), or the website's 512 px still (thumb-hd.png) where the catalogue lists one. Two items kept.
    private static final int BIG_ITEMS = 2;
    private final Map<String, BufferedImage[]> big = Collections.synchronizedMap(new LinkedHashMap<>(4, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage[]> e) { return size() > BIG_ITEMS; }
    });

    /** Like {@link #blend} at full size, for the item page; falls back to the grid's frames while it loads. */
    Blend blendBig(String id, long nowMs) {
        Item it = items.get(id);
        if (it == null) return null;
        BufferedImage[] f = big.get(id);
        if (f == null) {
            requestBig(it);
            return blend(id, true, nowMs);
        }
        if (f.length == 1) return new Blend(f[0], null, 0f);
        double p = nowMs * (double) FPS / 1000.0;
        int i = (int) (((long) Math.floor(p)) % f.length);
        return new Blend(f[i], f[(i + 1) % f.length], (float) (p - Math.floor(p)));
    }

    private void requestBig(Item it) {
        String key = "b:" + it.id;
        if (failed.contains(key) || !pending.add(key)) return;
        pool.execute(() -> {
            try {
                BufferedImage[] out = null;
                if (!it.animated() && it.hdSha != null) {
                    BufferedImage hd = ImageIO.read(new ByteArrayInputStream(cached(it, "thumb-hd.png", it.hdSha)));
                    if (hd != null) out = new BufferedImage[]{argb(hd)};
                }
                if (out == null) {
                    BufferedImage strip = ImageIO.read(new ByteArrayInputStream(thumbBytes(it)));
                    if (strip == null) throw new IOException("not a picture");
                    int w = strip.getWidth(), n = Math.max(1, strip.getHeight() / Math.max(1, w));
                    if (strip.getHeight() % w != 0) n = 1;
                    int fh = n == 1 ? strip.getHeight() : w;
                    out = new BufferedImage[n];
                    for (int i = 0; i < n; i++) out[i] = argb(strip.getSubimage(0, i * fh, w, fh));
                }
                big.put(it.id, out);
            } catch (Exception e) {
                failed.add(key);
            } finally {
                pending.remove(key);
                javax.swing.SwingUtilities.invokeLater(onArt);
            }
        });
    }

    /** A plain ARGB copy (sub-images share the whole strip's pixels, and draw faster unshared). */
    private static BufferedImage argb(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private void request(Item it, boolean frames) {
        String key = (frames ? "f:" : "s:") + it.id;
        if (failed.contains(it.id) || !pending.add(key)) return;
        pool.execute(() -> {
            try {
                BufferedImage strip = ImageIO.read(new ByteArrayInputStream(thumbBytes(it)));
                if (strip == null) throw new IOException("not a picture");
                int w = strip.getWidth(), n = Math.max(1, strip.getHeight() / Math.max(1, w));
                if (strip.getHeight() % w != 0) n = 1;
                int fh = n == 1 ? strip.getHeight() : w;
                stills.put(it.id, scaled(strip.getSubimage(0, 0, w, fh)));
                if (frames && n > 1) {
                    BufferedImage[] f = new BufferedImage[n];
                    for (int i = 0; i < n; i++) f[i] = scaled(strip.getSubimage(0, i * w, w, w));
                    live.put(it.id, f);
                }
            } catch (Exception e) {
                failed.add(it.id);
            } finally {
                pending.remove(key);
                javax.swing.SwingUtilities.invokeLater(onArt);
            }
        });
    }

    private final Map<String, BufferedImage> keyArt = new ConcurrentHashMap<>();

    /**
     * A bundle's key art ({@code hero} 1600 x 900 or {@code card} 800 x 450), or null until it has loaded (or when the
     * bundle has none). Kept full size: there are only ten bundles.
     */
    BufferedImage bundleArt(Bundle b, boolean hero) {
        if (b == null || !b.hasArt()) return null;
        String file = hero ? "hero.jpg" : "card.jpg", key = b.id() + "/" + file;
        BufferedImage im = keyArt.get(key);
        if (im != null || failed.contains(key) || !pending.add(key)) return im;
        pool.execute(() -> {
            try {
                BufferedImage read = ImageIO.read(new ByteArrayInputStream(artBytes(b.id(), file, b.art().get(file))));
                if (read == null) throw new IOException("not a picture");
                BufferedImage rgb = new BufferedImage(read.getWidth(), read.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = rgb.createGraphics();
                g.drawImage(read, 0, 0, null);
                g.dispose();
                keyArt.put(key, rgb);
            } catch (Exception e) {
                failed.add(key);
            } finally {
                pending.remove(key);
                javax.swing.SwingUtilities.invokeLater(onArt);
            }
        });
        return null;
    }

    /** The collection's featured picture: the key art of its bundle, when it has one. */
    BufferedImage collectionArt(Collection c, boolean hero) {
        for (Bundle b : bundles) if (b.collection().equals(c.id())) return bundleArt(b, hero);
        return null;
    }

    /** _store/<bundle>/<file> from the disk cache, else downloaded and checked against store.json's hash prefix. */
    private static byte[] artBytes(String bundle, String file, String sha12) throws IOException {
        if (LOCAL != null) return Files.readAllBytes(Paths.get(LOCAL, "_store", bundle, file));
        Path f = cacheDir().resolve("store").resolve(bundle + "-" + sha12 + "-" + file);
        if (Files.isRegularFile(f)) return Files.readAllBytes(f);
        byte[] b = get(InstallerCore.SITE + "/cosmetics/_store/" + bundle + "/" + file + "?v=" + sha12);
        if (!sha256(b).startsWith(sha12)) throw new IOException("checksum mismatch for " + bundle + "/" + file);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".part");
        Files.write(tmp, b);
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return b;
    }

    private static BufferedImage scaled(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        double k = Math.min(1, FRAME / (double) Math.max(w, h));
        int dw = Math.max(1, (int) Math.round(w * k)), dh = Math.max(1, (int) Math.round(h * k));
        BufferedImage out = new BufferedImage(dw, dh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, dw, dh, null);
        g.dispose();
        return out;
    }

    /** thumb.png from the disk cache, else downloaded and checked against the catalogue's SHA-256. */
    private static byte[] thumbBytes(Item it) throws IOException {
        return cached(it, "thumb.png", it.thumbSha);
    }

    /** One of an item's pictures from the disk cache, else downloaded and checked against the catalogue's SHA-256. */
    private static byte[] cached(Item it, String file, String expectSha) throws IOException {
        if (LOCAL != null) return Files.readAllBytes(Paths.get(LOCAL, it.id, file));
        String sha = expectSha == null ? "" : expectSha.toLowerCase(Locale.ROOT);
        String tag = file.equals("thumb.png") ? "" : "-" + file.substring(0, file.indexOf('.'));
        Path f = cacheDir().resolve("thumbs").resolve(it.id + tag + "-" + (sha.length() >= 12 ? sha.substring(0, 12) : "x") + ".png");
        if (Files.isRegularFile(f)) return Files.readAllBytes(f);
        byte[] b = get(InstallerCore.SITE + "/cosmetics/" + it.id + "/" + file);
        if (!sha.isEmpty() && !sha.equals(sha256(b))) throw new IOException("checksum mismatch for " + it.id);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".part");
        Files.write(tmp, b);
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return b;
    }

    static String sha256(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ equip

    private static Path wardrobe(Path game) { return game.resolve("config").resolve("evade").resolve("wardrobe.json"); }

    static Path queueFile(Path game) { return game.resolve("config").resolve("evade").resolve("wardrobe-queue.json"); }

    /** What this instance wears: its wardrobe.json with any look still queued by the launcher on top (slot -> id). */
    static Map<String, String> worn(Path game) {
        Map<String, String> out = new HashMap<>();
        try {
            if (Files.isRegularFile(wardrobe(game))) {
                JsonObject o = JsonParser.parseString(Files.readString(wardrobe(game))).getAsJsonObject();
                if (o.has("equipped") && o.get("equipped").isJsonObject()) readSlots(o.getAsJsonObject("equipped"), out);
            }
            if (Files.isRegularFile(queueFile(game))) {
                JsonObject q = JsonParser.parseString(Files.readString(queueFile(game))).getAsJsonObject();
                if (q.has("wear") && q.get("wear").isJsonObject()) readSlots(q.getAsJsonObject("wear"), out);
                for (JsonElement c : arr(q, "clear")) out.remove(c.getAsString());
            }
        } catch (Exception ignored) {
            // a damaged file: show nothing as worn
        }
        return out;
    }

    private static void readSlots(JsonObject o, Map<String, String> out) {
        for (var e : o.entrySet()) {
            JsonElement v = e.getValue();
            if (v.isJsonPrimitive()) out.put(e.getKey(), v.getAsString());
            else if (v.isJsonObject() && v.getAsJsonObject().has("id") && !v.getAsJsonObject().get("id").isJsonNull())
                out.put(e.getKey(), v.getAsJsonObject().get("id").getAsString());
        }
    }

    /**
     * Queues {@code wear} (slot -> item id) and takes off {@code clear} in each game folder, on top of anything queued
     * before. Returns how many folders took it.
     */
    static int queue(List<Path> games, Map<String, String> wear, Set<String> clear) {
        int ok = 0;
        for (Path game : new LinkedHashSet<>(games)) {
            try {
                Path f = queueFile(game);
                JsonObject q = new JsonObject();
                if (Files.isRegularFile(f)) {
                    try { q = JsonParser.parseString(Files.readString(f)).getAsJsonObject(); } catch (RuntimeException ignored) { q = new JsonObject(); }
                }
                JsonObject w = q.has("wear") && q.get("wear").isJsonObject() ? q.getAsJsonObject("wear") : new JsonObject();
                Set<String> cl = new LinkedHashSet<>();
                for (JsonElement c : arr(q, "clear")) cl.add(c.getAsString());
                for (var e : wear.entrySet()) {
                    JsonObject one = new JsonObject();
                    one.addProperty("id", e.getValue());
                    w.add(e.getKey(), one);
                    cl.remove(e.getKey());
                }
                for (String s : clear) { w.remove(s); cl.add(s); }
                JsonArray ca = new JsonArray();
                cl.forEach(ca::add);
                q = new JsonObject();
                q.addProperty("at", System.currentTimeMillis());
                q.add("wear", w);
                q.add("clear", ca);
                Files.createDirectories(f.getParent());
                InstallerCore.writeAtomic(f, InstallerCore.GSON.toJson(q));
                ok++;
            } catch (IOException | RuntimeException ignored) {
                // that folder can't be written: the others still get it
            }
        }
        return ok;
    }
}
