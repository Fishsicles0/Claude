package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.*;
import net.evadeclient.gui.menu.MenuPage;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import java.util.function.Supplier;

/**
 * A screenshot tour of every screen a new player meets (the polish pass, Dec 2026): -Devade.polishtour=true. Shots are
 * named tour-NN-what; -Devade.polishtour.tag=before|after prefixes them so two runs can be compared.
 */
final class PolishTour {
    private PolishTour() {}

    private static int n;
    private static String tag() { return System.getProperty("evade.polishtour.tag", "x"); }

    private static void shot(ClientGameTestContext ctx, String what) {
        ctx.waitTicks(12);
        ctx.takeScreenshot(String.format("tour-%s-%02d-%s", tag(), ++n, what));
    }

    private static void open(ClientGameTestContext ctx, String what, Supplier<Screen> s) {
        try {
            ctx.setScreen(s::get);
            ctx.getInput().setCursorPos(5, 5);
            shot(ctx, what);
        } catch (Throwable t) {
            EvadeClient.LOG.warn("[tour] {} failed", what, t);
        }
    }

    static void run(ClientGameTestContext ctx) {
        int scale = Integer.getInteger("evade.polishtour.gui", 2);
        int w = Integer.getInteger("evade.polishtour.w", 1920), h = Integer.getInteger("evade.polishtour.h", 1080);
        ctx.getInput().resizeWindow(w, h);
        ctx.runOnClient(c -> { c.options.guiScale().set(scale); c.resizeDisplay(); });
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(true));
        open(ctx, "title", TitleScreen::new);
        ctx.waitTicks(60);
        shot(ctx, "title-settled");
        open(ctx, "setup-1", () -> new SetupWizardScreen(null));
        open(ctx, "menu-home", EvadeMenu::new);
        for (MenuPage p : new MenuPage[]{MenuPage.HUD, MenuPage.PROFILES, MenuPage.FRIENDS, MenuPage.SETTINGS, MenuPage.PINNED}) {
            ctx.runOnClient(c -> { EvadeMenu.openPageForTest(p); c.setScreen(new EvadeMenu()); });
            shot(ctx, "menu-" + p.name().toLowerCase());
        }
        open(ctx, "keybinds", () -> new KeybindsScreen(null));
        open(ctx, "wardrobe", () -> new net.evadeclient.cosmetics.WardrobeScreen(null));
        open(ctx, "hud-editor-title", () -> new HudEditorScreen(null));
        open(ctx, "screenshots-empty", () -> new ScreenshotGalleryScreen(null));
        open(ctx, "waypoints-empty", () -> new WaypointManagerScreen(null));
        open(ctx, "schematics-empty", () -> new SchematicBrowserScreen(null));
        open(ctx, "text-hotkeys", () -> new TextHotkeysScreen(null));
        open(ctx, "quick-play", () -> new QuickPlayScreen(null));
        open(ctx, "cloud-backup", () -> new CloudBackupScreen(null));
        open(ctx, "shader-packs", () -> new ShaderPackScreen(null));
        open(ctx, "pack-features", () -> new PackFeaturesScreen(null));
        open(ctx, "mod-browser", () -> new ModBrowserScreen(null));
        // Long settings pages and the visual mods whose sliders should preview live.
        for (String m : new String[]{"Zoom", "Motion Blur", "Crosshair", "No Fog", "Damage Tint", "FPS"}) {
            net.evadeclient.module.Module mod = EvadeClient.modules.all().stream().filter(x -> x.getName().equals(m)).findFirst().orElse(null);
            if (mod == null) { EvadeClient.LOG.warn("[gametest] polish tour: no module {}", m); continue; }
            open(ctx, "mod-" + m.toLowerCase().replace(' ', '-'), () -> EvadeMenu.open(mod));
        }
        // A toast over an open panel (it should not cover the title).
        ctx.runOnClient(c -> { c.setScreen(EvadeMenu.open(null)); net.evadeclient.util.Notifications.push("Profile saved", "Your settings were saved to PvP.", true); });
        ctx.waitTicks(10);
        shot(ctx, "toast-over-menu");

        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            sp.getServer().runCommand("time set day");
            ctx.setScreen(() -> null);
            ctx.waitTicks(40);
            shot(ctx, "world-hud");
            open(ctx, "pause", () -> new net.minecraft.client.gui.screens.PauseScreen(true));
            open(ctx, "hud-editor-world", () -> new HudEditorScreen(null));
            ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.visuals.WorldMap.class).setEnabled(true));
            ctx.runOnClient(c -> WorldMapScreen.open(null));
            shot(ctx, "world-map");
            open(ctx, "waypoints-world", () -> new WaypointManagerScreen(null));
            open(ctx, "crosshair", () -> new CrosshairEditorScreen(null,
                    EvadeClient.modules.get(net.evadeclient.module.mods.Crosshair.class)));
            ctx.runOnClient(c -> net.evadeclient.cosmetics.EmoteWheelScreen.open());
            shot(ctx, "emote-wheel");
            open(ctx, "open-to-friends", () -> new OpenToFriendsScreen(null));
            ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(c.player)));
            shot(ctx, "inventory");
            ctx.setScreen(() -> null);
            ctx.waitTicks(5);
        }
        ctx.waitTicks(20);
        shot(ctx, "title-after-world");
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(false);
            c.setScreen(new TitleScreen());
        });
        ctx.waitTicks(3);
        EvadeClient.LOG.info("[gametest] polish tour: {} shots", n);
    }
}
