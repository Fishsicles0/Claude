package net.evadeclient.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A one-time heads-up when one of Evade's keys is also used by another installed mod (Simple Voice Chat, Iris and the
 * like), e.g. "World Map and Mute Microphone are both on M". Each clash is mentioned once, the first time the title
 * screen shows after it appears; the Keybinds page keeps showing every clash in red. Clashes with the game's own
 * controls are left to that page (a fresh install has none: Zoom is on Z, Party Ping on R). The notice has a Fix chip
 * that moves Evade's key to a free one; on a fresh install Evade's default keys that another mod uses (Party Ping's R
 * is Iris's Reload shaders) move before the player ever meets the clash.
 * Remembered in {@code config/evade/key-clashes.json}.
 */
public final class KeyClashNotice {
    private KeyClashNotice() {}

    /** At most this many clashes are named in one notice; the rest are counted. */
    private static final int NAMED = 2;
    private static final Set<String> seen = new LinkedHashSet<>();
    private static boolean loaded, checked;

    /** A fresh install (no setup yet): Evade's own default keys that another mod also uses move to free keys. */
    private static boolean freshInstall;

    public static void init() {
        freshInstall = !net.evadeclient.config.MenuState.setupDone();
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (checked || !SafeStart.isTitle(screen) || SafeStart.testing()) return;
            checked = true;
            try {
                if (freshInstall) {
                    List<String> moved = fixDefaults();
                    if (!moved.isEmpty()) EvadeClient.LOG.info("Fresh install: moved Evade keys off other mods' keys: {}", moved);
                }
                check(true);
            } catch (RuntimeException e) {
                EvadeClient.LOG.warn("Key clash check failed", e);
            }
        });
    }

    /**
     * Evade keys that clash with another mod's key, as "Evade key|other key|key name", not yet mentioned. With
     * {@code notify}, shows one notice for them and remembers them.
     */
    public static List<String> check(boolean notify) {
        load();
        List<Keybinds.Binding> all = Keybinds.all();
        List<String> fresh = new ArrayList<>();
        for (Keybinds.Binding evade : all) {
            if (evade.game() || !evade.bound()) continue;
            for (Keybinds.Binding other : all) {
                if (!other.game() || !(other.owner() instanceof KeyMapping kb) || vanilla(kb)) continue;
                if (!Keybinds.clash(evade, other)) continue;
                String id = evade.name() + "|" + other.name() + "|" + evade.keyText();
                if (!seen.contains(id) && !fresh.contains(id)) fresh.add(id);
            }
        }
        // Mods with their own hotkey systems (Litematica, MiniHUD...), which aren't game controls.
        for (String id : ModCompat.hotkeyClashes(all)) if (!seen.contains(id) && !fresh.contains(id)) fresh.add(id);
        if (notify && !fresh.isEmpty()) {
            List<String> named = new ArrayList<>();
            for (int i = 0; i < Math.min(NAMED, fresh.size()); i++) {
                String[] p = fresh.get(i).split("\\|", 3);
                named.add(p[0] + " and " + p[1] + " are both on " + p[2]);
            }
            String more = fresh.size() > NAMED ? " (+" + (fresh.size() - NAMED) + " more)" : "";
            // Fix moves Evade's side of each clash to a free key (the other mod keeps its key).
            List<String> ids = List.copyOf(fresh);
            Notifications.push("Key clash", String.join("; ", named) + more + ".",
                    Notifications.Level.WARN, 15_000, List.of(
                            new Notifications.Action("Keybinds", () -> {
                                var mc = net.minecraft.client.Minecraft.getInstance();
                                mc.setScreen(new net.evadeclient.gui.KeybindsScreen(mc.screen));
                            }),
                            new Notifications.Action("Fix", () -> {
                                List<String> moved = fix(ids);
                                if (!moved.isEmpty()) Notifications.push("Keys moved", String.join(", ", moved), Notifications.Level.SUCCESS, 8000);
                            })));
            seen.addAll(fresh);
            save();
        }
        return fresh;
    }

    /**
     * Moves the Evade side of each clash ({@link #check} ids) to the easiest free key. Returns what moved, as
     * "World map: U".
     */
    public static List<String> fix(List<String> ids) {
        List<Keybinds.Binding> all = Keybinds.all();
        List<String> moved = new ArrayList<>();
        for (String id : ids) {
            String[] p = id.split("\\|", 3);
            for (Keybinds.Binding b : all) {
                if (b.game() || !b.name().equals(p[0]) || !b.keyText().equals(p[2])) continue;
                int free = Keybinds.freeKey(all);
                if (free == Keys.NONE || !Keybinds.rebind(b, free)) break;
                moved.add(b.name() + ": " + Keybinds.comboName(free, b.mods()));
                all = Keybinds.all();
                break;
            }
        }
        return moved;
    }

    /** Fresh install: Evade keys still on their defaults that another mod also uses move to free keys, silently. */
    public static List<String> fixDefaults() {
        List<String> clashing = new ArrayList<>();
        for (String id : check(false)) {
            String name = id.split("\\|", 2)[0];
            for (Keybinds.Binding b : Keybinds.all())
                if (!b.game() && b.name().equals(name) && Keybinds.isDefault(b)) { clashing.add(id); break; }
        }
        return fix(clashing);
    }

    /** A control of the game itself (its categories are in the minecraft namespace). */
    private static boolean vanilla(KeyMapping kb) {
        try {
            return "minecraft".equals(kb.getCategory().id().getNamespace());
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("key-clashes.json");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            JsonElement root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
            // Version 1 files (before the notice had a Fix chip): mention those clashes once more, now with Fix.
            boolean v2 = root.isJsonObject() && root.getAsJsonObject().has("v");
            if (v2 && root.getAsJsonObject().get("seen") instanceof JsonArray a) {
                for (JsonElement e : a) if (e.isJsonPrimitive() && seen.size() < 500) seen.add(e.getAsString());
            }
        } catch (Exception e) {
            EvadeClient.LOG.warn("Couldn't read {}", file(), e);
        }
    }

    private static void save() {
        JsonObject o = new JsonObject();
        JsonArray a = new JsonArray();
        seen.forEach(a::add);
        o.addProperty("v", 2);
        o.add("seen", a);
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
        } catch (Exception e) {
            EvadeClient.LOG.warn("Couldn't save {}", file(), e);
        }
    }
}
