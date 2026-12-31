/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** An immutable snapshot of config.yml. */
final class PluginConfig {
    /** Mod name -> setting name -> value. */
    static final class Settings extends LinkedHashMap<String, Map<String, Object>> {}

    record WorldRules(List<String> disabledMods, Settings settings) {}

    final List<String> disabledMods;
    final Settings settings;
    /** Keyed by lower-case world name. */
    final Map<String, WorldRules> worlds;

    final boolean welcomeEnabled;
    final String welcomeTitle;
    final String welcomeText;
    final int welcomeSeconds;
    final String welcomeLevel;

    final boolean legacyRules;
    final long legacyRulesDelayTicks;
    final boolean logJoins;

    /** Injection guard reports: kick the player, log it, and the kick message. */
    final boolean pasteEnabled;
    final long pasteMaxBlocks;
    final int pasteTickMs;
    final boolean pasteLog;

    /** Build check: ask clients to show they run a published build, and log the ones that don't. Never kicks. */
    final boolean buildCheck;
    final boolean buildLog;

    final boolean guardKick;
    final boolean guardLog;
    final String guardKickMessage;

    /** Partner cosmetics (off unless both are set): this server's partner id and key from evadeclient.com. */
    final String partnerId;
    final String partnerKey;
    final String cosmeticsApiUrl;

    PluginConfig(ConfigurationSection c) {
        disabledMods = List.copyOf(c.getStringList("disabled-mods"));
        settings = readSettings(c.getConfigurationSection("settings"));

        Map<String, WorldRules> w = new HashMap<>();
        ConfigurationSection worldsSection = c.getConfigurationSection("worlds");
        if (worldsSection != null) {
            for (Map.Entry<String, Object> entry : worldsSection.getValues(false).entrySet()) {
                if (!(entry.getValue() instanceof ConfigurationSection ws)) continue;
                String world = entry.getKey();
                List<String> mods = ws.isList("disabled-mods") ? List.copyOf(ws.getStringList("disabled-mods")) : null;
                w.put(world.toLowerCase(Locale.ROOT), new WorldRules(mods, readSettings(ws.getConfigurationSection("settings"))));
            }
        }
        worlds = Map.copyOf(w);

        welcomeEnabled = c.getBoolean("welcome.enabled", true);
        welcomeTitle = c.getString("welcome.title", "Evade features enabled");
        welcomeText = c.getString("welcome.text", "");
        welcomeSeconds = Math.max(1, c.getInt("welcome.seconds", 5));
        welcomeLevel = c.getString("welcome.level", "info");

        legacyRules = c.getBoolean("legacy-rules", true);
        legacyRulesDelayTicks = Math.max(1, c.getInt("legacy-rules-delay-ticks", 40));
        logJoins = c.getBoolean("log-joins", true);

        pasteEnabled = c.getBoolean("paste.enabled", true);
        pasteMaxBlocks = Math.max(1, Math.min(50_000_000L, c.getLong("paste.max-blocks", 10_000_000L)));
        pasteTickMs = Math.max(1, Math.min(45, c.getInt("paste.tick-budget-ms", 25)));
        pasteLog = c.getBoolean("paste.log", true);
        buildCheck = c.getBoolean("build-check.enabled", true);
        buildLog = c.getBoolean("build-check.log", true);
        guardKick = c.getBoolean("guard.kick", true);
        guardLog = c.getBoolean("guard.log", true);
        String km = c.getString("guard.kick-message", "Evade Client found a cheat tool on your PC. Remove it to play.");
        guardKickMessage = km == null || km.isBlank() ? "Evade Client found a cheat tool on your PC. Remove it to play." : km;

        String id = c.getString("cosmetics.partner-id", "");
        String key = c.getString("cosmetics.partner-key", "");
        partnerId = id == null || id.isBlank() ? null : id.trim().toLowerCase(Locale.ROOT);
        partnerKey = key == null || key.isBlank() ? null : key.trim();
        String url = c.getString("cosmetics.api-url", "https://evadeclient.com");
        url = url == null || !url.matches("https?://[^\\s]+") ? "https://evadeclient.com" : url.trim();
        cosmeticsApiUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** The disabled-mods list for {@code world} (a world override replaces the global list). */
    List<String> disabledModsFor(String world) {
        WorldRules r = world == null ? null : worlds.get(world.toLowerCase(Locale.ROOT));
        return r != null && r.disabledMods() != null ? r.disabledMods() : disabledMods;
    }

    /** The forced settings for {@code world}: global settings with the world's settings on top. */
    Settings settingsFor(String world) {
        Settings out = new Settings();
        merge(out, settings);
        WorldRules r = world == null ? null : worlds.get(world.toLowerCase(Locale.ROOT));
        if (r != null) merge(out, r.settings());
        return out;
    }

    static void merge(Settings into, Map<String, Map<String, Object>> from) {
        for (Map.Entry<String, Map<String, Object>> e : from.entrySet())
            into.computeIfAbsent(e.getKey(), k -> new LinkedHashMap<>()).putAll(e.getValue());
    }

    private static Settings readSettings(ConfigurationSection s) {
        Settings out = new Settings();
        if (s == null) return out;
        // getValues(false) keeps each key whole, so names with a dot ("1.7 Animations") aren't read as paths.
        for (Map.Entry<String, Object> mod : s.getValues(false).entrySet()) {
            if (!(mod.getValue() instanceof ConfigurationSection ms)) continue;
            Map<String, Object> values = new LinkedHashMap<>();
            for (Map.Entry<String, Object> setting : ms.getValues(false).entrySet()) {
                Object v = setting.getValue();
                if (v instanceof ConfigurationSection cs) v = cs.getValues(false); // {min: x, max: y}
                else if (v instanceof List<?> l) v = new ArrayList<>(l);
                values.put(setting.getKey(), v);
            }
            out.put(mod.getKey(), values);
        }
        return out;
    }
}
