package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Emoji;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Message;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.ButtonClickEvent;
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.Button;
import github.scarsz.discordsrv.util.DiscordUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Discord giveaways in #giveaways. Staff start one with /giveaway start; members press Enter (press again to leave).
 * When time runs out the bot draws winners at random, edits the post, and announces them. Saved in giveaways.yml,
 * so a restart in the middle doesn't lose entries. Prizes should be cosmetic or fun: Evade Network is never pay-to-win.
 */
final class Giveaways extends ListenerAdapter {
    private static final SecureRandom RNG = new SecureRandom();
    private static final Pattern PART = Pattern.compile("(\\d+)\\s*([smhdw])");

    private final EvadeDiscord plugin;
    private final File file;
    private final YamlConfiguration data;

    Giveaways(EvadeDiscord plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "giveaways.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private synchronized void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Couldn't save giveaways.yml: " + e);
        }
    }

    /** "30m", "2h", "1d12h", "1w" to milliseconds; 0 if it can't be read. */
    static long duration(String s) {
        Matcher m = PART.matcher(s.toLowerCase(Locale.ROOT));
        long ms = 0;
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            ms += n * switch (m.group(2)) {
                case "s" -> 1000L;
                case "m" -> 60_000L;
                case "h" -> 3_600_000L;
                case "d" -> 86_400_000L;
                default -> 604_800_000L;
            };
        }
        return ms;
    }

    private ConfigurationSection g(String id) {
        return data.getConfigurationSection("giveaways." + id);
    }

    private synchronized Set<String> entrants(String id) {
        return new LinkedHashSet<>(data.getStringList("giveaways." + id + ".entrants"));
    }

    private MessageEmbed embed(String id) {
        ConfigurationSection s = g(id);
        boolean ended = s.getBoolean("ended");
        int count = s.getStringList("entrants").size();
        long ends = s.getLong("ends") / 1000;
        EmbedBuilder e = new EmbedBuilder().setColor(ended ? 0x99AAB5 : 0xF06595)
                .setTitle("🎁 " + s.getString("prize"))
                .setFooter((ended ? "Ended" : "Ends") + " · " + s.getInt("winners") + (s.getInt("winners") == 1 ? " winner" : " winners")
                        + " · Evade Network giveaway");
        StringBuilder d = new StringBuilder();
        if (!s.getString("note", "").isEmpty()) d.append(s.getString("note")).append("\n\n");
        if (ended) {
            List<String> won = s.getStringList("won");
            d.append(won.isEmpty() ? "Nobody entered, so there's no winner." : "**Winner" + (won.size() > 1 ? "s" : "") + ":** "
                    + won.stream().map(w -> "<@" + w + ">").collect(Collectors.joining(", ")));
            d.append("\nEnded <t:").append(ends).append(":R> · ").append(count).append(count == 1 ? " entry" : " entries");
        } else {
            d.append("Press **Enter** to join. Press it again to leave.\n\nEnds <t:").append(ends).append(":R> (<t:").append(ends)
                    .append(":f>)\n**Entries:** ").append(count);
            if (plugin.getConfig().getBoolean("giveaways.require-linked", false)) d.append("\nYou need a linked Minecraft account (#link-your-account).");
        }
        d.append("\nHosted by <@").append(s.getString("host")).append('>');
        return e.setDescription(d.toString()).setTimestamp(Instant.ofEpochMilli(s.getLong("ends"))).build();
    }

    private Button enter(String id, boolean ended) {
        Button b = Button.success("giveaway:enter", ended ? "Ended" : "Enter").withEmoji(Emoji.fromUnicode("🎉"));
        return ended ? b.asDisabled() : b;
    }

    /** Starts a giveaway in #giveaways. */
    void start(String hostId, String prize, long ms, int winners, String note, Consumer<String> reply) {
        TextChannel tc = plugin.channel("giveaways");
        if (tc == null) {
            reply.accept("The giveaways channel isn't set up (channels.giveaways).");
            return;
        }
        String ping = plugin.getConfig().getString("roles.giveaways", "");
        tc.sendMessage(ping.isEmpty() ? "🎁 New giveaway!" : "<@&" + ping + "> 🎁 New giveaway!")
                .setEmbeds(new EmbedBuilder().setTitle("🎁 " + prize).setDescription("Setting up…").build())
                .allowedMentions(EnumSet.of(Message.MentionType.ROLE)).queue(m -> {
                    String id = m.getId();
                    synchronized (this) {
                        data.set("giveaways." + id + ".channel", tc.getId());
                        data.set("giveaways." + id + ".prize", prize);
                        data.set("giveaways." + id + ".note", note == null ? "" : note);
                        data.set("giveaways." + id + ".host", hostId);
                        data.set("giveaways." + id + ".winners", winners);
                        data.set("giveaways." + id + ".ends", System.currentTimeMillis() + ms);
                        data.set("giveaways." + id + ".entrants", new ArrayList<String>());
                        data.set("giveaways." + id + ".ended", false);
                    }
                    save();
                    m.editMessageEmbeds(embed(id)).setActionRow(enter(id, false)).queue();
                    reply.accept("Giveaway started: " + m.getJumpUrl());
                }, err -> reply.accept("Couldn't post the giveaway: " + err.getMessage()));
    }

    @Override
    public void onButtonClick(ButtonClickEvent e) {
        if (!"giveaway:enter".equals(e.getComponentId())) return;
        String id = e.getMessageId();
        ConfigurationSection s = g(id);
        if (s == null || s.getBoolean("ended")) {
            e.reply("This giveaway has ended.").setEphemeral(true).queue();
            return;
        }
        String user = e.getUser().getId();
        if (e.getUser().isBot()) return;
        if (plugin.getConfig().getBoolean("giveaways.require-linked", false)) {
            e.deferReply(true).queue(hook -> Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                if (DiscordSRV.getPlugin().getAccountLinkManager().getUuid(user) == null) {
                    hook.sendMessage("Link your Minecraft account first: #link-your-account").queue();
                    return;
                }
                toggle(id, user, line -> hook.sendMessage(line).queue());
                e.getMessage().editMessageEmbeds(embed(id)).queue(null, err -> { });
            }));
            return;
        }
        toggle(id, user, line -> e.reply(line).setEphemeral(true).queue());
        e.getMessage().editMessageEmbeds(embed(id)).queue(null, err -> { });
    }

    private void toggle(String id, String user, Consumer<String> reply) {
        boolean in;
        synchronized (this) {
            Set<String> set = entrants(id);
            in = set.add(user);
            if (!in) set.remove(user);
            data.set("giveaways." + id + ".entrants", new ArrayList<>(set));
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::save);
        reply.accept(in ? "🎉 You're in! Good luck." : "You left the giveaway.");
    }

    /** Ends every giveaway whose time is up. Runs every 15 s. */
    synchronized void tick() {
        ConfigurationSection all = data.getConfigurationSection("giveaways");
        if (all == null) return;
        long now = System.currentTimeMillis();
        for (String id : all.getKeys(false)) {
            ConfigurationSection s = all.getConfigurationSection(id);
            if (s != null && !s.getBoolean("ended") && s.getLong("ends") <= now) end(id, null);
        }
    }

    /** Ends a giveaway now and draws winners (also used by reroll). */
    synchronized void end(String id, Consumer<String> reply) {
        ConfigurationSection s = g(id);
        if (s == null) {
            if (reply != null) reply.accept("No giveaway with that message id.");
            return;
        }
        List<String> pool = new ArrayList<>(s.getStringList("entrants"));
        Collections.shuffle(pool, RNG);
        List<String> won = pool.subList(0, Math.min(s.getInt("winners", 1), pool.size()));
        boolean reroll = s.getBoolean("ended");
        s.set("ended", true);
        if (!reroll) s.set("ends", Math.min(s.getLong("ends"), System.currentTimeMillis()));
        s.set("won", new ArrayList<>(won));
        save();
        JdaRef.channel(s.getString("channel")).ifPresent(tc -> {
            tc.retrieveMessageById(id).queue(m -> m.editMessageEmbeds(embed(id)).setActionRow(enter(id, true)).queue(null, err -> { }), err -> { });
            String line = won.isEmpty() ? "🎁 The **" + s.getString("prize") + "** giveaway ended with no entries."
                    : "🎉 " + (reroll ? "New draw! " : "") + "Congrats " + won.stream().map(w -> "<@" + w + ">").collect(Collectors.joining(", "))
                    + ", you won **" + s.getString("prize") + "**! Open a ticket in <#" + plugin.getConfig().getString("channels.create-ticket", "")
                    + "> to claim it.";
            tc.sendMessage(line).allowedMentions(EnumSet.of(Message.MentionType.USER)).queue(null, err -> { });
        });
        if (reply != null) reply.accept(won.isEmpty() ? "Ended. Nobody entered." : (reroll ? "Rerolled. " : "Ended. ") + "Winners: "
                + won.stream().map(w -> "<@" + w + ">").collect(Collectors.joining(", ")));
    }

    /** Running giveaways, newest first, for /giveaway list. */
    String list() {
        ConfigurationSection all = data.getConfigurationSection("giveaways");
        if (all == null) return "No giveaways yet.";
        List<String> lines = new ArrayList<>();
        for (String id : all.getKeys(false)) {
            ConfigurationSection s = all.getConfigurationSection(id);
            if (s == null || s.getBoolean("ended")) continue;
            lines.add("`" + id + "` **" + s.getString("prize") + "** · " + s.getStringList("entrants").size() + " entries · ends <t:"
                    + s.getLong("ends") / 1000 + ":R>");
        }
        Collections.reverse(lines);
        return lines.isEmpty() ? "No giveaways running." : String.join("\n", lines);
    }

    /** Small helper so lookups don't explode when Discord is gone. */
    static final class JdaRef {
        static java.util.Optional<TextChannel> channel(String id) {
            var jda = DiscordUtil.getJda();
            return jda == null || id == null ? java.util.Optional.empty() : java.util.Optional.ofNullable(jda.getTextChannelById(id));
        }
    }
}
