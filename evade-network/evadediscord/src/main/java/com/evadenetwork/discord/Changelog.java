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
import java.util.HashMap;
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
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ENGLISH)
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
        List<String> staffLines = new ArrayList<>();
        for (var e : now.entrySet()) {
            String name = e.getKey(), ver = e.getValue(), was = old.getString(name);
            if (was != null && was.equals(ver)) continue;
            staffLines.add((was == null ? "➕ **" + name + "** " + ver : "⬆️ **" + name + "** " + was + " → " + ver));
            if (ignore.stream().anyMatch(i -> i.equalsIgnoreCase(name))) continue;
            // Players see what changed, in words, not version numbers. Only posted when notes were written.
            Notes n = notes(name, ver, was);
            if (n == null && name.equals("Minecraft")) n = new Notes(null, List.of("The server now runs Minecraft " + ver + "."));
            if (n != null) post(n.title() != null ? n.title() : friendly(name), n.lines(), null);
        }
        for (String k : old.getKeys(false)) if (!now.containsKey(k)) staffLines.add("➖ **" + k + "** removed");
        // The raw version list goes to staff only.
        TextChannel alerts = plugin.channel("alerts");
        if (alerts != null && !staffLines.isEmpty()) alerts.sendMessageEmbeds(new EmbedBuilder().setColor(EvadeDiscord.BLUE)
                .setTitle("🧩 Plugins changed this restart").setDescription(String.join("\n", staffLines)).setTimestamp(Instant.now()).build())
                .queue(null, err -> { });
    }

    private String friendly(String plugin) {
        return this.plugin.getConfig().getString("changelog.names." + plugin, plugin);
    }

    record Notes(String title, List<String> lines) {
    }

    /**
     * Player-facing notes for one version: a "## 1.57.2" or "## 1.57.2 | Title" section, read from CHANGELOG.md inside
     * the plugin's jar, plugins/&lt;Plugin&gt;/CHANGELOG.md, or plugins/EvadeDiscord/changelog/&lt;Plugin&gt;.md.
     * An update that skipped versions (2.0.0 straight to 2.0.3) also gets the notes of the ones in between.
     */
    private Notes notes(String name, String version, String was) {
        List<List<String>> sources = new ArrayList<>();
        for (File f : List.of(new File(plugin.getDataFolder(), "changelog/" + name + ".md"),
                new File(plugin.getDataFolder().getParentFile(), name + "/CHANGELOG.md"))) {
            try {
                if (f.isFile()) sources.add(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8));
            } catch (IOException ignored) {
            }
        }
        Plugin p = Bukkit.getPluginManager().getPlugin(name);
        if (p != null) {
            try (var in = p.getResource("CHANGELOG.md")) {
                if (in != null) sources.add(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
            } catch (IOException ignored) {
            }
        }
        for (List<String> all : sources) {
            Notes n = read(all, version, was);
            if (n != null) return n;
        }
        return null;
    }

    /** The section for a version and, when the file (newest first) also has the version that ran before, everything between them. */
    static Notes read(List<String> all, String version, String was) {
        List<String> order = new ArrayList<>();
        Map<String, Notes> sections = new HashMap<>();
        Notes cur = null;
        for (String l : all) {
            if (l.startsWith("## ")) {
                String head = l.substring(3).trim();
                String v = head.split("[\\s|·]+")[0].replaceFirst("^v", "");
                cur = new Notes(head.contains("|") ? head.substring(head.indexOf('|') + 1).trim() : null, new ArrayList<>());
                order.add(v);
                sections.putIfAbsent(v, cur);
                continue;
            }
            if (cur == null || l.isBlank()) continue;
            String t = l.trim();
            if (t.startsWith("### ")) cur.lines().add("\n**" + t.substring(4).trim() + "**");
            else cur.lines().add("• " + (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ") ? t.substring(2).trim() : t));
        }
        int from = order.indexOf(version);
        if (from < 0) return null;
        int to = was == null ? -1 : order.indexOf(was);
        if (to <= from) to = from + 1; // unknown, or a step back to an older version: only its own notes
        String title = null;
        List<String> lines = new ArrayList<>();
        for (int i = from; i < to; i++) {
            Notes n = sections.get(order.get(i));
            if (n.lines().isEmpty()) continue;
            if (title == null) title = n.title();
            else if (n.title() != null) lines.add("\n**" + n.title() + "**");
            lines.addAll(n.lines());
        }
        return lines.isEmpty() ? null : new Notes(title, lines);
    }

    /** Discord takes 2,000 characters a message: long notes go out as several, always split between lines. */
    static List<String> split(String head, List<String> lines) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder(head);
        for (String l : lines) {
            if (l.length() > 1900) l = l.substring(0, 1900) + "…";
            if (sb.length() + l.length() + 1 > 1990) {
                out.add(sb.toString());
                sb = new StringBuilder(l.stripLeading());
            } else sb.append("\n").append(l);
        }
        out.add(sb.toString());
        return out;
    }

    /** Posts "**Title | 2026-12-15**" and a bullet per line in #changelog, then publishes it to following servers. */
    void post(String title, List<String> lines, Consumer<String> reply) {
        TextChannel tc = plugin.channel("changelog");
        if (tc == null) {
            if (reply != null) reply.accept("The changelog channel isn't set up (channels.changelog).");
            return;
        }
        List<String> bullets = lines.stream().map(l -> l.startsWith("• ") || l.startsWith("\n**") ? l : "• " + l).toList();
        List<String> parts = split("**" + title + " | " + DAY.format(Instant.now()) + "**", bullets);
        for (int i = 0; i < parts.size(); i++) {
            boolean first = i == 0;
            tc.sendMessage(parts.get(i)).allowedMentions(java.util.EnumSet.noneOf(github.scarsz.discordsrv.dependencies.jda.api.entities.Message.MentionType.class))
                    .queue(m -> {
                        if (tc.isNews()) m.crosspost().queue(null, err -> { });
                        if (first && reply != null) reply.accept("Posted: " + m.getJumpUrl());
                    }, err -> {
                        if (first && reply != null) reply.accept("Couldn't post: " + err.getMessage());
                    });
        }
    }
}
