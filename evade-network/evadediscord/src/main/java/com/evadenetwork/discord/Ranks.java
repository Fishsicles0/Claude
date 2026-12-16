package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.Permission;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Category;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * 1.4.0 (John's 51-page HCF guide, Dec 16):
 * <ul>
 * <li>"Faction Leader" role for every linked player who leads an HCF faction. EvadeHCF sends the list
 *     (/evadediscord leaders uuid,uuid,... or -) when it changes; people who stop leading lose it.</li>
 * <li>"🏆 S&lt;n&gt; Champions" role for the members of each map's winning faction
 *     (/evadediscord champions &lt;season&gt; uuid,...). Created the first time; kept for good.</li>
 * <li>Public #ban-log: every ban, temp ban and IP ban (LibertyBans commands) is posted with the player, the length
 *     and the reason. The staff member's name is never shown. Silent bans (-s) aren't posted.
 *     The channel is made the first time if channels.ban-log is empty (read-only for everyone).</li>
 * </ul>
 * Accounts must be linked with DiscordSRV (#link-your-account).
 */
final class Ranks implements Listener {
    private final EvadeDiscord pl;
    private final File file;
    private final YamlConfiguration data;
    private static final Pattern TIME = Pattern.compile("(?i)^(\\d+(s|m|h|d|w|mo|y)|perm(anent)?)$");
    private final Map<String, Long> recent = new HashMap<>();
    private boolean creating;

    Ranks(EvadeDiscord pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "roles.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            pl.getLogger().warning("roles.yml: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ roles

    /** Finds the role by its saved id, else by name, else makes it. Runs the callback on the JDA thread. */
    private void role(Guild g, String key, String name, Color color, Consumer<Role> then) {
        String id = data.getString("role-ids." + key, "");
        Role r = id.isEmpty() ? null : g.getRoleById(id);
        if (r == null) {
            List<Role> named = g.getRolesByName(name, true);
            r = named.isEmpty() ? null : named.get(0);
        }
        if (r != null) {
            data.set("role-ids." + key, r.getId());
            then.accept(r);
            return;
        }
        g.createRole().setName(name).setColor(color).setHoisted(false).setMentionable(false).reason("EvadeDiscord: HCF role")
                .queue(made -> {
                    data.set("role-ids." + key, made.getId());
                    Bukkit.getScheduler().runTask(pl, this::save);
                    then.accept(made);
                }, err -> pl.getLogger().warning("Couldn't make role " + name + ": " + err.getMessage()));
    }

    private static List<String> uuids(String arg) {
        List<String> out = new ArrayList<>();
        if (arg == null || arg.equals("-")) return out;
        for (String s : arg.split(",")) {
            try {
                out.add(UUID.fromString(s.trim()).toString());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    private void each(Guild g, Collection<String> ids, Role role, boolean add) {
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            for (String u : ids) {
                String discord = DiscordSRV.getPlugin().getAccountLinkManager().getDiscordId(UUID.fromString(u));
                if (discord == null) continue;
                g.retrieveMemberById(discord).queue(m -> {
                    boolean has = m.getRoles().contains(role);
                    if (add && !has) g.addRoleToMember(m, role).reason("EvadeDiscord: HCF").queue(null, e -> { });
                    if (!add && has) g.removeRoleFromMember(m, role).reason("EvadeDiscord: HCF").queue(null, e -> { });
                }, e -> { });
            }
        });
    }

    void leaders(CommandSender s, String arg) {
        Guild g = pl.guild();
        if (!pl.ready || g == null) {
            s.sendMessage("Discord isn't connected.");
            return;
        }
        List<String> now = uuids(arg);
        List<String> before = data.getStringList("leaders");
        List<String> gone = new ArrayList<>(before);
        gone.removeAll(now);
        data.set("leaders", now);
        save();
        role(g, "leader", pl.getConfig().getString("hcf-roles.leader-name", "Faction Leader"), new Color(0xE0A100), r -> {
            each(g, now, r, true);
            each(g, gone, r, false);
        });
        s.sendMessage("Faction Leader role: " + now.size() + " leaders, " + gone.size() + " removed (linked accounts only).");
    }

    void champions(CommandSender s, String season, String arg) {
        Guild g = pl.guild();
        if (!pl.ready || g == null) {
            s.sendMessage("Discord isn't connected.");
            return;
        }
        String clean = season.replaceAll("[^A-Za-z0-9 #._-]", "");
        if (clean.isEmpty()) return;
        List<String> ids = uuids(arg);
        String key = "champions-" + clean.toLowerCase(Locale.ROOT).replace(' ', '_');
        List<String> done = data.getStringList("given." + key);
        List<String> todo = new ArrayList<>(ids);
        todo.removeAll(done);
        if (todo.isEmpty()) return;
        String name = pl.getConfig().getString("hcf-roles.champion-name", "🏆 {season} Champions").replace("{season}", clean);
        role(g, key, name, new Color(0xF5C542), r -> {
            each(g, todo, r, true);
            Bukkit.getScheduler().runTask(pl, () -> {
                List<String> all = new ArrayList<>(done);
                all.addAll(todo);
                data.set("given." + key, all);
                save();
            });
        });
        s.sendMessage("Champions role " + name + ": " + todo.size() + " new.");
    }

    // ------------------------------------------------------------------ ban log

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStaffCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!p.isOp() && !p.hasPermission("evadediscord.staff") && !p.hasPermission("libertybans.ban.do.target.uuid")) return;
        banCommand(e.getMessage().startsWith("/") ? e.getMessage().substring(1) : e.getMessage());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsoleCommand(ServerCommandEvent e) {
        banCommand(e.getCommand().startsWith("/") ? e.getCommand().substring(1) : e.getCommand());
    }

    /** ban/tempban/ipban/banip (also libertybans:ban) &lt;player&gt; [-s] [time] [reason...] */
    void banCommand(String line) {
        if (!pl.getConfig().getBoolean("ban-log.enabled", true)) return;
        String[] a = line.trim().split("\\s+");
        if (a.length < 2) return;
        String cmd = a[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon >= 0) cmd = cmd.substring(colon + 1);
        if (!Set.of("ban", "tempban", "ipban", "banip", "tban").contains(cmd)) return;
        String target = a[1];
        if (!target.matches("[A-Za-z0-9_]{2,16}")) return;
        int i = 2;
        boolean silent = false;
        while (i < a.length && a[i].startsWith("-")) {
            if (a[i].equalsIgnoreCase("-s")) silent = true;
            i++;
        }
        if (silent) return;
        String len = "Permanent";
        if (i < a.length && TIME.matcher(a[i]).matches()) {
            len = a[i].toLowerCase(Locale.ROOT).startsWith("perm") ? "Permanent" : pretty(a[i]);
            i++;
        } else if (cmd.equals("tempban") || cmd.equals("tban")) return; // a temp ban without a time is a typo
        String reason = i < a.length ? String.join(" ", Arrays.copyOfRange(a, i, a.length)) : "No reason given";
        @SuppressWarnings("deprecation") OfflinePlayer op = Bukkit.getOfflinePlayer(target);
        if (!op.hasPlayedBefore() && !op.isOnline()) return; // only players who've been on the server
        String key = target.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        if (now - recent.getOrDefault(key, 0L) < 5000) return;
        recent.put(key, now);
        String name = op.getName() == null ? target : op.getName();
        post(new EmbedBuilder().setColor(new Color(0xC62828)).setTitle("🔨 " + name + " was banned")
                .addField("Length", len, true)
                .addField("Reason", EvadeDiscord.md(reason.length() > 300 ? reason.substring(0, 300) + "…" : reason), false)
                .setThumbnail("https://mc-heads.net/avatar/" + op.getUniqueId() + "/64")
                .setFooter("Think it's wrong? Appeal with /appeal in game or a ticket in #create-ticket.")
                .setTimestamp(java.time.Instant.now()));
    }

    private static String pretty(String t) {
        String n = t.replaceAll("[^0-9]", ""), u = t.replaceAll("[0-9]", "").toLowerCase(Locale.ROOT);
        String w = switch (u) {
            case "s" -> "second";
            case "m" -> "minute";
            case "h" -> "hour";
            case "d" -> "day";
            case "w" -> "week";
            case "mo" -> "month";
            case "y" -> "year";
            default -> u;
        };
        return n + " " + w + (n.equals("1") ? "" : "s");
    }

    private void post(EmbedBuilder em) {
        if (!pl.ready) return;
        Guild g = pl.guild();
        TextChannel tc = pl.channel("ban-log");
        if (tc != null) {
            tc.sendMessageEmbeds(em.build()).queue(null, e -> { });
            return;
        }
        if (g == null || creating || !pl.getConfig().getString("channels.ban-log", "").isEmpty()) return;
        creating = true;
        // first ban: make #ban-log (everyone can read, nobody but the bot can write), next to #milestones
        TextChannel ms = pl.channel("milestones");
        Category cat = ms == null ? null : ms.getParent();
        var act = cat != null ? cat.createTextChannel("ban-log") : g.createTextChannel("ban-log");
        act.setTopic("Every ban on Evade Network: who, how long and why. Appeal with /appeal in game.")
                .addPermissionOverride(g.getPublicRole(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY),
                        EnumSet.of(Permission.MESSAGE_WRITE, Permission.MESSAGE_ADD_REACTION))
                .addPermissionOverride(g.getSelfMember(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_WRITE, Permission.MESSAGE_EMBED_LINKS), null)
                .reason("EvadeDiscord: public ban log")
                .queue(made -> {
                    Bukkit.getScheduler().runTask(pl, () -> {
                        pl.getConfig().set("channels.ban-log", made.getId());
                        pl.saveConfig();
                    });
                    made.sendMessageEmbeds(em.build()).queue(null, e -> { });
                }, e -> pl.getLogger().warning("Couldn't make #ban-log: " + e.getMessage()));
    }
}
