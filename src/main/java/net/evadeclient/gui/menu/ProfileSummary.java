package net.evadeclient.gui.menu;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.Module;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a saved profile holds, read from its file for the Profiles page: how many mods it switches on, its HUD
 * widgets (with where they sit, for the card's thumbnail) and how many mod keys it binds. Cached per profile until its file changes (the active profile's file is rewritten on every save).
 */
public final class ProfileSummary {
    /** A HUD widget's box in the profile, as fractions of the screen (0..1). */
    public record Box(float x1, float y1, float x2, float y2) {}

    public record Info(int modsOn, int hudOn, int keysSet, int changed, List<Box> boxes) {
        /** The card's one-line summary, e.g. "18 mods on · 6 HUD widgets · 3 keys bound · 41 settings changed". */
        public String line() {
            List<String> parts = new ArrayList<>();
            parts.add(net.evadeclient.util.Lang.fmt(modsOn == 1 ? "{0} mod on" : "{0} mods on", modsOn));
            parts.add(net.evadeclient.util.Lang.fmt(hudOn == 1 ? "{0} HUD widget" : "{0} HUD widgets", hudOn));
            if (keysSet > 0) parts.add(net.evadeclient.util.Lang.fmt(keysSet == 1 ? "{0} key bound" : "{0} keys bound", keysSet));
            parts.add(changed == 0 ? net.evadeclient.util.Lang.tr("Evade’s default settings")
                    : net.evadeclient.util.Lang.fmt(changed == 1 ? "{0} setting changed" : "{0} settings changed", changed));
            return String.join("  ·  ", parts);
        }
    }

    private record Cached(long stamp, Info info) {}

    private static final Map<String, Cached> CACHE = new HashMap<>();

    private ProfileSummary() {}

    /** The summary of profile {@code name}, or null when its file can't be read. */
    public static Info of(String name) {
        var profiles = EvadeClient.profiles;
        if (profiles == null) return null;
        Path f = profiles.file(name);
        long stamp;
        try {
            stamp = Files.getLastModifiedTime(f).toMillis() ^ Files.size(f);
        } catch (Exception e) {
            return null;
        }
        Cached c = CACHE.get(name);
        if (c != null && c.stamp == stamp) return c.info;
        Info info;
        try {
            info = read(JsonParser.parseString(Files.readString(f)).getAsJsonObject());
        } catch (Exception e) {
            info = null;
        }
        CACHE.put(name, new Cached(stamp, info));
        return info;
    }

    /** Reads a profile's config JSON (the format {@code ConfigManager.serialize} writes). */
    static Info read(JsonObject root) {
        int mods = 0, hud = 0, keys = 0, changed = 0;
        List<Box> boxes = new ArrayList<>();
        var mc = net.minecraft.client.Minecraft.getInstance();
        float k = net.evadeclient.hud.Hud.scale();
        int sw = Math.max(1, Math.round(mc.getWindow().getGuiScaledWidth() / k)), sh = Math.max(1, Math.round(mc.getWindow().getGuiScaledHeight() / k));
        for (Module m : EvadeClient.modules.all()) {
            JsonElement e = root.get(m.getName());
            if (e == null || !e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            boolean on = o.has("enabled") && o.get("enabled").getAsBoolean();
            if (m.getCategory() == net.evadeclient.module.Category.CLIENT) on = false;
            if (on && m instanceof HudElementModule h) {
                hud++;
                if (o.has("x") && o.has("y")) {
                    // Never bigger than the screen it is a picture of (a widget can be, in a tiny window).
                    int w = Math.clamp(h.scaledWidth(), 4, Math.max(4, sw)), ht = Math.clamp(h.scaledHeight(), 4, Math.max(4, sh));
                    int x = o.get("x").getAsInt(), y = o.get("y").getAsInt();
                    int rx = x == HudElementModule.CENTER ? (sw - w) / 2 : x < 0 ? sw + x + 1 - w : x;
                    int ry = y < 0 ? sh + y + 1 - ht : y;
                    rx = Math.max(0, Math.min(sw - w, rx));
                    ry = Math.max(0, Math.min(sh - ht, ry));
                    boxes.add(new Box(rx / (float) sw, ry / (float) sh, (rx + w) / (float) sw, (ry + ht) / (float) sh));
                }
            } else if (on && m.isVisible()) {
                mods++;
            }
            try { if (o.has("key") && net.evadeclient.util.Keys.fromStored(o.get("key").getAsInt()) != net.evadeclient.util.Keys.NONE) keys++; } catch (RuntimeException ignored) { }
            if (o.has("settings") && o.get("settings").isJsonObject()) {
                JsonObject s = o.getAsJsonObject("settings");
                for (var st : m.getSettings()) {
                    if (st.isHidden() || st instanceof net.evadeclient.setting.KeySetting) continue;
                    JsonElement v = s.get(st.getName());
                    if (v != null && !st.isDefaultJson(v)) changed++;
                }
            }
        }
        return new Info(mods, hud, keys, changed, boxes);
    }
}
