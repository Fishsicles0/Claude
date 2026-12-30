package net.evadeclient.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Small menu-wide state that belongs to this PC rather than to a profile: pinned mods, whether the first-run
 * setup has been shown, and a performance tune waiting for the next world. Saved in {@code config/evade/menu.json}.
 * Profiles and share codes never carry it.
 */
public final class MenuState {
    private static final Set<String> pinned = new LinkedHashSet<>();
    private static boolean setupDone;
    private static boolean tunePending;
    /** One-time hints already shown (e.g. the HUD editor's "Press ? for shortcuts"). */
    private static final Set<String> hintsSeen = new LinkedHashSet<>();
    /** Every mod the player's menu has known, so mods added by an update can carry a New badge until looked at. */
    private static final Set<String> known = new LinkedHashSet<>();
    /** Addresses of the servers starred in the Servers list (they stay on top). */
    private static final Set<String> favServers = new LinkedHashSet<>();
    private static boolean knownLoaded;
    private static boolean loaded;

    private MenuState() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("menu.json");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (!Files.exists(f)) return;
        try {
            JsonElement root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
            if (!root.isJsonObject()) return;
            JsonObject o = root.getAsJsonObject();
            JsonElement p = o.get("pinned");
            if (p != null && p.isJsonArray()) {
                for (JsonElement e : p.getAsJsonArray()) {
                    if (e.isJsonPrimitive() && pinned.size() < 200) pinned.add(e.getAsString());
                }
            }
            setupDone = ConfigManager.bool(o.get("setupDone"), false);
            tunePending = ConfigManager.bool(o.get("tunePending"), false);
            JsonElement kn = o.get("knownMods");
            if (kn != null && kn.isJsonArray()) {
                knownLoaded = true;
                for (JsonElement e : kn.getAsJsonArray()) if (e.isJsonPrimitive() && known.size() < 1000) known.add(e.getAsString());
            }
            JsonElement fs = o.get("favouriteServers");
            if (fs != null && fs.isJsonArray()) {
                for (JsonElement e : fs.getAsJsonArray()) if (e.isJsonPrimitive() && favServers.size() < 500) favServers.add(e.getAsString());
            }
            JsonElement h = o.get("hintsSeen");
            if (h != null && h.isJsonArray()) {
                for (JsonElement e : h.getAsJsonArray()) if (e.isJsonPrimitive() && hintsSeen.size() < 64) hintsSeen.add(e.getAsString());
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("Couldn't read {}; starting with no pinned mods", f, e);
        }
    }

    private static void save() {
        JsonObject o = new JsonObject();
        JsonArray p = new JsonArray();
        pinned.forEach(p::add);
        o.add("pinned", p);
        o.addProperty("setupDone", setupDone);
        o.addProperty("tunePending", tunePending);
        JsonArray h = new JsonArray();
        hintsSeen.forEach(h::add);
        o.add("hintsSeen", h);
        JsonArray fs = new JsonArray();
        favServers.forEach(fs::add);
        o.add("favouriteServers", fs);
        if (knownLoaded) {
            JsonArray kn = new JsonArray();
            known.forEach(kn::add);
            o.add("knownMods", kn);
        }
        try {
            ConfigManager.writeAtomic(file(), ConfigManager.pretty(o));
        } catch (Exception e) {
            EvadeClient.LOG.warn("Couldn't save {}", file(), e);
        }
    }

    // ------------------------------------------------------------------ favourite servers

    /** Whether the server at {@code address} is starred in the Servers list. */
    public static boolean isFavouriteServer(String address) {
        load();
        return address != null && favServers.contains(address.toLowerCase(java.util.Locale.ROOT));
    }

    /** Stars or unstars the server at {@code address}; returns whether it is a favourite now. */
    public static boolean toggleFavouriteServer(String address) {
        load();
        if (address == null) return false;
        String a = address.toLowerCase(java.util.Locale.ROOT);
        boolean on = !favServers.remove(a);
        if (on) favServers.add(a);
        save();
        return on;
    }

    // ------------------------------------------------------------------ new mods

