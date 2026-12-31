package net.evadeclient.api;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.module.hud.EnergyBarHud;
import net.evadeclient.module.hud.TeamHud;
import net.evadeclient.util.Lang;
import net.evadeclient.util.Notifications;

import java.util.List;

/**
 * What a server can show in Evade's look: its menus, your team, your class's energy and its timers. All of it starts
 * off and is each player's choice; only waypoints show by themselves. The first server that has any of it says so once.
 */
public final class ServerLook {
    private ServerLook() {}

    private static ClientSettings settings() { return EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class); }

    static boolean timers() {
        ClientSettings s = settings();
        return s != null && s.serverTimers.get();
    }

    /** One tip, ever, with a button that turns everything on. */
    public static void offer() {
        ClientSettings s = settings();
        if (s == null || !s.serverLookTip.get()) return;
        s.serverLookTip.set(false);
        Notifications.push(Lang.tr("This server works with Evade"),
                Lang.tr("Its menus, your team and timers can show in Evade’s design. Open chat to press Turn on, or pick them in the Evade menu."),
                Notifications.Level.INFO, 15_000, List.of(new Notifications.Action(Lang.tr("Turn on"), () -> all(true))));
    }

    public static void all(boolean on) {
        ClientSettings s = settings();
        if (s == null) return;
        s.serverMenus.set(on);
        s.serverTimers.set(on);
        EvadeClient.modules.get(TeamHud.class).setEnabled(on);
        EvadeClient.modules.get(EnergyBarHud.class).setEnabled(on);
        if (EvadeClient.config != null) EvadeClient.config.save();
    }
}
