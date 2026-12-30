package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Emoji;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Message;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.ButtonClickEvent;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent;
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.Button;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.text.Normalizer;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 1.7.0: /lfg, "looking for a duel, a 2v2 or a team". The call goes in the matching Discord channel with an "I'm in" button and
 * is said in game too, so people on either side can answer. One call per person at a time; it closes by itself after an hour.
 * Duel calls may ping the opt-in Duels Pings role, at most once per lfg.ping-gap-minutes and never at night.
 */
final class Lfg extends ListenerAdapter {
    enum Kind {
        DUEL("a duel", "⚔️", "duel"), DUO("a 2v2 partner", "👥", "2v2"), TEAM("an HCF team", "🏰", "team");

        final String what, emoji, id;

        Kind(String what, String emoji, String id) {
            this.what = what;
            this.emoji = emoji;
            this.id = id;
        }

        static Kind of(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return k;
            return null;
        }
    }

    private static final Pattern LINK = Pattern.compile("(?i)(https?:|www\\.|discord\\s*\\.\\s*gg|\\b[a-z0-9-]{2,}\\.(com|net|org|gg|io|me|xyz|co|club|fun|pro)\\b|\\b\\d{1,3}(\\.\\d{1,3}){3}\\b)");
    private static final List<String> WORDS = List.of("nigger", "nigga", "faggot", "fagot", "retard", "kike", "chink", "tranny");
    static final int MAX_JOIN = 10;

    private final EvadeDiscord pl;
    private final File file;
    private final YamlConfiguration data;
    private final Map<String, Long> lastCall = new HashMap<>();
    private long lastPing;