    /**
     * Whether {@code m} arrived with an update the player hasn't looked at yet (New badge in the menu). The first
     * time this runs (a fresh install, or the first version with badges) every mod counts as known, so only mods
     * added later ever show as new.
     */
    public static boolean isNew(Module m) {
        load();
        if (m == null) return false;
        if (!knownLoaded) {
            knownLoaded = true;
            if (EvadeClient.modules != null) for (Module x : EvadeClient.modules.all()) known.add(x.getName());
            save();
            return false;
        }
        return !known.contains(m.getName());
    }

    /** The player has looked at {@code m} (opened its page or switched it): its New badge goes. */
    public static void markSeen(Module m) {
        if (m == null || !isNew(m)) return;
        known.add(m.getName());
        save();
    }

    /** Test hook: forget that {@code m} was ever seen, as if an update had just added it. */
    public static void forgetForTest(Module m) {
        isNew(m);
        known.remove(m.getName());
    }

    // ------------------------------------------------------------------ pinned mods

    private static int pinVersion;

    /** Goes up each time a mod is pinned or unpinned, so the menu knows when to lay its list out again. */
    public static int pinVersion() { return pinVersion; }

    public static boolean isPinned(Module m) {
        load();
        return m != null && pinned.contains(m.getName());
    }

    /** Pin or unpin {@code m}; returns whether it is pinned now. */
    public static boolean togglePin(Module m) {
        load();
        if (m == null) return false;
        pinVersion++;
        boolean now = !pinned.remove(m.getName());
        if (now) pinned.add(m.getName());
        save();
        return now;
    }

    public static void setPinned(Module m, boolean pin) {
        if (isPinned(m) != pin) togglePin(m);
    }

    /** The pinned mods that exist, in the order they were pinned (the quick toggle wheel's order). */
    public static java.util.List<Module> pinnedModules() {
        load();
        java.util.List<Module> out = new java.util.ArrayList<>();
        if (EvadeClient.modules == null) return out;
        for (String name : pinned) {
            for (Module m : EvadeClient.modules.all()) if (m.getName().equals(name)) { out.add(m); break; }
        }
        return out;
    }

    /** How many mods are pinned (names of mods that no longer exist are not counted). */
    public static int pinnedCount() {
        load();
        int n = 0;
        if (EvadeClient.modules != null) for (Module m : EvadeClient.modules.all()) if (pinned.contains(m.getName())) n++;
        return n;
    }

    // ------------------------------------------------------------------ first run

    public static boolean setupDone() {
        load();
        return setupDone;
    }

    public static void setSetupDone(boolean done) {
        load();
        if (setupDone == done) return;
        setupDone = done;
        save();
    }

    /** "Tune for my PC" was picked outside a world: the benchmark runs once the next world has loaded. */
    public static boolean tunePending() {
        load();
        return tunePending;
    }

    public static void setTunePending(boolean pending) {
        load();
        if (tunePending == pending) return;
        tunePending = pending;
        save();
    }

    /** Whether the player has ever looked at the Evade menu's mod list. */
    public static boolean menuOpened() {
        load();
        return knownLoaded;
    }

    /** The menu was opened: from now on every mod it has is a known one ({@link #isNew}). */
    public static void markMenuOpened() {
        load();
        if (!knownLoaded && EvadeClient.modules != null) isNew(EvadeClient.modules.all().iterator().next());
    }

    /** Test hook: as if the menu was never opened and its hint never shown; run the result to put it back. */
    public static Runnable neverOpenedForTest() {
        load();
        boolean was = knownLoaded, hint = hintsSeen.contains("menuKey");
        knownLoaded = false;
        hintsSeen.remove("menuKey");
        return () -> { knownLoaded = was; if (hint) hintsSeen.add("menuKey"); else hintsSeen.remove("menuKey"); save(); };
    }

    // ------------------------------------------------------------------ one-time hints

    /** Whether the one-time hint {@code id} has been shown on this PC. */
    public static boolean hintSeen(String id) {
        load();
        return hintsSeen.contains(id);
    }

    /** Remember that hint {@code id} was shown (it won't show again). */
    public static void markHintSeen(String id) {
        load();
        if (hintsSeen.add(id)) save();
    }
}
