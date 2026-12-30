package net.evadeclient.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.util.Notifications;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * Your own cosmetics: what you own (evadeclient.com says, via GET /me), what you wear and up to six saved outfits
 * (config/evade/wardrobe.json). Free items (price 0: every cape) are everyone's, with no account or purchase check;
 * anything else is owned only once the backend says so. GET /me is asked on world join, when the Wardrobe opens and
 * after a code is redeemed or an item is equipped, never on a timer, and only while the Cosmetics mod is on. Test mode (the JVM flag
 * {@code -Devade.cosmetics.test=true}, and the in-game tests) owns every bundled item locally so each can be previewed;
 * it never tells the server anything it didn't already allow.
 */
public final class Wardrobe {
    public static final int OUTFITS = 6;
    /** Two refreshes within this are one (world join and the module's enable land together). */
    private static final long DEDUPE_MS = 5_000;
    /** While the account sign-in is still running: retry /me this often, a few times. */
    private static final long SIGN_IN_RETRY_MS = 15_000;
    private static final int SIGN_IN_RETRIES = 4;

    public record Outfit(String name, Loadout loadout) {}

    private static volatile Set<String> owned = Set.of();
    private static volatile Loadout equipped = Loadout.EMPTY;
    private static final Outfit[] outfits = new Outfit[OUTFITS];
    private static volatile boolean testMode = Boolean.getBoolean("evade.cosmetics.test");
    private static volatile String status = "Not signed in";
    private static volatile long lastRefresh;
    private static volatile boolean refreshing, loaded;
    private static volatile long retryAt;
    private static volatile int retries, pendingSyncs;
    /** A refresh was asked for while one was running: its answer may be older than your last change, so ask again. */
    private static boolean refreshAgain;
    /**
     * Slots you changed that evadeclient.com hasn't confirmed yet (picked while signed out, or while it couldn't be
     * reached). A GET /me never puts those back to the old item: they are sent instead. Render thread; kept in
     * wardrobe.json for the account that made them.
     */
    private static final EnumSet<Slot> unsent = EnumSet.noneOf(Slot.class);
    private static String unsentBy = "";

    private static String account() {
        var id = Minecraft.getInstance().getUser().getProfileId();
        return id == null ? "" : id.toString();
    }

    /** Test hook: the slots still to be sent. */
    public static Set<Slot> unsentForTest() { return EnumSet.copyOf(unsent); }

    private Wardrobe() {}

    public static boolean testMode() { return testMode; }

    /** Test hook (and the dev flag): own every bundled item locally. */
    public static void setTestMode(boolean on) { testMode = on; }

    public static String status() { return testMode ? "Test mode: every starter item is unlocked on this PC" : status; }

    public static boolean owns(String id) {
        if (id == null) return false;
        CosmeticItem it = CosmeticsCatalog.get(id);
        if (it != null && it.free()) return true;
        if (testMode && it != null && it.bundled) return true;
        return owned.contains(id);
    }

    public static Set<String> owned() { return Collections.unmodifiableSet(owned); }

    public static Loadout equipped() { return equipped; }

    /** What to draw on you: what you wear, owned items only. */
    public static Loadout renderLoadout() {
        Loadout l = equipped;
        if (l.isEmpty()) return l;
        for (var e : l.all().entrySet()) {
            if (!owns(e.getValue().id())) l = l.with(e.getKey(), null);
        }
        return l;
    }

    public static Outfit outfit(int i) { return i >= 0 && i < OUTFITS ? outfits[i] : null; }

    // ------------------------------------------------------------------ changes

    /** Wear {@code id} in {@code slot} (null takes it off), {@code color} RGB or -1, made the way it was made. */
    public static boolean equip(Slot slot, String id, int color) { return equip(slot, id, color, CosmeticFinish.STANDARD); }

    /** The same with a {@code finish} (matte, metallic...). Owned items only. Render thread. */
    public static boolean equip(Slot slot, String id, int color, CosmeticFinish finish) {
        if (id != null) {
            CosmeticItem it = CosmeticsCatalog.get(id);
            if (it == null || it.slot != slot || !owns(id)) return false;
            if (!it.colourable) color = -1;
        }
        equipped = equipped.with(slot, id == null ? null : new Loadout.Worn(id, color, finish));
        sync(slot, equipped.get(slot));
        save();
        return true;
    }

