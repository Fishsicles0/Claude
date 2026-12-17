package com.evaderaid.guard;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.util.DiscordUtil;

/** Only touched when DiscordSRV is enabled, so EvadeGuard loads fine without it. */
final class DiscordHook {
    private DiscordHook() {
    }

    /** 1.6.0: client-controlled text (names, client channels, Matrix lines) can't ping @everyone or roles, or fake markdown. */
    static String escape(String s) {
        if (s == null) return "";
        String x = s.replaceAll("[\\p{Cntrl}]", " ");
        x = x.replaceAll("([\\\\*_~`|>\\[\\]()#-])", "\\\\$1");
        return x.replace("@", "@\u200B").replace("<", "<\u200B");
    }

    static void send(String channel, String text) {
        var tc = DiscordSRV.getPlugin().getDestinationTextChannelForGameChannelName(channel);
        if (tc != null) DiscordUtil.sendMessage(tc, text);
    }
}

