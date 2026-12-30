package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.Permission;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Category;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Emoji;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Message;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.entities.User;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.ButtonClickEvent;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SelectionMenuEvent;
import github.scarsz.discordsrv.dependencies.jda.api.exceptions.ErrorResponseException;
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.InteractionHook;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.ActionRow;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.Button;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.selections.SelectionMenu;
import github.scarsz.discordsrv.dependencies.jda.api.requests.ErrorResponse;
import github.scarsz.discordsrv.dependencies.jda.api.requests.restaction.ChannelAction;
import github.scarsz.discordsrv.util.DiscordUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Discord ticket system, on DiscordSRV's bot connection.
 *
 * <p>A panel in #create-ticket has a menu (Support, Report a player, Appeal, Bug, Staff application, Other).
 * Picking one opens a private channel in the 🎫 Tickets category that only that member and staff can see.
 * Staff press Claim; either side presses Close. On close, a transcript goes to #ticket-transcripts and to the
 * member's DMs, then the channel is deleted. One open ticket per member, a cooldown between tickets.
 * Linked players can also open one from the game with /ticket &lt;message&gt;.</p>
 *
 * <p>A ticket's channel topic holds its state, so nothing is lost on restart:
 * {@code owner:<discordId> type:<key> no:<n> claimed:<discordId or ->}.</p>
 */
final class Tickets extends ListenerAdapter {
    static final String PANEL_MARKER = "evadediscord:ticket-panel";
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    record Type(String key, String label, String emoji, String description, String questions, boolean adminsOnly) {
        Type(String key, String label, String emoji, String description, String questions) {
            this(key, label, emoji, description, questions, false);
        }
    }

    static final List<Type> TYPES = List.of(
            new Type("support", "Support", "🆘", "Help with the server, your account or a realm",
                    "**Your IGN:**\n**Realm:** Hub, HCF or Kit PvP\n**What's wrong:**"),
            new Type("report", "Report a player", "🚨", "Cheating, griefing rules, harassment",
                    "**Your IGN:**\n**Who you're reporting:**\n**What they did, and when:**\n**Proof:** screenshot or clip (needed)\n\n"
                            + "Happening right now? Also use `/report <player> <reason>` in game."),
            // 1.8.0: only Admins and the Owner can open these two, and their transcripts go to private-transcripts.
            new Type("staff", "Report a staff member", "🕵️", "Only Admins and the Owner can read this",
                    "**Who it's about:**\n**What happened, and when:**\n**Proof:** screenshot or clip if you have one\n\n"
                            + "Other staff can't see this channel.", true),
            new Type("appeal", "Appeal a punishment", "⚖️", "Think a ban or mute was wrong?",
                    "**Your IGN:**\n**Ban or mute, and the reason shown:**\n**Why it should be lifted:**\n\n"
                            + "A staff member who wasn't involved reads every appeal."),
            new Type("bug", "Bug report", "🐛", "Something broken? Tell us privately",
                    "**Your IGN:**\n**Realm:**\n**What happened:**\n**How to make it happen again:**\n\n"
                            + "Exploits go here, not in public. Using one instead of reporting it breaks the rules."),
            new Type("apply", "Staff application", "📝", "Want to help run Evade Network?",
                    "**IGN:**\n**Age:**\n**Timezone and hours a week you can help:**\n**Staff experience:**\n**Why you:**\n\n"
                            + "Only Admins and the Owner can read this.", true),
            new Type("other", "Other", "💬", "Anything else",
                    "Tell us what you need and a staff member will be with you soon."));

    private final EvadeDiscord plugin;
    private final File dataFile;
    private final YamlConfiguration data;
    private final Map<String, Long> cooldown = new HashMap<>();
    private final java.util.Set<String> closing = java.util.concurrent.ConcurrentHashMap.newKeySet();