    /** Wears a whole loadout (an outfit), slot by slot; items you don't own are skipped. */
    public static void wear(Loadout l) {
        for (Slot s : Slot.values()) {
            Loadout.Worn w = l.get(s), now = equipped.get(s);
            if (w != null && !owns(w.id())) continue;
            if (w == null ? now == null : w.equals(now)) continue;
            equipped = equipped.with(s, w);
            sync(s, w);
        }
        save();
    }

    /** What "Take off all" last took off, so one more press can put it back; null when there is nothing to put back. */
    private static Loadout takenOff;

    /** Takes off every cosmetic you wear in one go (remembered for {@link #putBack}). Returns how many came off. */
    public static int takeOffAll() {
        Loadout was = equipped;
        if (was.isEmpty()) return 0;
        wear(Loadout.EMPTY);
        takenOff = was;
        return was.all().size();
    }

    /** What {@link #takeOffAll} took off, while you still wear nothing (else null). */
    public static Loadout takenOff() { return equipped.isEmpty() ? takenOff : null; }

    /** Wears again what {@link #takeOffAll} took off, if you haven't put anything on since. */
    public static boolean putBack() {
        Loadout l = takenOff();
        if (l == null) return false;
        wear(l);
        takenOff = null;
        return true;
    }

    /**
     * Keeps {@code look} as an outfit: in the slot that already has this name, else the first empty one. Returns
     * whether there was room.
     */
    public static boolean keepOutfit(String name, Loadout look) {
        String n = name.length() > 24 ? name.substring(0, 24) : name;
        int at = -1;
        for (int i = 0; i < OUTFITS; i++) if (outfits[i] != null && outfits[i].name().equals(n)) { at = i; break; }
        for (int i = 0; i < OUTFITS && at < 0; i++) if (outfits[i] == null) at = i;
        if (at < 0) return false;
        outfits[at] = new Outfit(n, look);
        save();
        return true;
    }

    public static void saveOutfit(int i, String name) {
        if (i < 0 || i >= OUTFITS) return;
        outfits[i] = new Outfit(name == null || name.isBlank() ? "Outfit " + (i + 1) : name, equipped);
        save();
    }

    public static void clearOutfit(int i) {
        if (i < 0 || i >= OUTFITS) return;
        outfits[i] = null;
        save();
    }

    /**
     * Tells evadeclient.com (others see it from there), then asks /me once the last change of a batch has landed.
     * Test mode keeps it on this PC.
     */
    private static void sync(Slot slot, Loadout.Worn sent) {
        if (testMode) return;
        unsent.add(slot);
        unsentBy = account();
        if (!CosmeticsApi.signedIn() || !CosmeticsEngine.allowed()) return;
        pendingSyncs++;
        (sent == null ? CosmeticsApi.equip(slot, null, -1) : CosmeticsApi.equip(slot, sent.id(), sent.color(), sent.finish())).whenComplete((r, err) -> Minecraft.getInstance().execute(() -> {
            pendingSyncs--;
            // Confirmed, or refused for good (not "sign in first" or "slow down"): nothing left to send for it.
            if ((err == null || refused(err)) && java.util.Objects.equals(equipped.get(slot), sent) && unsent.remove(slot)) save();
            if (err != null) Notifications.push("Wardrobe", "Couldn't save on evadeclient.com: " + CosmeticsApi.reason(err), false);
            else if (pendingSyncs == 0) refresh(true);
        }));
    }

    /** Whether evadeclient.com said no to this item (it would say so every time). */
    private static boolean refused(Throwable t) {
        while (t.getCause() != null && !(t instanceof CosmeticsApi.ApiException)) t = t.getCause();
        return t instanceof CosmeticsApi.ApiException a && a.status >= 400 && a.status < 500 && a.status != 401 && a.status != 408 && a.status != 429;
    }

