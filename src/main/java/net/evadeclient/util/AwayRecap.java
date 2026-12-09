package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * While You Were Away (Client Settings): after a minute or more in another window, one toast when you come back says
 * what you missed: mentions of your name, friend messages and requests (party, friend, duel, teleport). Nothing
 * when nothing happened. Counted only while the game window isn't focused.
 */
public final class AwayRecap {
    public enum Kind { MENTION, MESSAGE, REQUEST }

    static final long MIN_AWAY_MS = 60_000;
    private static long awaySince = -1;
    private static int mentions, messages, requests;
    /** Tests: pretend the window lost / regained focus. */
    public static Boolean focusForTest;

    private AwayRecap() {}

    /** Something you might have missed arrived. Counted only while away. */
    public static void note(Kind kind) {
        if (awaySince < 0) return;
        switch (kind) {
            case MENTION -> mentions++;
            case MESSAGE -> messages++;
            case REQUEST -> requests++;
        }
    }

    /** Every client tick. */
    public static void tick() { tick(System.currentTimeMillis()); }

    static void tick(long now) {
        Minecraft mc = Minecraft.getInstance();
        var cs = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
        boolean on = cs != null && cs.awayRecap.get() && mc.level != null;
        boolean focused = focusForTest != null ? focusForTest : mc.isWindowActive();
        if (!on) { awaySince = -1; return; }
        if (!focused) {
            if (awaySince < 0) { awaySince = now; mentions = messages = requests = 0; }
            return;
        }
        if (awaySince < 0) return;
        long away = now - awaySince;
        awaySince = -1;
        String line = line();
        if (away < MIN_AWAY_MS || line == null) return;
        Notifications.push("While you were away", line + Lang.tr(". Press T to read chat."), Notifications.Level.INFO, 8000);
    }

    /** "2 mentions · 1 friend message · 1 request", or null for nothing. */
    static String line() {
        List<String> parts = new ArrayList<>();
        if (mentions > 0) parts.add(mentions == 1 ? Lang.tr("1 mention") : Lang.fmt("{0} mentions", mentions));
        if (messages > 0) parts.add(messages == 1 ? Lang.tr("1 friend message") : Lang.fmt("{0} friend messages", messages));
        if (requests > 0) parts.add(requests == 1 ? Lang.tr("1 request") : Lang.fmt("{0} requests", requests));
        return parts.isEmpty() ? null : String.join("  ·  ", parts);
    }

    /** Tests: run a tick at a given time. */
    public static void tickForTest(long now) { tick(now); }
}