    Tickets(EvadeDiscord plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "tickets.yml");
        this.data = YamlConfiguration.loadConfiguration(dataFile);
    }

    static Type type(String key) {
        return TYPES.stream().filter(t -> t.key().equals(key)).findFirst().orElse(TYPES.get(TYPES.size() - 1));
    }

    private boolean on() {
        return plugin.getConfig().getBoolean("tickets.enabled", true);
    }

    private synchronized int nextNumber() {
        int n = data.getInt("counter", 0) + 1;
        data.set("counter", n);
        try {
            data.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Couldn't save tickets.yml: " + e);
        }
        return n;
    }

    // ------------------------------------------------------------------ panel

    SelectionMenu menu() {
        SelectionMenu.Builder b = SelectionMenu.create("ticket:open").setPlaceholder("Pick what you need help with…");
        for (Type t : TYPES) b.addOption(t.label(), t.key(), t.description(), Emoji.fromUnicode(t.emoji()));
        return b.build();
    }

    private MessageEmbed panelEmbed() {
        StringBuilder sb = new StringBuilder("Pick a reason below and a **private channel** opens that only you and staff can see.\n\n");
        for (Type t : TYPES) sb.append(t.emoji()).append(" **").append(t.label()).append("**: ").append(t.description()).append('\n');
        sb.append("\nOne open ticket at a time. Linked players can also type `/ticket <message>` in game.\n"
                + "Nobody from Evade Network will ever ask for your password.");
        return new EmbedBuilder().setColor(EvadeDiscord.RED).setTitle("🎫 Open a ticket").setDescription(sb.toString())
                .setFooter("Evade Network · " + PANEL_MARKER).build();
    }

    /** Posts the panel in #create-ticket, or refreshes the one that's there. */
    void ensurePanel() {
        if (!on()) return;
        TextChannel tc = plugin.channel("create-ticket");
        if (tc == null) return;
        String me = DiscordUtil.getJda().getSelfUser().getId();
        tc.getHistory().retrievePast(25).queue(list -> {
            Message mine = list.stream().filter(m -> m.getAuthor().getId().equals(me) && !m.getEmbeds().isEmpty()
                    && m.getEmbeds().get(0).getFooter() != null
                    && String.valueOf(m.getEmbeds().get(0).getFooter().getText()).contains(PANEL_MARKER)).findFirst().orElse(null);
            if (mine != null) mine.editMessageEmbeds(panelEmbed()).setActionRow(menu()).queue(null, err -> { });
            else tc.sendMessageEmbeds(panelEmbed()).setActionRow(menu()).queue(null, err -> { });
        }, err -> plugin.getLogger().warning("Couldn't read #create-ticket: " + err));
    }

    // ------------------------------------------------------------------ helpers

    private Category category() {
        String id = plugin.getConfig().getString("channels.tickets-category", "");
        return id.isEmpty() ? null : DiscordUtil.getJda().getCategoryById(id);
    }

    static Map<String, String> state(TextChannel tc) {
        Map<String, String> m = new HashMap<>();
        String topic = tc.getTopic();
        if (topic == null) return m;
        for (String part : topic.split("\\s+")) {
            int i = part.indexOf(':');
            if (i > 0) m.put(part.substring(0, i), part.substring(i + 1));
        }
        return m;
    }

    static boolean isTicket(TextChannel tc) {
        return state(tc).containsKey("owner") && state(tc).containsKey("no");
    }

    private TextChannel openTicketOf(String userId) {
        Category cat = category();
        if (cat == null) return null;
        return cat.getTextChannels().stream().filter(c -> userId.equals(state(c).get("owner"))).findFirst().orElse(null);
    }

    boolean staff(Member m) {
        if (m == null) return false;
        if (m.hasPermission(Permission.ADMINISTRATOR)) return true;
        List<String> ids = plugin.getConfig().getStringList("roles.staff");
        return m.getRoles().stream().map(Role::getId).anyMatch(ids::contains);
    }

    private static String slug(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return s.isEmpty() ? "user" : s.length() > 20 ? s.substring(0, 20) : s;
    }

    // ------------------------------------------------------------------ open

    @Override
    public void onSelectionMenu(SelectionMenuEvent e) {
        if (!"ticket:open".equals(e.getComponentId()) || e.getValues().isEmpty()) return;
        Type t = type(e.getValues().get(0));
        e.deferReply(true).queue(hook -> open(e.getGuild(), e.getUser(), t, null, hook::sendMessage));
        // Clear the choice in the menu so the same reason can be picked again later.
        if (e.getMessage() != null) e.getMessage().editMessageComponents(ActionRow.of(menu())).queue(null, err -> { });
    }

    /** Opens a ticket for a Discord user. {@code reply} gets one line to show them. */
    void open(Guild g, User user, Type t, String fromGame, Consumer<String> reply) {
        if (!on() || g == null) {
            reply.accept("Tickets are switched off right now. Ask in #support.");
            return;
        }
        Category cat = category();
        if (cat == null) {
            reply.accept("The ticket category isn't set up. Please tell staff in #support.");
            return;
        }
        TextChannel existing = openTicketOf(user.getId());
        if (existing != null) {
            reply.accept("You already have an open ticket: " + existing.getAsMention() + ". Close it before opening another.");
            return;
        }
        long now = System.currentTimeMillis(), cd = plugin.getConfig().getLong("tickets.cooldown-seconds", 300) * 1000;
        Long last = cooldown.get(user.getId());
        if (last != null && now - last < cd) {
            reply.accept("You opened a ticket a moment ago. You can open another in " + ((cd - (now - last)) / 1000 + 1) + " s.");
            return;
        }
        cooldown.put(user.getId(), now);
        int no = nextNumber();
        String name = String.format(Locale.ROOT, "%s-%04d-%s", t.key(), no, slug(user.getName()));
        EnumSet<Permission> member = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_WRITE, Permission.MESSAGE_HISTORY,
                Permission.MESSAGE_ATTACH_FILES, Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_ADD_REACTION);
        ChannelAction<TextChannel> act = g.createTextChannel(name, cat)
                .setTopic("owner:" + user.getId() + " type:" + t.key() + " no:" + no + " claimed:- opened:" + now / 1000)
                .addPermissionOverride(g.getPublicRole(), Collections.emptySet(), EnumSet.of(Permission.VIEW_CHANNEL))
                .addMemberPermissionOverride(user.getIdLong(), member, Collections.emptySet())
                .addMemberPermissionOverride(g.getSelfMember().getIdLong(),
                        EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_WRITE, Permission.MESSAGE_HISTORY,
                                Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_ATTACH_FILES, Permission.MANAGE_CHANNEL,
                                Permission.MANAGE_PERMISSIONS), Collections.emptySet());
        List<String> admins = plugin.getConfig().getStringList("roles.admins");
        for (String rid : plugin.getConfig().getStringList("roles.staff")) {
            if (g.getRoleById(rid) == null) continue;
            // An Admin who also has the Staff role still gets in: a role that allows wins over one that denies.
            if (t.adminsOnly() && !admins.contains(rid)) act = act.addRolePermissionOverride(Long.parseLong(rid), Collections.emptySet(), EnumSet.of(Permission.VIEW_CHANNEL));
            else act = act.addRolePermissionOverride(Long.parseLong(rid), member, Collections.emptySet());
        }
        act.reason("Ticket #" + no + " for " + user.getAsTag()).queue(tc -> {
            reply.accept("Your ticket is open: " + tc.getAsMention());
            welcome(tc, user, t, no, fromGame);
        }, err -> {
            cooldown.remove(user.getId());
            reply.accept("Couldn't open a ticket (" + err.getMessage() + "). Please tell staff in #support.");
            plugin.getLogger().warning("Ticket channel failed: " + err);
        });
    }

    private void welcome(TextChannel tc, User user, Type t, int no, String fromGame) {
        EmbedBuilder em = new EmbedBuilder().setColor(EvadeDiscord.RED).setTitle(t.emoji() + " " + t.label() + " · ticket #" + no)
                .setDescription("Thanks " + user.getAsMention() + ". A staff member will be with you soon. To speed it up, answer these:\n\n"
                        + t.questions())
                .setFooter("Close the ticket with the button when you're done. A copy goes to your DMs.").setTimestamp(Instant.now());
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            UUID uuid = DiscordSRV.getPlugin().getAccountLinkManager().getUuid(user.getId());
            if (uuid != null) {
                String mc = Bukkit.getOfflinePlayer(uuid).getName();
                em.addField("Minecraft account", mc == null ? uuid.toString() : EvadeDiscord.md(mc) + " (linked)", true);
            } else {
                em.addField("Minecraft account", "not linked (#link-your-account)", true);
            }
            if (t.key().equals("appeal") && uuid != null) {
                List<String> past = PunishHistory.lines(plugin.punishFile(), uuid, 5);
                if (!past.isEmpty()) em.addField("Latest punishments", String.join("\n", past), false);
            }
            if (fromGame != null) em.addField("Sent from in game", fromGame, false);
            String ping = ping(t);
            tc.sendMessage(user.getAsMention() + (ping.isEmpty() ? "" : " " + ping)).setEmbeds(em.build())
                    .setActionRow(Button.primary("ticket:claim", "Claim").withEmoji(Emoji.fromUnicode("✋")),
                            Button.danger("ticket:close", "Close").withEmoji(Emoji.fromUnicode("🔒")))
                    .allowedMentions(EnumSet.of(Message.MentionType.USER, Message.MentionType.ROLE)).queue(null, err -> { });
        });
    }

    /** Who hears about a ticket: @Staff, or @Admin for the ones staff can't see. */
    private String ping(Type t) {
        String role = plugin.getConfig().getString(t.adminsOnly() ? "roles.ping-admins" : "roles.ping", "");
        return role.isEmpty() ? "" : "<@&" + role + ">";
    }

    // ------------------------------------------------------------------ buttons

    @Override
    public void onButtonClick(ButtonClickEvent e) {
        String id = e.getComponentId();
        if (!id.startsWith("ticket:") || !(e.getChannel() instanceof TextChannel tc)) return;
        if (!isTicket(tc)) {
            e.reply("This isn't a ticket channel any more.").setEphemeral(true).queue();
            return;
        }
        Map<String, String> st = state(tc);
        boolean staff = staff(e.getMember());
        boolean owner = e.getUser().getId().equals(st.get("owner"));
        switch (id) {
            case "ticket:claim" -> {
                if (!staff) {
                    e.reply("Only staff can claim a ticket.").setEphemeral(true).queue();
                    return;
                }
                if (!"-".equals(st.getOrDefault("claimed", "-"))) {
                    e.reply("Already claimed by <@" + st.get("claimed") + ">.").setEphemeral(true).queue();
                    return;
                }
                tc.getManager().setTopic(tc.getTopic().replace("claimed:-", "claimed:" + e.getUser().getId())).queue(null, err -> { });
                e.editButton(Button.secondary("ticket:claim", "Claimed by " + nameOf(e.getMember())).asDisabled()).queue();
                tc.sendMessage("✋ " + e.getUser().getAsMention() + " has this ticket.").queue(null, err -> { });
            }
            case "ticket:close" -> {
                if (!staff && !owner) {
                    e.reply("Only the person who opened it or staff can close it.").setEphemeral(true).queue();
                    return;
                }
                e.reply("Close this ticket? A transcript is saved and the channel is deleted.").setEphemeral(true)
                        .addActionRow(Button.danger("ticket:close-yes", "Yes, close it"), Button.secondary("ticket:close-no", "Keep it open"))
                        .queue();
            }
            case "ticket:close-no" -> e.editMessage("Kept open.").setActionRows().queue();
            case "ticket:close-yes" -> {
                if (!staff && !owner) return;
                e.editMessage("Closing…").setActionRows().queue();
                close(tc, e.getUser(), null);
            }
            default -> { }
        }
    }

    private static String nameOf(Member m) {
        String n = m == null ? "staff" : m.getEffectiveName();
        return n.length() > 60 ? n.substring(0, 60) : n;
    }

    private void keep(TextChannel tc, String why) {
        closing.remove(tc.getId());
        plugin.getLogger().warning("Ticket " + tc.getName() + " left open: " + why);
        tc.sendMessage("Couldn't save the transcript (" + why + "), so this ticket stays open. Try **Close** again in a minute.").queue(null, x -> { });
    }

    /**
     * Saves a transcript and the ticket's screenshots, sends the owner a copy, then deletes the channel. 1.8.0: the channel is only
     * deleted once the transcript is really saved, and pictures are uploaded again, because Discord's links die with the channel.
     */
    void close(TextChannel tc, User closer, InteractionHook hook) {
        if (!closing.add(tc.getId())) return;   // pressed twice
        Map<String, String> st = state(tc);
        tc.sendMessage("🔒 Closed by " + closer.getAsMention() + ". Saving the transcript…").queue(null, err -> { });
        tc.getIterableHistory().takeAsync(2000).thenAccept(msgs -> {
            List<Message> list = new ArrayList<>(msgs);
            Collections.reverse(list);
            StringBuilder sb = new StringBuilder();
            Type t = type(st.get("type"));
            sb.append("Evade Network ticket #").append(st.get("no")).append(" (").append(t.label()).append(")\n")
                    .append("Channel: #").append(tc.getName()).append("\nClosed by: ").append(closer.getAsTag())
                    .append(" at ").append(TIME.format(Instant.now())).append(" UTC\n\n");
            for (Message m : list) {
                sb.append('[').append(TIME.format(m.getTimeCreated().toInstant())).append("] ").append(m.getAuthor().getAsTag()).append(": ")
                        .append(m.getContentDisplay());
                for (MessageEmbed em : m.getEmbeds()) {
                    if (em.getTitle() != null) sb.append(" [embed: ").append(em.getTitle()).append(']');
                }
                for (Message.Attachment a : m.getAttachments()) sb.append(" [file: ").append(a.getUrl()).append(']');
                sb.append('\n');
            }
            byte[] file = sb.toString().getBytes(StandardCharsets.UTF_8);
            String fname = tc.getName() + ".txt";
            long opened = parseLong(st.get("opened"));
            EmbedBuilder sum = new EmbedBuilder().setColor(EvadeDiscord.BLUE).setTitle(t.emoji() + " Ticket #" + st.get("no") + " closed")
                    .addField("Type", t.label(), true)
                    .addField("Opened by", "<@" + st.get("owner") + ">", true)
                    .addField("Claimed by", "-".equals(st.getOrDefault("claimed", "-")) ? "nobody" : "<@" + st.get("claimed") + ">", true)
                    .addField("Closed by", closer.getAsMention(), true)
                    .addField("Messages", String.valueOf(list.size()), true)
                    .setTimestamp(Instant.now());
            if (opened > 0) sum.addField("Open for", EvadeDiscord.duration(System.currentTimeMillis() - opened * 1000), true);
            List<Message.Attachment> files = new ArrayList<>();
            for (Message m : list) files.addAll(m.getAttachments());
            TextChannel log = plugin.channel(t.adminsOnly() ? "private-transcripts" : "ticket-transcripts");
            if (log == null) {
                keep(tc, "the transcript channel isn't set up");
                return;
            }
            log.sendFile(file, fname).setEmbeds(sum.build()).queue(saved -> Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                saveFiles(log, st.get("no"), files);
                finish(tc, closer, st, file, fname);
            }), err -> keep(tc, String.valueOf(err.getMessage())));
        }).exceptionally(err -> {
            keep(tc, String.valueOf(err.getMessage()));
            return null;
        });
    }

    /** The files that fit in one upload, up to 10 at a time. What's too big for the bot to upload is left out. */
    static List<List<Integer>> batches(List<Integer> sizes, long limit) {
        List<List<Integer>> out = new ArrayList<>();
        List<Integer> now = new ArrayList<>();
        long sum = 0;
        for (int i = 0; i < sizes.size(); i++) {
            if (sizes.get(i) > limit) continue;
            if (!now.isEmpty() && (sum + sizes.get(i) > limit || now.size() == 10)) {
                out.add(now);
                now = new ArrayList<>();
                sum = 0;
            }
            now.add(i);
            sum += sizes.get(i);
        }
        if (!now.isEmpty()) out.add(now);
        return out;
    }

    /** Copies a ticket's screenshots and clips next to its transcript. Runs off the main thread, one upload at a time. */
    private void saveFiles(TextChannel log, String no, List<Message.Attachment> files) {
        if (files.isEmpty()) return;
        long limit = Math.min(log.getGuild().getMaxFileSize(), log.getJDA().getSelfUser().getAllowedFileSize()) - 100_000;
        List<String> lost = new ArrayList<>();
        for (Message.Attachment a : files) {
            if (a.getSize() > limit) lost.add(EvadeDiscord.md(a.getFileName()) + " (" + a.getSize() / 1_048_576 + " MB, too big)");
        }
        for (List<Integer> batch : batches(files.stream().map(Message.Attachment::getSize).toList(), limit)) {
            try {
                var msg = log.sendMessage("Files from ticket #" + no);
                for (int i : batch) {
                    try (var in = files.get(i).retrieveInputStream().get(60, TimeUnit.SECONDS)) {
                        msg = msg.addFile(in.readAllBytes(), files.get(i).getFileName());
                    }
                }
                msg.submit().get(120, TimeUnit.SECONDS);
            } catch (Exception e) {
                plugin.getLogger().warning("Couldn't copy files from ticket #" + no + ": " + e);
                for (int i : batch) lost.add(EvadeDiscord.md(files.get(i).getFileName()));
            }
        }
        if (!lost.isEmpty()) {
            String names = String.join(", ", lost);
            log.sendMessage("Not kept from ticket #" + no + ": " + (names.length() > 1800 ? names.substring(0, 1800) + "…" : names)).queue(null, err -> { });
        }
    }

    private void finish(TextChannel tc, User closer, Map<String, String> st, byte[] file, String fname) {
        DiscordUtil.getJda().retrieveUserById(st.get("owner")).queue(u -> u.openPrivateChannel()
                .flatMap(pc -> pc.sendMessage("Your Evade Network ticket #" + st.get("no") + " was closed. Here's a copy.").addFile(file, fname))
                .queue(null, err -> { }), err -> { });
        tc.delete().reason("Ticket closed by " + closer.getAsTag()).queueAfter(5, TimeUnit.SECONDS, null, err -> closing.remove(tc.getId()));
    }

    private static long parseLong(String s) {
        try {
            return s == null ? 0 : Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ in game: /ticket <message>

    void fromGame(Player p, String msg) {
        UUID uuid = p.getUniqueId();
        String where = plugin.realm(p.getWorld()) + " · " + EvadeDiscord.where(p.getLocation());
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String discordId = DiscordSRV.getPlugin().getAccountLinkManager().getDiscordId(uuid);
            Consumer<String> tell = line -> Bukkit.getScheduler().runTask(plugin, () -> {
                Player on = Bukkit.getPlayer(uuid);
                if (on != null) on.sendMessage(net.kyori.adventure.text.Component.text(
                        DiscordUtil.strip(line.replaceAll("<#\\d+>", "your ticket channel on Discord")),
                        net.kyori.adventure.text.format.NamedTextColor.YELLOW));
            });
            if (discordId == null) {
                tell.accept("Link your Discord first: type /discord link and DM the code to the Evade Network bot. Or use /helpop.");
                return;
            }
            Guild g = plugin.guild();
            if (g == null) {
                tell.accept("Discord isn't connected right now. Use /helpop instead.");
                return;
            }
            DiscordUtil.getJda().retrieveUserById(discordId).queue(
                    u -> open(g, u, type("support"), EvadeDiscord.md(msg) + "\n" + where, tell),
                    err -> tell.accept("Couldn't find your Discord account. Use /helpop instead."));
        });
    }

    // ------------------------------------------------------------------ reminders

    private static final String STAFF_REMINDER = "⏰ Still waiting for a staff reply";
    private static final String MEMBER_REMINDER = "⏰ Do you still need help";
    private static final String LEFT_NOTICE = "🚪 The member who opened this ticket has left";

    /** Every 10 minutes: nudges whoever a ticket is waiting on. What was already sent is read from the channel itself. */
    void remind() {
        if (!on() || !plugin.getConfig().getBoolean("tickets.reminders.enabled", true)) return;
        Category cat = category();
        if (cat == null) return;
        for (TextChannel tc : cat.getTextChannels()) {
            if (!isTicket(tc)) continue;
            String owner = state(tc).get("owner");
            tc.getGuild().retrieveMemberById(owner).queue(m -> remind(tc, true), err -> {
                // Only Discord saying "not a member" means they left; a timeout doesn't.
                if (err instanceof ErrorResponseException e && (e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER
                        || e.getErrorResponse() == ErrorResponse.UNKNOWN_USER)) remind(tc, false);
            });
        }
    }

    private void remind(TextChannel tc, boolean ownerHere) {
        tc.getHistory().retrievePast(100).queue(msgs -> {
            Map<String, String> st = state(tc);
            String owner = st.get("owner");
            List<TicketReminders.Entry> log = new ArrayList<>();
            for (Message m : msgs) {
                TicketReminders.Who who = who(m, owner);
                if (who != null) log.add(0, new TicketReminders.Entry(m.getTimeCreated().toInstant().toEpochMilli(), who));
            }
            var c = plugin.getConfig();
            TicketReminders.Rules rules = new TicketReminders.Rules(c.getDouble("tickets.reminders.staff-hours", 6),
                    c.getDouble("tickets.reminders.member-hours", 72), c.getDouble("tickets.reminders.close-hours", 0));
            String claimed = st.getOrDefault("claimed", "-");
            String staff = !"-".equals(claimed) ? "<@" + claimed + ">" : ping(type(st.get("type")));
            switch (TicketReminders.next(System.currentTimeMillis(), tc.getTimeCreated().toInstant().toEpochMilli(),
                    ownerHere, log, rules)) {
                case REMIND_STAFF -> say(tc, STAFF_REMINDER + ". " + staff);
                case ASK_MEMBER -> say(tc, MEMBER_REMINDER + ", <@" + owner + ">? Reply here if so. "
                        + "If it's sorted, press **Close** on the first message."
                        + (rules.closeHours() > 0 ? " With no reply, this ticket closes by itself in "
                        + EvadeDiscord.duration((long) (rules.closeHours() * 3_600_000)) + "." : ""));
                case TELL_STAFF_MEMBER_LEFT -> say(tc, LEFT_NOTICE + " the Discord. Close it when you're done. " + staff);
                case CLOSE -> close(tc, DiscordUtil.getJda().getSelfUser(), null);
                case NONE -> { }
            }
        }, err -> { });
    }

    private TicketReminders.Who who(Message m, String owner) {
        if (m.getAuthor().getId().equals(DiscordUtil.getJda().getSelfUser().getId())) {
            String s = m.getContentRaw();
            return s.startsWith(STAFF_REMINDER) ? TicketReminders.Who.STAFF_REMINDER
                    : s.startsWith(MEMBER_REMINDER) ? TicketReminders.Who.MEMBER_REMINDER
                    : s.startsWith(LEFT_NOTICE) ? TicketReminders.Who.LEFT_NOTICE : null;
        }
        if (m.getAuthor().isBot() || m.isWebhookMessage()) return null;
        if (m.getAuthor().getId().equals(owner)) return TicketReminders.Who.MEMBER;
        Member by = m.getGuild().getMemberById(m.getAuthor().getId());
        return by == null || staff(by) ? TicketReminders.Who.STAFF : TicketReminders.Who.MEMBER;   // a friend added to the ticket
    }

    private static void say(TextChannel tc, String text) {
        tc.sendMessage(text).allowedMentions(EnumSet.of(Message.MentionType.USER, Message.MentionType.ROLE)).queue(null, err -> { });
    }

    // ------------------------------------------------------------------ staff: add / remove someone

    void add(TextChannel tc, Member m, Consumer<String> reply) {
        tc.putPermissionOverride(m).setAllow(EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_WRITE, Permission.MESSAGE_HISTORY,
                Permission.MESSAGE_ATTACH_FILES)).queue(x -> {
            reply.accept("Added " + m.getAsMention() + " to this ticket.");
            tc.sendMessage(m.getAsMention() + " was added to this ticket.").queue(null, err -> { });
        }, err -> reply.accept("Couldn't add them: " + err.getMessage()));
    }

    void remove(TextChannel tc, Member m, Consumer<String> reply) {
        if (m.getId().equals(state(tc).get("owner"))) {
            reply.accept("That's the person who opened the ticket. Close it instead.");
            return;
        }
        var po = tc.getPermissionOverride(m);
        if (po == null) {
            reply.accept("They weren't added to this ticket.");
            return;
        }
        po.delete().queue(x -> reply.accept("Removed " + m.getEffectiveName() + " from this ticket."),
                err -> reply.accept("Couldn't remove them: " + err.getMessage()));
    }
}