    // ------------------------------------------------------------------ backend

    /**
     * Asks evadeclient.com what you own and wear, only while the Cosmetics mod is on. Called on world join, when the
     * Wardrobe opens, after a redeem or an equip ({@code force}: even right after another one), never on a timer.
     * Render thread.
     */
    public static void refresh(boolean force) {
        if (!CosmeticsEngine.allowed()) return;
        long now = System.currentTimeMillis();
        if (refreshing) { refreshAgain |= force; return; }
        if (!force && now - lastRefresh < DEDUPE_MS) return;
        refreshing = true;
        lastRefresh = now;
        retryAt = 0;
        if (!CosmeticsApi.signedIn()) status = "Signing in…";
        CosmeticsApi.me().whenComplete((r, err) -> Minecraft.getInstance().execute(() -> {
            refreshing = false;
            boolean stale = refreshAgain;
            refreshAgain = false;
            if (stale && err == null) { refresh(true); return; }
            if (err != null) {
                status = CosmeticsApi.reason(err);
                // The sign-in /me started is still running: ask again shortly, a few times, then wait for the next trigger.
                if (status.startsWith("Signing in") && retries < SIGN_IN_RETRIES) { retries++; retryAt = System.currentTimeMillis() + SIGN_IN_RETRY_MS; }
                return;
            }
            retries = 0;
            applyMe(r);
        }));
    }

    /** Every second from the module: only finishes a refresh that was waiting for the sign-in. Render thread. */
    public static void tick() {
        if (retryAt != 0 && System.currentTimeMillis() >= retryAt) { retryAt = 0; refresh(true); }
    }

    /** Test hook: whether a refresh is waiting for the sign-in, and when the last one went out. */
    public static long lastRefreshForTest() { return lastRefresh; }

    /** Applies a GET /me answer: {owned: [ids], equipped: {SLOT: {id, color?}}}. */
    public static void applyMe(JsonObject r) {
        Set<String> o = new HashSet<>();
        if (r.has("owned") && r.get("owned").isJsonArray()) for (JsonElement e : r.getAsJsonArray("owned")) if (e.isJsonPrimitive()) o.add(e.getAsString());
        owned = Set.copyOf(o);
        if (r.has("equipped")) {
            Loadout server = Loadout.fromJson(r.get("equipped"));
            if (!testMode) {
                if (!unsentBy.equals(account())) unsent.clear(); // another account's picks
                Loadout mine = equipped;
                for (Slot s : unsent) server = server.with(s, mine.get(s));
                equipped = server;
                if (pendingSyncs == 0) for (Slot s : EnumSet.copyOf(unsent)) {
                    Loadout.Worn w = mine.get(s);
                    if (w != null && !owns(w.id())) { unsent.remove(s); equipped = equipped.with(s, null); continue; }
                    sync(s, w);
                }
            }
        }
        applyLauncherQueue(true);
        status = o.isEmpty() ? "Signed in: nothing owned yet" : "Signed in: " + o.size() + (o.size() == 1 ? " item" : " items") + " owned";
        save();
    }

