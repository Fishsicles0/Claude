package com.evadenetwork.discord;

import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.ChannelType;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Automatic #changelog. On every boot it compares each plugin's version (and the Minecraft version) with the last
 * boot. Anything new, updated or removed is posted as one changelog entry, published to servers that follow the
 * channel. Release notes come from the plugin's CHANGELOG.md (a "## 1.57.0" section), from
 * plugins/EvadeDiscord/changelog/&lt;Plugin&gt;.md, or else just the version change.
 * Staff can also post a hand-written entry with /changelog in Discord.
 */
final class Changelog {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH)
            .withZone(ZoneId.of("America/New_York"));
    private final EvadeDiscord plugin;
    private final File file;

    Changelog(EvadeDiscord plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "versions.yml");
    }

    /** What's installed now: plugin name to version, plus "Minecraft". */
    static Map<String, String> installed() {
        Map<String, String> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) m.put(p.getName(), p.getPluginMeta().getVersion());
        m.put("Minecraft", Bukkit.getMinecraftVersion());
        return m;
    }

    /** Call once per boot, when Discord is ready. */
    void onBoot() {
        if (!plugin.getConfig().getBoolean("changelog.auto", true)) return;
        Map<String, String> now = installed();
        YamlConfiguration old = YamlConfiguration.loadConfiguration(file);
        boolean first = !file.exists();
        YamlConfiguration save = new YamlConfiguration();
        now.forEach(save::set);
        try {
            save.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Couldn't save versions.yml: " + e);
        }
        if (first) {
            plugin.getLogger().info("Changelog: first boot, versions recorded. Updates from now on are posted automatically.");
            return;
        }
        List<String> ignore = plugin.getConfig().getStringList("changelog.ignore");
        List<String> lines = new ArrayList<>();
        for (var e : now.entrySet()) {
            if (ignore.stream().anyMatch(i -> i.equalsIgnoreCase(e.getKey()))) continue;
            String was = old.getString(e.getKey());
            if (was == null) {
                lines.add("➕ **" + e.getKey() + "** " + e.getValue() + " added" + notes(e.getKey(), e.getValue()));
            } else if (!was.equals(e.getValue())) {
                lines.add("⬆️ **" + e.getKey() + "** " + was + " → " + e.getValue() + notes(e.getKey(), e.getValue()));
            }
        }
        for (String k : old.getKeys(false)) {
            if (!now.containsKey(k) && ignore.stream().noneMatch(i -> i.equalsIgnoreCase(k))) lines.add("➖ **" + k + "** removed");
        }
        if (!lines.isEmpty()) post("🛠️ Server update", String.join("\n\n", lines), null);
    }

    /** The notes for one version: "## 1.57.0" up to the next "## " heading, from the plugin's own folder or ours. */
    private String notes(String name, String version) {
        for (File f : List.of(new File(plugin.getDataFolder(), "changelog/" + name + ".md"),
                new File(plugin.getDataFolder().getParentFile(), name + "/CHANGELOG.md"))) {
            if (!f.isFile()) continue;
            try {
                List<String> all = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
                StringBuilder sb = new StringBuilder();
                boolean in = false;
                for (String l : all) {
                    if (l.startsWith("## ")) {
                        if (in) break;
                        in = l.substring(3).trim().replaceFirst("^v", "").startsWith(version);
                        continue;
                    }
                    if (in && !l.isBlank()) sb.append('\n').append(l.trim().startsWith("-") ? "•" + l.trim().substring(1) : l.trim());
                }
                if (sb.length() > 0) return sb.length() > 900 ? sb.substring(0, 900) + "…" : sb.toString();
            } catch (IOException ignored) {
            }
        }
        return "";
    }

    /** Posts an entry in #changelog and publishes it to following servers. */
    void post(String title, String body, Consumer<String> reply) {
        TextChannel tc = plugin.channel("changelog");
        if (tc == null) {
            if (reply != null) reply.accept("The changelog channel isn't set up (channels.changelog).");
            return;
        }
        if (body.length() > 4000) body = body.substring(0, 4000) + "…";
        EmbedBuilder e = new EmbedBuilder().setColor(EvadeDiscord.RED).setTitle(title + " · " + DAY.format(Instant.now()))
                .setDescription(body).setFooter("Evade Network · play.evadenetwork.com").setTimestamp(Instant.now());
        tc.sendMessageEmbeds(e.build()).queue(m -> {
            if (tc.getType() == ChannelType.TEXT && tc.isNews()) m.crosspost().queue(null, err -> { });
            if (reply != null) reply.accept("Posted: " + m.getJumpUrl());
        }, err -> {
            if (reply != null) reply.accept("Couldn't post: " + err.getMessage());
        });
    }
}
