package net.evadeclient.gametest;

import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.List;

/** Real notifications in game and over the Evade menu (-Devade.toastshot=true), and one entrance frame by frame (-Devade.toastframes=true). */
final class ToastShots {
    private ToastShots() {}

    static void pushSet(String which) {
        Notifications.clear();
        switch (which) {
            case "mix" -> {
                kbd("Zoom", true);
                Notifications.push("Friends", "Dex is online on Hypixel", true);
                Notifications.push("Couldn’t install Sodium", "Modrinth didn’t answer. Check your connection", false);
            }
            case "social" -> {
                Notifications.push("World invite", "Dex invited you to “Island”", Notifications.Level.INFO, 10_000,
                        List.of(new Notifications.Action("Dismiss", () -> {}), new Notifications.Action("Join", () -> {})));
                Notifications.push("Friend request", "Sky_Lynx wants to be friends", Notifications.Level.SUCCESS, 6000);
            }
            case "long" -> {
                Notifications.push("Key clash", "Zoom and Freelook share C; Party Ping and Drop share R. Change one on the Keybinds page in the Evade menu.",
                        Notifications.Level.WARN, 8000);
                Notifications.push("Freelook", "Disabled by this server", false);
            }
            case "toggle" -> {
                kbd("Zoom", true);
                kbd("Zoom", false);
                kbd("Zoom", true);
                kbd("Fullbright", false);
            }
            default -> {}
        }
    }

    /** What a mod's keybind shows when pressed (ModuleManager). */
    static void kbd(String name, boolean on) { Notifications.toggle(name, on); }

    static void run(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            ctx.getInput().resizeWindow(1920, 1080);
            // -Devade.toastgui / -Devade.toasthud: a player's own GUI scale and HUD Size (GUI 3 at HUD Size 95% gave
            // toasts 1.9 device px per GUI px, where their text used to turn blocky).
            int gui = Integer.getInteger("evade.toastgui", 2);
            double hud = Double.parseDouble(System.getProperty("evade.toasthud", "100"));
            ctx.runOnClient(c -> { c.options.guiScale().set(gui); c.resizeDisplay(); });
            ctx.runOnClient(c -> net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class).hudSize.set(hud));
            ctx.runOnClient(c -> { for (var el : net.evadeclient.EvadeClient.modules.hudElements()) if (el.getName().equals("FPS") || el.getName().equals("Coordinates") || el.getName().equals("Keystrokes") || el.getName().equals("CPS") || el.getName().equals("Armor Status")) el.setEnabled(true); });
            ctx.waitTicks(10);
            for (String set : new String[]{"mix", "social", "long", "toggle"}) {
                ctx.setScreen(() -> null);
                ctx.runOnClient(c -> pushSet(set));
                ctx.waitTicks(9);
                ctx.takeScreenshot("toast-" + set + "-ingame");
                ctx.setScreen(EvadeMenu::new);
                ctx.getInput().setCursorPos(300, 700);
                ctx.runOnClient(c -> pushSet(set));
                ctx.waitTicks(9);
                ctx.takeScreenshot("toast-" + set + "-menu");
            }
            ctx.setScreen(() -> null);
            ctx.runOnClient(c -> Notifications.clear());
        }
        ctx.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
        ctx.waitTicks(10);
    }

    /** Every 16 ms of an entrance and an exit, in game and in the menu (-Devade.toastvideo=DIR-NAME-PREFIX). */
    static void video(ClientGameTestContext ctx) {
        String tag = System.getProperty("evade.toastvideo");
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            ctx.getInput().resizeWindow(1920, 1080);
            ctx.runOnClient(c -> { c.options.guiScale().set(2); c.resizeDisplay(); });
            ctx.waitTicks(10);
            for (boolean menu : new boolean[]{false, true}) {
                if (menu) { ctx.setScreen(EvadeMenu::new); ctx.getInput().setCursorPos(300, 700); }
                else ctx.setScreen(() -> null);
                ctx.waitTicks(4);
                long t0 = 10_000_000L;
                ctx.runOnClient(c -> { Notifications.clockForTests = t0; Notifications.clear();
                    Notifications.push("Friends", "Dex is online on Hypixel", Notifications.Level.SUCCESS, 2200); });
                int n = 0;
                for (int ms = 0; ms <= 2300; ms += 16) {
                    if (ms > 500 && ms < 1850) { ms = 1850; }
                    int at = ms;
                    ctx.runOnClient(c -> Notifications.clockForTests = t0 + at);
                    ctx.waitTicks(1);
                    ctx.takeScreenshot(tag + "-" + (menu ? "menu" : "game") + "-" + String.format("%03d", n++));
                }
                ctx.runOnClient(c -> Notifications.clockForTests = 0);
            }
            ctx.setScreen(() -> null);
        }
    }

    static void frames(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            ctx.getInput().resizeWindow(1920, 1080);
            ctx.runOnClient(c -> { c.options.guiScale().set(2); c.resizeDisplay(); });
            ctx.waitTicks(10);
            for (boolean menu : new boolean[]{false, true}) {
                if (menu) { ctx.setScreen(EvadeMenu::new); ctx.getInput().setCursorPos(300, 700); }
                else ctx.setScreen(() -> null);
                ctx.waitTicks(4);
                long t0 = 10_000_000L;
                ctx.runOnClient(c -> { Notifications.clockForTests = t0; Notifications.clear(); Notifications.push("Friends", "Dex is online on Hypixel", true); });
                for (int ms : new int[]{16, 50, 90, 130, 180, 260, 400}) {
                    ctx.runOnClient(c -> Notifications.clockForTests = t0 + ms);
                    ctx.waitTicks(1);
                    ctx.takeScreenshot("frame-" + (menu ? "menu" : "game") + "-" + ms);
                }
                ctx.runOnClient(c -> Notifications.clockForTests = 0);
            }
            ctx.setScreen(() -> null);
        }
    }
}