    // ------------------------------------------------------------------ file

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("wardrobe.json");
    }

    public static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.isRegularFile(f)) return;
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            equipped = Loadout.fromJson(o.get("equipped"));
            if (o.has("unsent") && o.get("unsent").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("unsent")) {
                    Slot s = Slot.parse(e.getAsString());
                    if (s != null) unsent.add(s);
                }
                unsentBy = o.has("unsentBy") ? o.get("unsentBy").getAsString() : "";
            }
            if (o.has("outfits") && o.get("outfits").isJsonArray()) {
                JsonArray a = o.getAsJsonArray("outfits");
                for (int i = 0; i < OUTFITS && i < a.size(); i++) {
                    if (!a.get(i).isJsonObject()) continue;
                    JsonObject of = a.get(i).getAsJsonObject();
                    String name = of.has("name") ? of.get("name").getAsString() : "Outfit " + (i + 1);
                    outfits[i] = new Outfit(name.length() > 24 ? name.substring(0, 24) : name, Loadout.fromJson(of.get("loadout")));
                }
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("Wardrobe: couldn't read wardrobe.json ({}), starting fresh", e.toString());
        }
        // a look picked in the Evade Launcher shows at once; it is saved to evadeclient.com once you're signed in
        applyLauncherQueue(false);
    }

    // ------------------------------------------------------------------ the launcher's Cosmetics page

    /** Older than this, a look the launcher queued is dropped instead of worn. */
    private static final long QUEUE_MAX_AGE_MS = 30L * 24 * 3600 * 1000;

    static Path queueFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("wardrobe-queue.json");
    }

    /**
     * Wears what the Evade Launcher's Cosmetics page queued in config/evade/wardrobe-queue.json:
     * {@code {"at": <ms>, "wear": {SLOT: {id, color?}}, "clear": [SLOT]}}. Before sign-in ({@code commit} false) it
     * only changes what you see on this PC; after a GET /me ({@code commit} true) each slot is saved like a Wardrobe
     * click and the file is removed once every item in it was known. An item the catalogue doesn't know yet (a
     * site-hosted one still downloading) keeps the file for the next /me.
     */
    static void applyLauncherQueue(boolean commit) {
        Path f = queueFile();
        if (!Files.isRegularFile(f)) return;
        try {
            JsonObject q = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            long at = q.has("at") ? q.get("at").getAsLong() : 0;
            if (System.currentTimeMillis() - at > QUEUE_MAX_AGE_MS) { Files.deleteIfExists(f); return; }
            Loadout wear = Loadout.fromJson(q.get("wear"));
            boolean all = true;
            Loadout next = equipped;
            for (var e : wear.all().entrySet()) {
                CosmeticItem it = CosmeticsCatalog.get(e.getValue().id());
                if (it == null) { all = false; continue; }
                if (it.slot != e.getKey() || !owns(it.id)) continue;
                next = next.with(e.getKey(), new Loadout.Worn(it.id, it.colourable ? e.getValue().color() : -1, e.getValue().finish()));
            }
            if (q.has("clear") && q.get("clear").isJsonArray()) {
                for (JsonElement c : q.getAsJsonArray("clear")) {
                    Slot s = c.isJsonPrimitive() ? Slot.parse(c.getAsString()) : null;
                    if (s != null) next = next.with(s, null);
                }
            }
            if (!commit) { equipped = next; return; }
            Loadout now = equipped;
            for (Slot s : Slot.values()) {
                Loadout.Worn w = next.get(s), was = now.get(s);
                if (w == null ? was == null : w.equals(was)) continue;
                equipped = equipped.with(s, w);
                sync(s, w);
            }
            save();
            if (all) Files.deleteIfExists(f);
        } catch (Exception e) {
            EvadeClient.LOG.warn("Wardrobe: couldn't read the launcher's wardrobe-queue.json ({}), ignoring it", e.toString());
            try { Files.deleteIfExists(f); } catch (Exception ignored) { }
        }
    }

    private static void save() {
        JsonObject o = new JsonObject();
        o.add("equipped", equipped.toJson());
        if (!unsent.isEmpty()) {
            JsonArray u = new JsonArray();
            for (Slot s : unsent) u.add(s.name());
            o.add("unsent", u);
            o.addProperty("unsentBy", unsentBy);
        }
        JsonArray a = new JsonArray();
        for (Outfit of : outfits) {
            if (of == null) { a.add(JsonNull.INSTANCE); continue; }
            JsonObject j = new JsonObject();
            j.addProperty("name", of.name());
            j.add("loadout", of.loadout().toJson());
            a.add(j);
        }
        o.add("outfits", a);
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling("wardrobe.json.tmp");
            Files.writeString(tmp, o.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            EvadeClient.LOG.warn("Wardrobe: couldn't save", e);
        }
    }

    /** Test hook: start from nothing worn and no outfits (file included). */
    public static void resetForTest() {
        equipped = Loadout.EMPTY;
        takenOff = null;
        unsent.clear();
        java.util.Arrays.fill(outfits, null);
        save();
    }
}
