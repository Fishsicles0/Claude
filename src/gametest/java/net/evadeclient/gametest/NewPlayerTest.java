package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.command.CommandManager;
import net.evadeclient.config.MenuState;
import net.evadeclient.gui.FirstRun;
import net.evadeclient.gui.SetupWizardScreen;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.SupportInfo;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** A new player's first ten minutes: the setup guide, the menu key hint, settings carried over, help. -Devade.newplayeronly=true runs only this. */
final class NewPlayerTest {
    private NewPlayerTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.setScreen(() -> null);
        ctx.waitTicks(10);
        carriedOver(ctx);
        guide(ctx);
        hint(ctx);
        help(ctx);
        ctx.setScreen(() -> null);
    }

    /** The launcher copies .minecraft's options.txt: one last written by Minecraft 26 or by 1.8.9 must keep its keys and FOV. */
    private static void carriedOver(ClientGameTestContext ctx) {
        String[][] files = {
                {"Minecraft 26", "version:4903\nfov:0.5\nmouseSensitivity:0.3\nsomethingNew:{\"a\":1}\nkey_key.jump:key.keyboard.g\nkey_key.sprint:key.mouse.4\n"},
                {"Minecraft 1.8.9", "fov:0.5\nmouseSensitivity:0.3\nkey_key.jump:34\nkey_key.sprint:-97\n"}};
        for (String[] f : files) {
            String got = ctx.computeOnClient(c -> {
                Path file = c.options.getFile().toPath();
                byte[] own = null;
                try {
                    c.options.save();
                    own = Files.readAllBytes(file);
                    Files.writeString(file, f[1]);
                    c.options.load();
                    return c.options.keyJump.saveString() + " " + c.options.keySprint.saveString() + " fov " + c.options.fov().get()
                            + " sens " + c.options.sensitivity().get();
                } catch (Exception e) {
                    return e.toString();
                } finally {
                    try { if (own != null) { Files.write(file, own); c.options.load(); } } catch (Exception e) { EvadeClient.LOG.error("options.txt not put back", e); }
                }
            });
            check(got.equals("key.keyboard.g key.mouse.4 fov 90 sens 0.3"), "New player: settings last saved by " + f[0] + " come over right (" + got + ")");
        }
    }

    /** The guide's tips name things as the menu does, with the player's own menu key. */
    private static void guide(ClientGameTestContext ctx) {
        String all = ctx.computeOnClient(c -> {
            ClientSettings cs = EvadeClient.modules.get(ClientSettings.class);
            int was = cs.menuKey.get();
            cs.menuKey.set(InputConstants.KEY_INSERT);
            try {
                StringBuilder b = new StringBuilder();
                for (String[] t : SetupWizardScreen.tips()) b.append(t[1]).append(": ").append(t[2]).append('\n');
                return b.toString();
            } finally { cs.menuKey.set(was); }
        });
        check(all.contains("Insert opens Evade") && !all.contains("Right Shift"), "Setup guide: the tip names the player's own menu key");
        check(all.contains("HUD Editor in the sidebar") && !all.contains("Edit HUD Layout") && !all.contains("Pinned page"), "Setup guide: the tips use the menu's own names");
        check(all.contains(".support"), "Setup guide: the tips say where help is");
        for (int i = 0; i < 3; i++) {
            if (i == 0) ctx.setScreen(() -> FirstRun.wizard(null));
            else ctx.runOnClient(c -> ((SetupWizardScreen) c.screen).nextForTest());
            ctx.waitTicks(12);
            ctx.takeScreenshot("evade-newplayer-setup-" + i);
        }
        ctx.setScreen(() -> null);
        ctx.waitTicks(3);
    }

    /** Someone who never opened the menu is told its key once, in the first world. */
    private static void hint(ClientGameTestContext ctx) {
        Runnable back = ctx.computeOnClient(c -> MenuState.neverOpenedForTest());
        try {
            ctx.runOnClient(c -> Notifications.clear());
            check(ctx.computeOnClient(c -> FirstRun.menuHint()), "Menu key hint: shown to someone who never opened the menu");
            ctx.waitTicks(10);
            List<String> toasts = ctx.computeOnClient(c -> Notifications.snapshot());
            check(toasts.toString().contains("Right Shift"), "Menu key hint: names the key (" + toasts + ")");
            ctx.takeScreenshot("evade-newplayer-hint");
            check(!ctx.computeOnClient(c -> FirstRun.menuHint()), "Menu key hint: only once");
            ctx.runOnClient(c -> { MenuState.neverOpenedForTest(); MenuState.markMenuOpened(); });
            check(!ctx.computeOnClient(c -> FirstRun.menuHint()), "Menu key hint: not for someone who has opened the menu");
        } finally { ctx.runOnClient(c -> { back.run(); Notifications.clear(); }); }
    }

    private static void help(ClientGameTestContext ctx) {
        List<String> brief = ctx.computeOnClient(c -> CommandManager.helpLines(false)), all = ctx.computeOnClient(c -> CommandManager.helpLines(true));
        check(brief.size() <= 9 && brief.toString().contains(".help all") && brief.toString().contains(".support") && brief.toString().contains(".setup"),
                "Help: .help fits in the chat and points on (" + brief.size() + " lines)");
        check(all.size() > 25 && all.toString().contains(".schem"), "Help: .help all still lists every command (" + all.size() + " lines)");
        ctx.runOnClient(c -> { c.gui.getChat().clearMessages(true); EvadeClient.commands.handleChat(".help"); });
        ctx.waitTicks(4);
        ctx.takeScreenshot("evade-newplayer-help");

        String info = ctx.computeOnClient(c -> SupportInfo.text());
        check(info.contains("Evade " + EvadeClient.VERSION) && info.contains("Minecraft ") && info.contains("Java ") && info.contains("Graphics: ") && info.contains("Evade mods on: "),
                "Support details: the versions, the graphics card and the mods are in them");
        String user = ctx.computeOnClient(c -> c.getUser().getName());
        check(!info.contains(user) && !info.contains(System.getProperty("user.home")) && !info.contains(System.getProperty("user.dir")),
                "Support details: no player name and no folders");

        check(ctx.computeOnClient(c -> EvadeClient.commands.isCommand("support")), "Help: .support is a command");
        ctx.runOnClient(c -> EvadeClient.commands.handleChat(".support"));
        ctx.waitTicks(15);
        String name = ctx.computeOnClient(c -> c.screen == null ? "none" : c.screen.getClass().getSimpleName());
        check(name.equals("HelpScreen"), "Help: .support opens the Help window (" + name + ")");
        check(ctx.computeOnClient(c -> EvadeClient.modules.get(ClientSettings.class).getSettings().stream().anyMatch(s -> s.getName().equals("Help"))),
                "Help: the menu's settings have it too");
        int[][] sizes = {{1920, 1080, 2}, {1280, 720, 2}, {854, 480, 2}, {3840, 2160, 4}};
        for (int[] s : sizes) {
            ctx.runOnClient(c -> { c.getWindow().setWindowed(s[0], s[1]); c.options.guiScale().set(s[2]); c.resizeDisplay(); });
            ctx.waitTicks(15);
            ctx.takeScreenshot("evade-newplayer-support-" + s[0]);
        }
        ctx.runOnClient(c -> { c.getWindow().setWindowed(1920, 1080); c.options.guiScale().set(2); c.resizeDisplay(); });
        ctx.waitTicks(5);
        ctx.setScreen(() -> { var m = new net.evadeclient.gui.EvadeMenu(); return m; });
        ctx.waitTicks(5);
        ctx.runOnClient(c -> ((net.evadeclient.gui.EvadeMenu) c.screen).go(net.evadeclient.gui.menu.MenuPage.SETTINGS));
        ctx.waitTicks(15);
        ctx.takeScreenshot("evade-newplayer-settings");
    }
}
