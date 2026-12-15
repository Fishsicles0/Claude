package com.evaderaid.hcf;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.ListenerPriority;
import github.scarsz.discordsrv.api.Subscribe;
import github.scarsz.discordsrv.api.events.GameChatMessagePreProcessEvent;
import github.scarsz.discordsrv.util.DiscordUtil;
import org.bukkit.entity.Player;

/**
 * One Discord channel per realm: game chat goes to the hub, kitpvp, practice or hcf channel by where the player is.
 * The channel names map to Discord channel ids in DiscordSRV's config (Channels). Only loaded when DiscordSRV is on,
 * so EvadeHCF still runs without it.
 */
final class DiscordRealms {
    static DiscordRealms on;
    private final EvadeHCF hcf;

    private DiscordRealms(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    static void hook(EvadeHCF hcf) {
        on = new DiscordRealms(hcf);
        DiscordSRV.api.subscribe(on);
    }

    String realm(Player p) {
        String w = p.getWorld().getName();
        if (w.equals(Hub.WORLD)) return "hub";
        if (w.equals("kitpvp")) return "kitpvp"; // duels are part of KitPvP now
        return "hcf";
    }

    @Subscribe(priority = ListenerPriority.NORMAL)
    public void onChat(GameChatMessagePreProcessEvent e) {
        if (e.getPlayer() == null) return;
        String ch = realm(e.getPlayer());
        if (DiscordSRV.getPlugin().getDestinationTextChannelForGameChannelName(ch) != null) e.setChannel(ch);
    }

    /** Sends a line to one realm's channel; false if that channel isn't set up (or the bot is offline). */
    static boolean send(String realm, String text) {
        try {
            var tc = DiscordSRV.getPlugin().getDestinationTextChannelForGameChannelName(realm);
            if (tc == null) return false;
            DiscordUtil.sendMessage(tc, text);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
