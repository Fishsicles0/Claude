package com.evadenetwork.discord;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Message;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.exceptions.ErrorResponseException;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 1.7.0: the game's events on Discord. Every 15 seconds it reads plugins/EvadeHCF/discord-feed.json (EvadeHCF writes it) and
 * keeps up to date: the board and the event posts in #events, the big wins in #showcase, and the Kit PvP top 5 in #kitpvp-info.
 * What to post is decided in {@link EventPlan}, how it reads in {@link EventText}. What was posted is kept in events.yml, so a
 * restart in the middle of an event carries on with the same message.
 */
final class EventFeed {
    /** Older than this and the game isn't writing any more: leave Discord alone. */
    private static final long STALE = 5 * 60_000L;
    private static final long BOARD_GAP = 60_000L;

    private final EvadeDiscord pl;
    private final File file;
    private final YamlConfiguration data;
    private final EventPlan.State state = new EventPlan.State();
    private final Map<String, String> shown = new LinkedHashMap<>();
    private final Map<String, Long> shownAt = new LinkedHashMap<>();
    private volatile JsonObject last;
    private boolean warned;

    EventFeed(EvadeDiscord pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "events.yml");
        data = YamlConfiguration.loadConfiguration(file);
        load();
        Bukkit.getScheduler().runTaskTimerAsynchronously(pl, this::tick, 20L * 40, 20L * 15);
    }

    /** The newest feed, or null while the game hasn't written one lately. */
    JsonObject feed() {
        JsonObject j = last;
        return j == null || System.currentTimeMillis() - EventPlan.num(j, "updated") > STALE ? null : j;
    }

    private EventPlan.Rules rules() {
        var c = pl.getConfig();
        return new EventPlan.Rules(new HashSet<>(c.getStringList("events.big")), c.getInt("events.notice-minutes", 15), c.getLong("events.ping-gap-hours", 3) * 3_600_000L,
                c.getInt("events.quiet-from", 0), c.getInt("events.quiet-to", 9), Community.ET);
    }

    private synchronized void tick() {
        if (!pl.getConfig().getBoolean("events.enabled", true)) return;
        try {
            File f = new File(Bukkit.getWorldContainer(), "plugins/EvadeHCF/discord-feed.json");
            if (!f.isFile()) return;
            last = JsonParser.parseString(Files.readString(f.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (!pl.ready || feed() == null) return;
            EventPlan.Feed feed = EventPlan.read(last);
            long now = System.currentTimeMillis();
            String ip = pl.getConfig().getString("status.ip", "play.evadenetwork.com");
            TextChannel events = pl.channel("events");
            // no channel (or Discord is reconnecting): decide nothing yet, so nothing gets lost
            if (events != null) {
                EventPlan.Out out = EventPlan.next(now, feed, state, rules());
                for (EventPlan.Step s : out.steps()) show(events, s, ip);
                TextChannel showcase = pl.channel("showcase");
                if (showcase != null) for (EventPlan.Result r : out.wins())
                    showcase.sendMessageEmbeds(EventText.win(r).build()).queue(null, err -> { });
                if (!out.steps().isEmpty() || !out.wins().isEmpty() || !data.contains("seen")) save();
                live("board", events, EventText.board(feed, now, ip), now);
            }
            TextChannel kit = pl.channel("kitpvp-top");
            JsonObject boards = last.has("boards") ? last.getAsJsonObject("boards") : new JsonObject();
            if (kit != null && !EventPlan.list(boards, "kitpvp-kills").isEmpty()) live("kitpvp-top", kit, EventText.kitTop(boards), now);
            warned = false;
        } catch (Throwable t) {
            if (!warned) pl.getLogger().warning("Events on Discord: " + t);
            warned = true;
        }
    }

    // ---------------------------------------------------------------- one event's post

    private void show(TextChannel tc, EventPlan.Step s, String ip) {
        MessageEmbed embed = EventText.post(s.post(), ip).build();
        EventPlan.Post p = s.post();
        if (s.isNew()) {
            String role = pl.getConfig().getString("roles.events", "");
            String text = s.ping() && !role.isEmpty() ? "<@&" + role + ">" : "";
            var act = text.isEmpty() ? tc.sendMessageEmbeds(embed) : tc.sendMessage(text).setEmbeds(embed).allowedMentions(EnumSet.of(Message.MentionType.ROLE));
            try {
                p.message = act.complete().getId(); // we're on our own thread; the next step needs the id
            } catch (RuntimeException e) {
                pl.getLogger().warning("Couldn't post " + p.name + " in #events: " + e.getMessage());
            }
        } else if (!p.message.isEmpty()) {
            tc.editMessageEmbedsById(p.message, embed).queue(null, err -> { });
            // an edit can't ping, so the ping is a short reply to the post
            String role = pl.getConfig().getString("roles.events", "");
            if (s.ping() && !role.isEmpty()) tc.sendMessage("<@&" + role + "> " + EventText.ping(p)).referenceById(p.message).failOnInvalidReply(false)
                    .allowedMentions(EnumSet.of(Message.MentionType.ROLE)).queue(null, err -> pl.getLogger().warning("Couldn't ping for " + p.name + " in #events: " + err.getMessage()));
        }
    }

    // ---------------------------------------------------------------- messages that are edited in place

    /** Keeps one message in a channel equal to this embed. Posts it the first time, edits it at most once a minute. */
    private void live(String key, TextChannel tc, EmbedBuilder em, long now) {
        MessageEmbed e = em.build();
        String body = e.toData().toString();
        if (body.equals(shown.get(key)) || now - shownAt.getOrDefault(key, 0L) < BOARD_GAP) return;
        shownAt.put(key, now);
        String id = data.getString("messages." + key, "");
        Consumer<Void> done = v -> {
            synchronized (this) {
                shown.put(key, body);
            }
        };
        if (!id.isEmpty()) {
            tc.editMessageEmbedsById(id, e).queue(m -> done.accept(null), err -> {
                // only a message that is really gone is replaced; a hiccup is just tried again
                if (err instanceof ErrorResponseException x && x.getErrorCode() == 10008) synchronized (this) {
                    data.set("messages." + key, null);
                }
            });
            return;
        }
        tc.sendMessageEmbeds(e).queue(m -> {
            synchronized (this) {
                data.set("messages." + key, m.getId());
                save();
            }
            done.accept(null);
        }, err -> { });
    }

    // ---------------------------------------------------------------- saved state

    private static final Gson GSON = new Gson();

    private void load() {
        state.seen = data.getLong("seen", -1);
        state.lastPing = data.getLong("last-ping", 0);
        ConfigurationSection s = data.getConfigurationSection("open");
        if (s != null) for (String id : s.getKeys(false)) {
            EventPlan.Post p = GSON.fromJson(s.getString(id), EventPlan.Post.class);
            if (p != null && p.stage != null) state.open.put(id, p);
        }
    }

    private void save() {
        data.set("seen", state.seen);
        data.set("last-ping", state.lastPing);
        data.set("open", null);
        state.open.forEach((id, p) -> data.set("open." + id, GSON.toJson(p)));
        try {
            data.save(file);
        } catch (Exception e) {
            pl.getLogger().warning("events.yml: " + e.getMessage());
        }
    }

    /** One line for /evadediscord status. */
    synchronized String status() {
        JsonObject j = last;
        return j == null ? "no event feed from EvadeHCF yet" : (System.currentTimeMillis() - EventPlan.num(j, "updated")) / 1000 + " s old event feed, "
                + EventPlan.list(j, "events").size() + " events, open posts: " + (state.open.isEmpty() ? "none" : String.join(", ", state.open.keySet()));
    }

    /** Players looking for a team in game (/lff). */
    List<String> lookingInGame() {
        JsonObject j = feed();
        if (j == null) return List.of();
        List<String> out = new java.util.ArrayList<>();
        for (var x : EventPlan.list(j, "lff")) {
            String note = EventPlan.str(x.getAsJsonObject(), "note");
            out.add("**" + EventText.esc(EventPlan.str(x.getAsJsonObject(), "name")) + "**" + (note.isEmpty() ? "" : ": " + EventText.esc(note)));
        }
        return out;
    }
}
