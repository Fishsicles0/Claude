package com.evadenetwork.discord;

import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Emoji;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.ButtonClickEvent;
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.ActionRow;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.Button;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.metadata.MetadataValue;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/**
 * Community extras: Discord polls with buttons, /staff (who's on duty), /leaderboard from a stats cache, daily peak
 * players, and a weekly recap post every Sunday 8 PM ET. Stats are cached from online players (every 5 minutes and
 * on quit), so nothing reads player files from disk.
 */
final class Community extends ListenerAdapter implements Listener {
    static final ZoneId ET = ZoneId.of("America/New_York");
    private static final String[] NUM = {"1️⃣", "2️⃣", "3️⃣", "4️⃣", "5️⃣"};

    private final EvadeDiscord plugin;
    private final File statsFile, pollsFile;
    private final YamlConfiguration stats, polls;

    Community(EvadeDiscord plugin) {
        this.plugin = plugin;
        statsFile = new File(plugin.getDataFolder(), "stats.yml");
        pollsFile = new File(plugin.getDataFolder(), "polls.yml");
        stats = YamlConfiguration.loadConfiguration(statsFile);
        polls = YamlConfiguration.loadConfiguration(pollsFile);
    }

    private static void save(YamlConfiguration y, File f) {
        try {
            synchronized (y) {
                y.save(f);
            }
        } catch (IOException ignored) {
        }
    }

    // ------------------------------------------------------------------ stats cache (main thread)

    void record(Player p) {
        String k = "players." + p.getUniqueId();
        synchronized (stats) {
            stats.set(k + ".name", p.getName());
            stats.set(k + ".play", p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L);   // seconds
            stats.set(k + ".kills", p.getStatistic(Statistic.PLAYER_KILLS));
            stats.set(k + ".deaths", p.getStatistic(Statistic.DEATHS));
            if (!stats.contains(k + ".first")) stats.set(k + ".first", p.getFirstPlayed());
        }
    }

    /** Every 5 minutes on the main thread: cache online players' stats, track today's peak. */
    void every5() {
        for (Player p : Bukkit.getOnlinePlayers()) record(p);
        synchronized (stats) { // the first week starts from whatever we have
            if (!stats.contains("week-start") && stats.getConfigurationSection("players") != null) {
                for (String id : stats.getConfigurationSection("players").getKeys(false))
                    stats.set("week-start." + id, stats.getConfigurationSection("players." + id).getValues(false));
            }
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> save(stats, statsFile));
    }

