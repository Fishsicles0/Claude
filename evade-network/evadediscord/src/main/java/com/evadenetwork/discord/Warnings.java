package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.entities.User;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 1.8.0: /warn and /warnings, so a warning on Discord is written down and the next staff member can see it. The member gets the
 * reason in a DM. A warning never leads to a timeout, kick or ban by itself. Saved in warnings.yml.
 */
final class Warnings {
    private final EvadeDiscord pl;
    private final File file;
    private final YamlConfiguration y;

    Warnings(EvadeDiscord pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "warnings.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    synchronized int add(String member, String by, String reason, long at) throws IOException {
        List<Map<?, ?>> l = new ArrayList<>(y.getMapList("members." + member));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("at", at);
        m.put("by", by);
        m.put("reason", reason);
        l.add(m);
        y.set("members." + member, l);
        y.save(file);
        return l.size();
    }

    /** Newest first. */
    synchronized List<String> lines(String member, int max) {
        List<String> out = new ArrayList<>();
        for (Map<?, ?> m : y.getMapList("members." + member)) {
            if (m.get("at") instanceof Number at) out.add(0, "<t:" + at.longValue() / 1000 + ":d> " + EvadeDiscord.md(String.valueOf(m.get("reason")))
                    + " (by <@" + m.get("by") + ">)");
        }
        return out.size() > max ? out.subList(0, max) : out;
    }

    void warn(Member who, User by, String reason, Consumer<String> reply) {
        if (who.getUser().isBot() || pl.tickets.staff(who)) {
            reply.accept("That's a bot or a staff member. Talk to an Admin instead.");
            return;
        }
        int n;
        try {
            n = add(who.getId(), by.getId(), reason, System.currentTimeMillis());
        } catch (IOException e) {
            pl.getLogger().warning("Couldn't save warnings.yml: " + e);
            reply.accept("Couldn't save the warning, so nothing was sent. Check the console.");
            return;
        }
        TextChannel log = pl.channel("mod-log");
        if (log != null) log.sendMessageEmbeds(new EmbedBuilder().setColor(EvadeDiscord.ORANGE).setTitle("⚠️ Warning " + n)
                .setDescription(EvadeDiscord.md(reason)).addField("Member", who.getAsMention(), true).addField("By", by.getAsMention(), true)
                .setTimestamp(Instant.now()).build()).queue(null, err -> { });
        who.getUser().openPrivateChannel().flatMap(pc -> pc.sendMessageEmbeds(new EmbedBuilder().setColor(EvadeDiscord.ORANGE)
                        .setTitle("You got a warning on the Evade Network Discord")
                        .setDescription(EvadeDiscord.md(reason) + "\n\nThink it's a mistake? Open an appeal ticket in the Discord.").build()))
                .queue(ok -> reply.accept("Warned " + who.getAsMention() + ". That's warning " + n + ". They got it in a DM."),
                        err -> reply.accept("Saved warning " + n + " for " + who.getAsMention() + ", but their DMs are closed, so tell them here."));
    }

    /** Runs off the main thread: reads the link and a file. */
    String list(Member who) {
        StringBuilder sb = new StringBuilder("**" + EvadeDiscord.md(who.getEffectiveName()) + "**\nJoined <t:" + who.getTimeJoined().toEpochSecond()
                + ":D>, account made <t:" + who.getTimeCreated().toEpochSecond() + ":D>\n\n**Discord warnings**\n");
        List<String> w = lines(who.getId(), 8);
        sb.append(w.isEmpty() ? "None" : String.join("\n", w)).append("\n\n**In game** (`/punish`)\n");
        UUID mc = DiscordSRV.getPlugin().getAccountLinkManager().getUuid(who.getId());
        List<String> g = mc == null ? List.of() : PunishHistory.lines(pl.punishFile(), mc, 8);
        sb.append(mc == null ? "Minecraft account not linked" : g.isEmpty() ? "None" : String.join("\n", g));
        return sb.length() > 1950 ? sb.substring(0, 1950) + "…" : sb.toString();
    }
}
