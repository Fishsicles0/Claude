package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.events.DiscordGuildMessagePostProcessEvent;
import github.scarsz.discordsrv.dependencies.jda.api.entities.ISnowflake;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

/**
 * 1.9.0: players can write into the game from Discord now (Evader, see StoreRankRoles), so being muted or banned in game counts there too.
 * LibertyBans is asked by reflection: it's optional.
 */
final class GameChat {
    private GameChat() {
    }

    /** Why this message may not go to the game, or null if it may. punished: null when that couldn't be read. */
    static String refusal(boolean staff, boolean linked, Boolean punished) {
        if (staff) return null;
        if (!linked) return "To write in game chat, link your Minecraft account first: type `/verify` here.";
        if (punished == null) return "I couldn't send that to the game right now. Try again in a minute.";
        return punished ? "You're muted or banned in game, so this didn't go to game chat. Think that's wrong? Use #create-ticket." : null;
    }

    /** True if the message was kept out of the game. Runs on a Discord thread. */
    static boolean held(EvadeDiscord pl, DiscordGuildMessagePostProcessEvent e) {
        List<String> staff = pl.getConfig().getStringList("roles.staff");
        boolean isStaff = e.getMember() != null && e.getMember().getRoles().stream().map(ISnowflake::getId).anyMatch(staff::contains);
        UUID u = isStaff ? null : DiscordSRV.getPlugin().getAccountLinkManager().getUuid(e.getAuthor().getId());
        String why = refusal(isStaff, u != null, u == null ? Boolean.FALSE : punished(pl, u));
        if (why == null) return false;
        e.setCancelled(true);
        e.getMessage().reply(why).mentionRepliedUser(false).delay(15, TimeUnit.SECONDS).flatMap(m -> m.delete()).queue(null, err -> { });
        return true;
    }

    /** Muted or banned right now? Null when LibertyBans is there but can't say. */
    private static Boolean punished(EvadeDiscord pl, UUID u) {
        Plugin lb = Bukkit.getPluginManager().getPlugin("LibertyBans");
        if (lb == null) return false;
        try {
            ClassLoader cl = lb.getClass().getClassLoader();
            Class<?> api = cl.loadClass("space.arim.libertybans.api.LibertyBans"), type = cl.loadClass("space.arim.libertybans.api.PunishmentType");
            Object omnibus = cl.loadClass("space.arim.omnibus.OmnibusProvider").getMethod("getOmnibus").invoke(null);
            Object registry = cl.loadClass("space.arim.omnibus.Omnibus").getMethod("getRegistry").invoke(omnibus);
            Object bans = ((Optional<?>) cl.loadClass("space.arim.omnibus.registry.Registry").getMethod("getProvider", Class.class).invoke(registry, api)).orElseThrow();
            Object selector = api.getMethod("getSelector").invoke(bans);
            Object victim = cl.loadClass("space.arim.libertybans.api.PlayerVictim").getMethod("of", UUID.class).invoke(null, u);
            Class<?> order = cl.loadClass("space.arim.libertybans.api.select.SelectionOrderBuilder"), done = cl.loadClass("space.arim.libertybans.api.select.SelectionOrder");
            for (String t : List.of("MUTE", "BAN")) {
                Object b = cl.loadClass("space.arim.libertybans.api.select.PunishmentSelector").getMethod("selectionBuilder").invoke(selector);
                b = order.getMethod("type", type).invoke(b, type.getField(t).get(null));
                b = order.getMethod("victim", cl.loadClass("space.arim.libertybans.api.Victim")).invoke(b, victim);
                Object found = done.getMethod("getFirstSpecificPunishment").invoke(order.getMethod("build").invoke(b));
                if (((Optional<?>) ((CompletionStage<?>) found).toCompletableFuture().get(3, TimeUnit.SECONDS)).isPresent()) return true;
            }
            return false;
        } catch (Exception | LinkageError err) {
            pl.getLogger().warning("Couldn't ask LibertyBans about " + u + ": " + err);
            return null;
        }
    }
}
