package com.evadenetwork.discord;

import com.google.gson.JsonObject;
import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.commands.PluginSlashCommand;
import github.scarsz.discordsrv.api.commands.SlashCommand;
import github.scarsz.discordsrv.api.commands.SlashCommandProvider;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.Permission;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.OptionMapping;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.OptionType;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.build.CommandData;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.build.OptionData;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.build.SubcommandData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Discord slash commands, registered through DiscordSRV on the Evade Network guild only. */
final class SlashCommands implements SlashCommandProvider {
    private final EvadeDiscord plugin;

    SlashCommands(EvadeDiscord plugin) {
        this.plugin = plugin;
    }

    @Override
    public Set<PluginSlashCommand> getSlashCommands() {
        String guild = plugin.getConfig().getString("guild", "");
        return Set.of(
                new PluginSlashCommand(plugin, new CommandData("status", "Is Evade Network online? Players, TPS and uptime"), guild),
                new PluginSlashCommand(plugin, new CommandData("online", "Who's playing right now, by realm"), guild),
                new PluginSlashCommand(plugin, new CommandData("player", "Look up a player's Evade Network stats")
                        .addOption(OptionType.STRING, "name", "Minecraft name", true), guild),
                new PluginSlashCommand(plugin, new CommandData("link", "Link your Minecraft account")
                        .addOption(OptionType.STRING, "code", "The 4-digit code you got in game", false), guild),
                new PluginSlashCommand(plugin, new CommandData("verify", "Link your Minecraft account and get your rank's role")
                        .addOption(OptionType.STRING, "code", "The 4-digit code you got in game", false), guild),
                new PluginSlashCommand(plugin, new CommandData("lfg", "Find a duel, a 2v2 partner or an HCF team")
                        .addOptions(new OptionData(OptionType.STRING, "for", "What you're looking for", true).addChoice("A duel", "duel")
                                .addChoice("A 2v2 partner", "2v2").addChoice("An HCF team", "team"))
                        .addOption(OptionType.STRING, "note", "Kit, region, when you play... (optional)", false), guild),
                new PluginSlashCommand(plugin, new CommandData("staff", "Which staff are in game right now"), guild),
                new PluginSlashCommand(plugin, new CommandData("leaderboard", "Top players and teams on Evade Network")
                        .addOptions(new OptionData(OptionType.STRING, "board", "Which one (default: everything together)", false).addChoice("Everything together", "all")
                                .addChoice("HCF", "hcf").addChoice("Kit PvP", "kitpvp").addChoice("Duels", "duels")), guild),
                new PluginSlashCommand(plugin, new StaffCommand("poll", "Staff: post a poll in #polls")
                        .addOption(OptionType.STRING, "question", "The question", true)
                        .addOption(OptionType.STRING, "options", "2 to 5 answers separated by ; (e.g. Yes; No; Maybe)", true)
                        .addOption(OptionType.STRING, "duration", "How long, e.g. 1d (default 1d)", false), guild),
                new PluginSlashCommand(plugin, new StaffCommand("recap", "Staff: post this week's recap in #showcase now"), guild),
                new PluginSlashCommand(plugin, new CommandData("ticket", "Open a private ticket with staff"), guild),
                new PluginSlashCommand(plugin, new StaffCommand("giveaway", "Staff: run giveaways in #giveaways").addSubcommands(
                        new SubcommandData("start", "Start a giveaway")
                                .addOption(OptionType.STRING, "prize", "What they win (keep it cosmetic: never pay-to-win)", true)
                                .addOption(OptionType.STRING, "duration", "How long, e.g. 30m, 2h, 1d12h", true)
                                .addOption(OptionType.INTEGER, "winners", "How many winners (default 1)", false)
                                .addOption(OptionType.STRING, "note", "Extra line under the prize", false),
                        new SubcommandData("end", "End a giveaway now and draw").addOption(OptionType.STRING, "id", "The giveaway's message id", true),
                        new SubcommandData("reroll", "Draw new winners for an ended giveaway").addOption(OptionType.STRING, "id", "The giveaway's message id", true),
                        new SubcommandData("list", "Running giveaways")), guild),
                new PluginSlashCommand(plugin, new StaffCommand("changelog", "Staff: post an entry in #changelog")
                        .addOption(OptionType.STRING, "changes", "What changed. Use ; for a new line", true)
                        .addOption(OptionType.STRING, "title", "Title, e.g. HCF spawn (default: Evade Network)", false), guild),
                new PluginSlashCommand(plugin, new CommandData("close", "Close this ticket (saves a transcript)"), guild),
                new PluginSlashCommand(plugin, new StaffCommand("ticket-add", "Staff: add someone to this ticket")
                        .addOption(OptionType.USER, "member", "Who to add", true), guild),
                new PluginSlashCommand(plugin, new StaffCommand("ticket-remove", "Staff: remove someone from this ticket")
                        .addOption(OptionType.USER, "member", "Who to remove", true), guild),
                new PluginSlashCommand(plugin, new StaffCommand("warn", "Staff: warn a member (saved, and sent to them)")
                        .addOption(OptionType.USER, "member", "Who to warn", true)
                        .addOption(OptionType.STRING, "reason", "What they did. They read this", true), guild),
                new PluginSlashCommand(plugin, new StaffCommand("warnings", "Staff: a member's warnings and in-game punishments")
                        .addOption(OptionType.USER, "member", "Who", true), guild),
                new PluginSlashCommand(plugin, new StaffCommand("say", "Staff: say something in game chat")
                        .addOption(OptionType.STRING, "message", "What to say", true), guild),
                new PluginSlashCommand(plugin, new StaffCommand("whitelist", "Staff: manage the server whitelist")
                        .addSubcommands(new SubcommandData("add", "Add a player").addOption(OptionType.STRING, "name", "Minecraft name", true),
                                new SubcommandData("remove", "Remove a player").addOption(OptionType.STRING, "name", "Minecraft name", true),
                                new SubcommandData("list", "Who's on the whitelist")), guild));
    }

