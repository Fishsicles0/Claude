package net.evadeclient.skins;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.evadeclient.social.MojangNames;
import net.evadeclient.social.SocialState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The Skin Library: skins kept on this PC (in {@code .minecraft/evade/skins}) that you can put on in one click, without
 * restarting the game or opening the Minecraft Launcher, plus a switcher for the capes Mojang gave your account.
 *
 * <p>Who gets what: your sign-in token only ever goes to Mojang's own skin service, api.minecraftservices.com, exactly as
 * the Minecraft Launcher sends it when you change skins there. Skins found by player name come from Mojang's public
 * profile service and its texture server (textures.minecraft.net). Nothing is sent to evadeclient.com.
 *
 * <p>Once Mojang has your new skin, your own player shows it straight away on this screen and in game ({@link #ownSkin});
 * other players see it the next time you join a server, as with any skin change.
 */
public final class SkinLibrary {
    /** Mojang's skin and cape service (needs your sign-in token). */
    static final String SERVICES = "https://api.minecraftservices.com/minecraft/profile";
    /** The only host skin images are downloaded from. */
    static final String TEXTURE_HOST = "textures.minecraft.net";
    /** At most this many skins are kept. */
    public static final int MAX_SKINS = 200;
    /** Mojang refuses bigger uploads; real skins are 1 to 10 KB. */
    static final int MAX_PNG = 24 * 1024;

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** A saved skin. {@code id} is the SHA-1 of the PNG, so the same skin is never kept twice. */
    public record Skin(String id, String name, boolean slim, long added, long used) {
        public Skin withName(String n) { return new Skin(id, n, slim, added, used); }
        public Skin withSlim(boolean s) { return new Skin(id, name, s, added, used); }
        public Skin usedNow() { return new Skin(id, name, slim, added, System.currentTimeMillis()); }
    }

    /** A cape Mojang gave this account. */
    public record Cape(String id, String alias, String url, boolean active) {}

    /** What Mojang says this account wears now. */
    public record Profile(String skinUrl, boolean slim, List<Cape> capes) {
        public Cape activeCape() {
            for (Cape c : capes) if (c.active) return c;
            return null;
        }
    }

    /** Something the player should read; the message is already plain words. */
    public static final class SkinException extends RuntimeException {
        public final int status;
        public SkinException(String message, int status) { super(message, null, false, false); this.status = status; }
    }

    private static final List<Skin> SKINS = new ArrayList<>();
    private static boolean loaded;
    /** The skin last put on here (its id) and whether it's slim, for {@link #ownSkin}; null until one is. */
    private static volatile String wornId;
    private static volatile boolean wornSlim;
    /** The account it was put on (a second account keeps its own skin), and whether that was since the game started. */
    private static volatile UUID wornBy;
    private static volatile boolean wornNow;
    private static Identifier wornTex;
    private static String wornTexFor;
    /** Turned on by tests: nothing goes to Mojang, uploads "succeed" at once. */
    public static volatile boolean offlineForTests;
    /** What {@link #profile} answers while {@link #offlineForTests} (tests). */
    public static volatile Profile profileForTests;
    /** Overrides the folder (tests). */
    public static volatile Path dirForTests;

    private SkinLibrary() {}

    // ------------------------------------------------------------------ the library on disk

    public static Path dir() {
        if (dirForTests != null) return dirForTests;
        return Minecraft.getInstance().gameDirectory.toPath().resolve("evade").resolve("skins");
    }

    private static Path index() { return dir().resolve("library.json"); }

    public static Path png(Skin s) { return dir().resolve(s.id() + ".png"); }

    /** The saved skins, most recently used (or added) first. */
    public static synchronized List<Skin> all() {
        load();
        List<Skin> out = new ArrayList<>(SKINS);
        out.sort((a, b) -> Long.compare(Math.max(b.used, b.added), Math.max(a.used, a.added)));
        return out;
    }

    public static synchronized Skin get(String id) {
        load();
        for (Skin s : SKINS) if (s.id.equals(id)) return s;
        return null;
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        SKINS.clear();
        try {
            if (!Files.exists(index())) return;
            JsonObject o = JsonParser.parseString(Files.readString(index())).getAsJsonObject();
            for (JsonElement e : o.getAsJsonArray("skins")) {
                JsonObject s = e.getAsJsonObject();
                String id = s.get("id").getAsString();
                if (!id.matches("[0-9a-f]{40}") || !Files.exists(dir().resolve(id + ".png"))) continue;
                SKINS.add(new Skin(id, cleanName(s.has("name") ? s.get("name").getAsString() : "Skin"),
                        s.has("slim") && s.get("slim").getAsBoolean(), s.has("added") ? s.get("added").getAsLong() : 0,
                        s.has("used") ? s.get("used").getAsLong() : 0));
            }
            if (o.has("worn")) {
                wornId = o.get("worn").getAsString();
                wornSlim = o.has("wornSlim") && o.get("wornSlim").getAsBoolean();
                wornBy = o.has("wornBy") ? UUID.fromString(o.get("wornBy").getAsString()) : null;
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("[Evade] Skin library unreadable, rebuilding it from the skin files: {}", e.toString());
            rebuild();
        }
    }

    /** library.json is damaged: the PNGs are all still there, so list those (their names are lost) and keep the old file. */
    private static void rebuild() {
        SKINS.clear();
        try {
            Files.copy(index(), dir().resolve("library.json.damaged"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {}
        try (var files = Files.list(dir())) {
            for (Path p : files.toList()) {
                String n = p.getFileName().toString();
                if (!n.matches("[0-9a-f]{40}\\.png") || SKINS.size() >= MAX_SKINS) continue;
                byte[] png = Files.readAllBytes(p);
                SKINS.add(new Skin(n.substring(0, 40), "Skin " + (SKINS.size() + 1), guessSlim(png), Files.getLastModifiedTime(p).toMillis(), 0));
            }
            save();
        } catch (IOException | RuntimeException e) {
            EvadeClient.LOG.warn("[Evade] Couldn't rebuild the skin library: {}", e.toString());
        }
    }

    private static void save() {
        JsonObject o = new JsonObject();
        o.addProperty("version", 1);
        JsonArray a = new JsonArray();
        for (Skin s : SKINS) {
            JsonObject j = new JsonObject();
            j.addProperty("id", s.id);
            j.addProperty("name", s.name);
            j.addProperty("slim", s.slim);
            j.addProperty("added", s.added);
            j.addProperty("used", s.used);
            a.add(j);
        }
        o.add("skins", a);
        if (wornId != null) {
            o.addProperty("worn", wornId);
            o.addProperty("wornSlim", wornSlim);
            if (wornBy != null) o.addProperty("wornBy", wornBy.toString());
        }
        try {
            Files.createDirectories(dir());
            Path tmp = dir().resolve("library.json.tmp");
            Files.writeString(tmp, GSON.toJson(o));
            Files.move(tmp, index(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            EvadeClient.LOG.warn("[Evade] Couldn't save the skin library: {}", e.toString());
        }
    }

    /** A name of at most 32 plain characters. */
    static String cleanName(String n) {
        String s = n == null ? "" : n.replaceAll("[\\p{Cntrl}§]", "").strip();
        if (s.length() > 32) s = s.substring(0, 32).strip();
        return s.isEmpty() ? "Skin" : s;
    }

    /**
     * Checks {@code png} is a Minecraft skin (a PNG of 64 x 64, or the old 64 x 32), small enough for Mojang, and
     * returns it. Throws a {@link SkinException} that says what's wrong otherwise.
     */
    public static byte[] validate(byte[] png) {
        if (png == null || png.length < 33) throw new SkinException("That file is empty or isn't a PNG", 0);
        if (png.length > MAX_PNG) throw new SkinException("That image is " + png.length / 1024 + " KB. Skins are at most 24 KB", 0);
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        for (int i = 0; i < 8; i++) if (png[i] != sig[i]) throw new SkinException("That file isn't a PNG image", 0);
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(png, 8, png.length - 8))) {
            in.readInt();
            byte[] type = new byte[4];
            in.readFully(type);
            if (!"IHDR".equals(new String(type, StandardCharsets.US_ASCII))) throw new SkinException("That PNG is damaged", 0);
            int w = in.readInt(), h = in.readInt();
            if (w != 64 || (h != 64 && h != 32))
                throw new SkinException("Skins are 64 x 64 pixels. That image is " + w + " x " + h, 0);
        } catch (IOException e) {
            throw new SkinException("That PNG is damaged", 0);
        }
        return png;
    }

    static String sha1(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(b));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Saves {@code png} in the library as {@code name} and returns it. A skin already there (the same image) is kept
     * once: its name and arms are left as they are, and it moves to the top.
     */
    public static synchronized Skin add(byte[] png, String name, boolean slim) {
        validate(png);
        load();
        String id = sha1(png);
        for (int i = 0; i < SKINS.size(); i++) {
            if (SKINS.get(i).id.equals(id)) {
                Skin s = SKINS.get(i).usedNow();
                SKINS.set(i, s);
                save();
                return s;
            }
        }
        if (SKINS.size() >= MAX_SKINS) throw new SkinException("Your library is full (" + MAX_SKINS + " skins). Delete some first", 0);
        try {
            Files.createDirectories(dir());
            Files.write(dir().resolve(id + ".png"), png);
        } catch (IOException e) {
            throw new SkinException("Couldn't save the skin: " + e.getMessage(), 0);
        }
        Skin s = new Skin(id, cleanName(name), slim, System.currentTimeMillis(), 0);
        SKINS.add(s);
        save();
        return s;
    }

    /** The saved skin that shows exactly the same pixels as {@code png}, or null. */
    static synchronized Skin samePicture(byte[] png) {
        load();
        int[] want = pixels(png);
        if (want == null) return null;
        for (Skin s : SKINS) {
            try {
                if (java.util.Arrays.equals(want, pixels(Files.readAllBytes(png(s))))) return s;
            } catch (IOException ignored) {}
        }
        return null;
    }

    /** The picture's pixels (see-through ones all count as the same), or null when it can't be read. */
    private static int[] pixels(byte[] png) {
        try (NativeImage img = NativeImage.read(png)) {
            int[] px = img.getPixels();
            for (int i = 0; i < px.length; i++) if (px[i] >>> 24 == 0) px[i] = 0;
            return px;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static synchronized void rename(String id, String name) { replace(id, s -> s.withName(cleanName(name))); }

    public static synchronized void setSlim(String id, boolean slim) { replace(id, s -> s.withSlim(slim)); }

    private static void replace(String id, java.util.function.UnaryOperator<Skin> f) {
        load();
        for (int i = 0; i < SKINS.size(); i++) if (SKINS.get(i).id.equals(id)) SKINS.set(i, f.apply(SKINS.get(i)));
        save();
    }

    /** Removes a skin from the library (the file too). What you wear stays on. */
    public static synchronized void delete(String id) {
        load();
        SKINS.removeIf(s -> s.id.equals(id));
        try {
            Files.deleteIfExists(dir().resolve(id + ".png"));
        } catch (IOException ignored) {}
        save();
    }

    /** Imports a PNG from this PC. */
    public static Skin importFile(Path file) {
        try {
            if (Files.size(file) > MAX_PNG) throw new SkinException("That image is " + Files.size(file) / 1024 + " KB. Skins are at most 24 KB", 0);
            String n = file.getFileName().toString().replaceFirst("(?i)\\.png$", "");
            byte[] png = Files.readAllBytes(file);
            return add(png, n, guessSlim(png));
        } catch (IOException e) {
            throw new SkinException("Couldn't read that file", 0);
        }
    }

    /**
     * A guess at slim arms for a skin without metadata: slim skins leave the 4th pixel column of the right arm's front
     * (x 54-55, y 20-31 in the 64 x 64 layout) see-through.
     */
    public static boolean guessSlim(byte[] png) {
        try (NativeImage img = NativeImage.read(png)) {
            if (img.getHeight() != 64) return false;
            for (int y = 20; y < 32; y++) if (((img.getPixel(54, y) >>> 24) & 0xFF) != 0) return false;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------ Mojang

    private static HttpRequest.Builder req(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("user-agent", "EvadeClient/" + EvadeClient.VERSION);
    }

    private static HttpRequest.Builder authed(String url) {
        var u = Minecraft.getInstance().getUser();
        String token = u == null ? null : u.getAccessToken();
        if (token == null || token.isBlank() || "0".equals(token) || "FabricMC".equals(token))
            throw new SkinException("Changing skins needs a Minecraft account signed in through the launcher", 401);
        return req(url).header("authorization", "Bearer " + token);
    }

    /** Plain words for Mojang's error codes. */
    public static SkinException mojangError(int status, String body) {
        return switch (status) {
            case 401, 403 -> new SkinException("Mojang didn't accept your sign-in. Restart the game from the launcher and try again", status);
            case 429 -> new SkinException("Mojang only allows a few skin changes a minute. Wait a moment and try again", status);
            case 400 -> new SkinException(body != null && body.toLowerCase(Locale.ROOT).contains("cape")
                    ? "Mojang says your account doesn't have that cape" : "Mojang refused that skin image", status);
            default -> status >= 500 ? new SkinException("Mojang's skin service is down right now. Try again soon", status)
                    : new SkinException("Mojang answered " + status, status);
        };
    }

    public static Profile parseProfile(String body) {
        JsonObject o = JsonParser.parseString(body).getAsJsonObject();
        String url = null;
        boolean slim = false;
        if (o.has("skins")) {
            for (JsonElement e : o.getAsJsonArray("skins")) {
                JsonObject s = e.getAsJsonObject();
                if ("ACTIVE".equals(str(s, "state"))) {
                    url = str(s, "url");
                    slim = "SLIM".equalsIgnoreCase(str(s, "variant"));
                }
            }
        }
        List<Cape> capes = new ArrayList<>();
        if (o.has("capes")) {
            for (JsonElement e : o.getAsJsonArray("capes")) {
                JsonObject c = e.getAsJsonObject();
                String id = str(c, "id");
                if (id == null) continue;
                capes.add(new Cape(id, str(c, "alias") == null ? "Cape" : str(c, "alias"), str(c, "url"), "ACTIVE".equals(str(c, "state"))));
            }
        }
        return new Profile(url, slim, capes);
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }

    private static CompletableFuture<Profile> send(HttpRequest r) {
        return HTTP.sendAsync(r, HttpResponse.BodyHandlers.ofString()).thenApply(res -> {
            if (res.statusCode() != 200) throw mojangError(res.statusCode(), res.body());
            return parseProfile(res.body());
        });
    }

    private static <T> CompletableFuture<T> guard(java.util.function.Supplier<CompletableFuture<T>> f) {
        try {
            return f.get();
        } catch (SkinException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** What your account wears now, and the capes it has. */
    public static CompletableFuture<Profile> profile() {
        if (offlineForTests) return CompletableFuture.completedFuture(profileForTests != null ? profileForTests : new Profile(null, false, List.of()));
        return guard(() -> send(authed(SERVICES).GET().build()));
    }

    /**
     * Puts {@code s} on your account. Completes once Mojang has it; from then your own player wears it in game too.
     */
    public static CompletableFuture<Profile> wear(Skin s) {
        byte[] png;
        try {
            png = Files.readAllBytes(png(s));
        } catch (IOException e) {
            return CompletableFuture.failedFuture(new SkinException("That skin's file is missing", 0));
        }
        CompletableFuture<Profile> f;
        if (offlineForTests) f = CompletableFuture.completedFuture(new Profile(null, s.slim(), List.of()));
        else {
            String boundary = "EvadeSkin" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (s.slim() ? "slim" : "classic")
                    + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n";
            body.writeBytes(head.getBytes(StandardCharsets.UTF_8));
            body.writeBytes(png);
            body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            f = guard(() -> send(authed(SERVICES + "/skins").header("content-type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build()));
        }
        return f.thenApply(p -> {
            synchronized (SkinLibrary.class) {
                wornId = s.id();
                wornSlim = s.slim();
                wornBy = Minecraft.getInstance().getUser().getProfileId();
                wornNow = true;
                replace(s.id(), Skin::usedNow);
            }
            return p;
        });
    }

    /** Wears cape {@code capeId}, or no cape when it is null. */
    public static CompletableFuture<Profile> cape(String capeId) {
        if (offlineForTests) {
            Profile p = profileForTests != null ? profileForTests : new Profile(null, false, List.of());
            List<Cape> cs = new ArrayList<>();
            for (Cape c : p.capes()) cs.add(new Cape(c.id(), c.alias(), c.url(), c.id().equals(capeId)));
            profileForTests = new Profile(p.skinUrl(), p.slim(), cs);
            return CompletableFuture.completedFuture(profileForTests);
        }
        if (capeId == null) return guard(() -> send(authed(SERVICES + "/capes/active").DELETE().build()));
        if (!capeId.matches("[0-9a-fA-F-]{8,40}")) return CompletableFuture.failedFuture(new SkinException("Unknown cape", 0));
        JsonObject b = new JsonObject();
        b.addProperty("capeId", capeId);
        return guard(() -> send(authed(SERVICES + "/capes/active").header("content-type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(b.toString())).build()));
    }

    /** Downloads a skin image, only ever from Mojang's texture server. */
    public static CompletableFuture<byte[]> download(String url) {
        URI u;
        try {
            u = URI.create(url.replaceFirst("^http://", "https://"));
        } catch (IllegalArgumentException e) {
            return CompletableFuture.failedFuture(new SkinException("Bad skin address", 0));
        }
        if (!"https".equals(u.getScheme()) || !TEXTURE_HOST.equals(u.getHost()))
            return CompletableFuture.failedFuture(new SkinException("Skins are only downloaded from Mojang", 0));
        return HTTP.sendAsync(req(u.toString()).GET().build(), HttpResponse.BodyHandlers.ofByteArray()).thenApply(r -> {
            if (r.statusCode() != 200) throw new SkinException("Mojang's texture server answered " + r.statusCode(), r.statusCode());
            return validate(r.body());
        });
    }

    /** Saves the skin your account wears now (so it's never lost when you try others). Null when it wears the default. */
    public static CompletableFuture<Skin> saveCurrent() {
        return profile().thenCompose(p -> p.skinUrl() == null ? CompletableFuture.completedFuture(null)
                : download(p.skinUrl()).thenApply(png -> {
                    var u = Minecraft.getInstance().getUser();
                    // Mojang re-packs the PNG, so a skin put on from here comes back as other bytes: go by the picture.
                    Skin same = samePicture(png);
                    Skin s = same != null ? same : add(png, (u == null ? "My" : u.getName()) + "'s skin", p.slim());
                    synchronized (SkinLibrary.class) {
                        if (wornId == null || !wornNow) { // what Mojang says beats what was put on here in an earlier session
                            wornId = s.id();
                            wornSlim = s.slim();
                            wornBy = u == null ? null : u.getProfileId();
                            save();
                        }
                    }
                    return s;
                }));
    }

    /** Saves the skin player {@code name} wears (looked up with Mojang). */
    public static CompletableFuture<Skin> importPlayer(String name) {
        String n = name == null ? "" : name.strip();
        if (!n.matches("[A-Za-z0-9_]{1,16}")) return CompletableFuture.failedFuture(new SkinException("That isn't a Minecraft name", 0));
        return MojangNames.lookup(n).exceptionally(e -> { throw new SkinException("Couldn't reach Mojang. Check your connection", 0); })
                .thenCompose(uuid -> {
                    if (uuid == null) throw new SkinException("There's no player called " + n, 404);
                    return HTTP.sendAsync(req("https://sessionserver.mojang.com/session/minecraft/profile/" + SocialState.hex(uuid)).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                }).thenCompose(r -> {
                    if (r.statusCode() != 200) throw new SkinException("Mojang answered " + r.statusCode(), r.statusCode());
                    String[] tex = texturesOf(r.body());
                    if (tex == null) throw new SkinException(n + " wears a default skin", 0);
                    boolean slim = "slim".equals(tex[1]);
                    return download(tex[0]).thenApply(png -> add(png, n, slim));
                });
    }

    /** {skin url, "slim"|null} from a session-server profile, or null when it has no custom skin. */
    public static String[] texturesOf(String profileJson) {
        JsonObject o = JsonParser.parseString(profileJson).getAsJsonObject();
        if (!o.has("properties")) return null;
        for (JsonElement e : o.getAsJsonArray("properties")) {
            JsonObject p = e.getAsJsonObject();
            if (!"textures".equals(str(p, "name"))) continue;
            JsonObject t = JsonParser.parseString(new String(Base64.getDecoder().decode(p.get("value").getAsString()), StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("textures");
            if (t == null || !t.has("SKIN")) return null;
            JsonObject skin = t.getAsJsonObject("SKIN");
            String model = skin.has("metadata") ? str(skin.getAsJsonObject("metadata"), "model") : null;
            return new String[]{str(skin, "url"), model};
        }
        return null;
    }

    /** Plain words for whatever went wrong. */
    public static String message(Throwable t) {
        while (t instanceof CompletionException && t.getCause() != null) t = t.getCause();
        if (t instanceof SkinException s) return s.getMessage();
        if (t instanceof java.net.http.HttpTimeoutException) return "Mojang took too long to answer. Try again";
        if (t instanceof IOException) return "Couldn't reach Mojang. Check your connection";
        return "Something went wrong: " + t.getClass().getSimpleName();
    }

    // ------------------------------------------------------------------ your own player, right away

    /**
     * Your own skin as the game should draw it: the one last put on here, once Mojang has it (other players' skins and
     * a skin you never changed here pass through untouched). Once the game has restarted, a skin the server sends is the
     * newer truth (you may have changed it in the Minecraft Launcher since), so it only fills in where there is none.
     * Nick Hider's skin options still apply on top.
     */
    public static PlayerSkin ownSkin(UUID who, PlayerSkin original) {
        String id = wornId;
        if (id == null || original == null || who == null) return original;
        Minecraft mc = Minecraft.getInstance();
        var u = mc.getUser();
        if (u == null || !who.equals(u.getProfileId()) || (wornBy != null && !who.equals(wornBy))) return original;
        if (!wornNow && original.body() instanceof ClientAsset.DownloadedTexture) return original;
        Identifier tex = wornTexture(id);
        if (tex == null) return original;
        return new PlayerSkin(new ClientAsset.ResourceTexture(tex, tex), original.cape(), original.elytra(),
                wornSlim ? PlayerModelType.SLIM : PlayerModelType.WIDE, original.secure());
    }

    /** Uploads the worn skin's PNG as a texture once (render thread only). */
    private static Identifier wornTexture(String id) {
        if (id.equals(wornTexFor)) return wornTex;
        if (!Minecraft.getInstance().isSameThread()) return null;
        wornTexFor = id;
        Identifier old = wornTex;
        wornTex = null;
        try {
            byte[] b = Files.readAllBytes(dir().resolve(id + ".png"));
            NativeImage img = legacyToModern(NativeImage.read(b));
            Identifier t = Identifier.fromNamespaceAndPath("evade", "skins/worn_" + id.substring(0, 12));
            Minecraft.getInstance().getTextureManager().register(t, new DynamicTexture(() -> "Evade worn skin", img));
            wornTex = t;
        } catch (Throwable e) {
            EvadeClient.LOG.warn("[Evade] Couldn't load the worn skin: {}", e.toString());
        }
        if (old != null && !old.equals(wornTex)) Minecraft.getInstance().getTextureManager().release(old);
        return wornTex;
    }

    /** Turns an old 64 x 32 skin into the 64 x 64 layout (left arm and leg mirrored from the right), as the game does. */
    public static NativeImage legacyToModern(NativeImage img) {
        if (img.getHeight() != 32) return img;
        NativeImage out = new NativeImage(64, 64, true);
        out.copyFrom(img);
        img.close();
        out.fillRect(0, 32, 64, 32, 0);
        // leg: (0,16)-(16,32) -> (16,48); arm: (40,16)-(56,32) -> (32,48), each face mirrored
        int[][] faces = {{4, 16, 4, 4, 20, 48}, {8, 16, 4, 4, 24, 48}, {0, 20, 4, 12, 24, 52}, {4, 20, 4, 12, 20, 52},
                {8, 20, 4, 12, 16, 52}, {12, 20, 4, 12, 28, 52}, {44, 16, 4, 4, 36, 48}, {48, 16, 4, 4, 40, 48},
                {40, 20, 4, 12, 40, 52}, {44, 20, 4, 12, 36, 52}, {48, 20, 4, 12, 32, 52}, {52, 20, 4, 12, 44, 52}};
        for (int[] f : faces)
            for (int y = 0; y < f[3]; y++)
                for (int x = 0; x < f[2]; x++) out.setPixel(f[4] + f[2] - 1 - x, f[5] + y, out.getPixel(f[0] + x, f[1] + y));
        return out;
    }

    /** Whether a skin was put on here this session or before (tests). */
    public static String wornIdForTests() { return wornId; }

    /** Forgets everything loaded (tests). */
    public static synchronized void resetForTests() {
        loaded = false;
        SKINS.clear();
        wornId = null;
        wornBy = null;
        wornNow = false;
        wornTexFor = null;
        wornTex = null;
    }
}
