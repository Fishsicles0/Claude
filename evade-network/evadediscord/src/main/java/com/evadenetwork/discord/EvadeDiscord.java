package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.Subscribe;
import github.scarsz.discordsrv.api.events.DiscordReadyEvent;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.JDA;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Category;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Message;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.util.DiscordUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Evade Network's Discord bridge. Runs on DiscordSRV's bot connection, so there is one bot and one token.
 *
 * <ul>
 *   <li>Live status embed in #server-status, edited every minute (players by realm, TPS, uptime), and the
 *       "🔴 Online: N" counter channel at the top (category name on old configs).</li>
 *   <li>#server-alerts for staff: server started / stopping, TPS lag warnings and recovery, backup notices.</li>
 *   <li>#milestones: first joins and votes (NuVotifier, optional).</li>
 *   <li>#reports for staff: /helpop, and a copy of EvadeHCF's /report, with realm and coordinates.</li>
 *   <li>Discord slash commands: /status /online /player /link for everyone, /say /whitelist for staff.</li>
 *   <li>Linked players with evadediscord.staff get the Discord Staff role.</li>
 * </ul>
 */
public final class EvadeDiscord extends JavaPlugin implements Listener {
    /** Same marker the hourly network_status.py looks for, so the two share one status message. */
    static final String STATUS_MARKER = "server-setup:status-live:0";
    static final int RED = 0xE5383B, GREEN = 0xE5383B /* 1.5.1: no green anywhere on the Discord (John) */, ORANGE = 0xFF922B, BLUE = 0x4DABF7, GOLD = 0xFFD43B;

