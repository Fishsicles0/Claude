package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.*;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

/**
 * Screenshots of the GUI 3.0 panels, dialogs and editors (WP4) for visual review: every panel at 1920x1080 GUI 2, and
 * a few at 3840x2160 GUI 4 and 854x480. Checks nothing. Run with
 * {@code JAVA_TOOL_OPTIONS=-Devade.wp4shots=true ./gradlew runClientGameTest}.
 */
final class Wp4Shots {
    private Wp4Shots() {}

    private static final String FILE = "evade-wp4-house.litematic";

    static void run(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("time set day");
            sp.getServer().runCommand("tp @a 0 -60 0 -30 20");
            ctx.waitTicks(20);
            Path dir = ctx.computeOnClient(c -> net.evadeclient.module.misc.Schematics.folder());
            try {
                Files.createDirectories(dir);
                Files.write(dir.resolve(FILE), net.evadeclient.schematic.SchematicIO.gzip(
                        net.evadeclient.schematic.SchematicIO.litematicTag(SchematicsTest.house())));
            } catch (Exception e) { throw new AssertionError(e); }
            ctx.runOnClient(c -> {
                var m = EvadeClient.modules.get(net.evadeclient.module.misc.Schematics.class);
                m.setEnabled(true);
                m.load(FILE);
            });
            ctx.waitFor(c -> !EvadeClient.modules.get(net.evadeclient.module.misc.Schematics.class).loading(), 200);

            size(ctx, 1920, 1080, 2);
            all(ctx, "");
            size(ctx, 3840, 2160, 4);
            some(ctx, "-4k");
            size(ctx, 854, 480, 2);
            some(ctx, "-854");
            size(ctx, 1920, 1080, 2);
            ctx.runOnClient(c -> {
                var m = EvadeClient.modules.get(net.evadeclient.module.misc.Schematics.class);
                m.unload();
                m.setEnabled(false);
            });
            try { Files.deleteIfExists(dir.resolve(FILE)); } catch (Exception ignored) {}
        }
        ctx.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
    }

    /**
     * The suites that drive WP4's screens, one after another in one world, each guarded so one failure doesn't hide
     * the rest ({@code JAVA_TOOL_OPTIONS=-Devade.wp4tests=true}). The checks are the suites' own, unchanged.
     */
    static void tests(ClientGameTestContext ctx) {
        guard("TitleScreenTest", () -> TitleScreenTest.run(ctx));
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("time set day");
            sp.getServer().runCommand("gamemode survival @a");
            sp.getServer().runCommand("tp @a 0 -60 0 0 0");
            ctx.waitTicks(20);
            guard("GuiKitTest", () -> GuiKitTest.run(ctx, sp));
            guard("SchematicsTest", () -> SchematicsTest.run(ctx, sp));
            guard("TechQolTest", () -> TechQolTest.run(ctx, sp));
            guard("ReviewFixesV27Test", () -> ReviewFixesV27Test.run(ctx, sp));
            guard("GraphicsUpgradesTest", () -> GraphicsUpgradesTest.run(ctx, sp));
            guard("MenuUpgradesTest", () -> MenuUpgradesTest.run(ctx, sp));
            guard("HudUpgradesTest", () -> HudUpgradesTest.run(ctx, sp));
            // Not in the full suite yet: it fails until the in-game layout pass (HudFlow) can fit the right column
            // at 854 x 480 (it pushes widgets off the screen); reported to the kit owner.
            guard("HudUpgradesTest.smallWindow", () -> HudUpgradesTest.smallWindow(ctx));
            guard("MapsTest", () -> MapsTest.run(ctx, sp));
            guard("AddonAndShotsTest", () -> AddonAndShotsTest.run(ctx, sp));
            guard("SocialV25Test", () -> SocialV25Test.run(ctx, sp));
            guard("FeaturesV25Test", () -> FeaturesV25Test.run(ctx, sp));
            guard("PerfV25Test", () -> PerfV25Test.run(ctx, sp));
            guard("ReliabilityV25Test", () -> ReliabilityV25Test.run(ctx, sp));
            guard("TextHotkeysTest", () -> TextHotkeysTest.run(ctx, sp));
            // The HUD-editor checks inside EvadeClientGameTest.testMenu (private): run that whole method as it is.
            guard("EvadeClientGameTest.testMenu", () -> {
                try {
                    var mtd = EvadeClientGameTest.class.getDeclaredMethod("testMenu", ClientGameTestContext.class, TestSingleplayerContext.class);
                    mtd.setAccessible(true);
                    mtd.invoke(new EvadeClientGameTest(), ctx, sp);
                } catch (java.lang.reflect.InvocationTargetException e) {
                    throw new RuntimeException(e.getCause());
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        ctx.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
        System.out.println("[wp4tests] done");
    }

    private static void guard(String name, Runnable r) {
        try {
            r.run();
            System.out.println("[wp4tests] " + name + " finished");
        } catch (Throwable t) {
            System.out.println("[wp4tests] " + name + " FAILED: " + t);
            try { Minecraft.getInstance().execute(() -> Minecraft.getInstance().setScreen(null)); } catch (Throwable ignored) {}
        }
    }

    private static void size(ClientGameTestContext ctx, int w, int h, int gui) {
        ctx.getInput().resizeWindow(w, h);
        ctx.runOnClient(c -> { c.options.guiScale().set(gui); c.resizeDisplay(); });
        ctx.waitTicks(5);
    }

    private static void shot(ClientGameTestContext ctx, String name, Function<Minecraft, Screen> s) {
        try {
            ctx.runOnClient(c -> c.setScreen(s.apply(c)));
            ctx.getInput().setCursorPos(4, 4);
            ctx.waitTicks(10);
            ctx.runOnClient(c -> { c.getToastManager().clear(); Notifications.clear(); });
            ctx.waitTicks(2);
            ctx.takeScreenshot("wp4-" + name);
        } catch (Throwable t) {
            System.out.println("[wp4shots] " + name + " failed: " + t);
        }
    }

    private static void hudShot(ClientGameTestContext ctx, String name, java.util.function.Consumer<HudEditorScreen> setup) {
        shot(ctx, name, c -> {
            var s = new HudEditorScreen(null);
            c.setScreen(s);
            setup.accept(s);
            return s;
        });
    }

    private static void some(ClientGameTestContext ctx, String sfx) {
        shot(ctx, "keybinds" + sfx, c -> new KeybindsScreen(null));
        shot(ctx, "keybinds-map" + sfx, c -> { var k = new KeybindsScreen(null); k.pickKeyForTest(82); return k; });
        shot(ctx, "setup-styles" + sfx, c -> new SetupWizardScreen(null));
        shot(ctx, "schematics" + sfx, c -> new SchematicBrowserScreen(null));
        shot(ctx, "materials" + sfx, c -> new MaterialListScreen(null));
        shot(ctx, "hud-editor" + sfx, c -> new HudEditorScreen(null));
        if (!sfx.isEmpty()) hudShot(ctx, "hud-editor-add-dock" + sfx, s -> s.openAddForTest());
        if (!sfx.isEmpty()) shot(ctx, "setup-tune" + sfx, c -> { var w = new SetupWizardScreen(null); w.nextForTest(); return w; });
        if (!sfx.isEmpty()) shot(ctx, "waypoints" + sfx, c -> new WaypointManagerScreen(null));
        shot(ctx, "server-prompt" + sfx, c -> new ServerPromptScreen(new net.evadeclient.api.ApiPrompts.Prompt(
                "prompt.input", "isle", "Name your island", "Up to 24 letters", "", 24, null)));
    }

    private static void all(ClientGameTestContext ctx, String sfx) {
        some(ctx, sfx);
        shot(ctx, "setup-tune", c -> { var w = new SetupWizardScreen(null); w.nextForTest(); return w; });
        shot(ctx, "setup-tips", c -> { var w = new SetupWizardScreen(null); w.nextForTest(); w.nextForTest(); return w; });
        ctx.runOnClient(c -> {
            var w = EvadeClient.modules.get(net.evadeclient.module.visuals.Waypoints.class);
            w.setEnabled(true);
            for (String n : new String[]{"WP4 Base", "WP4 Mine", "WP4 Village"})
                if (w.allInWorld().stream().noneMatch(pt -> pt.name().equals(n)))
                    w.addAt(n, null, c.player.blockPosition().offset(n.length() * 37, 0, -n.length() * 11));
        });
        shot(ctx, "waypoints", c -> new WaypointManagerScreen(null));
        shot(ctx, "waypoints-edit", c -> {
            var w = EvadeClient.modules.get(net.evadeclient.module.visuals.Waypoints.class);
            return WaypointManagerScreen.editing(null, w.allInWorld().stream().filter(pt -> pt.name().equals("WP4 Mine")).findFirst().orElse(null));
        });
        shot(ctx, "shader-packs", c -> new ShaderPackScreen(null));
        shot(ctx, "pack-features", c -> new PackFeaturesScreen(null));
        shot(ctx, "benchmark", c -> new BenchmarkResultScreen(null, new net.evadeclient.util.BenchmarkScene.Result(
                143.6, 92.4, 61.0, 1436, 10, "Mesa llvmpipe", "Test CPU", "Balanced", "1920x1080", 12, "100%", "2.9.2")));
        shot(ctx, "safe-start", c -> new SafeStartScreen(null));
        shot(ctx, "player-cards", c -> { PlayerCardScreen.openList(null); return c.screen; });
        shot(ctx, "open-to-friends", c -> new OpenToFriendsScreen(null));
        shot(ctx, "quick-play", c -> new QuickPlayScreen(null));
        shot(ctx, "item-picker", c -> new ItemPickerScreen(null, EvadeClient.modules.get(net.evadeclient.module.visuals.ItemHighlight.class).itemsSetting()));
        shot(ctx, "cloud-backup", c -> new CloudBackupScreen(null));
        shot(ctx, "hypixel-key", c -> new HypixelKeyScreen(null, "", k -> {}));
        shot(ctx, "launcher-join", c -> new LauncherJoinScreen(null, new net.evadeclient.util.LauncherBridge.Request("server", "play.example.net", "Example Server")));
        shot(ctx, "text-hotkeys", c -> new TextHotkeysScreen(null));
        shot(ctx, "text-hotkeys-edit", c -> {
            var s = new TextHotkeysScreen(null);
            var th = net.evadeclient.module.misc.TextHotkeys.get();
            if (th != null && th.hotkeys().isEmpty()) th.addPreset(0);
            if (th != null && !th.hotkeys().isEmpty()) s.editForTest(0);
            return s;
        });
        shot(ctx, "gallery", c -> new ScreenshotGalleryScreen(null));
        shot(ctx, "crosshair-editor", c -> new CrosshairEditorScreen(null, EvadeClient.modules.get(net.evadeclient.module.mods.Crosshair.class)));
        shot(ctx, "world-map", c -> { WorldMapScreen.open(null); return c.screen; });
        shot(ctx, "replay-browser", c -> new net.evadeclient.replay.ReplayBrowserScreen(null));
        // HUD editor: the add-widget list (right-click on empty space).
        shot(ctx, "hud-editor-select", c -> {
            var s = new HudEditorScreen(null);
            return s;
        });
        try {
            ctx.runOnClient(c -> ((HudEditorScreen) c.screen).selection().add(EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class)));
            ctx.waitTicks(3);
            ctx.takeScreenshot("wp4-hud-editor-selected");
            double[] p = ctx.computeOnClient(c -> {
                float k = net.evadeclient.hud.Hud.scale();
                double f = c.getWindow().getGuiScale();
                int w = Math.round(c.getWindow().getGuiScaledWidth() / k), h = Math.round(c.getWindow().getGuiScaledHeight() / k);
                for (int yy = h / 4; yy < h / 2; yy += 4) for (int xx = w / 4; xx < w * 3 / 4; xx += 4) {
                    boolean hit = false;
                    for (HudElementModule el : EvadeClient.modules.hudElements()) {
                        if (!el.isEnabled()) continue;
                        int l = el.resolveX(w), t = el.resolveY(h);
                        if (xx >= l - 2 && xx <= l + el.scaledWidth() + 2 && yy >= t - 2 && yy <= t + el.scaledHeight() + 2) { hit = true; break; }
                    }
                    if (!hit) return new double[]{xx * k * f, yy * k * f};
                }
                return new double[]{800, 400};
            });
            ctx.getInput().setCursorPos(p[0], p[1]);
            ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            ctx.waitTicks(4);
            ctx.takeScreenshot("wp4-hud-editor-add");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(2);
            ctx.getInput().pressKey(InputConstants.KEY_SLASH);
            ctx.waitTicks(4);
            ctx.takeScreenshot("wp4-hud-editor-help");
        } catch (Throwable t) {
            System.out.println("[wp4shots] hud editor extras failed: " + t);
        }
        hudShot(ctx, "hud-editor-add-dock", s -> s.openAddForTest());
        hudShot(ctx, "hud-editor-menu", s -> s.openMenuForTest(EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class)));
        hudShot(ctx, "hud-editor-help2", s -> s.openHelpForTest());
        ctx.setScreen(() -> null);
    }
}
