package com.evaderaid.guard;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.util.DiscordUtil;

/** Only touched when DiscordSRV is enabled, so EvadeGuard loads fine without it. */
final class DiscordHook {
    private DiscordHook() {
    }

    static void send(String channel, String text) {
        var tc = DiscordSRV.getPlugin().getDestinationTextChannelForGameChannelName(channel);
        if (tc != null) DiscordUtil.sendMessage(tc, text);
    }
}