    /** Every 20 s from the status sampler (main thread). */
    void peak(int online) {
        String day = ZonedDateTime.now(ET).toLocalDate().toString();
        synchronized (stats) {
            if (online > stats.getInt("peaks." + day, 0)) stats.set("peaks." + day, online);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        record(e.getPlayer());
    }

    private record Row(String name, long play, long kills, long deaths, long first) {
    }

    private List<Row> rows(String base) {
        List<Row> out = new ArrayList<>();
        synchronized (stats) {
            ConfigurationSection s = stats.getConfigurationSection(base);
            if (s == null) return out;
            for (String id : s.getKeys(false)) {
                ConfigurationSection r = s.getConfigurationSection(id);
                if (r != null) out.add(new Row(r.getString("name", "?"), r.getLong("play"), r.getLong("kills"), r.getLong("deaths"), r.getLong("first")));
            }
        }
        return out;
    }

    private static String top(List<Row> rows, ToLongFunction<Row> by, java.util.function.Function<Row, String> show, int n) {
        List<Row> sorted = rows.stream().filter(r -> by.applyAsLong(r) > 0).sorted(Comparator.comparingLong(by).reversed()).limit(n).toList();
        if (sorted.isEmpty()) return "*nobody yet*";
        StringBuilder sb = new StringBuilder();
        String[] medal = {"🥇", "🥈", "🥉"};
        for (int i = 0; i < sorted.size(); i++) {
            sb.append(i < 3 ? medal[i] : "`" + (i + 1) + ".`").append(' ').append(EvadeDiscord.md(sorted.get(i).name())).append(" · ")
                    .append(show.apply(sorted.get(i))).append('\n');
        }
        return sb.toString();
    }

    MessageEmbed leaderboard() {
        List<Row> all = rows("players");
        return new EmbedBuilder().setColor(EvadeDiscord.GOLD).setTitle("🏆 Evade Network leaderboards")
                .addField("Kills", top(all, Row::kills, r -> r.kills() + " kills", 10), true)
                .addField("Playtime", top(all, Row::play, r -> EvadeDiscord.duration(r.play() * 1000), 10), true)
                .setFooter("All realms combined · updated every 5 minutes · in game: /stats top").build();
    }

    // ------------------------------------------------------------------ weekly recap

    /** Checked every minute (async): Sunday 20:00 ET, once a week. */
    void maybeRecap() {
        ZonedDateTime now = ZonedDateTime.now(ET);
        if (now.getDayOfWeek() != DayOfWeek.SUNDAY || now.getHour() != 20) return;
        String week = now.get(IsoFields.WEEK_BASED_YEAR) + "-W" + now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        synchronized (stats) {
            if (week.equals(stats.getString("recap.last"))) return;
            stats.set("recap.last", week);
        }
        recap(true);
    }

    /** Posts the week's recap in #showcase and starts a new week. */
    void recap(boolean newWeek) {
        TextChannel tc = plugin.channel("showcase");
        if (tc == null) return;
        Map<String, Row> start = new HashMap<>();
        for (Row r : rowsWithIds("week-start")) start.put(r.name(), r);
        List<Row> now = rows("players");
        List<Row> delta = new ArrayList<>();
        long weekAgo = System.currentTimeMillis() - 7L * 86_400_000;
        int newPlayers = 0;
        for (Row r : now) {
            Row s = start.get(r.name());
            delta.add(s == null ? r : new Row(r.name(), r.play() - s.play(), r.kills() - s.kills(), r.deaths() - s.deaths(), r.first()));
            if (r.first() >= weekAgo) newPlayers++;
        }
        int peak = 0;
        String peakDay = null;
        synchronized (stats) {
            ConfigurationSection pk = stats.getConfigurationSection("peaks");
            if (pk != null) for (String d : pk.getKeys(false)) {
                if (d.compareTo(ZonedDateTime.now(ET).minusDays(7).toLocalDate().toString()) > 0 && pk.getInt(d) > peak) {
                    peak = pk.getInt(d);
                    peakDay = d;
                }
            }
        }
        EmbedBuilder e = new EmbedBuilder().setColor(EvadeDiscord.RED).setTitle("📅 This week on Evade Network")
                .setDescription("**" + newPlayers + "** new player" + (newPlayers == 1 ? "" : "s") + " · peak **" + peak + "** online"
                        + (peakDay == null ? "" : " (" + java.time.LocalDate.parse(peakDay).getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + ")"))
                .addField("Most kills", top(delta, Row::kills, r -> r.kills() + " kills", 5), true)
                .addField("Most played", top(delta, Row::play, r -> EvadeDiscord.duration(r.play() * 1000), 5), true)
                .setFooter("Every Sunday at 8 PM ET · /leaderboard for all-time").setTimestamp(Instant.now());
        tc.sendMessageEmbeds(e.build()).queue(null, err -> { });
        if (newWeek) {
            synchronized (stats) {
                stats.set("week-start", null);
                ConfigurationSection p = stats.getConfigurationSection("players");
                if (p != null) for (String id : p.getKeys(false)) stats.set("week-start." + id, p.getConfigurationSection(id).getValues(false));
                // keep 60 days of peaks
                ConfigurationSection pk = stats.getConfigurationSection("peaks");
                String cut = ZonedDateTime.now(ET).minusDays(60).toLocalDate().toString();
                if (pk != null) for (String d : pk.getKeys(false)) if (d.compareTo(cut) < 0) stats.set("peaks." + d, null);
            }
            save(stats, statsFile);
        }
    }

    private List<Row> rowsWithIds(String base) {
        return rows(base);
    }

    // ------------------------------------------------------------------ /staff

    String staffOnline() {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.hasPermission("evadediscord.staff")) continue;
            boolean vanished = p.getMetadata("vanished").stream().anyMatch(MetadataValue::asBoolean);
            if (!vanished) names.add(EvadeDiscord.md(p.getName()) + " · " + plugin.realm(p.getWorld()));
        }
        return names.isEmpty() ? "No staff are in game right now. Open a ticket in <#" + plugin.getConfig().getString("channels.create-ticket", "")
                + "> and someone will get back to you." : "🛡️ **Staff in game (" + names.size() + ")**\n" + String.join("\n", names);
    }

    // ------------------------------------------------------------------ polls

    void startPoll(String host, String question, List<String> options, long ms, java.util.function.Consumer<String> reply) {
        TextChannel tc = plugin.channel("polls");
        if (tc == null) {
            reply.accept("The polls channel isn't set up (channels.polls).");
            return;
        }
        tc.sendMessageEmbeds(new EmbedBuilder().setTitle("📊 " + question).setDescription("Setting up…").build()).queue(m -> {
            String id = m.getId();
            synchronized (polls) {
                polls.set(id + ".channel", tc.getId());
                polls.set(id + ".question", question);
                polls.set(id + ".options", options);
                polls.set(id + ".host", host);
                polls.set(id + ".ends", System.currentTimeMillis() + ms);
                polls.set(id + ".ended", false);
            }
            save(polls, pollsFile);
            m.editMessageEmbeds(pollEmbed(id)).setActionRows(buttons(id, false)).queue();
            reply.accept("Poll posted: " + m.getJumpUrl());
        }, err -> reply.accept("Couldn't post: " + err.getMessage()));
    }

    private List<ActionRow> buttons(String id, boolean ended) {
        List<String> opts = polls.getStringList(id + ".options");
        List<Button> b = new ArrayList<>();
        for (int i = 0; i < opts.size(); i++) {
            String label = opts.get(i).length() > 70 ? opts.get(i).substring(0, 70) : opts.get(i);
            Button btn = Button.secondary("poll:" + i, label).withEmoji(Emoji.fromUnicode(NUM[i]));
            b.add(ended ? btn.asDisabled() : btn);
        }
        return List.of(ActionRow.of(b));
    }

    private MessageEmbed pollEmbed(String id) {
        ConfigurationSection s;
        synchronized (polls) {
            s = polls.getConfigurationSection(id);
        }
        List<String> opts = s.getStringList("options");
        ConfigurationSection votes = s.getConfigurationSection("votes");
        int[] count = new int[opts.size()];
        if (votes != null) for (String u : votes.getKeys(false)) {
            int v = votes.getInt(u);
            if (v >= 0 && v < count.length) count[v]++;
        }
        int total = 0;
        for (int c : count) total += c;
        int best = 0;
        for (int c : count) best = Math.max(best, c);
        StringBuilder sb = new StringBuilder();
        boolean ended = s.getBoolean("ended");
        for (int i = 0; i < opts.size(); i++) {
            int pct = total == 0 ? 0 : Math.round(count[i] * 100f / total);
            int bars = total == 0 ? 0 : Math.round(count[i] * 12f / total);
            sb.append(NUM[i]).append(' ').append(ended && count[i] == best && best > 0 ? "**" + EvadeDiscord.md(opts.get(i)) + "** 🏆" : EvadeDiscord.md(opts.get(i)))
                    .append("\n`").append("█".repeat(bars)).append("░".repeat(12 - bars)).append("` ").append(pct).append("% (").append(count[i]).append(")\n");
        }
        long ends = s.getLong("ends") / 1000;
        sb.append('\n').append(ended ? "Poll closed <t:" + ends + ":R>" : "Pick one below (you can change your vote). Closes <t:" + ends + ":R>")
                .append(" · **").append(total).append("** vote").append(total == 1 ? "" : "s");
        return new EmbedBuilder().setColor(ended ? 0x99AAB5 : 0x339AF0).setTitle("📊 " + s.getString("question")).setDescription(sb.toString())
                .setFooter("Asked by staff · Evade Network").build();
    }

    @Override
    public void onButtonClick(ButtonClickEvent e) {
        if (!e.getComponentId().startsWith("poll:")) return;
        String id = e.getMessageId();
        int choice;
        try {
            choice = Integer.parseInt(e.getComponentId().substring(5));
        } catch (NumberFormatException ex) {
            return;
        }
        boolean changed;
        synchronized (polls) {
            if (!polls.contains(id) || polls.getBoolean(id + ".ended")) {
                e.reply("This poll has closed.").setEphemeral(true).queue();
                return;
            }
            String k = id + ".votes." + e.getUser().getId();
            changed = polls.contains(k);
            polls.set(k, choice);
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> save(polls, pollsFile));
        e.editMessageEmbeds(pollEmbed(id)).queue();
        e.getHook().sendMessage(changed ? "Vote changed." : "Vote counted. Thanks!").setEphemeral(true).queue(null, err -> { });
    }

    /** Every 15 s (async): close polls whose time is up. */
    void tickPolls() {
        long now = System.currentTimeMillis();
        List<String> due;
        synchronized (polls) {
            due = polls.getKeys(false).stream().filter(id -> !polls.getBoolean(id + ".ended") && polls.getLong(id + ".ends") <= now)
                    .collect(Collectors.toList());
            for (String id : due) polls.set(id + ".ended", true);
        }
        if (due.isEmpty()) return;
        save(polls, pollsFile);
        for (String id : due) {
            Giveaways.JdaRef.channel(polls.getString(id + ".channel")).ifPresent(tc -> tc.retrieveMessageById(id)
                    .queue(m -> m.editMessageEmbeds(pollEmbed(id)).setActionRows(buttons(id, true)).queue(null, err -> { }), err -> { }));
        }
    }
}
