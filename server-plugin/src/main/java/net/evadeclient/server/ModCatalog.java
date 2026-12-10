/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every Evade mod the owner menu can switch off, with its number settings (for limits). Built into the jar from the
 * client's mod list ({@code evade-mods.json}); names in config.yml that aren't in it still show up under "Other".
 */
final class ModCatalog {
    /** A number setting: its range and default as the client has them. */
    record Slider(String name, double min, double max, double def) {}

    record Mod(String name, String category, String description, List<Slider> sliders) {}

    /** Menu categories in the order the Evade menu shows them. */
    static final List<String> CATEGORIES = List.of("Visuals", "HUD", "Controls", "Misc", "Server-facing");

    private final Map<String, Mod> byName = new LinkedHashMap<>();

    static ModCatalog load() {
        ModCatalog c = new ModCatalog();
        try (InputStream in = ModCatalog.class.getResourceAsStream("/evade-mods.json")) {
            if (in != null) {
                JsonElement root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                if (root.isJsonArray()) for (JsonElement e : root.getAsJsonArray()) c.add(e);
            }
        } catch (Exception ignored) {
            // A broken list leaves the menu with only the "Other" names from config.yml.
        }
        // Not a mod of its own in the Evade menu, but servers can switch it off by name (Schematics keeps working).
        c.byName.putIfAbsent("printer", new Mod("Printer", "Misc",
                "The schematic printer: places a loaded schematic's blocks for you. Schematics stay usable for viewing.", List.of()));
        return c;
    }

    private void add(JsonElement e) {
        if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject();
        String name = str(o, "n");
        if (name.isEmpty()) return;
        List<Slider> sliders = new ArrayList<>();
        if (o.has("s") && o.get("s").isJsonArray()) {
            for (JsonElement s : o.getAsJsonArray("s")) {
                if (!s.isJsonArray() || s.getAsJsonArray().size() < 4) continue;
                JsonArray a = s.getAsJsonArray();
                double min = num(a.get(1)), max = num(a.get(2)), def = num(a.get(3));
                if (Double.isNaN(min) || Double.isNaN(max) || max <= min) continue;
                sliders.add(new Slider(a.get(0).getAsString(), min, max, Double.isNaN(def) ? max : def));
            }
        }
        byName.put(name.toLowerCase(Locale.ROOT), new Mod(name, str(o, "c"), str(o, "d"), List.copyOf(sliders)));
    }

    /** The mod called {@code name} (any case), or null. */
    Mod get(String name) {
        return name == null ? null : byName.get(name.toLowerCase(Locale.ROOT));
    }

    /** The mods of one category, in the client's order. */
    List<Mod> in(String category) {
        List<Mod> out = new ArrayList<>();
        for (Mod m : byName.values()) if (m.category().equalsIgnoreCase(category)) out.add(m);
        return Collections.unmodifiableList(out);
    }

    int size() {
        return byName.size();
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static double num(JsonElement e) {
        try {
            return e.isJsonPrimitive() ? Double.parseDouble(e.getAsString()) : Double.NaN;
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }
}
