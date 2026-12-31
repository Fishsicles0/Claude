package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.config.MenuState;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.gui.menu.MenuPage;
import net.evadeclient.gui.menu.SettingsPage;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.ArrayList;
import java.util.List;

/**
 * The menu and HUD redesign: what each new piece does, with a screenshot of each. Run on its own with
 * {@code JAVA_TOOL_OPTIONS=-Devade.designonly=true ./gradlew runClientGameTest}; {@code -Devade.designpart=menu,hud}
 * runs only those parts.
 */
final class DesignTest {
    private DesignTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static ClientSettings cs() { return EvadeClient.modules.get(ClientSettings.class); }

    private static boolean part(String p) {
        String only = System.getProperty("evade.designpart");
        return only == null || List.of(only.split(",")).contains(p);
    }

    static void size(ClientGameTestContext ctx, int w, int h, int gui) {
        ctx.getInput().resizeWindow(w, h);
        ctx.runOnClient(c -> { c.options.guiScale().set(gui); c.resizeDisplay(); });
        ctx.waitTicks(3);
    }

    static void shot(ClientGameTestContext ctx, String name) {
        ctx.runOnClient(c -> { c.getToastManager().clear(); Notifications.clear(); });
        ctx.waitTicks(1);
        ctx.takeScreenshot("design-" + name);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        // The suites before this one leave mods on and off: this looks at the menus as a new player has them.
        FuzzTest.restore(ctx, EvadeClientGameTest.freshConfig);
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class).setEnabled(false));
        net.evadeclient.gui.ServerBrowserScreen.sortForTest("Your order");
        size(ctx, 1920, 1080, 2);
        if (part("menu")) menu(ctx);
        size(ctx, 1920, 1080, 2);
        if (part("hud")) hud(ctx, sp);
        size(ctx, 1920, 1080, 2);
        if (part("editor")) editor(ctx);
        size(ctx, 1920, 1080, 2);
        if (part("wardrobe")) wardrobe(ctx);
        size(ctx, 1920, 1080, 2);
        if (part("screens")) screens(ctx);
        if (part("knob")) knob(ctx);
        if (part("studio")) studio(ctx);
        if (part("small")) small(ctx);
        if (part("layout")) layout(ctx);
        if (part("accent")) accent(ctx);
        if (part("themes")) themes(ctx);
        size(ctx, 1920, 1080, 2);
        ctx.setScreen(() -> null);
        // The run has to end on the game's own title screen.
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(false));
    }

    private static net.evadeclient.cosmetics.WardrobeScreen wd(net.minecraft.client.Minecraft c) { return (net.evadeclient.cosmetics.WardrobeScreen) c.screen; }

    /** Clicks one of the Wardrobe's controls with the mouse, then rests the pointer in the corner. */
    private static void press(ClientGameTestContext ctx, String id) {
        double[] at = ctx.computeOnClient(c -> wd(c).controlCentreForTest(id));
        check(at != null, "Wardrobe studio: " + id + " is there");
        if (at == null) return;
        int gs = ctx.computeOnClient(c -> (int) c.getWindow().getGuiScale());
        ctx.getInput().setCursorPos(at[0] * gs, at[1] * gs);
        ctx.waitTicks(1);
        ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        ctx.getInput().setCursorPos(3, 3);
        ctx.waitTicks(2);
    }

    /** The Wardrobe as a photo studio: every light, pose and angle, the wheel, colours, finishes and ready-made looks. */
    private static void studio(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            net.evadeclient.cosmetics.Wardrobe.resetForTest();
            net.evadeclient.cosmetics.Wardrobe.setTestMode(true); // what is put on stays on, whatever a server answers
            net.evadeclient.cosmetics.CosmeticsCatalog.loadBundled();
            net.evadeclient.module.misc.Cosmetics.get().setEnabled(true);
            net.evadeclient.cosmetics.CosmeticAssets.preloadBundled();
        });
        CosmeticsTest.loadSiteItems(ctx);
        try {
            ctx.runOnClient(c -> net.evadeclient.cosmetics.WardrobeScreen.openFromCurrent());
            ctx.waitTicks(5);
            // A worn cape takes a colour and a finish; an item with its own colours refuses the colour.
            ctx.runOnClient(c -> { var it = net.evadeclient.cosmetics.CosmeticsCatalog.get("chevron_standard"); wd(c).selectSlot(it.slot); wd(c).clickItem(it); });
            ctx.waitTicks(20);
            shot(ctx, "studio-day");
            press(ctx, "tint:5");
            // Finishes are off with a shader pack on: the row is dimmed and the cape keeps its own.
            boolean finishes = net.evadeclient.cosmetics.CosmeticFinish.available();
            if (finishes) press(ctx, "finish:METAL");
            var worn = ctx.computeOnClient(c -> net.evadeclient.cosmetics.Wardrobe.equipped().get(net.evadeclient.cosmetics.Slot.CAPE));
            check(worn != null && worn.color() == 0x3B82F6 && worn.finish() == (finishes ? net.evadeclient.cosmetics.CosmeticFinish.METAL : net.evadeclient.cosmetics.CosmeticFinish.STANDARD),
                    "Wardrobe studio: one tap colours the cape blue" + (finishes ? ", one more makes it metallic (" : " (finishes are off here, ") + worn + ")");
            ctx.waitTicks(10);
            shot(ctx, "studio-metal");
            boolean saved = ctx.computeOnClient(c -> { try { return java.nio.file.Files.readString(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("evade/wardrobe.json")).contains("metal"); } catch (java.io.IOException e) { return false; } });
            if (finishes) check(saved, "Wardrobe studio: the finish is saved with what you wear");
            press(ctx, "unmake");
            var plain = ctx.computeOnClient(c -> net.evadeclient.cosmetics.Wardrobe.equipped().get(net.evadeclient.cosmetics.Slot.CAPE));
            check(plain != null && plain.finish() == net.evadeclient.cosmetics.CosmeticFinish.STANDARD && plain.color() == 0xE11D2E, "Wardrobe studio: Reset puts it back as it was made (" + plain + ")");
            press(ctx, "tint:own");
            ctx.waitTicks(10);
            shot(ctx, "studio-picker");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            // Lights, poses and angles, by mouse.
            String[][] views = {{"NIGHT", "SPRINT", "SIDE"}, {"NETHER", "SNEAK", "FRONT"}, {"END", "FLY", "CAPE"}, {"DAY", "IDLE", "HEAD"}};
            for (String[] v : views) {
                press(ctx, "light:" + v[0]);
                press(ctx, "pose:" + v[1]);
                press(ctx, "angle:" + v[2]);
                ctx.waitTicks(25);
                String now = ctx.computeOnClient(c -> wd(c).studio().light() + "," + wd(c).studio().pose() + "," + wd(c).studio().angle());
                check(now.equals(String.join(",", v)), "Wardrobe studio: light, pose and angle follow the click (" + now + ")");
                shot(ctx, "studio-" + v[0].toLowerCase(java.util.Locale.ROOT) + "-" + v[1].toLowerCase(java.util.Locale.ROOT));
            }
            press(ctx, "angle:FRONT");
            ctx.waitTicks(20);
            float before = ctx.computeOnClient(c -> wd(c).studio().zoom());
            ctx.getInput().setCursorPos(420, 520);
            ctx.getInput().scroll(3);
            ctx.waitTicks(20);
            float after = ctx.computeOnClient(c -> wd(c).studio().zoom());
            check(after > before * 1.3f && after < before * 1.5f, "Wardrobe studio: the wheel over the figure zooms in (" + before + " to " + after + ")");
            // Ready-made looks: five cards, one click wears one, Undo is on the toast, saved outfits stay.
            ctx.runOnClient(c -> net.evadeclient.cosmetics.Wardrobe.saveOutfit(0, "Mine"));
            press(ctx, "kind:LOOKS");
            press(ctx, "angle:BACK");
            ctx.waitTicks(25);
            shot(ctx, "studio-looks");
            press(ctx, "look:tournament");
            String look = ctx.computeOnClient(c -> { var l = net.evadeclient.cosmetics.Wardrobe.equipped(); var o = net.evadeclient.cosmetics.Wardrobe.outfit(0);
                return l.all().size() + "," + (l.get(net.evadeclient.cosmetics.Slot.CAPE) == null ? "" : l.get(net.evadeclient.cosmetics.Slot.CAPE).id()) + "," + (o == null ? "" : o.loadout().get(net.evadeclient.cosmetics.Slot.CAPE).id()); });
            check(look.equals("2,smls_cape,chevron_standard"), "Wardrobe studio: a ready-made look is worn and the saved outfit stays (" + look + ")");
            for (var l : net.evadeclient.cosmetics.ReadyLook.ALL) {
                int n = ctx.computeOnClient(c -> l.loadout().all().size());
                check(n == l.items().size(), "Wardrobe studio: every item of " + l.name() + " exists, one per slot (" + n + " of " + l.items().size() + ")");
            }
            ctx.runOnClient(c -> wd(c).wearLook(net.evadeclient.cosmetics.ReadyLook.get("showcase")));
            ctx.waitTicks(25);
            shot(ctx, "studio-showcase");
            ctx.runOnClient(c -> { cs().theme.set("Clean Light"); cs().applyTheme(); });
            ctx.waitTicks(15);
            shot(ctx, "studio-light-theme");
            ctx.runOnClient(c -> { cs().theme.set("Modern"); cs().applyTheme(); });
            for (int[] z : new int[][]{{1280, 720, 0}, {854, 480, 0}, {3840, 2160, 0}}) {
                size(ctx, z[0], z[1], z[2]);
                ctx.getInput().setCursorPos(2, 2);
                ctx.waitTicks(15);
                shot(ctx, "studio-" + z[0] + "x" + z[1]);
            }
        } finally {
            size(ctx, 1920, 1080, 2);
            ctx.setScreen(() -> null);
            ctx.runOnClient(c -> { net.evadeclient.cosmetics.Wardrobe.setTestMode(false); net.evadeclient.cosmetics.Wardrobe.resetForTest(); });
        }
    }

    /**
     * Every panel and dialog in the smallest window the game allows, a small one, a very wide one and a tall one. Pictures
     * for looking at; -Devade.designlayout=waypoints,mod_browser picks some of them.
     */
    private static void layout(ClientGameTestContext ctx) {
        java.util.Map<String, java.util.function.Supplier<net.minecraft.client.gui.screens.Screen>> all = new java.util.LinkedHashMap<>(FuzzTest.screens());
        all.remove("chat");
        all.put("account", () -> new net.evadeclient.gui.AccountScreen(null, () -> net.minecraft.client.resources.DefaultPlayerSkin.get(net.minecraft.client.Minecraft.getInstance().getUser().getProfileId())));
        all.put("safe start", () -> new net.evadeclient.gui.SafeStartScreen(null));
        all.put("hypixel key", () -> new net.evadeclient.gui.HypixelKeyScreen(null, "", k -> {}));
        all.put("benchmark", () -> new net.evadeclient.gui.BenchmarkResultScreen(null, new net.evadeclient.util.BenchmarkScene.Result(143.6, 92.4, 61.0, 1436, 10, "Mesa llvmpipe", "Test CPU", "Balanced", "1920x1080", 12, "100%", "2.9.2")));
        all.put("item picker", () -> new net.evadeclient.gui.ItemPickerScreen(null, EvadeClient.modules.get(net.evadeclient.module.visuals.ItemHighlight.class).itemsSetting()));
        all.put("player cards", () -> { var c = net.minecraft.client.Minecraft.getInstance(); net.evadeclient.gui.PlayerCardScreen.openList(null); return c.screen; });
        all.put("setup tune", () -> { var w = new net.evadeclient.gui.SetupWizardScreen(null); w.nextForTest(); return w; });
        all.put("setup tips", () -> { var w = new net.evadeclient.gui.SetupWizardScreen(null); w.nextForTest(); w.nextForTest(); return w; });
        all.put("mod page", () -> EvadeMenu.open(EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class)));
        all.put("world map", () -> { var c = net.minecraft.client.Minecraft.getInstance(); net.evadeclient.gui.WorldMapScreen.open(null); return c.screen; });
        all.put("emote wheel", () -> { var c = net.minecraft.client.Minecraft.getInstance(); net.evadeclient.cosmetics.EmoteWheelScreen.open(); return c.screen; });
        String only = System.getProperty("evade.designlayout", "");
        if (!only.isEmpty()) all.keySet().retainAll(List.of(only.replace('_', ' ').split(",")));
        ctx.runOnClient(c -> {
            EvadeMenu.openAllForTest();
            EvadeClient.modules.get(net.evadeclient.module.visuals.WorldMap.class).setEnabled(true);
            var w = EvadeClient.modules.get(net.evadeclient.module.visuals.Waypoints.class);
            w.setEnabled(true);
            for (String n : new String[]{"Home base", "Diamond mine under the old village", "Village"})
                if (w.allInWorld().stream().noneMatch(pt -> pt.name().equals(n))) w.addAt(n, null, c.player.blockPosition().offset(n.length() * 37, 0, -n.length() * 11));
        });
        List<String> failed = new ArrayList<>();
        for (int[] z : new int[][]{{640, 480, 2}, {854, 480, 2}, {1280, 720, 2}, {2560, 1080, 2}, {900, 1400, 2}}) {
            size(ctx, z[0], z[1], z[2]);
            ctx.getInput().setCursorPos(3, 3);
            for (var e : all.entrySet()) {
                try {
                    ctx.runOnClient(c -> { var s = e.getValue().get(); if (c.screen != s) c.setScreen(s); });
                    ctx.waitTicks(12);
                    shot(ctx, "layout-" + z[0] + "x" + z[1] + "-" + e.getKey().replace(' ', '-'));
                } catch (Throwable t) {
                    failed.add(e.getKey() + " at " + z[0] + "x" + z[1] + ": " + t);
                }
                ctx.setScreen(() -> null);
            }
        }
        check(failed.isEmpty(), "Layout: every panel opens at every window size " + failed);
        size(ctx, 1920, 1080, 2);
        ctx.runOnClient(c -> {
            var w = EvadeClient.modules.get(net.evadeclient.module.visuals.Waypoints.class);
            for (var pt : List.copyOf(w.allInWorld())) w.remove(pt.name());
        });
    }

    /** Every menu page in a very small window, in English and in the two languages with the longest words. */
    private static void small(ClientGameTestContext ctx) {
        try {
            size(ctx, 854, 480, 2);
            for (String lang : new String[]{"en", "de", "ru"}) {
                ctx.runOnClient(c -> { net.evadeclient.util.Lang.forceForTest(lang); EvadeMenu.openAllForTest(); });
                ctx.setScreen(EvadeMenu::new);
                ctx.waitTicks(10);
                shot(ctx, "small-" + lang + "-mods");
                for (String page : new String[]{"Profiles", "Settings"}) {
                    click(ctx, "nav:" + page);
                    ctx.waitTicks(8);
                    shot(ctx, "small-" + lang + "-" + page.toLowerCase(java.util.Locale.ROOT));
                }
            }
        } finally {
            ctx.runOnClient(c -> net.evadeclient.util.Lang.forceForTest(""));
            size(ctx, 1920, 1080, 2);
        }
    }

    /** A switch's knob a moment before it settles: its two halves almost on one spot must still make a round knob. */
    private static void knob(ClientGameTestContext ctx) {
        ctx.setScreen(() -> new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.literal("Knob")) {
            @Override
            public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float delta) {
                g.fill(0, 0, width, height, 0xFF101114);
                float[] apart = {0f, 0.2f, 1f, 6f, 24f};
                for (int i = 0; i < apart.length; i++)
                    net.evadeclient.render.ui.UiShape.shape(40 + i * 120, 60, 100 + i * 120, 120).radius(30).fill(0xFFFFFFFF).morph(apart[i], 0, 48).draw(g);
            }
        });
        ctx.waitTicks(5);
        java.nio.file.Path shot = ctx.takeScreenshot("design-knob");
        String corners;
        try {
            var img = javax.imageio.ImageIO.read(shot.toFile());
            StringBuilder b = new StringBuilder();
            // GUI scale 2: the top left corner of each knob's square, 4 px in, is outside a circle of radius 60.
            for (int i = 0; i < 3; i++) b.append((img.getRGB(2 * (40 + i * 120) + 6, 126) >> 8 & 255) < 60 ? "round " : "square ");
            corners = b.toString().strip();
        } catch (java.io.IOException e) {
            corners = e.toString();
        }
        check(corners.equals("round round round"), "Switches: the knob stays round while it settles (" + corners + ")");
        ctx.setScreen(() -> null);
    }

    /** Every theme on the mods page and the pause menu, and the picker with all of them open. */
    private static void themes(ClientGameTestContext ctx) {
        for (String t : net.evadeclient.util.Theme.PRESETS) {
            ctx.runOnClient(c -> { cs().accent.reset(); cs().theme.set(t); cs().applyTheme(); EvadeMenu.openAllForTest(); });
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(20);
            shot(ctx, "theme-" + t.toLowerCase(java.util.Locale.ROOT).replace(' ', '-'));
            boolean own = ctx.computeOnClient(c -> net.evadeclient.util.Theme.RED == net.evadeclient.util.Theme.ownAccent(t)
                    && (t.equals("Classic") || net.evadeclient.util.Tokens.contrast(net.evadeclient.util.Tokens.N950, net.evadeclient.util.Tokens.N200) >= 7 && net.evadeclient.util.Tokens.contrast(net.evadeclient.util.Tokens.ON_ACCENT, net.evadeclient.util.Tokens.A600) >= 3));
            check(own, "Themes: " + t + " brings its own accent and reads clearly");
        }
        ctx.runOnClient(c -> { cs().theme.set("Slate"); cs().applyTheme(); });
        ctx.setScreen(() -> EvadeMenu.open(cs()));
        ctx.waitTicks(10);
        shot(ctx, "theme-settings");
        click(ctx, "c:" + cs().getName() + "/Theme");
        ctx.waitTicks(10);
        shot(ctx, "theme-picker");
        ctx.runOnClient(c -> { cs().theme.set("Modern"); cs().accent.reset(); cs().applyTheme(); });
    }

    /** The same two screens in Evade red and in the brief's blue, for choosing between them. */
    private static void accent(ClientGameTestContext ctx) {
        for (String a : new String[]{"red", "blue"}) {
            ctx.runOnClient(c -> {
                cs().customAccent.set(0xFF3B82F6);
                cs().accent.set(a.equals("red") ? "Red" : "Custom");
                cs().applyTheme();
                EvadeMenu.openAllForTest();
            });
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(20);
            shot(ctx, "accent-" + a + "-menu");
            ctx.setScreen(net.evadeclient.gui.EvadeTitleScreen::new);
            ctx.waitTicks(60);
            shot(ctx, "accent-" + a + "-title");
        }
        ctx.runOnClient(c -> { cs().customAccent.reset(); cs().accent.reset(); cs().applyTheme(); });
    }

    /** The main menu, the pause menu and the server list, with three servers that answer (no network involved). */
    private static void screens(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class);
            m.effects.set("Full");
            m.serverStatus.set(false);
            m.lastServer.set("Evade Network|127.0.0.1:1");
            m.recentServers.set("Evade Network|127.0.0.1:1\u00A6Survival with friends|127.0.0.1:2\u00A6Practice|127.0.0.1:3");
            c.options.skipMultiplayerWarning = true;
            c.setScreen(new net.evadeclient.gui.EvadeTitleScreen());
        });
        answer(ctx);
        ctx.waitTicks(60);
        shot(ctx, "title");
        ctx.setScreen(() -> new net.evadeclient.gui.AccountScreen(null, () -> net.minecraft.client.resources.DefaultPlayerSkin.get(net.minecraft.client.Minecraft.getInstance().getUser().getProfileId())));
        ctx.waitTicks(20);
        shot(ctx, "account");
        ctx.setScreen(net.evadeclient.gui.EvadeTitleScreen::new);
        for (int[] s : new int[][]{{1280, 720, 2}, {1366, 768, 3}, {2560, 1440, 2}, {3840, 2160, 4}, {854, 480, 1}, {900, 1400, 2}}) {
            size(ctx, s[0], s[1], s[2]);
            answer(ctx);
            ctx.waitTicks(20);
            shot(ctx, "title-" + s[0] + "x" + s[1]);
        }
        size(ctx, 1920, 1080, 2);
        ctx.runOnClient(c -> { cs().theme.set("Clean Light"); cs().applyTheme(); });
        ctx.waitTicks(20);
        shot(ctx, "title-light");
        ctx.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(true));
        ctx.waitTicks(20);
        shot(ctx, "pause-light");
        ctx.runOnClient(c -> { cs().theme.set("Modern"); cs().applyTheme(); net.evadeclient.gui.PauseMenu.remoteForTest = true; });
        // On a server there's one more button, and resting on it shows Evade's own tooltip.
        ctx.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(true));
        int[] at = ctx.computeOnClient(c -> net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(c.screen).stream()
                .filter(b -> b.getMessage().getString().equals("Switch Server")).findFirst().map(b -> new int[]{b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2}).orElse(null));
        check(at != null, "Pause menu: Switch Server is there on a server");
        if (at != null) ctx.getInput().setCursorPos(at[0] * 2, at[1] * 2);
        ctx.waitTicks(30);
        shot(ctx, "pause-server");
        ctx.runOnClient(c -> net.evadeclient.gui.PauseMenu.remoteForTest = false);
        ctx.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(true));
        check(ctx.computeOnClient(c -> net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(c.screen).stream().noneMatch(b -> b.getMessage().getString().equals("Switch Server"))),
                "Pause menu: no Switch Server in your own world");
        ctx.getInput().setCursorPos(1900, 20);
        for (int[] s : new int[][]{{1920, 1080, 2}, {1280, 720, 3}, {854, 480, 2}, {3840, 2160, 6}}) {
            size(ctx, s[0], s[1], s[2]);
            ctx.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(true));
            ctx.waitTicks(20);
            shot(ctx, "pause-" + s[0] + "x" + s[1]);
            String over = ctx.computeOnClient(c -> {
                var l = net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(c.screen).stream().filter(b -> b.getWidth() > 1 && !b.getMessage().getString().isBlank()).toList();
                StringBuilder o = new StringBuilder();
                for (var a : l) {
                    if (a.getX() < 0 || a.getY() < 0 || a.getX() + a.getWidth() > c.screen.width || a.getY() + a.getHeight() > c.screen.height) o.append(a.getMessage().getString()).append(" is off the screen; ");
                    for (var b : l) if (l.indexOf(a) < l.indexOf(b) && a.getX() < b.getX() + b.getWidth() && b.getX() < a.getX() + a.getWidth() && a.getY() < b.getY() + b.getHeight() && b.getY() < a.getY() + a.getHeight())
                        o.append(a.getMessage().getString()).append(" lies on ").append(b.getMessage().getString()).append("; ");
                }
                return o.toString();
            });
            check(over.isEmpty(), "Pause menu: no button lies on another at " + s[0] + "x" + s[1] + " (" + over + ")");
        }
        size(ctx, 1920, 1080, 2);
        ctx.runOnClient(c -> {
            var l = new net.minecraft.client.multiplayer.ServerList(c);
            l.load();
            while (l.size() > 0) l.remove(l.get(0));
            String[] names = {"Sky Islands", "Practice", "Evade Network", "Survival with friends", "Creative plots"};
            int[] port = {4, 3, 1, 2, 5};
            for (int i = 0; i < names.length; i++)
                l.add(new net.minecraft.client.multiplayer.ServerData(names[i], "127.0.0.1:" + port[i], net.minecraft.client.multiplayer.ServerData.Type.OTHER), false);
            l.save();
            c.setScreen(new net.evadeclient.gui.ServerBrowserScreen(null));
        });
        ctx.waitTicks(20);
        ctx.runOnClient(c -> ((net.evadeclient.gui.ServerBrowserScreen) c.screen).answerForTest());
        ctx.waitTicks(3);
        shot(ctx, "servers");
        List<String> order = ctx.computeOnClient(c -> ((net.evadeclient.gui.ServerBrowserScreen) c.screen).shownForTest());
        check(order.size() >= 5 && order.subList(0, 3).equals(List.of("127.0.0.1:1", "127.0.0.1:2", "127.0.0.1:3")),
                "Servers: the ones you joined last come first (" + order + ")");
        ctx.runOnClient(c -> { cs().theme.set("Clean Light"); cs().applyTheme(); });
        ctx.waitTicks(3);
        shot(ctx, "servers-light");
        ctx.runOnClient(c -> {
            cs().theme.set("Modern");
            cs().applyTheme();
            var l = new net.minecraft.client.multiplayer.ServerList(c);
            l.load();
            for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).ip.startsWith("127.0.0.1:")) l.remove(l.get(i));
            l.save();
            var m = EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class);
            m.lastServer.reset();
            m.recentServers.reset();
            m.serverStatus.reset();
        });
        ctx.setScreen(() -> null);
    }

    /** Makes the menu's recent servers look answered: two online (fast and slow) and one off. */
    private static void answer(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            var l = net.evadeclient.gui.title.RecentServers.get().entries();
            long[] ping = {24, 186, 0};
            int[] on = {1284, 6, 0};
            for (int i = 0; i < l.size(); i++) {
                var d = l.get(i).info;
                if (ping[i] == 0) { d.setState(net.minecraft.client.multiplayer.ServerData.State.UNREACHABLE); continue; }
                d.ping = ping[i];
                d.players = new net.minecraft.network.protocol.status.ServerStatus.Players(5000, on[i], List.of());
                d.setState(net.minecraft.client.multiplayer.ServerData.State.SUCCESSFUL);
            }
        });
    }

    private static void wardrobe(ClientGameTestContext ctx) {
        var in = ctx.getInput();
        ctx.runOnClient(c -> {
            net.evadeclient.cosmetics.Wardrobe.resetForTest();
            net.evadeclient.cosmetics.Wardrobe.setTestMode(true); // the hat, bandana and cape below are worn, not tried on
            net.evadeclient.cosmetics.CosmeticsCatalog.loadBundled();
            net.evadeclient.module.misc.Cosmetics.get().setEnabled(true);
            net.evadeclient.cosmetics.CosmeticAssets.preloadBundled();
            net.evadeclient.cosmetics.WardrobeScreen.openFromCurrent();
        });
        ctx.waitTicks(10);
        ctx.runOnClient(c -> {
            var w = (net.evadeclient.cosmetics.WardrobeScreen) c.screen;
            for (String id : new String[]{"witch_hat", "outlaw_bandana", "chevron_standard"}) {
                var it = net.evadeclient.cosmetics.CosmeticsCatalog.get(id);
                w.selectSlot(it.slot);
                w.clickItem(it);
            }
        });
        in.setCursorPos(1300, 520);
        ctx.waitTicks(25);
        shot(ctx, "wardrobe-capes");
        // Spin it and let go: it keeps turning, then stops.
        double x = 420, y = 480;
        in.setCursorPos(x, y);
        in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        for (int i = 1; i <= 5; i++) { in.setCursorPos(x + i * 18, y); ctx.waitTicks(1); }
        in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        float let = ctx.computeOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).turnForTest());
        ctx.waitTicks(20);
        float later = ctx.computeOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).turnForTest());
        ctx.waitTicks(50);
        float rest = ctx.computeOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).turnForTest());
        ctx.waitTicks(10);
        float still = ctx.computeOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).turnForTest());
        check(later > let + 5 && Math.abs(still - rest) < 0.5f, "Wardrobe: the model keeps turning after you let go and comes to rest (" + let + ", " + later + ", " + rest + ", " + still + ")");
        for (var s : new net.evadeclient.cosmetics.Slot[]{net.evadeclient.cosmetics.Slot.WINGS, net.evadeclient.cosmetics.Slot.HAT, net.evadeclient.cosmetics.Slot.EMOTE, net.evadeclient.cosmetics.Slot.ITEM_SKIN}) {
            ctx.runOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).selectSlot(s));
            ctx.waitTicks(20);
            shot(ctx, "wardrobe-" + s.name().toLowerCase(java.util.Locale.ROOT));
        }
        // Bandanas, by clicking its tab.
        double[] at = ctx.computeOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).controlCentreForTest("kinds#3"));
        check(at != null, "Wardrobe: there is a Bandanas tab");
        if (at != null) {
            in.setCursorPos(at[0] * 2, at[1] * 2);
            ctx.waitTicks(1);
            in.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            in.setCursorPos(1300, 520);
            ctx.waitTicks(20);
            shot(ctx, "wardrobe-bandanas");
        }
        // One click copies a loadout code that reads back.
        String code = ctx.computeOnClient(c -> { c.keyboardHandler.setClipboard("");
            ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).copyCode(); return c.keyboardHandler.getClipboard(); });
        check(code != null && code.length() > 20, "Wardrobe: Copy code puts a loadout code on the clipboard (" + (code == null ? 0 : code.length()) + " characters)");
        String back = ctx.computeOnClient(c -> { var r = EvadeClient.profiles.importProfile(code); String o = r.ok() + "," + r.hasLook() + "," + (r.look() == null ? "" : r.look()); if (r.ok()) EvadeClient.profiles.delete(r.name()); return o; });
        check(back.startsWith("true,true") && back.contains("witch_hat"), "Wardrobe: the code brings the look back (" + back + ")");
        ctx.runOnClient(c -> { cs().theme.set("Clean Light"); cs().applyTheme(); });
        ctx.waitTicks(20);
        shot(ctx, "wardrobe-light");
        ctx.runOnClient(c -> { cs().theme.set("Modern"); cs().applyTheme(); });
        for (int[] z : new int[][]{{1280, 720, 0}, {854, 480, 0}, {3840, 2160, 0}}) {
            size(ctx, z[0], z[1], z[2]);
            in.setCursorPos(2, 2);
            ctx.waitTicks(15);
            shot(ctx, "wardrobe-" + z[0] + "x" + z[1]);
        }
        ctx.setScreen(() -> null);
        ctx.runOnClient(c -> { net.evadeclient.cosmetics.Wardrobe.setTestMode(false); net.evadeclient.cosmetics.Wardrobe.resetForTest(); });
    }

    static double[] centre(ClientGameTestContext ctx, String id) {
        return ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m ? m.controlCentreForTest(id) : null); // menu closed: a failed check, not a crash
    }

    /** Click a control where it was really drawn. */
    static void click(ClientGameTestContext ctx, String id) {
        double[] at = centre(ctx, id);
        check(at != null, "Design: " + id + " is on screen");
        if (at == null) return;
        double g = ctx.computeOnClient(c -> (double) c.getWindow().getGuiScale());
        ctx.getInput().setCursorPos(at[0] * g, at[1] * g);
        ctx.waitTicks(1);
        ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(8);
    }

    /** Every widget that is switched on (one that is off only keeps the size it was last drawn with). */
    private static void sizes(ClientGameTestContext ctx, String where) {
        List<String> huge = ctx.computeOnClient(c -> {
            List<String> out = new ArrayList<>();
            for (var h : EvadeClient.modules.hudElements())
                if (h.isEnabled() && (h.scaledWidth() > c.getWindow().getGuiScaledWidth() * 2 / 3 || h.scaledHeight() > c.getWindow().getGuiScaledHeight() * 2 / 3))
                    out.add(h.getName() + " " + h.scaledWidth() + "x" + h.scaledHeight());
            return out;
        });
        check(huge.isEmpty(), where + ": no HUD widget measures most of the screen (" + huge + ")");
    }

    private static void menu(ClientGameTestContext ctx) {
        String styleWas = ctx.computeOnClient(c -> cs().guiStyle.get()), themeWas = ctx.computeOnClient(c -> cs().theme.get());
        Zoom zoom = ctx.computeOnClient(c -> EvadeClient.modules.get(Zoom.class));
        try {
            ctx.runOnClient(c -> { EvadeMenu.openAllForTest(); cs().guiStyle.set("Cards"); MenuState.setPinned(zoom, true); });
            ctx.setScreen(EvadeMenu::new);
            ctx.getInput().setCursorPos(900, 480);
            ctx.waitTicks(14);
            shot(ctx, "menu-cards");
            for (String id : new String[]{"nav:Mods", "tool:edit", "tool:wardrobe", "nav:Profiles", "tool:waypoints", "nav:Settings",
                    "nav:HUD", "nav:Visuals", "nav:Controls", "nav:Server-facing", "nav:Misc", "search", "filter", "view:List"})
                check(centre(ctx, id) != null, "Menu: " + id + " is on screen at 1080p");

            sizes(ctx, "Menu");
            click(ctx, "nav:HUD");
            check(ctx.computeOnClient(c -> EvadeMenu.pageForTest() == MenuPage.HUD), "Menu: the HUD tab shows the HUD mods");
            shot(ctx, "menu-hud-tab");
            click(ctx, "filter");
            shot(ctx, "menu-filter-open");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(3);

            // Recently changed: the mod switched last comes first.
            boolean zoomWas = ctx.computeOnClient(c -> zoom.isEnabled());
            List<String> recent = ctx.computeOnClient(c -> {
                EvadeMenu.openAllForTest();
                EvadeClient.config.save();
                zoom.setEnabled(!zoomWas);
                ((EvadeMenu) c.screen).filter("Recently changed");
                List<String> out = new ArrayList<>();
                for (Module m : ((EvadeMenu) c.screen).visibleModules()) out.add(m.getName());
                return out;
            });
            check(!recent.isEmpty() && recent.get(0).equals("Zoom"), "Menu: Recently changed lists the mod just switched first (" + recent + ")");
            ctx.waitTicks(6);
            shot(ctx, "menu-recent");
            ctx.runOnClient(c -> { zoom.setEnabled(zoomWas); ((EvadeMenu) c.screen).filter("Favourites"); });
            List<String> fav = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).visibleModules().stream().map(Module::getName).toList());
            check(fav.contains("Zoom"), "Menu: Favourites lists a starred mod (" + fav + ")");

            // Search, with nothing found.
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(3);
            ctx.getInput().typeChars("fov");
            ctx.waitTicks(6);
            shot(ctx, "menu-search");
            ctx.runOnClient(c -> ((EvadeMenu) c.screen).searchForTest("qqqzzz"));
            ctx.waitTicks(4);
            shot(ctx, "menu-search-empty");

            // The Advanced drawer: rows are cut and unclickable until it is open, and the page grows with it.
            Module perf = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class));
            ctx.runOnClient(c -> SettingsPage.setAdvancedOpen(perf, false));
            ctx.setScreen(() -> EvadeMenu.open(perf));
            ctx.waitTicks(12);
            shot(ctx, "menu-mod-page");
            double shut = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).scroll().max());
            ctx.runOnClient(c -> SettingsPage.setAdvancedOpen(perf, true));
            ctx.waitTicks(20);
            double open = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).scroll().max());
            shot(ctx, "menu-mod-page-advanced");
            ctx.runOnClient(c -> SettingsPage.setAdvancedOpen(perf, false));
            ctx.waitTicks(20);
            double again = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).scroll().max());
            check(open > shut + 20 && Math.abs(again - shut) < 1, "Menu: the Advanced drawer opens and shuts the page around it (" + shut + " -> " + open + " -> " + again + ")");

            // Performance & Settings, both halves.
            ctx.runOnClient(c -> { EvadeMenu.openAllForTest(); });
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(4);
            click(ctx, "nav:Settings");
            shot(ctx, "menu-settings");
            ctx.runOnClient(c -> ((EvadeMenu) c.screen).performanceTab(true));
            ctx.waitTicks(8);
            shot(ctx, "menu-performance");
            ctx.runOnClient(c -> ((EvadeMenu) c.screen).performanceTab(false));
            click(ctx, "nav:Profiles");
            shot(ctx, "menu-profiles");
            // Ready-made profiles: made once with their mods, then switched to; the profile you had is unchanged.
            String mine = ctx.computeOnClient(c -> EvadeClient.profiles.active());
            var starters = net.evadeclient.gui.FirstRun.STARTERS;
            var perfType = net.evadeclient.module.mods.Performance.class;
            String mode = ctx.computeOnClient(c -> EvadeClient.modules.get(perfType).fpsMode.get());
            try {
                for (var st : starters) {
                    boolean ok = ctx.computeOnClient(c -> net.evadeclient.gui.FirstRun.use(st) && EvadeClient.profiles.active().equals(st.profile())
                            && st.style().mods().stream().allMatch(m -> EvadeClient.modules.get(m).isEnabled())
                            && (st.fpsMode().isEmpty() || EvadeClient.modules.get(perfType).fpsMode.is(st.fpsMode())));
                    String off = ctx.computeOnClient(c -> EvadeClient.profiles.active() + st.style().mods().stream().filter(m -> !EvadeClient.modules.get(m).isEnabled()).map(Class::getSimpleName).toList());
                    check(ok, "Profiles: one click sets up " + st.label() + (ok ? "" : " (" + off + " is off)"));
                    ctx.runOnClient(c -> EvadeClient.profiles.switchTo(mine));
                    check(ctx.computeOnClient(c -> EvadeClient.profiles.active().equals(mine) && EvadeClient.modules.get(perfType).fpsMode.is(mode)), "Profiles: going back from " + st.label() + " brings yours back");
                }
                ctx.waitTicks(6);
                shot(ctx, "menu-profiles-made");
            } finally {
                ctx.runOnClient(c -> { EvadeClient.profiles.switchTo(mine); for (var st : starters) EvadeClient.profiles.delete(st.profile()); });
            }
            ctx.runOnClient(c -> EvadeMenu.openAllForTest());
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(4);
            int everything = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).visibleModules().size());
            click(ctx, "nav:PvP");
            int fighting = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).visibleModules().size());
            check(fighting >= 20 && fighting < everything / 2, "Menu: the PvP tab lists the mods people fight with (" + fighting + " of " + everything + ")");
            shot(ctx, "menu-pvp");

            for (String style : new String[]{"List", "Compact"}) {
                ctx.runOnClient(c -> { EvadeMenu.openAllForTest(); cs().guiStyle.set(style); });
                ctx.setScreen(EvadeMenu::new);
                ctx.waitTicks(10);
                shot(ctx, "menu-" + style.toLowerCase(java.util.Locale.ROOT));
            }
            ctx.runOnClient(c -> { cs().guiStyle.set("Cards"); cs().theme.set("Clean Light"); cs().applyTheme(); });
            ctx.setScreen(EvadeMenu::new);
            ctx.getInput().setCursorPos(900, 480);
            ctx.waitTicks(10);
            shot(ctx, "light-cards");
            ctx.setScreen(() -> EvadeMenu.open(perf));
            ctx.waitTicks(10);
            shot(ctx, "light-mod-page");
            ctx.runOnClient(c -> { cs().theme.set(themeWas); cs().applyTheme(); });
            for (int[] s : new int[][]{{1280, 720, 0}, {854, 480, 0}, {2560, 1440, 0}, {3840, 2160, 0}, {3840, 2160, 2}}) {
                size(ctx, s[0], s[1], s[2]);
                ctx.setScreen(EvadeMenu::new);
                ctx.waitTicks(10);
                shot(ctx, "menu-" + s[0] + "x" + s[1] + "-gui" + s[2]);
            }
        } finally {
            ctx.runOnClient(c -> {
                cs().guiStyle.set(styleWas);
                cs().theme.set(themeWas);
                cs().applyTheme();
                MenuState.setPinned(zoom, false);
                EvadeMenu.openAllForTest();
                c.setScreen(null);
            });
        }
    }

    private static void on(String name, boolean on) {
        for (Module m : EvadeClient.modules.all()) if (m.getName().equals(name)) { m.setEnabled(on); return; }
        throw new AssertionError("no module " + name);
    }

    private static final String[] WIDGETS = {"FPS", "CPS", "Coordinates", "Ping", "Potion Effects", "Armor HUD", "Keystrokes", "Module List",
            "Watermark", "Target HUD", "Scoreboard", "Boss Bar", "Clock", "Memory", "Speed", "Direction HUD", "Item Counter", "Cooldowns", "Inventory Viewer"};

    /** Contrast of white HUD text on the adaptive plate over a grey scene of brightness {@code b} (sRGB, 0-1). */
    private static double plateContrast(float b) {
        float a = net.evadeclient.util.Theme.hudPlateAlpha(b);
        double v = b * (1 - a) + 0.03 * a;
        double l = v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        return 1.05 / (l + 0.05);
    }

    /** Where a HUD unit point is on the window. */
    private static double[] px(ClientGameTestContext ctx, double x, double y) {
        double f = ctx.computeOnClient(c -> net.evadeclient.hud.Hud.scale() * (double) c.getWindow().getGuiScale());
        return new double[]{x * f, y * f};
    }

    /** {left, top, width, height, screen width, screen height} of a widget, in HUD units, where it is drawn. */
    private static int[] box(ClientGameTestContext ctx, Class<? extends net.evadeclient.module.HudElementModule> type) {
        return ctx.computeOnClient(c -> {
            var el = EvadeClient.modules.get(type);
            float k = net.evadeclient.hud.Hud.scale();
            int w = Math.round(c.getWindow().getGuiScaledWidth() / k), h = Math.round(c.getWindow().getGuiScaledHeight() / k);
            return new int[]{el.resolveX(w), el.resolveY(h), el.scaledWidth(), el.scaledHeight(), w, h};
        });
    }

    private static void editor(ClientGameTestContext ctx) {
        // The magnets on their own: caught within 5, held until pulled 8 away, even gaps.
        var s = new net.evadeclient.hud.HudSnap();
        s.add(100, 40, 0, 20);
        int near = s.solve(104, 40, 500, 50, 20, 6, 4), hold = s.solve(107, 40, 500, 50, 20, 6, 4), free = s.solve(110, 40, 500, 50, 20, 6, 4);
        check(near == 100 && hold == 100 && free == 110, "HUD editor: a magnet catches at 4, holds at 7 and lets go at 10 (" + near + ", " + hold + ", " + free + ")");
        s.release(); s.clear();
        s.add(20, 40, 0, 20); s.add(80, 40, 0, 20); // 20 apart
        int even = s.solve(142, 30, 500, 0, 20, 6, 4);
        check(even == 140 && s.kind == net.evadeclient.hud.HudSnap.Kind.EVEN && s.gap == 20, "HUD editor: a third widget in a row is caught at the same gap (" + even + ", " + s.kind + ")");
        s.release(); s.clear();
        check(s.solve(-40, 30, 500, 0, 20, 6, 4) == 6 && s.solve(900, 30, 500, 0, 20, 6, 4) == 464, "HUD editor: a widget can't leave the screen");

        String before = ctx.computeOnClient(c -> net.evadeclient.hud.HudLayout.snapshot());
        java.util.Map<Module, Boolean> was = ctx.computeOnClient(c -> {
            java.util.Map<Module, Boolean> m = new java.util.HashMap<>();
            for (var el : EvadeClient.modules.hudElements()) { m.put(el, el.isEnabled()); el.setEnabled(false); }
            for (String w : new String[]{"FPS", "CPS", "Coordinates", "Keystrokes", "Armor HUD"}) on(w, true);
            for (var el : EvadeClient.modules.hudElements()) { el.scale.reset(); el.locked.set(false); el.resetPosition(); }
            return m;
        });
        var in = ctx.getInput();
        try {
            int[][] sizes = {{1920, 1080, 2}, {1280, 720, 1}, {1280, 720, 3}, {1920, 1080, 1}, {1920, 1080, 3}, {1920, 1080, 0}, {2560, 1440, 0}, {3840, 2160, 2}, {3840, 2160, 0}};
            for (int[] z : sizes) {
                size(ctx, z[0], z[1], z[2]);
                String at = z[0] + "x" + z[1] + " GUI " + z[2];
                ctx.setScreen(() -> new net.evadeclient.gui.HudEditorScreen(null));
                ctx.waitTicks(4);
                var type = net.evadeclient.module.hud.KeystrokesHud.class;
                ctx.runOnClient(c -> { var el = EvadeClient.modules.get(type); el.scale.reset(); el.moveTo(150, 60, 480, 270); });
                ctx.waitTicks(4);
                // Throw it far past every corner: it stops at the safe margin.
                int[][] throwTo = {{-400, -400}, {4000, 4000}};
                StringBuilder bad = new StringBuilder();
                for (int[] th : throwTo) {
                    int[] b = box(ctx, type);
                    double[] p = px(ctx, b[0] + b[2] / 2.0, b[1] + b[3] / 2.0 + 2);
                    in.setCursorPos(p[0], p[1]);
                    in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
                    ctx.waitTicks(1);
                    in.setCursorPos(Math.max(1, Math.min(z[0] - 2, th[0])), Math.max(1, Math.min(z[1] - 2, th[1])));
                    ctx.waitTicks(1);
                    in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
                    ctx.waitTicks(1);
                    b = box(ctx, type);
                    int wantX = th[0] < 0 ? 6 : b[4] - 6 - b[2], wantY = th[1] < 0 ? 6 : b[5] - 6 - b[3];
                    if (Math.abs(b[0] - wantX) > 1 || Math.abs(b[1] - wantY) > 1) bad.append(java.util.Arrays.toString(b)).append(' ');
                }
                check(bad.isEmpty(), "HUD editor: a widget thrown past a corner stops at the margin, " + at + " " + bad);
                // Grow it as far as it goes: never bigger than the screen.
                ctx.runOnClient(c -> { for (int i = 0; i < 80; i++) ((net.evadeclient.gui.HudEditorScreen) c.screen).stepScaleForTest(EvadeClient.modules.get(type), 0.1); });
                ctx.waitTicks(4);
                int[] b = box(ctx, type);
                check(b[0] >= 0 && b[1] >= 0 && b[0] + b[2] <= b[4] && b[1] + b[3] <= b[5], "HUD editor: a widget at its largest is still on screen, " + at + " " + java.util.Arrays.toString(b));
            }
            size(ctx, 1920, 1080, 2);
            ctx.runOnClient(c -> {
                var k = EvadeClient.modules.get(net.evadeclient.module.hud.KeystrokesHud.class);
                k.scale.reset();
                k.moveTo(260, 200, 960, 540);
            });
            ctx.setScreen(() -> new net.evadeclient.gui.HudEditorScreen(null));
            ctx.waitTicks(30);
            shot(ctx, "editor");
            // Live data instead of samples: widgets with nothing to show keep a plate to grab; then both looks, undone in one step.
            ctx.runOnClient(c -> net.evadeclient.gui.HudEditorScreen.sampleData(false));
            ctx.waitTicks(10);
            shot(ctx, "editor-live");
            ctx.runOnClient(c -> net.evadeclient.gui.HudEditorScreen.sampleData(true));
            String looks = ctx.computeOnClient(c -> net.evadeclient.hud.HudLayout.snapshot());
            for (boolean cards : new boolean[]{false, true}) {
                ctx.runOnClient(c -> ((net.evadeclient.gui.HudEditorScreen) c.screen).applyLook(cards));
                ctx.waitTicks(10);
                check(ctx.computeOnClient(c -> EvadeClient.modules.hudElements().stream().allMatch(e -> e.locked.get() || e.background.get() == cards && (!cards || e.backgroundStyle.is("Glass")))),
                        "HUD editor: " + (cards ? "glass cards" : "text only") + " reaches every widget");
                ctx.runOnClient(c -> c.getToastManager().clear());
                shot(ctx, "editor-" + (cards ? "cards" : "text"));
                ctx.runOnClient(c -> ((net.evadeclient.gui.HudEditorScreen) c.screen).undo());
                check(ctx.computeOnClient(c -> net.evadeclient.hud.HudLayout.snapshot()).equals(looks), "HUD editor: one undo brings every widget's look back");
            }
            // Mid-drag, caught by the centre line; then beside Armor HUD's edge.
            var type = net.evadeclient.module.hud.KeystrokesHud.class;
            int[] b = box(ctx, type);
            double[] p = px(ctx, b[0] + b[2] / 2.0, b[1] + b[3] / 2.0 + 2), q = px(ctx, 480 + 3, 262);
            in.setCursorPos(p[0], p[1]);
            in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(1);
            in.setCursorPos(q[0], q[1]);
            ctx.waitTicks(6);
            shot(ctx, "editor-centre");
            int[] f = box(ctx, net.evadeclient.module.hud.CoordsHud.class);
            q = px(ctx, f[0] + b[2] / 2.0 + 3, 262);
            in.setCursorPos(q[0], q[1]);
            ctx.waitTicks(6);
            shot(ctx, "editor-line");
            in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(3);
            check(box(ctx, type)[0] == Math.max(6, f[0]), "HUD editor: dropped on a guide, it sits exactly on it");
            // Resize from a corner.
            b = box(ctx, type);
            p = px(ctx, b[0] + b[2], b[1] + b[3]);
            q = px(ctx, b[0] + b[2] * 1.5, b[1] + b[3] * 1.5);
            in.setCursorPos(p[0], p[1]);
            in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(1);
            in.setCursorPos(q[0], q[1]);
            ctx.waitTicks(6);
            shot(ctx, "editor-resize");
            in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(3);
            double sc = ctx.computeOnClient(c -> EvadeClient.modules.get(type).scale.get());
            int[] r = box(ctx, type);
            check(Math.abs(sc - 1.5) < 0.06 && Math.abs(r[0] - b[0]) <= 1 && Math.abs(r[1] - b[1]) <= 1, "HUD editor: a corner drag scales it from the opposite corner (" + sc + ")");
            for (int[] z : new int[][]{{1280, 720, 0}, {3840, 2160, 0}}) {
                size(ctx, z[0], z[1], z[2]);
                ctx.waitTicks(20);
                shot(ctx, "editor-" + z[0] + "x" + z[1]);
            }
            size(ctx, 1920, 1080, 2);
            ctx.runOnClient(c -> ((net.evadeclient.gui.HudEditorScreen) c.screen).openAddForTest());
            ctx.waitTicks(20);
            shot(ctx, "editor-add");
            ctx.runOnClient(c -> { cs().theme.set("Clean Light"); cs().applyTheme(); });
            ctx.waitTicks(20);
            shot(ctx, "editor-light");
            ctx.runOnClient(c -> { cs().theme.set("Modern"); cs().applyTheme(); });
            // The dock and its one-time tip keep clear of the widget that sits above the hotbar.
            ctx.runOnClient(c -> {
                var info = EvadeClient.modules.get(net.evadeclient.module.hud.GhostBlockHud.class);
                info.resetPosition();
                info.setEnabled(true);
            });
            for (int[] z : new int[][]{{1920, 1080, 2}, {1920, 1080, 3}, {1280, 720, 2}, {2560, 1440, 2}, {3840, 2160, 4}, {854, 480, 1}}) {
                size(ctx, z[0], z[1], z[2]);
                ctx.getInput().setCursorPos(z[0] / 2.0, z[1] / 2.0);
                ctx.setScreen(() -> new net.evadeclient.gui.HudEditorScreen(null));
                ctx.waitTicks(20);
                ctx.runOnClient(c -> ((net.evadeclient.gui.HudEditorScreen) c.screen).showHintForTest());
                ctx.waitTicks(5);
                String at = z[0] + "x" + z[1] + " at GUI scale " + z[2];
                float cover = ctx.computeOnClient(c -> ((net.evadeclient.gui.HudEditorScreen) c.screen).dockCoverForTest());
                shot(ctx, "editor-dock-" + z[0] + "x" + z[1] + "-gui" + z[2]);
                check(cover == 0, "HUD editor: the toolbar and its tip cover no widget, " + at + " (" + cover + ")");
            }
            size(ctx, 1920, 1080, 2);
        } finally {
            ctx.setScreen(() -> null);
            ctx.runOnClient(c -> { net.evadeclient.hud.HudLayout.restore(before); was.forEach(Module::setEnabled); });
        }
    }

    private static void hud(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        for (int i = 0; i <= 20; i++) check(plateContrast(i / 20f) >= 7, "HUD: white text reads at 7:1 over brightness " + i * 5 + "% (" + plateContrast(i / 20f) + ")");
        java.util.Map<Module, Boolean> was = ctx.computeOnClient(c -> {
            java.util.Map<Module, Boolean> m = new java.util.HashMap<>();
            for (Module x : EvadeClient.modules.all()) if (List.of(WIDGETS).contains(x.getName())) m.put(x, x.isEnabled());
            for (String w : WIDGETS) on(w, true);
            for (String w : new String[]{"Clock", "Memory", "Speed", "Item Counter", "Inventory Viewer", "Cooldowns", "Direction HUD"}) on(w, false);
            c.setScreen(null);
            return m;
        });
        var server = sp.getServer();
        try {
            for (String cmd : new String[]{"time set noon", "weather clear", "effect give @a speed 600 1", "effect give @a strength 90 0", "effect give @a poison 8 0",
                    "item replace entity @a armor.head with diamond_helmet", "item replace entity @a armor.chest with diamond_chestplate[damage=300]",
                    "item replace entity @a armor.legs with iron_leggings", "item replace entity @a armor.feet with diamond_boots",
                    "scoreboard objectives add design dummy {\"text\":\"Evade Network\",\"color\":\"red\",\"bold\":true}", "scoreboard objectives setdisplay sidebar design",
                    "scoreboard players set Balance: design 1250", "scoreboard players set Kills: design 14", "scoreboard players set Deaths: design 3",
                    "bossbar add design:one \"King of the Hill\"", "bossbar set design:one players @a", "bossbar set design:one value 64", "bossbar set design:one color red",
                    "bossbar set design:one style notched_10", "bossbar add design:two {\"text\":\"Server restart\"}", "bossbar set design:two players @a", "bossbar set design:two value 30", "bossbar set design:two color yellow",
                    "tp @a 0 120 0 0 -35", "fill -3 119 -3 3 119 3 barrier"})
                server.runCommand(cmd);
            ctx.waitTicks(40);
            var fps = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class));
            float sky = ctx.computeOnClient(c -> net.evadeclient.hud.SceneLight.behind(0, 0, 1, 1));
            check(sky > 0.4f, "HUD: a noon sky reads as bright (" + sky + ")");
            int bright = ctx.computeOnClient(c -> fps.lightStep());
            shot(ctx, "hud-sky");
            // A key and a click on their way down: the ripple spreads, then fades.
            server.runCommand("fill -20 119 -20 20 119 20 barrier");
            var held = List.of(ctx.computeOnClient(c -> c.options.keyJump), ctx.computeOnClient(c -> c.options.keyUp));
            for (int i = 0; i < 3; i++) {
                ctx.runOnClient(c -> held.forEach(k -> k.setDown(true)));
                if (i > 0) ctx.waitTicks(i * 2);
                shot(ctx, "hud-ripple-" + i);
                ctx.runOnClient(c -> held.forEach(k -> k.setDown(false)));
                ctx.waitTicks(20);
            }
            // A player you hit, three blocks ahead.
            server.runCommand("tp @a 0 120 0 0 5");
            ctx.runOnClient(c -> {
                var bot = new net.minecraft.client.player.RemotePlayer(c.level, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("c0a8f3e2-0000-4000-8000-0000000d3002"), "Rival"));
                bot.setId(9_120_302);
                bot.snapTo(0, 120, 2.8, 180f, 0f);
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_CHESTPLATE));
                c.level.addEntity(bot);
                EvadeClient.modules.get(net.evadeclient.module.hud.TargetHud.class).onAttack(bot);
            });
            ctx.waitTicks(10);
            check(ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.TargetHud.class).target() != null), "HUD: Target HUD shows the player you hit");
            shot(ctx, "hud-target");
            ctx.runOnClient(c -> {
                var w = EvadeClient.modules.get(net.evadeclient.module.visuals.Waypoints.class);
                w.setEnabled(true);
                w.add("Home base", new net.minecraft.core.BlockPos(-14, 118, 40));
                w.add("Mine", new net.minecraft.core.BlockPos(16, 124, 44));
                w.add("Behind you", new net.minecraft.core.BlockPos(5, 120, -300));
            });
            ctx.waitTicks(5);
            shot(ctx, "hud-waypoints");
            ctx.runOnClient(c -> {
                var w = EvadeClient.modules.get(net.evadeclient.module.visuals.Waypoints.class);
                for (var p : List.copyOf(w.here())) w.deletePoint(p);
            });
            ctx.runOnClient(c -> c.level.removeEntity(9_120_302, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
            // A sealed dark room.
            server.runCommand("fill -4 118 -4 4 125 4 black_concrete hollow");
            server.runCommand("time set midnight");
            ctx.waitTicks(50);
            float dark = ctx.computeOnClient(c -> net.evadeclient.hud.SceneLight.behind(0, 0, 1, 1));
            check(dark >= 0 && dark < 0.25f, "HUD: a dark room reads as dark (" + dark + ")");
            int dim = ctx.computeOnClient(c -> fps.lightStep());
            check(dim < bright, "HUD: the FPS plate is lighter in the dark than under the sky (" + dim + " < " + bright + ")");
            shot(ctx, "hud-dark");
            // Snow glare, compact, accent bars, square corners.
            server.runCommand("fill -4 118 -4 4 125 4 air");
            server.runCommand("fill -30 118 -30 30 118 30 snow_block");
            server.runCommand("time set noon");
            server.runCommand("tp @a 0 120 0 0 40");
            ctx.runOnClient(c -> {
                for (var el : EvadeClient.modules.hudElements()) { el.compact.set(true); el.accentBar.set(true); el.radius.set(2.0); }
            });
            ctx.waitTicks(40);
            shot(ctx, "hud-snow-compact");
            ctx.runOnClient(c -> { for (var el : EvadeClient.modules.hudElements()) { el.compact.reset(); el.accentBar.reset(); el.radius.reset(); }
                for (String w : WIDGETS) on(w, true); });
            ctx.waitTicks(20);
            shot(ctx, "hud-everything");
        sizes(ctx, "HUD with every widget");
            for (int[] s : new int[][]{{1280, 720, 1}, {1280, 720, 3}, {854, 480, 0}, {2560, 1440, 4}, {3840, 2160, 0}}) {
                size(ctx, s[0], s[1], s[2]);
                ctx.waitTicks(10);
                shot(ctx, "hud-" + s[0] + "x" + s[1] + "-gui" + s[2]);
            }
            size(ctx, 1920, 1080, 2);
        } finally {
            for (String cmd : new String[]{"scoreboard objectives remove design", "bossbar remove design:one", "bossbar remove design:two", "effect clear @a", "clear @a",
                    "fill -30 118 -30 30 119 30 air", "tp @a 0 120 0"}) server.runCommand(cmd);
            ctx.runOnClient(c -> { for (var e : was.entrySet()) e.getKey().setEnabled(e.getValue()); });
        }
    }
}
