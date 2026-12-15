package com.evadenetwork.discord;

import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Vote announcer. Hooks NuVotifier's VotifierEvent by name, so EvadeDiscord needs no Votifier jar to build or run:
 * without NuVotifier this does nothing.
 */
final class Votes implements Listener {
    private Votes() {
    }

    @SuppressWarnings("unchecked")
    static void hook(EvadeDiscord plugin) {
        Class<? extends Event> cls;
        try {
            cls = (Class<? extends Event>) Class.forName("com.vexsoftware.votifier.model.VotifierEvent");
        } catch (ClassNotFoundException e) {
            return; // no NuVotifier
        }
        Bukkit.getPluginManager().registerEvent(cls, new Votes(), EventPriority.MONITOR, (l, ev) -> {
            if (!cls.isInstance(ev)) return;
            try {
                Object vote = ev.getClass().getMethod("getVote").invoke(ev);
                String user = String.valueOf(vote.getClass().getMethod("getUsername").invoke(vote));
                String site = String.valueOf(vote.getClass().getMethod("getServiceName").invoke(vote));
                if (!user.matches("[A-Za-z0-9_]{1,16}")) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    for (String c : plugin.getConfig().getStringList("votes.reward-commands")) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{player}", user));
                    }
                });
                if (plugin.getConfig().getBoolean("votes.announce", true)) {
                    plugin.milestone(new EmbedBuilder().setColor(EvadeDiscord.GOLD).setTitle("🗳️ " + user + " voted!")
                            .setDescription("**" + EvadeDiscord.md(user) + "** voted for Evade Network on **" + EvadeDiscord.md(site)
                                    + "**. Thanks for helping the server grow!"));
                }
            } catch (ReflectiveOperationException e) {
                plugin.getLogger().warning("Couldn't read a vote: " + e);
            }
        }, plugin);
        plugin.getLogger().info("NuVotifier found: votes are announced in #milestones.");
    }
}