    Lfg(EvadeDiscord pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "lfg.yml");
        data = YamlConfiguration.loadConfiguration(file);
        lastPing = data.getLong("last-ping", 0);
    }

    private void save() {
        try {
            data.save(file);
        } catch (Exception e) {
            pl.getLogger().warning("lfg.yml: " + e.getMessage());
        }
    }

    private long life() {
        return Math.max(5, pl.getConfig().getLong("lfg.minutes", 60)) * 60_000L;
    }

    /** Why this note can't be posted, or null. */
    static String problem(String note, List<String> blocked) {
        if (note.length() > 100) return "Keep the note under 100 characters.";
        if (LINK.matcher(note).find()) return "Leave links and server addresses out of the note.";
        String flat = squash(note);
        for (String w : blocked) {
            String s = squash(w);
            if (s.length() >= 3 && flat.contains(s)) return "That note has a word that isn't allowed here.";
        }
        return null;
    }

    /** Letters only, look-alikes undone, repeats collapsed: the same idea as the chat filter in game. */
    static String squash(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replace('0', 'o').replace('1', 'i').replace('!', 'i').replace('3', 'e').replace('4', 'a').replace('@', 'a').replace('5', 's').replace('$', 's')
                .replace('7', 't').replace('9', 'g');
        return n.replaceAll("[^a-z]", "").replaceAll("(.)\\1+", "$1");
    }

    private static List<String> blocked() {
        Plugin hcf = Bukkit.getPluginManager().getPlugin("EvadeHCF");
        List<String> l = hcf == null ? List.of() : hcf.getConfig().getStringList("chat-guard.blocked-words");
        return l.isEmpty() ? WORDS : l;
    }

    // ---------------------------------------------------------------- /lfg

    void command(SlashCommandEvent e, String kind, String note) {
        Kind k = Kind.of(kind);
        TextChannel tc = k == null ? null : pl.channel("lfg-" + k.id);
        if (tc == null) {
            e.reply("That isn't set up right now.").setEphemeral(true).queue();
            return;
        }
        String clean = note.replaceAll("[\\s§]+", " ").trim(), bad = problem(clean, blocked());
        String me = e.getUser().getId();
        long now = System.currentTimeMillis(), gap = pl.getConfig().getLong("lfg.cooldown-minutes", 10) * 60_000L;
        synchronized (this) {
            long wait = lastCall.getOrDefault(me, 0L) + gap - now;
            if (bad == null && wait > 0) bad = "You asked a moment ago. Try again in " + (wait / 60_000 + 1) + " min.";
            if (bad == null) lastCall.put(me, now);
        }
        if (bad != null) {
            e.reply(bad).setEphemeral(true).queue();
            return;
        }
        String who = e.getMember() == null ? e.getUser().getName() : e.getMember().getEffectiveName();
        e.deferReply(true).queue(h -> Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            UUID u = DiscordSRV.getPlugin().getAccountLinkManager().getUuid(me);
            String ign = u == null ? "" : String.valueOf(Bukkit.getOfflinePlayer(u).getName());
            String role = k == Kind.DUEL || k == Kind.DUO ? pl.getConfig().getString("roles.duels", "") : "";
            boolean ping = !role.isEmpty() && pingNow(now);
            String text = ping ? "<@&" + role + ">" : "";
            EmbedBuilder em = embed(k, me, ign, clean, List.of(), now + life(), false);
            var act = text.isEmpty() ? tc.sendMessageEmbeds(em.build()) : tc.sendMessage(text).setEmbeds(em.build()).allowedMentions(EnumSet.of(Message.MentionType.ROLE));
            act.setActionRow(buttons(false)).queue(m -> {
                List<String> old;
                synchronized (this) {
                    old = open(me);
                    String b = "calls." + m.getId() + ".";
                    data.set(b + "channel", tc.getId());
                    data.set(b + "kind", k.id);
                    data.set(b + "owner", me);
                    data.set(b + "ign", ign);
                    data.set(b + "note", clean);
                    data.set(b + "ends", now + life());
                    save();
                }
                old.forEach(this::close);
                h.sendMessage("Posted in <#" + tc.getId() + ">" + (say(k, who, ign, clean) ? " and said in game" : "") + "." + inGame(k)).queue();
            }, err -> h.sendMessage("Couldn't post that: " + err.getMessage()).queue());
        }));
    }

    /** For a team call: who is already looking in game, and where teams post. */
    private String inGame(Kind k) {
        if (k != Kind.TEAM) return "";
        List<String> l = pl.eventFeed.lookingInGame();
        String forum = pl.getConfig().getString("channels.team-forum", "");
        return (forum.isEmpty() ? "" : " Teams that want players post in <#" + forum + ">.")
                + (l.isEmpty() ? "" : "\nAlso looking in game right now:\n" + EventText.cut(String.join("\n", l), 1200));
    }

    private synchronized boolean pingNow(long now) {
        int h = ZonedDateTime.now(Community.ET).getHour(), from = pl.getConfig().getInt("events.quiet-from", 0), to = pl.getConfig().getInt("events.quiet-to", 9);
        boolean quiet = from <= to ? h >= from && h < to : h >= from || h < to;
        if (quiet || now - lastPing < pl.getConfig().getLong("lfg.ping-gap-minutes", 60) * 60_000L) return false;
        lastPing = now;
        data.set("last-ping", now);
        return true;
    }

    /** Says it in game. False when nobody is on to read it. */
    private boolean say(Kind k, String who, String ign, String note) {
        if (Bukkit.getOnlinePlayers().isEmpty()) return false;
        String name = ign.isEmpty() ? who.replace('§', ' ') : ign;
        Component c = Component.text("[Discord] ", NamedTextColor.RED).append(Component.text(name, NamedTextColor.WHITE))
                .append(Component.text(" is looking for " + k.what + (note.isEmpty() ? "." : ": "), NamedTextColor.GRAY))
                .append(Component.text(note, NamedTextColor.WHITE));
        Bukkit.getScheduler().runTask(pl, () -> Bukkit.broadcast(c));
        return true;
    }

    // ---------------------------------------------------------------- the post

    private static List<Button> buttons(boolean closed) {
        Button in = Button.danger("lfg:in", "I'm in").withEmoji(Emoji.fromUnicode("🙋")), end = Button.secondary("lfg:close", "Close");
        return closed ? List.of(in.asDisabled(), end.asDisabled()) : List.of(in, end);
    }

    static EmbedBuilder embed(Kind k, String owner, String ign, String note, List<String> in, long ends, boolean closed) {
        StringBuilder d = new StringBuilder("<@").append(owner).append('>').append(ign.isEmpty() ? "" : " (**" + EventText.esc(ign) + "** in game)")
                .append(closed ? " was looking for " : " is looking for ").append(k.what).append('.');
        if (!note.isEmpty()) d.append("\n> ").append(EventText.esc(note));
        if (!in.isEmpty()) d.append("\n\n**In:** ").append(String.join(", ", in.stream().map(x -> "<@" + x + ">").toList()));
        d.append("\n\n").append(closed ? "This one is closed." : "Closes <t:" + ends / 1000 + ":R>.");
        return new EmbedBuilder().setColor(closed ? 0x99AAB5 : EvadeDiscord.RED).setTitle(k.emoji + " Looking for " + k.what).setDescription(d.toString())
                .setFooter("Make your own with /lfg");
    }

    private EmbedBuilder embed(String id, boolean closed) {
        ConfigurationSection s = data.getConfigurationSection("calls." + id);
        return embed(Kind.of(s.getString("kind")), s.getString("owner"), s.getString("ign", ""), s.getString("note", ""), s.getStringList("in"), s.getLong("ends"), closed);
    }

    private List<String> open(String owner) {
        ConfigurationSection s = data.getConfigurationSection("calls");
        return s == null ? List.of() : new ArrayList<>(s.getKeys(false).stream().filter(id -> owner == null || owner.equals(s.getString(id + ".owner"))).toList());
    }

    @Override
    public void onButtonClick(ButtonClickEvent e) {
        if (!e.getComponentId().startsWith("lfg:")) return;
        String id = e.getMessageId(), me = e.getUser().getId(), owner;
        synchronized (this) {
            owner = data.getString("calls." + id + ".owner");
        }
        if (owner == null) {
            e.reply("This one is closed. Make your own with `/lfg`.").setEphemeral(true).queue();
            return;
        }
        boolean mine = owner.equals(me);
        if (e.getComponentId().equals("lfg:close")) {
            if (!mine && !pl.tickets.staff(e.getMember())) {
                e.reply("Only the person who asked can close it.").setEphemeral(true).queue();
                return;
            }
            e.deferEdit().queue();
            close(id);
            return;
        }
        if (mine) {
            e.reply("That's your own call. You'll see here when someone joins.").setEphemeral(true).queue();
            return;
        }
        EmbedBuilder em;
        boolean out;
        synchronized (this) {
            List<String> in = new ArrayList<>(data.getStringList("calls." + id + ".in"));
            out = in.remove(me);
            if (!out && in.size() >= MAX_JOIN) {
                e.reply("Enough people are in already.").setEphemeral(true).queue();
                return;
            }
            if (!out) in.add(me);
            data.set("calls." + id + ".in", in);
            save();
            em = embed(id, false);
        }
        e.editMessageEmbeds(em.build()).queue();
        e.getHook().sendMessage(out ? "You're out." : "You're in. Say hi here, or find each other in game.").setEphemeral(true).queue(null, err -> { });
    }

    private void close(String id) {
        EmbedBuilder em;
        String ch;
        synchronized (this) {
            if (!data.contains("calls." + id)) return;
            em = embed(id, true);
            ch = data.getString("calls." + id + ".channel");
            data.set("calls." + id, null);
            save();
        }
        Giveaways.JdaRef.channel(ch).ifPresent(tc -> tc.editMessageEmbedsById(id, em.build()).setActionRow(buttons(true)).queue(null, err -> { }));
    }

    /** Every 15 seconds: close the calls whose hour is up. */
    void tick() {
        long now = System.currentTimeMillis();
        List<String> due;
        synchronized (this) {
            due = open(null).stream().filter(id -> data.getLong("calls." + id + ".ends") <= now).toList();
        }
        due.forEach(this::close);
    }
}
