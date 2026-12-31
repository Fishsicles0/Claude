package com.evadenetwork.discord;

import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.ISnowflake;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.events.guild.member.GuildMemberJoinEvent;
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter;
import org.bukkit.Bukkit;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;

/**
 * 1.8.3: everyone except Admins, Owners and bots has the Member role. Discord's join question gives it too, but some people never
 * answer that, so it's also given on joining, and every half hour to anyone who joined while the server was off. Never taken away.
 */
final class MemberRole extends ListenerAdapter {
    private final EvadeDiscord pl;

    MemberRole(EvadeDiscord pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimerAsynchronously(pl, this::everyone, 20L * 60, 20L * 1800);
    }

    static boolean needs(boolean bot, Collection<String> has, String memberRole, Collection<String> notFor) {
        return !bot && !has.contains(memberRole) && notFor.stream().noneMatch(has::contains);
    }

    @Override
    public void onGuildMemberJoin(@NotNull GuildMemberJoinEvent e) {
        if (e.getGuild().equals(pl.guild())) give(e.getGuild(), e.getMember());
    }

    private void everyone() {
        Guild g = pl.ready ? pl.guild() : null;
        if (g == null || role(g) == null) return;
        g.loadMembers().onSuccess(all -> all.forEach(m -> give(g, m)))
                .onError(err -> pl.getLogger().warning("Couldn't check who needs the Member role: " + err.getMessage()));
    }

    private Role role(Guild g) {
        String id = pl.getConfig().getString("roles.member", "");
        return id.isEmpty() ? null : g.getRoleById(id);
    }

    private void give(Guild g, Member m) {
        Role r = role(g);
        if (r == null) return;
        List<String> has = m.getRoles().stream().map(ISnowflake::getId).toList();
        if (!needs(m.getUser().isBot(), has, r.getId(), pl.getConfig().getStringList("roles.admins"))) return;
        g.addRoleToMember(m, r).reason("EvadeDiscord: everyone is a Member")
                .queue(null, err -> pl.getLogger().warning("Couldn't give the Member role: " + err.getMessage()));
    }
}