    private final long started = System.currentTimeMillis();
    volatile boolean ready;
    private volatile Snapshot snapshot = Snapshot.EMPTY;
    private volatile String statusMessageId;
    private volatile String lastCategoryName;
    private volatile long lastCategoryRename;
    private boolean lagging;
    private int lowSamples;
    private long lastLagWarn;
    private final Map<UUID, Long> helpopCooldown = new HashMap<>();
    private final Map<UUID, Long> reportCooldown = new HashMap<>();
    private final Map<UUID, Long> appealCooldown = new HashMap<>();
    private SlashCommands slash;
    Tickets tickets;
    Reports reports; // 1.8.0: buttons on #reports
    Warnings warnings;
    Giveaways giveaways;
    Changelog changelog;
    Community community;
    Ranks ranks;
    StoreRankRoles storeRanks;
    HcfFeed hcfFeed; // 1.5.0: deathban DMs + live #faction-top
    EventFeed eventFeed; // 1.7.0: events, winners and leaderboards from the game
    Lfg lfg;
    Linking linking;
    private MemberRole memberRole;

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onEnable() {
        saveDefaultConfig();
        mergeDefaults();
        Bukkit.getPluginManager().registerEvents(this, this);
        tickets = new Tickets(this);
        reports = new Reports(this);
        warnings = new Warnings(this);
        giveaways = new Giveaways(this);
        changelog = new Changelog(this);
        community = new Community(this);
        Bukkit.getPluginManager().registerEvents(community, this);
        ranks = new Ranks(this);
        Bukkit.getPluginManager().registerEvents(ranks, this);
        hcfFeed = new HcfFeed(this);
        eventFeed = new EventFeed(this);
        lfg = new Lfg(this);
        linking = new Linking(this);
        memberRole = new MemberRole(this);
        storeRanks = new StoreRankRoles(this);
        slash = new SlashCommands(this);
        DiscordSRV.api.subscribe(this);
        DiscordSRV.api.subscribe(linking);
        DiscordSRV.api.addSlashCommandProvider(slash);
        Votes.hook(this);
        // DiscordSRV may already be connected (plugin reload) or connect later (normal boot).
        if (DiscordUtil.getJda() != null && DiscordUtil.getJda().getStatus() == JDA.Status.CONNECTED) onReady(null);
        Bukkit.getScheduler().runTaskTimer(this, this::sample, 20L, 20L * 20);   // TPS + snapshot every 20 s
        long every = Math.max(30, getConfig().getInt("status.every-seconds", 60)) * 20L;
        Bukkit.getScheduler().runTaskTimer(this, this::pushStatus, 20L * 15, every);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            if (ready) giveaways.tick();
            if (ready) community.tickPolls();
            if (ready) lfg.tick();
        }, 20L * 30, 20L * 15);
        Bukkit.getScheduler().runTaskTimer(this, () -> community.every5(), 20L * 60, 20L * 300);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            if (ready) tickets.remind();
        }, 20L * 120, 20L * 600);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            if (ready && getConfig().getBoolean("recap.enabled", true)) community.maybeRecap();
        }, 20L * 60, 20L * 60);
    }

    @Subscribe
    public void onReady(DiscordReadyEvent e) {
        if (ready) return;
        ready = true;
        DiscordSRV.api.updateSlashCommands();
        DiscordUtil.getJda().addEventListener(tickets, reports, giveaways, community, lfg, memberRole);
        tickets.ensurePanel();
        changelog.onBoot();
        getLogger().info("Discord is ready: status, alerts, milestones, reports and slash commands are on.");
        long took = (System.currentTimeMillis() - started) / 1000;
        alert(new EmbedBuilder().setColor(GREEN).setTitle("🔴 Server started")
                .setDescription("Evade Network is up" + (took > 0 ? " (EvadeDiscord ready " + took + " s after enable)." : ".")));
        Bukkit.getScheduler().runTask(this, this::pushStatus);
    }

    @Override
    public void onDisable() {
        if (!ready) return;
        try {
            TextChannel alerts = channel("alerts");
            if (alerts != null) alerts.sendMessageEmbeds(new EmbedBuilder().setColor(ORANGE).setTitle("🟠 Server stopping")
                    .setDescription("Restart or shutdown. Players online: " + Bukkit.getOnlinePlayers().size())
                    .setTimestamp(Instant.now()).build()).submit().get(4, TimeUnit.SECONDS);
            TextChannel status = channel("status");
            if (status != null && statusMessageId != null) status.editMessageEmbedsById(statusMessageId, offlineEmbed())
                    .submit().get(4, TimeUnit.SECONDS);
        } catch (Exception ex) {
            getLogger().warning("Couldn't post the shutdown notice: " + ex);
        }
        try {
            community.every5();
            if (DiscordUtil.getJda() != null) DiscordUtil.getJda().removeEventListener(tickets, reports, giveaways, community, lfg);
            DiscordSRV.api.removeSlashCommandProvider(slash);
            DiscordSRV.api.unsubscribe(this);
            DiscordSRV.api.unsubscribe(linking);
        } catch (Throwable ignored) {
        }
    }

    /**
     * DiscordSRV without a chat plugin only relays its "global" channel from Discord to the game and silently drops
     * the rest (hcf-chat, kitpvp-chat). Relay those ourselves, to everyone (in-game chat is server-wide), tagged
     * with the realm, and stop DiscordSRV from also handling them.
     */
    @Subscribe
    public void onDiscordChat(github.scarsz.discordsrv.api.events.DiscordGuildMessagePostProcessEvent e) {
        if (e.isCancelled() || e.getChannel() == null) return;
        if (DiscordSRV.getPlugin().getPluginHooks().stream().anyMatch(h -> h instanceof github.scarsz.discordsrv.hooks.chat.ChatHook)) return;
        String game = DiscordSRV.getPlugin().getDestinationGameChannelNameForTextChannel(e.getChannel());
        if (game == null) return;
        boolean global = game.equalsIgnoreCase("global"); // DiscordSRV sends that one itself
        String label = getConfig().getString("discord-to-game." + game.toLowerCase(Locale.ROOT), "");
        if (!global && label.isEmpty()) return; // not a relayed channel (e.g. staff alerts)
        if (GameChat.held(this, e) || global) return;
        e.setCancelled(true);
        String line = "\u00a78[\u00a7c" + label + "\u00a78] \u00a7r" + github.scarsz.discordsrv.util.MessageUtil.toLegacy(e.getMinecraftMessage());
        Bukkit.getScheduler().runTask(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) p.sendMessage(line);
            Bukkit.getConsoleSender().sendMessage(line);
        });
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Writes settings added in newer versions into an older config.yml. Needed because getString(path, "") returns
     * the "" fallback, not the jar default, when a key is missing from the file (that's how an upgraded server lost
     * discord-to-game and #hcf-chat stopped reaching the game).
     */
    private void mergeDefaults() {
        getConfig().options().copyDefaults(true);
        saveConfig();
        reloadConfig(); // getString(path, "") skips defaults: without this, new keys only count after the next restart
    }

    TextChannel channel(String key) {
        String id = getConfig().getString("channels." + key, "");
        JDA jda = DiscordUtil.getJda();
        return id.isEmpty() || jda == null ? null : jda.getTextChannelById(id);
    }

    Guild guild() {
        JDA jda = DiscordUtil.getJda();
        return jda == null ? null : jda.getGuildById(getConfig().getString("guild", ""));
    }

    String realm(World w) {
        return getConfig().getString("realms." + w.getName(), "HCF");
    }

    Snapshot snapshot() {
        return snapshot;
    }

    long uptimeMillis() {
        return System.currentTimeMillis() - started;
    }

    static String duration(long ms) {
        long m = ms / 60000, d = m / 1440, h = m / 60 % 24;
        if (d > 0) return d + "d " + h + "h";
        if (m >= 60) return h + "h " + (m % 60) + "m";
        return m + "m";
    }

    static String md(String s) {
        return DiscordUtil.escapeMarkdown(s == null ? "" : s);
    }

    private void alert(EmbedBuilder e) {
        TextChannel tc = channel("alerts");
        if (tc != null) tc.sendMessageEmbeds(e.setTimestamp(Instant.now()).build()).queue(null, err -> { });
    }

    void milestone(EmbedBuilder e) {
        TextChannel tc = channel("milestones");
        if (tc != null) tc.sendMessageEmbeds(e.setTimestamp(Instant.now()).build()).queue(null, err -> { });
    }

    /** What /punish did, written by EvadeHCF. */
    java.io.File punishFile() {
        return new java.io.File(Bukkit.getWorldContainer(), "plugins/EvadeHCF/punish-history.yml");
    }

    private String pingRole() {
        String id = getConfig().getString("roles.ping", "");
        return id.isEmpty() ? "" : "<@&" + id + ">";
    }

    // ------------------------------------------------------------------ status

    /** What the server looks like right now; read on the main thread, used from Discord threads. */
    record Snapshot(int online, int max, Map<String, List<String>> byRealm, double tps, double mspt, long at) {
        static final Snapshot EMPTY = new Snapshot(0, 0, Map.of(), 20, 0, 0);
    }

    private void sample() {
        Map<String, List<String>> by = new LinkedHashMap<>();
        by.put("Hub", new ArrayList<>());
        by.put("HCF", new ArrayList<>());
        by.put("Kit PvP", new ArrayList<>());
        for (Player p : Bukkit.getOnlinePlayers()) by.computeIfAbsent(realm(p.getWorld()), k -> new ArrayList<>()).add(p.getName());
        double tps = Math.min(20.0, Bukkit.getTPS()[0]);
        snapshot = new Snapshot(Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers(), by, tps, Bukkit.getAverageTickTime(),
                System.currentTimeMillis());
        checkLag(tps);
        community.peak(snapshot.online());
    }

    private void checkLag(double tps) {
        if (!ready || !getConfig().getBoolean("lag.enabled", true)) return;
        double warn = getConfig().getDouble("lag.warn-below-tps", 15), ok = getConfig().getDouble("lag.ok-above-tps", 18.5);
        long cooldown = getConfig().getLong("lag.cooldown", 600) * 1000;
        if (uptimeMillis() < 120_000) return; // start-up is always slow
        if (tps < warn) {
            if (++lowSamples >= 2 && !lagging && System.currentTimeMillis() - lastLagWarn > cooldown) {
                lagging = true;
                lastLagWarn = System.currentTimeMillis();
                alert(new EmbedBuilder().setColor(RED).setTitle("⚠️ Lag: TPS " + String.format(Locale.ROOT, "%.1f", tps))
                        .setDescription(lagDetails()));
            }
        } else {
            lowSamples = 0;
            if (lagging && tps > ok) {
                lagging = false;
                alert(new EmbedBuilder().setColor(GREEN).setTitle("🔴 TPS back to " + String.format(Locale.ROOT, "%.1f", tps))
                        .setDescription("Lag cleared after " + duration(System.currentTimeMillis() - lastLagWarn) + "."));
            }
        }
    }

    private String lagDetails() {
        StringBuilder sb = new StringBuilder();
        sb.append("MSPT **").append(String.format(Locale.ROOT, "%.1f", Bukkit.getAverageTickTime())).append("** · Players **")
                .append(Bukkit.getOnlinePlayers().size()).append("**\n\n**By world** (entities · loaded chunks · players)\n");
        for (World w : Bukkit.getWorlds()) {
            sb.append("`").append(w.getName()).append("` ").append(w.getEntityCount()).append(" · ")
                    .append(w.getChunkCount()).append(" · ").append(w.getPlayerCount()).append('\n');
        }
        return sb.toString();
    }

    MessageEmbed statusEmbed() {
        Snapshot s = snapshot;
        String ip = getConfig().getString("status.ip", "play.evadenetwork.com");
        long now = System.currentTimeMillis() / 1000;
        EmbedBuilder e = new EmbedBuilder().setColor(GREEN).setTitle("🔴 Evade Network is online")
                .setDescription("Live from the server. Updated <t:" + now + ":R>, every minute.")
                .addField("Players", "**" + s.online() + "** / " + s.max(), true)
                .addField("IP", "`" + ip + "`", true)
                .addField("Versions", getConfig().getString("status.versions", "Java 1.7 – 26.4"), true);
        StringBuilder realms = new StringBuilder();
        for (var r : s.byRealm().entrySet()) realms.append("**").append(r.getKey()).append("** ").append(r.getValue().size()).append("   ");
        e.addField("Realms", realms.toString().trim(), false);
        e.addField("TPS", tpsBadge(s.tps()), true);
        e.addField("Uptime", duration(uptimeMillis()), true);
        e.setFooter("Evade Network · " + STATUS_MARKER);
        return e.build();
    }

    static String tpsBadge(double tps) {
        String dot = tps >= 18 ? "🔴" : tps >= 15 ? "🟠" : "⚠️";
        return dot + " " + String.format(Locale.ROOT, "%.1f", tps);
    }

    private MessageEmbed offlineEmbed() {
        long now = System.currentTimeMillis() / 1000;
        return new EmbedBuilder().setColor(ORANGE).setTitle("🟠 Evade Network is restarting")
                .setDescription("The server is restarting or down for maintenance. It's usually back in a minute or two.\n\n"
                        + "Went down <t:" + now + ":R>.")
                .setFooter("Evade Network · " + STATUS_MARKER).build();
    }

    private void pushStatus() {
        if (!ready || !getConfig().getBoolean("status.enabled", true)) return;
        int online = snapshot.online();
        // 1.5.1: the live card in #server-status is off by default (John removed it); the counter below stays.
        TextChannel tc = getConfig().getBoolean("status.card", false) ? channel("status") : null;
        if (tc == null) {
            // no card
        } else if (statusMessageId != null) {
            MessageEmbed embed = statusEmbed();
            tc.editMessageEmbedsById(statusMessageId, embed).queue(null, err -> statusMessageId = null);
        } else {
            MessageEmbed embed = statusEmbed();
            String me = DiscordUtil.getJda().getSelfUser().getId();
            tc.getHistory().retrievePast(25).queue(list -> {
                Message mine = list.stream().filter(m -> m.getAuthor().getId().equals(me) && !m.getEmbeds().isEmpty()
                        && m.getEmbeds().get(0).getFooter() != null
                        && String.valueOf(m.getEmbeds().get(0).getFooter().getText()).contains(STATUS_MARKER)).findFirst().orElse(null);
                if (mine != null) {
                    statusMessageId = mine.getId();
                    mine.editMessageEmbeds(embed).queue(null, err -> { });
                } else {
                    tc.sendMessageEmbeds(embed).queue(m -> statusMessageId = m.getId(), err -> { });
                }
            }, err -> { });
        }
        // The live count sits in a locked voice channel at the very top ("🔴 Online: N", 1.5.1). Older configs
        // without channels.online-counter keep the count in the category name. Discord allows two renames per
        // 10 minutes per channel, so stay well under.
        String counterId = getConfig().getString("channels.online-counter", "");
        String catId = getConfig().getString("channels.status-category", "");
        if (System.currentTimeMillis() - lastCategoryRename > 600_000) {
            github.scarsz.discordsrv.dependencies.jda.api.entities.GuildChannel target = null;
            String name;
            if (!counterId.isEmpty()) {
                target = DiscordUtil.getJda().getVoiceChannelById(counterId);
                name = "🔴 Online: " + online;
            } else {
                if (!catId.isEmpty()) target = DiscordUtil.getJda().getCategoryById(catId);
                name = "📌 Important · 🔴 " + online + " online";
            }
            if (target != null && !name.equals(target.getName()) && !name.equals(lastCategoryName)) {
                lastCategoryRename = System.currentTimeMillis();
                lastCategoryName = name;
                target.getManager().setName(name).queue(null, err -> { });
            }
        }
    }

    // ------------------------------------------------------------------ events

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (ready && !p.hasPlayedBefore() && getConfig().getBoolean("milestones.first-join", true)) {
            int n = Bukkit.getOfflinePlayers().length;
            milestone(new EmbedBuilder().setColor(BLUE).setTitle("👋 Welcome, " + p.getName() + "!")
                    .setDescription("**" + md(p.getName()) + "** joined Evade Network for the first time. Player **#" + n + "**.")
                    .setThumbnail("https://mc-heads.net/avatar/" + p.getUniqueId() + "/64"));
        }
        if (ready && p.hasPermission("evadediscord.staff")) syncStaffRole(p.getUniqueId());
    }

    private void syncStaffRole(UUID uuid) {
        String roleId = getConfig().getString("roles.sync-staff", "");
        if (roleId.isEmpty()) return;
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            String discordId = DiscordSRV.getPlugin().getAccountLinkManager().getDiscordId(uuid);
            Guild g = guild();
            if (discordId == null || g == null) return;
            Role role = g.getRoleById(roleId);
            if (role == null) return;
            g.retrieveMemberById(discordId).queue(m -> {
                if (!m.getRoles().contains(role)) g.addRoleToMember(m, role).reason("EvadeDiscord: staff in game").queue(null, err -> { });
            }, err -> { });
        });
    }

    /** Copies EvadeHCF's /report to #reports. EvadeHCF still handles the report itself in game. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onReportCommand(PlayerCommandPreprocessEvent e) {
        if (!ready || !getConfig().getBoolean("reports.forward-report-command", true)) return;
        String[] a = e.getMessage().trim().split("\\s+", 3);
        String cmd = a[0].toLowerCase(Locale.ROOT);
        if (cmd.equals("/appeal") || cmd.equals("/evadehcf:appeal")) {
            appeal(e.getPlayer(), e.getMessage().trim());
            return;
        }
        if (!cmd.equals("/report") && !cmd.equals("/evadehcf:report")) return;
        if (a.length < 3 || a[1].equalsIgnoreCase(e.getPlayer().getName())) return;
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (now - reportCooldown.getOrDefault(p.getUniqueId(), 0L) < 30_000) return;
        reportCooldown.put(p.getUniqueId(), now);
        Player target = Bukkit.getPlayerExact(a[1]);
        EmbedBuilder em = base(p, ORANGE, "🚨 Report: " + a[1]).setDescription(md(a[2]));
        em.addField("Reported", md(a[1]) + (target != null ? " (online, " + realm(target.getWorld()) + " · " + where(target.getLocation()) + ")" : " (offline)"), false);
        reports.post(pingRole(), em.build(), p.getUniqueId());
    }

    /** 1.8.0: /appeal only told staff who were online. Same limits as EvadeHCF: three words, one every 10 minutes. */
    private void appeal(Player p, String line) {
        String[] a = line.split("\\s+", 2);
        if (a.length < 2 || a[1].split("\\s+").length < 3) return;
        long now = System.currentTimeMillis();
        if (now - appealCooldown.getOrDefault(p.getUniqueId(), 0L) < 600_000) return;
        appealCooldown.put(p.getUniqueId(), now);
        reports.post(pingRole(), base(p, BLUE, "⚖️ Appeal").setDescription(md(a[1]))
                .setFooter("If you gave the punishment, let someone else read this.").build(), p.getUniqueId());
    }

    private EmbedBuilder base(Player p, int color, String title) {
        return new EmbedBuilder().setColor(color).setTitle(title)
                .setAuthor(p.getName(), null, "https://mc-heads.net/avatar/" + p.getUniqueId() + "/64")
                .addField("From", md(p.getName()) + " · " + realm(p.getWorld()) + " · " + where(p.getLocation()), false)
                .setTimestamp(Instant.now());
    }

    static String where(Location l) {
        return "`" + l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ() + "`";
    }

    // ------------------------------------------------------------------ in-game commands

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (c.getName().equalsIgnoreCase("helpop")) return helpop(s, a);
        if (c.getName().equalsIgnoreCase("ticket")) {
            if (!(s instanceof Player p)) {
                s.sendMessage("Players only.");
            } else if (a.length == 0) {
                p.sendMessage(Component.text("Usage: /ticket <what you need>. Opens a private ticket with staff on Discord.", NamedTextColor.RED));
            } else if (!ready) {
                p.sendMessage(Component.text("Discord isn't connected right now. Use /helpop instead.", NamedTextColor.RED));
            } else {
                p.sendMessage(Component.text("Opening a ticket on Discord…", NamedTextColor.GRAY));
                tickets.fromGame(p, String.join(" ", a));
            }
            return true;
        }
        // /evadediscord
        String sub = a.length == 0 ? "status" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                reloadConfig();
                mergeDefaults();
                statusMessageId = null;
                s.sendMessage(Component.text("EvadeDiscord config reloaded.", NamedTextColor.GREEN));
            }
            case "test" -> {
                for (String k : List.of("status", "alerts", "reports", "milestones", "create-ticket", "ticket-transcripts", "private-transcripts", "mod-log")) {
                    TextChannel tc = channel(k);
                    s.sendMessage(Component.text(k + ": " + (tc == null ? "NOT FOUND (check channels." + k + ")" : "#" + tc.getName()),
                            tc == null ? NamedTextColor.RED : NamedTextColor.GREEN));
                }
                s.sendMessage(Component.text("tickets category: " + (ready && DiscordUtil.getJda().getCategoryById(
                        getConfig().getString("channels.tickets-category", "0")) != null ? "ok" : "NOT FOUND"), NamedTextColor.GRAY));
                if (ready) tickets.ensurePanel();
                alert(new EmbedBuilder().setColor(BLUE).setTitle("🧪 Test").setDescription("EvadeDiscord can post here. Sent by " + md(s.getName()) + "."));
            }
            case "leaders" -> { // console hook for EvadeHCF: /evadediscord leaders <uuid,uuid,...|->
                if (a.length >= 2) ranks.leaders(s, a[1]);
            }
            case "champions" -> { // console hook for EvadeHCF: /evadediscord champions <season> <uuid,...>
                if (a.length >= 3) ranks.champions(s, a[1], a[2]);
            }
            case "deathban-over" -> { // console hook for EvadeHCF 1.62.0: /evadediscord deathban-over <uuid> <name>
                if (a.length >= 3) hcfFeed.deathbanOver(s, a[1], a[2]);
            }
            case "milestone" -> { // console hook for other plugins: /evadediscord milestone <player> <text>
                if (a.length < 3) {
                    s.sendMessage(Component.text("/evadediscord milestone <player> <text>", NamedTextColor.RED));
                    return true;
                }
                String text = String.join(" ", List.of(a).subList(2, a.length)).replace("@", "@\u200b");
                Player who = Bukkit.getPlayerExact(a[1]);
                EmbedBuilder em = new EmbedBuilder().setColor(GOLD).setTitle("🎖️ " + a[1] + " ranked up!")
                        .setDescription("**" + md(a[1]) + "** reached " + text + ".");
                if (who != null) em.setThumbnail("https://mc-heads.net/avatar/" + who.getUniqueId() + "/64");
                if (!ready) {
                    s.sendMessage(Component.text("Discord isn't connected; milestone not posted.", NamedTextColor.RED));
                    return true;
                }
                milestone(em);
            }
            case "backup" -> {
                String note = a.length > 1 ? String.join(" ", List.of(a).subList(1, a.length)) : "";
                alert(new EmbedBuilder().setColor(GREEN).setTitle("💾 Backup finished").setDescription(note.isEmpty() ? "World backup done." : md(note)));
                s.sendMessage(Component.text(ready ? "Backup notice posted." : "Discord isn't connected; nothing posted.",
                        ready ? NamedTextColor.GREEN : NamedTextColor.RED));
            }
            case "notify" -> {
                if (a.length < 2) {
                    s.sendMessage(Component.text("/evadediscord notify <text>", NamedTextColor.RED));
                    return true;
                }
                alert(new EmbedBuilder().setColor(BLUE).setTitle("📣 Notice").setDescription(md(String.join(" ", List.of(a).subList(1, a.length)))));
                s.sendMessage(Component.text(ready ? "Posted to #server-alerts." : "Discord isn't connected; nothing posted.",
                        ready ? NamedTextColor.GREEN : NamedTextColor.RED));
            }
            default -> {
                Snapshot snap = snapshot;
                s.sendMessage(Component.text("EvadeDiscord: Discord " + (ready ? "connected" : "NOT connected") + ", TPS "
                        + String.format(Locale.ROOT, "%.1f", snap.tps()) + ", status message "
                        + (statusMessageId == null ? "not found yet" : statusMessageId), ready ? NamedTextColor.GREEN : NamedTextColor.RED));
                s.sendMessage(Component.text("Events: " + eventFeed.status(), NamedTextColor.GRAY));
                s.sendMessage(Component.text("/evadediscord reload | test | backup [note] | notify <text> | milestone <player> <text>", NamedTextColor.GRAY));
            }
        }
        return true;
    }

    private boolean helpop(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (a.length == 0) {
            p.sendMessage(Component.text("Usage: /helpop <what you need help with>", NamedTextColor.RED));
            return true;
        }
        long now = System.currentTimeMillis(), cd = getConfig().getLong("reports.helpop-cooldown", 60) * 1000;
        long last = helpopCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now - last < cd) {
            p.sendMessage(Component.text("You just asked. Staff will get to you; try again in " + ((cd - (now - last)) / 1000 + 1) + " s.", NamedTextColor.RED));
            return true;
        }
        helpopCooldown.put(p.getUniqueId(), now);
        String msg = String.join(" ", a);
        Component line = Component.text("[HelpOp] ", NamedTextColor.RED).append(Component.text(p.getName() + ": ", NamedTextColor.GOLD))
                .append(Component.text(msg, NamedTextColor.WHITE));
        int staffOnline = 0;
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o.hasPermission("evadediscord.staff")) {
                o.sendMessage(line);
                staffOnline++;
            }
        }
        if (ready) reports.post(pingRole(), base(p, GOLD, "🙋 HelpOp").setDescription(md(msg))
                .addField("Staff online in game", String.valueOf(staffOnline), true).build(), p.getUniqueId());
        p.sendMessage(Component.text("Sent to staff" + (ready ? " (in game and on Discord)" : "") + ". Thanks!", NamedTextColor.GREEN));
        return true;
    }
}