    // ------------------------------------------------------------------ everyone

    @SlashCommand(path = "status")
    public void status(SlashCommandEvent e) {
        e.replyEmbeds(plugin.statusEmbed()).queue();
    }

    @SlashCommand(path = "online")
    public void online(SlashCommandEvent e) {
        EvadeDiscord.Snapshot s = plugin.snapshot();
        EmbedBuilder em = new EmbedBuilder().setColor(EvadeDiscord.GREEN)
                .setTitle("🎮 " + s.online() + " playing on Evade Network");
        if (s.online() == 0) em.setDescription("Nobody's on right now. Be the first: `" + plugin.getConfig().getString("status.ip") + "`");
        for (var r : s.byRealm().entrySet()) {
            List<String> names = r.getValue();
            String v = names.isEmpty() ? "*nobody*" : names.stream().sorted(String.CASE_INSENSITIVE_ORDER).map(EvadeDiscord::md)
                    .collect(Collectors.joining(", "));
            if (v.length() > 1000) v = v.substring(0, 1000) + "…";
            em.addField(r.getKey() + " (" + names.size() + ")", v, false);
        }
        e.replyEmbeds(em.build()).queue();
    }

    @SlashCommand(path = "player", deferReply = true)
    public void player(SlashCommandEvent e) {
        String name = opt(e, "name").trim();
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            e.getHook().sendMessage("That isn't a Minecraft name.").queue();
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            OfflinePlayer p = Bukkit.getOfflinePlayerIfCached(name);
            if (p == null || !p.hasPlayedBefore() && !p.isOnline()) {
                e.getHook().sendMessage("**" + EvadeDiscord.md(name) + "** hasn't played on Evade Network yet.").queue();
                return;
            }
            EmbedBuilder em = new EmbedBuilder().setColor(EvadeDiscord.BLUE).setTitle(p.getName())
                    .setThumbnail("https://mc-heads.net/avatar/" + p.getUniqueId() + "/64");
            Player on = p.getPlayer();
            em.addField("Status", on != null ? "🔴 Online in **" + plugin.realm(on.getWorld()) + "**"
                    : "⚫ Offline · last seen <t:" + p.getLastSeen() / 1000 + ":R>", false);
            em.addField("First joined", "<t:" + p.getFirstPlayed() / 1000 + ":D>", true);
            try {
                long ticks = p.getStatistic(Statistic.PLAY_ONE_MINUTE);
                em.addField("Playtime", EvadeDiscord.duration(ticks * 50), true);
                em.addField("Kills", String.valueOf(p.getStatistic(Statistic.PLAYER_KILLS)), true);
                em.addField("Deaths", String.valueOf(p.getStatistic(Statistic.DEATHS)), true);
            } catch (Exception ignored) {
                // stats file missing
            }
            em.setFooter("In-game: /stats " + p.getName() + " for HCF and Kit PvP stats");
            var uuid = p.getUniqueId();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                String discordId = DiscordSRV.getPlugin().getAccountLinkManager().getDiscordId(uuid);
                if (discordId != null && plugin.getConfig().getBoolean("player-command.show-discord", false)) em.addField("Discord", "<@" + discordId + ">", true);
                e.getHook().sendMessageEmbeds(em.build()).queue();
            });
        });
    }

    @SlashCommand(path = "verify")
    public void verify(SlashCommandEvent e) {
        link(e);
    }

    @SlashCommand(path = "link")
    public void link(SlashCommandEvent e) {
        plugin.linking.command(e, opt(e, "code"));
    }

    @SlashCommand(path = "lfg")
    public void lfg(SlashCommandEvent e) {
        plugin.lfg.command(e, opt(e, "for"), opt(e, "note"));
    }

    // ------------------------------------------------------------------ community

    @SlashCommand(path = "staff", deferReply = true)
    public void staffOnline(SlashCommandEvent e) {
        Bukkit.getScheduler().runTask(plugin, () -> e.getHook().sendMessage(plugin.community.staffOnline()).queue());
    }

    @SlashCommand(path = "leaderboard")
    public void leaderboard(SlashCommandEvent e) {
        String which = opt(e, "board");
        if (which.isEmpty() || which.equals("all")) {
            e.replyEmbeds(plugin.community.leaderboard()).queue();
            return;
        }
        JsonObject feed = plugin.eventFeed.feed();
        if (feed == null || !feed.has("boards")) {
            e.reply("That leaderboard isn't up right now. Try again in a minute.").setEphemeral(true).queue();
            return;
        }
        e.replyEmbeds(EventText.boards(which, feed.getAsJsonObject("boards")).build()).queue();
    }

    @SlashCommand(path = "poll")
    public void poll(SlashCommandEvent e) {
        if (!staff(e)) return;
        String q = opt(e, "question").trim();
        List<String> opts = java.util.Arrays.stream(opt(e, "options").split(";")).map(String::trim).filter(x -> !x.isEmpty()).toList();
        long ms = opt(e, "duration").isBlank() ? 86_400_000L : Giveaways.duration(opt(e, "duration"));
        if (q.isEmpty() || q.length() > 200 || opts.size() < 2 || opts.size() > 5 || ms < 60_000 || ms > 14L * 86_400_000) {
            e.reply("Give a question, 2 to 5 answers split by `;`, and a duration from 1m to 14d.").setEphemeral(true).queue();
            return;
        }
        e.deferReply(true).queue(h -> plugin.community.startPoll(e.getUser().getId(), q, opts, ms, line -> h.sendMessage(line).queue()));
    }

    @SlashCommand(path = "recap")
    public void recap(SlashCommandEvent e) {
        if (!staff(e)) return;
        plugin.community.recap(false);
        e.reply("Posted this week's recap so far in #showcase.").setEphemeral(true).queue();
    }

    // ------------------------------------------------------------------ tickets

    @SlashCommand(path = "ticket")
    public void ticket(SlashCommandEvent e) {
        e.reply("Pick what you need help with:").addActionRow(plugin.tickets.menu()).setEphemeral(true).queue();
    }

    @SlashCommand(path = "close")
    public void close(SlashCommandEvent e) {
        if (!(e.getChannel() instanceof TextChannel tc) || !Tickets.isTicket(tc)) {
            e.reply("Use this inside a ticket channel.").setEphemeral(true).queue();
            return;
        }
        boolean owner = e.getUser().getId().equals(Tickets.state(tc).get("owner"));
        if (!owner && !plugin.tickets.staff(e.getMember())) {
            e.reply("Only the person who opened it or staff can close it.").setEphemeral(true).queue();
            return;
        }
        e.reply("Closing…").setEphemeral(true).queue();
        plugin.tickets.close(tc, e.getUser(), null);
    }

    @SlashCommand(path = "ticket-add")
    public void ticketAdd(SlashCommandEvent e) {
        ticketMember(e, true);
    }

    @SlashCommand(path = "ticket-remove")
    public void ticketRemove(SlashCommandEvent e) {
        ticketMember(e, false);
    }

    private void ticketMember(SlashCommandEvent e, boolean add) {
        if (!staff(e)) return;
        OptionMapping o = e.getOption("member");
        Member m = o == null ? null : o.getAsMember();
        if (!(e.getChannel() instanceof TextChannel tc) || !Tickets.isTicket(tc) || m == null) {
            e.reply("Use this inside a ticket channel, on a member of this server.").setEphemeral(true).queue();
            return;
        }
        e.deferReply(true).queue(hook -> {
            if (add) plugin.tickets.add(tc, m, line -> hook.sendMessage(line).queue());
            else plugin.tickets.remove(tc, m, line -> hook.sendMessage(line).queue());
        });
    }

    // ------------------------------------------------------------------ giveaways + changelog

    @SlashCommand(path = "giveaway/start")
    public void giveawayStart(SlashCommandEvent e) {
        if (!staff(e)) return;
        String prize = opt(e, "prize").trim();
        long ms = Giveaways.duration(opt(e, "duration"));
        OptionMapping w = e.getOption("winners");
        int winners = w == null ? 1 : (int) Math.max(1, Math.min(20, w.getAsLong()));
        if (prize.isEmpty() || prize.length() > 200 || ms < 60_000 || ms > 30L * 86_400_000) {
            e.reply("Give a prize (up to 200 characters) and a duration from 1m to 30d, like `2h` or `1d12h`.").setEphemeral(true).queue();
            return;
        }
        e.deferReply(true).queue(h -> plugin.giveaways.start(e.getUser().getId(), prize, ms, winners, opt(e, "note"),
                line -> h.sendMessage(line).queue()));
    }

    @SlashCommand(path = "giveaway/end")
    public void giveawayEnd(SlashCommandEvent e) {
        if (!staff(e)) return;
        e.deferReply(true).queue(h -> plugin.giveaways.end(opt(e, "id").trim(), line -> h.sendMessage(line).queue()));
    }

    @SlashCommand(path = "giveaway/reroll")
    public void giveawayReroll(SlashCommandEvent e) {
        giveawayEnd(e);
    }

    @SlashCommand(path = "giveaway/list")
    public void giveawayList(SlashCommandEvent e) {
        if (!staff(e)) return;
        e.reply(plugin.giveaways.list()).setEphemeral(true).queue();
    }

    @SlashCommand(path = "changelog")
    public void changelog(SlashCommandEvent e) {
        if (!staff(e)) return;
        String body = opt(e, "changes").trim();
        if (body.isEmpty()) {
            e.reply("Write what changed.").setEphemeral(true).queue();
            return;
        }
        List<String> lines = java.util.Arrays.stream(body.split(";")).map(String::trim).filter(x -> !x.isEmpty()).toList();
        String title = opt(e, "title").isBlank() ? "Evade Network" : opt(e, "title").trim();
        e.deferReply(true).queue(h -> plugin.changelog.post(title, lines, line -> h.sendMessage(line).queue()));
    }

    // ------------------------------------------------------------------ staff

    @SlashCommand(path = "warn")
    public void warn(SlashCommandEvent e) {
        if (!staff(e)) return;
        Member m = e.getOption("member") == null ? null : e.getOption("member").getAsMember();
        String why = opt(e, "reason").trim();
        if (m == null || why.isEmpty() || why.length() > 500) {
            e.reply("Pick someone who is in this Discord, and give a reason of up to 500 characters.").setEphemeral(true).queue();
            return;
        }
        e.deferReply(true).queue(h -> Bukkit.getScheduler().runTaskAsynchronously(plugin,
                () -> plugin.warnings.warn(m, e.getUser(), why, line -> h.sendMessage(line).queue())));
    }

    @SlashCommand(path = "warnings")
    public void warnings(SlashCommandEvent e) {
        if (!staff(e)) return;
        Member m = e.getOption("member") == null ? null : e.getOption("member").getAsMember();
        if (m == null) {
            e.reply("Pick someone who is in this Discord.").setEphemeral(true).queue();
            return;
        }
        e.deferReply(true).queue(h -> Bukkit.getScheduler().runTaskAsynchronously(plugin,
                () -> h.sendMessage(plugin.warnings.list(m)).queue()));
    }

    @SlashCommand(path = "say")
    public void say(SlashCommandEvent e) {
        if (!staff(e)) return;
        String msg = opt(e, "message").replace('§', ' ').trim();
        if (msg.isEmpty() || msg.length() > 256) {
            e.reply("Say something up to 256 characters.").setEphemeral(true).queue();
            return;
        }
        String who = e.getMember() == null ? e.getUser().getName() : e.getMember().getEffectiveName();
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.broadcast(Component.text("[Discord] ", NamedTextColor.BLUE)
                .append(Component.text(who + ": ", NamedTextColor.RED)).append(Component.text(msg, NamedTextColor.WHITE))));
        plugin.getLogger().info("/say from Discord by " + e.getUser().getAsTag() + ": " + msg);
        e.reply("Said in game: " + EvadeDiscord.md(msg)).setEphemeral(true).queue();
    }

    @SlashCommand(path = "whitelist/add")
    public void whitelistAdd(SlashCommandEvent e) {
        whitelist(e, true);
    }

    @SlashCommand(path = "whitelist/remove")
    public void whitelistRemove(SlashCommandEvent e) {
        whitelist(e, false);
    }

    @SlashCommand(path = "whitelist/list")
    public void whitelistList(SlashCommandEvent e) {
        if (!staff(e)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            var names = Bukkit.getWhitelistedPlayers().stream().map(OfflinePlayer::getName).filter(n -> n != null)
                    .sorted(String.CASE_INSENSITIVE_ORDER).map(EvadeDiscord::md).collect(Collectors.joining(", "));
            String head = "Whitelist is **" + (Bukkit.hasWhitelist() ? "on" : "off") + "**. ";
            String body = names.isEmpty() ? "Nobody's on it." : names;
            if (body.length() > 1800) body = body.substring(0, 1800) + "…";
            e.reply(head + body).setEphemeral(true).queue();
        });
    }

    private void whitelist(SlashCommandEvent e, boolean add) {
        if (!staff(e)) return;
        String name = opt(e, "name").trim();
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            e.reply("That isn't a Minecraft name.").setEphemeral(true).queue();
            return;
        }
        e.deferReply(true).queue();
        Bukkit.getScheduler().runTask(plugin, () -> {
            boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "whitelist " + (add ? "add " : "remove ") + name);
            plugin.getLogger().info("/whitelist " + (add ? "add " : "remove ") + name + " from Discord by " + e.getUser().getAsTag());
            e.getHook().sendMessage((ok ? (add ? "Added **" : "Removed **") + EvadeDiscord.md(name) + (add ? "** to" : "** from")
                    + " the whitelist." : "The server didn't take that command.")
                    + (Bukkit.hasWhitelist() ? "" : " (The whitelist is off, so everyone can join anyway.)")).queue();
        });
    }

    /** Staff = a Discord role from roles.staff, or Administrator. Says no in a private reply otherwise. */
    private boolean staff(SlashCommandEvent e) {
        Member m = e.getMember();
        List<String> ids = plugin.getConfig().getStringList("roles.staff");
        boolean ok = m != null && (m.hasPermission(Permission.ADMINISTRATOR)
                || m.getRoles().stream().map(Role::getId).anyMatch(ids::contains));
        if (!ok) e.reply("That's a staff command.").setEphemeral(true).queue();
        return ok;
    }

    private static String opt(SlashCommandEvent e, String name) {
        OptionMapping o = e.getOption(name);
        return o == null ? "" : o.getAsString();
    }
}
