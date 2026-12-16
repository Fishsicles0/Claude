package com.evadenetwork.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.Permission;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Category;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.util.DiscordUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.UUID;

/**
 * 1.5.0, from the HCF guide re-audit (EvadeHCF 1.62.0):
 * <ul>
 * <li>Deathban DM: EvadeHCF runs "/evadediscord deathban-over &lt;uuid&gt; &lt;name&gt;" when an offline player's deathban ends;
 *     a linked player gets a DM saying they can come back (deathban-dm.enabled).</li>
 * <li>Live F-Top board: every 5 minutes the top factions and killers from plugins/EvadeHCF/ftop.json are shown in ONE
 *     message in #faction-top (made read-only on first use when channels.faction-top is empty), edited in place.</li>
 * </ul>
 */
final class HcfFeed {
    private final EvadeDiscord pl;
    private boolean creating;
    private String lastBody = "";

    HcfFeed(EvadeDiscord pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimerAsynchronously(pl, this::ftop, 20L * 60, 20L * 300);
    }

    // ---------------------------------------------------------------- deathban DMs

    void deathbanOver(CommandSender s, String uuid, String name) {
        if (!pl.getConfig().getBoolean("deathban-dm.enabled", true) || !pl.ready) return;
        UUID u;
        try {
            u = UUID.fromString(uuid);
        } catch (IllegalArgumentException e) {
            s.sendMessage("deathban-over: bad uuid");
            return;
        }
        String ip = pl.getConfig().getString("status.ip", "play.evadenetwork.com");
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            String id = DiscordSRV.getPlugin().getAccountLinkManager().getDiscordId(u);
            if (id == null || DiscordUtil.getJda() == null) return;
            EmbedBuilder em = new EmbedBuilder().setColor(EvadeDiscord.GREEN).setTitle("⚔️ Your deathban is over")
                    .setDescription("**" + EvadeDiscord.md(name) + "**, you can play HCF again. Your team is waiting.\nJoin: `" + ip + "`")
                    .setThumbnail("https://mc-heads.net/avatar/" + u + "/64")
                    .setFooter("Evade Network • you get this because your account is linked");
            DiscordUtil.getJda().retrieveUserById(id).queue(user -> user.openPrivateChannel()
                    .flatMap(ch -> ch.sendMessageEmbeds(em.build())).queue(null, err -> { }), err -> { });
        });
    }

    // ---------------------------------------------------------------- live F-Top

    private void ftop() {
        if (!pl.ready || !pl.getConfig().getBoolean("faction-top.enabled", true)) return;
        File f = new File(Bukkit.getWorldContainer(), "plugins/EvadeHCF/ftop.json");
        if (!f.isFile()) return;
        String body;
        try {
            body = Files.readString(f.toPath(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return;
        }
        JsonObject j;
        try {
            j = JsonParser.parseString(body).getAsJsonObject();
        } catch (Exception e) {
            return;
        }
        // skip the edit when nothing but the timestamp changed
        String key = body.replaceAll("\"updated\":\\d+,?", "");
        if (key.equals(lastBody) && !pl.getConfig().getString("faction-top.message", "").isEmpty()) return;
        EmbedBuilder em = embed(j);
        TextChannel tc = pl.channel("faction-top");
        if (tc == null) {
            make(em);
            return;
        }
        String mid = pl.getConfig().getString("faction-top.message", "");
        if (!mid.isEmpty()) tc.editMessageEmbedsById(mid, em.build()).queue(ok -> lastBody = key, err -> send(tc, em, key));
        else send(tc, em, key);
    }

    private void send(TextChannel tc, EmbedBuilder em, String key) {
        tc.sendMessageEmbeds(em.build()).queue(m -> {
            lastBody = key;
            Bukkit.getScheduler().runTask(pl, () -> {
                pl.getConfig().set("faction-top.message", m.getId());
                pl.saveConfig();
            });
        }, e -> { });
    }

    static EmbedBuilder embed(JsonObject j) {
        StringBuilder t = new StringBuilder();
        String[] medal = {"🥇", "🥈", "🥉"};
        var teams = j.has("teams") ? j.getAsJsonArray("teams") : new com.google.gson.JsonArray();
        for (int i = 0; i < Math.min(10, teams.size()); i++) {
            JsonObject o = teams.get(i).getAsJsonObject();
            t.append(i < 3 ? medal[i] : "`" + (i + 1) + ".`").append(" **").append(EvadeDiscord.md(o.get("name").getAsString())).append("** — ")
                    .append(o.get("points").getAsInt()).append(" pts · ").append(o.get("kills").getAsInt()).append(" kills · ")
                    .append(o.get("koth").getAsInt()).append(" KOTH")
                    .append(o.get("raidable").getAsBoolean() ? " · ⚠️ raidable" : "").append('\n');
        }
        if (t.length() == 0) t.append("No factions yet. Make one with `/f create`.");
        StringBuilder k = new StringBuilder();
        var killers = j.has("killers") ? j.getAsJsonArray("killers") : new com.google.gson.JsonArray();
        for (int i = 0; i < Math.min(5, killers.size()); i++) {
            JsonObject o = killers.get(i).getAsJsonObject();
            k.append('`').append(i + 1).append(".` ").append(EvadeDiscord.md(o.get("name").getAsString())).append(" — ").append(o.get("kills").getAsInt()).append(" kills\n");
        }
        EmbedBuilder em = new EmbedBuilder().setColor(EvadeDiscord.RED).setTitle("🏆 Faction Top — HCF").setDescription(t.toString());
        if (k.length() > 0) em.addField("Top killers", k.toString(), false);
        long upd = j.has("updated") ? j.get("updated").getAsLong() : System.currentTimeMillis();
        em.setFooter("Updates every 5 minutes • " + (j.has("online") ? j.get("online").getAsInt() + " online • " : "") + "/f top in game");
        em.setTimestamp(java.time.Instant.ofEpochMilli(upd));
        return em;
    }

    private void make(EmbedBuilder em) {
        Guild g = pl.guild();
        if (g == null || creating || !pl.getConfig().getString("channels.faction-top", "").isEmpty()) return;
        creating = true;
        TextChannel ms = pl.channel("milestones");
        Category cat = ms == null ? null : ms.getParent();
        var act = cat != null ? cat.createTextChannel("faction-top") : g.createTextChannel("faction-top");
        act.setTopic("The HCF Faction Top, live: points, kills and KOTH wins. Updated every 5 minutes.")
                .addPermissionOverride(g.getPublicRole(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY),
                        EnumSet.of(Permission.MESSAGE_WRITE, Permission.MESSAGE_ADD_REACTION))
                .addPermissionOverride(g.getSelfMember(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_WRITE, Permission.MESSAGE_EMBED_LINKS), null)
                .reason("EvadeDiscord: live Faction Top")
                .queue(made -> Bukkit.getScheduler().runTask(pl, () -> {
                    pl.getConfig().set("channels.faction-top", made.getId());
                    pl.saveConfig();
                    send(made, em, "");
                }), e -> {
                    creating = false;
                    pl.getLogger().warning("Couldn't make #faction-top: " + e.getMessage());
                });
    }
}
