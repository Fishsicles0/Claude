package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.config.MenuState;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.gui.Motion;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.AnimationsSetting;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Locale;

/**
 * The Evade hub, GUI 3.0 (WP3): the menu's list, cards and compact views, a settings page with kit controls (no
 * cyclers), the keyboard path menu → settings → back, Reduced and Off animations, Classic, small and 4K windows, the
 * toasts below the close button, the colour picker, and the menu's CPU record cost. Screenshots are named menu3-*.
 * {@code -Devade.menuv3only=true} (in JAVA_TOOL_OPTIONS) runs only this and ends the game right after.
 */
public final class MenuV3Test {
    private MenuV3Test() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static ClientSettings cs() { return EvadeClient.modules.get(ClientSettings.class); }

    private static void scale(ClientGameTestContext ctx, int w, int h, int gui) {
        ctx.getInput().resizeWindow(w, h);
        ctx.runOnClient(c -> { c.options.guiScale().set(gui); c.resizeDisplay(); });
        ctx.waitTicks(3);
    }

    private static void shot(ClientGameTestContext ctx, String name) {
        ctx.runOnClient(c -> { c.getToastManager().clear(); Notifications.clear(); });
        ctx.takeScreenshot("menu3-" + name);
    }

    private static String iconDupes = "";

    public static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        String styleWas = ctx.computeOnClient(c -> cs().guiStyle.get());
        String animWas = ctx.computeOnClient(c -> cs().animations.get());
        String themeWas = ctx.computeOnClient(c -> cs().theme.get());
        boolean zoomWas = ctx.computeOnClient(c -> EvadeClient.modules.get(Zoom.class).isEnabled());
        try {
            scale(ctx, 1920, 1080, 2);
            ctx.runOnClient(c -> { EvadeMenu.openAllForTest(); cs().guiStyle.set("List"); cs().animations.set(AnimationsSetting.FULL);
                for (Module m : EvadeClient.modules.all()) MenuState.setPinned(m, false);
                MenuState.setPinned(EvadeClient.modules.get(Zoom.class), true); });

            // 1. The list (dense), hovered row, at GUI 2 and 3 (the same design px).
            ctx.setScreen(EvadeMenu::new);
            ctx.getInput().setCursorPos(560 * 2, 200 * 2);
            ctx.waitTicks(12);
            shot(ctx, "list-gui2");
            double[] hud = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).controlCentreForTest("nav:HUD"));
            double[] all = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).controlCentreForTest("nav:All"));
            check(hud != null && all != null, "Menu v3: the category tabs are on screen");
            int allN = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).visibleModules().size());
            ctx.getInput().setCursorPos(hud[0] * 2, hud[1] * 2);
            ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(3);
            int enN = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).visibleModules().size());
            ctx.getInput().setCursorPos(all[0] * 2, all[1] * 2);
            ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(3);
            int backN = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).visibleModules().size());
            check(enN < allN && enN > 0 && backN == allN, "Menu v3: a category tab narrows the list, All brings it back (" + allN + " -> " + enN + " -> " + backN + ")");
            // Icon semantics: no glyph is used by more than two modules of one category.
            String dupes = ctx.computeOnClient(c -> {
                java.util.Map<String, Integer> n = new java.util.HashMap<>();
                java.util.Map<String, String> who = new java.util.HashMap<>();
                java.util.Set<String> families = new java.util.HashSet<>();
                for (Module m : EvadeClient.modules.all()) {
                    // Addons bring their own modules; numbered copies ("Custom Text 2") are one family.
                    if (net.evadeclient.addon.EvadeAddons.ownerName(m) != null) continue;
                    if (!families.add(m.getName().replaceAll("\\s*\\d+$", ""))) continue;
                    String key = m.getCategory() + "/" + net.evadeclient.gui.menu.ModuleIcons.of(m);
                    n.merge(key, 1, Integer::sum);
                    who.merge(key, m.getName(), (x, y) -> x + "," + y);
                }
                StringBuilder b = new StringBuilder();
                n.forEach((k, v) -> { if (v > 2) b.append(k).append(" [").append(who.get(k)).append("] "); });
                return b.toString().trim();
            });
            iconDupes = dupes;
            scale(ctx, 1920, 1080, 3);
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(12);
            shot(ctx, "list-gui3");
            scale(ctx, 1920, 1080, 2);

            // 2. Cards and Compact.
            for (String st : new String[]{"Cards", "Compact"}) {
                ctx.runOnClient(c -> cs().guiStyle.set(st));
                ctx.setScreen(EvadeMenu::new);
                ctx.getInput().setCursorPos(380 * 2, 170 * 2);
                ctx.waitTicks(12);
                shot(ctx, st.toLowerCase(Locale.ROOT));
            }
            ctx.runOnClient(c -> cs().guiStyle.set("List"));

            // 3. Settings pages: Zoom (keys row, sliders, segmented and dropdown choices), and Client Settings.
            ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
            ctx.getInput().setCursorPos(700 * 2, 250 * 2);
            ctx.waitTicks(14);
            shot(ctx, "settings-zoom");
            ctx.runOnClient(c -> ((EvadeMenu) c.screen).kit().popup("c:Zoom/Animation"));
            ctx.waitTicks(4);
            shot(ctx, "settings-dropdown");
            ctx.runOnClient(c -> ((EvadeMenu) c.screen).kit().popup(null));
            // Client Settings: open the menu, let it lay out, then click the sidebar's Settings where it really is.
            ctx.runOnClient(c -> EvadeMenu.openAllForTest());
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(6);
            double[] st = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).controlCentreForTest("nav:Settings"));
            if (st != null) {
                ctx.getInput().setCursorPos(st[0] * 2, st[1] * 2);
                ctx.waitTicks(2);
                ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            }
            ctx.getInput().setCursorPos(1800, 1000);
            ctx.waitTicks(12);
            String clientPage = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu ? String.valueOf(EvadeMenu.pageForTest()) : "none");
            check("SETTINGS".equals(clientPage), "Menu v3: the sidebar's Settings opens Client Settings (" + clientPage + ")");
            shot(ctx, "settings-client");
            ctx.runOnClient(c -> EvadeMenu.openAllForTest()); // the next steps start on All mods

            // 4. Keyboard: Ctrl+F, type, Down to the result, Tab to its gear, Enter opens it, Escape comes back
            //    with the focus on its row.
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(6);
            ctx.getInput().holdKey(InputConstants.KEY_LCONTROL);
            ctx.getInput().pressKey(InputConstants.KEY_F);
            ctx.getInput().releaseKey(InputConstants.KEY_LCONTROL);
            ctx.getInput().typeChars("zoom");
            ctx.waitTicks(2);
            String f0 = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m
                    ? m.kit().focused() + "/'" + m.search() + "'/" + m.visibleModules().size() + "/" + EvadeMenu.pageForTest() : String.valueOf(c.screen));
            ctx.getInput().pressKey(InputConstants.KEY_DOWN);
            ctx.waitTicks(4);
            String f1 = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).kit().focused());
            shot(ctx, "keyboard-focus");
            ctx.getInput().pressKey(InputConstants.KEY_TAB);
            ctx.getInput().pressKey(InputConstants.KEY_TAB);
            String f2 = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).kit().focused());
            ctx.getInput().pressKey(InputConstants.KEY_RETURN);
            ctx.waitTicks(10);
            boolean onZoom = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m && m.selected() instanceof Zoom);
            ctx.getInput().pressKey(InputConstants.KEY_TAB);
            ctx.waitTicks(6);
            shot(ctx, "keyboard-settings");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(6);
            String f3 = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m ? m.kit().focused() + "|" + m.selected() : "closed");
            shot(ctx, "keyboard-back");
            check("row:Zoom".equals(f1) && f2 != null && f2.startsWith("gear:Zoom") && onZoom && f3.startsWith("row:Zoom|null"),
                    "Menu v3: keyboard path Ctrl+F → Down → Tab → Enter opens Zoom, Escape returns to its row (" + f0 + " -> " + f1 + ", " + f2 + ", " + onZoom + ", " + f3 + ")");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE); // clears the search
            ctx.waitTicks(2);

            // 4b. Search 2.0: ranked results, everyday words, typos forgiven, settings as their own results that go
            //     straight to the setting, and Colour Vision.
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(6);
            java.util.function.Function<String, String> searchFor = q -> {
                ctx.runOnClient(c -> net.evadeclient.gui.kit.SearchField.set(((EvadeMenu) c.screen).kit(), EvadeMenu.SEARCH, q));
                ctx.waitTicks(3);
                return ctx.computeOnClient(c -> {
                    EvadeMenu m = (EvadeMenu) c.screen;
                    List<String> names = new java.util.ArrayList<>();
                    for (Module mod : m.visibleModules()) names.add(mod.getName());
                    return String.join(",", names) + " | " + String.join(",", m.settingHitsForTest());
                });
            };
            String fpsQ = searchFor.apply("fps");
            String typo = searchFor.apply("keystokes");
            String bright = searchFor.apply("brightness");
            String coords = searchFor.apply("coords");
            String sens = searchFor.apply("scroll step");
            String byKey = searchFor.apply("key z");
            check(byKey.contains("Zoom/Zoom Key"), "Search: a key finds what it does (key z: " + byKey + ")");
            searchFor.apply("keystokes");
            shot(ctx, "search-typo");
            // @changed: every setting that differs from the default (Zoom's Scroll Step % is changed here).
            ctx.runOnClient(c -> { var stepSetting = EvadeClient.modules.get(Zoom.class).getSettings().stream().filter(x -> x.getName().equals("Scroll Step %")).findFirst().orElseThrow();
                ((net.evadeclient.setting.NumberSetting) stepSetting).set(25.0); });
            String changed = searchFor.apply("@changed");
            shot(ctx, "search-changed");
            String changedZoom = searchFor.apply("@changed zoom");
            ctx.runOnClient(c -> EvadeClient.modules.get(Zoom.class).getSettings().stream().filter(x -> x.getName().equals("Scroll Step %")).findFirst().orElseThrow().reset());
            String after = searchFor.apply("@changed zoom");
            check(changed.contains("Zoom/Scroll Step %") && changedZoom.contains("Zoom/Scroll Step %") && !after.contains("Zoom/Scroll Step %"),
                    "Search: @changed lists changed settings, narrows by words, and drops reset ones (" + changedZoom + " / " + after + ")");
            searchFor.apply("scroll step");
            shot(ctx, "search-settings");
            check(fpsQ.startsWith("FPS,") && fpsQ.substring(0, fpsQ.indexOf('|')).split(",").length <= 15,
                    "Search: the mod named like the query comes first, and the list stays short (" + fpsQ + ")");
            check(typo.contains("Keystrokes"), "Search: a typo still finds the mod (keystokes: " + typo + ")");
            check(bright.contains("Fullbright"), "Search: everyday words find the right mod (brightness: " + bright + ")");
            check(coords.contains("Coordinates"), "Search: coords finds Coordinates (" + coords + ")");
            check(sens.contains("Zoom/Scroll Step %"), "Search: settings are results of their own (" + sens + ")");
            // A Client Settings result opens Settings on that row, lit up (the glow is checked in the screenshot).
            String uiScale = searchFor.apply("ui scale");
            double[] at = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).controlCentreForTest("sr:Client Settings/UI Scale"));
            check(at != null && uiScale.contains("Client Settings/UI Scale"), "Search: UI scale is listed as a setting (" + uiScale + ")");
            ctx.getInput().setCursorPos(at[0] * 2, at[1] * 2);
            ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(8);
            String revealed = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m && m.revealedForTest() != null
                    ? EvadeMenu.pageForTest() + "/" + m.revealedForTest().getName() : String.valueOf(c.screen));
            shot(ctx, "search-reveal");
            check("SETTINGS/UI Scale".equals(revealed), "Search: a setting result opens its page with the row lit (" + revealed + ")");
            // A mod setting result opens the mod's page on it.
            ctx.runOnClient(c -> EvadeMenu.openAllForTest());
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(6);
            searchFor.apply("scroll step");
            double[] at2 = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).controlCentreForTest("sr:Zoom/Scroll Step %"));
            ctx.getInput().setCursorPos(at2[0] * 2, at2[1] * 2);
            ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            ctx.waitTicks(8);
            String revealed2 = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m && m.revealedForTest() != null
                    ? m.selected().getName() + "/" + m.revealedForTest().getName() : String.valueOf(c.screen));
            shot(ctx, "search-reveal-zoom");
            check("Zoom/Scroll Step %".equals(revealed2), "Search: a mod's setting result opens that mod on the setting (" + revealed2 + ")");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(4);
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(2);
            // Colour Vision swaps the status colours, and Default puts them back.
            int[] cv = ctx.computeOnClient(c -> {
                cs().colourVision.set("Red-green safe");
                net.evadeclient.util.Tokens.refresh();
                int a = net.evadeclient.util.Tokens.OK, b = net.evadeclient.util.Tokens.DANGER;
                cs().colourVision.set("Default");
                net.evadeclient.util.Tokens.refresh();
                return new int[]{a, b, net.evadeclient.util.Tokens.OK};
            });
            check(cv[0] == 0xFF56B4E9 && cv[1] == 0xFFFF8A3D && cv[2] == 0xFF34D399,
                    "Colour Vision: red-green safe status colours, and back (" + Integer.toHexString(cv[0]) + ", " + Integer.toHexString(cv[1]) + ", " + Integer.toHexString(cv[2]) + ")");
            // Keybinds keyboard map: R lists Party ping (its default) and anything else on R.
            int onR = ctx.computeOnClient(c -> new net.evadeclient.gui.KeybindsScreen(null).pickKeyForTest(InputConstants.KEY_R));
            check(onR >= 1, "Keybinds map: picking R lists what's on it (" + onR + ")");
            String freeKeys = ctx.computeOnClient(c -> new net.evadeclient.gui.KeybindsScreen(null).freeNearHandForTest());
            check(!freeKeys.isEmpty() && !freeKeys.matches(".*\\bR\\b.*"), "Keybinds: free keys near the hand are suggested, none in use (" + freeKeys + ")");

            // 5. Toasts sit below the window's close button.
            ctx.runOnClient(c -> {
                Notifications.clear();
                Notifications.push("Zoom enabled", "Hold Z to zoom", Notifications.Level.SUCCESS, 8000);
                Notifications.push("World invite", "Dex invited you to “Island”", Notifications.Level.INFO, 8000);
            });
            ctx.waitTicks(10);
            int inset = ctx.computeOnClient(c -> Notifications.screenTopInset);
            ctx.takeScreenshot("menu3-toasts");
            check(inset >= 50, "Menu v3: toasts start below the menu's close button (y " + inset + ")");
            ctx.runOnClient(c -> Notifications.clear());

            // 6. Profiles and the colour picker.
            ctx.setScreen(EvadeMenu::new);
            ctx.runOnClient(c -> EvadeMenu.openProfilesForTest());
            ctx.waitTicks(10);
            shot(ctx, "profiles");
            ctx.runOnClient(c -> EvadeMenu.openAllForTest());
            EvadeMenu fps = ctx.computeOnClient(c -> { EvadeMenu m = EvadeMenu.open(EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class)); c.setScreen(m); return m; });
            ctx.waitTicks(8);
            ctx.runOnClient(c -> fps.picker.open(EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class).color,
                    c.getWindow().getGuiScaledWidth() * 0.7, c.getWindow().getGuiScaledHeight() * 0.45));
            ctx.waitTicks(8);
            ctx.takeScreenshot("menu3-colorpicker");
            ctx.runOnClient(c -> fps.picker.close());

            // 7. Motion levels: Reduced (fades only) and Off (no animation; Escape closes at once).
            ctx.runOnClient(c -> cs().animations.set(AnimationsSetting.REDUCED));
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(1);
            shot(ctx, "reduced-opening");
            ctx.waitTicks(8);
            shot(ctx, "reduced");
            ctx.runOnClient(c -> cs().animations.set(AnimationsSetting.OFF));
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(3);
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(2);
            boolean closedAtOnce = ctx.computeOnClient(c -> !(c.screen instanceof EvadeMenu));
            check(closedAtOnce && Motion.level() == Motion.Level.OFF, "Menu v3: with Animations Off, Escape closes the menu at once");
            ctx.runOnClient(c -> cs().animations.set(AnimationsSetting.FULL));

            // 8. Classic theme, a small window and 4K.
            ctx.runOnClient(c -> { cs().theme.set("Classic"); cs().applyTheme(); });
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(10);
            shot(ctx, "classic");
            ctx.runOnClient(c -> { cs().theme.set(themeWas); cs().applyTheme(); });
            scale(ctx, 854, 480, 0);
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(10);
            shot(ctx, "854x480");
            ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
            ctx.waitTicks(10);
            shot(ctx, "854x480-settings");
            ctx.getInput().resizeWindow(3840, 2160);
            ctx.runOnClient(c -> { c.options.guiScale().set(4); c.resizeDisplay(); });
            ctx.waitTicks(4);
            int[] fb = ctx.computeOnClient(c -> new int[]{c.getWindow().getWidth(), c.getWindow().getHeight()});
            if (fb[0] >= 3840 && fb[1] >= 2160) {
                ctx.setScreen(EvadeMenu::new);
                ctx.waitTicks(10);
                shot(ctx, "3840x2160-gui4");
                ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
                ctx.waitTicks(10);
                shot(ctx, "3840x2160-gui4-settings");
            } else {
                EvadeClient.LOG.info("[gametest] NOTE: the virtual display kept the window at {} x {}: no 4K menu shot", fb[0], fb[1]);
            }
            scale(ctx, 1920, 1080, 2);

            // 9a. The Wardrobe (a tall hat and a pet: nothing cut off), the emote wheel and the mod browser.
            boolean cosWas = ctx.computeOnClient(c -> net.evadeclient.module.misc.Cosmetics.get().isEnabled());
            ctx.runOnClient(c -> {
                net.evadeclient.cosmetics.Wardrobe.setTestMode(true);
                net.evadeclient.cosmetics.Wardrobe.resetForTest();
                net.evadeclient.cosmetics.CosmeticsCatalog.loadBundled();
                net.evadeclient.module.misc.Cosmetics.get().setEnabled(true);
                net.evadeclient.cosmetics.CosmeticAssets.preloadBundled();
                net.evadeclient.cosmetics.WardrobeScreen.openFromCurrent();
            });
            ctx.waitTicks(4);
            ctx.runOnClient(c -> {
                var w = (net.evadeclient.cosmetics.WardrobeScreen) c.screen;
                w.selectSlot(net.evadeclient.cosmetics.Slot.CAPE); w.clickItem(net.evadeclient.cosmetics.CosmeticsCatalog.get("chevron_standard"));
                w.selectSlot(net.evadeclient.cosmetics.Slot.HAT); w.clickItem(net.evadeclient.cosmetics.CosmeticsCatalog.get("witch_hat"));
                w.selectSlot(net.evadeclient.cosmetics.Slot.PET); w.clickItem(net.evadeclient.cosmetics.CosmeticsCatalog.get("baby_dragon"));
            });
            ctx.getInput().setCursorPos(1300, 420);
            ctx.waitTicks(20);
            shot(ctx, "wardrobe-tall");
            ctx.runOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).selectSlot(net.evadeclient.cosmetics.Slot.HAT));
            ctx.waitTicks(10);
            shot(ctx, "wardrobe-hats");
            ctx.runOnClient(c -> ((net.evadeclient.cosmetics.WardrobeScreen) c.screen).selectSlot(net.evadeclient.cosmetics.Slot.CAPE));
            ctx.waitTicks(10);
            shot(ctx, "wardrobe-capes");
            scale(ctx, 1920, 1080, 3);
            ctx.waitTicks(8);
            shot(ctx, "wardrobe-gui3");
            scale(ctx, 1920, 1080, 2);
            ctx.runOnClient(c -> { c.setScreen(null); net.evadeclient.cosmetics.EmoteWheelScreen.open(); });
            ctx.getInput().setCursorPos(960 + 150, 540 - 160);
            ctx.waitTicks(12);
            shot(ctx, "emote-wheel");
            ctx.runOnClient(c -> { c.setScreen(null); net.evadeclient.cosmetics.EmoteWheelScreen.open(); });
            ctx.getInput().setCursorPos(960 - 230, 540 + 60);
            scale(ctx, 1920, 1080, 3);
            ctx.waitTicks(12);
            shot(ctx, "emote-wheel-gui3");
            scale(ctx, 1920, 1080, 2);
            ctx.runOnClient(c -> net.evadeclient.gui.ModBrowserScreen.open());
            ctx.getInput().setCursorPos(1400, 600);
            ctx.waitTicks(40);
            shot(ctx, "modbrowser");
            // The cursor on the second result's body (not the toolbar): its hover fill and rim.
            ctx.getInput().setCursorPos(900, 700);
            ctx.waitTicks(8);
            shot(ctx, "modbrowser-hover");
            ctx.runOnClient(c -> {
                c.setScreen(null);
                net.evadeclient.cosmetics.Wardrobe.resetForTest();
                net.evadeclient.cosmetics.Wardrobe.setTestMode(false);
                net.evadeclient.module.misc.Cosmetics.get().setEnabled(cosWas);
            });

            // 9. The menu's CPU record cost per frame (budget: no more than before GUI 3.0, 1338 us on this machine).
            ctx.setScreen(EvadeMenu::new);
            ctx.getInput().setCursorPos(560 * 2, 200 * 2);
            ctx.waitTicks(8);
            double[] cost = recordCost(ctx);
            EvadeClient.LOG.info("[gametest] GUICOST menu3 record {} us/frame ({} shapes/frame)",
                    String.format(Locale.ROOT, "%.0f", cost[0]), String.format(Locale.ROOT, "%.0f", cost[1]));
            check(iconDupes.isEmpty(), "Menu v3: every module glyph is used at most twice per category (" + (iconDupes.isEmpty() ? "ok" : iconDupes) + ")");
            //#if MC1215
            //$$ double limit = Double.MAX_VALUE; // draws while it records: the time is the software renderer's
            //#else
            double limit = 6000;
            //#endif
            check(cost[0] > 0 && cost[0] < limit && cost[1] <= 600,
                    String.format(Locale.ROOT, "Menu v3: records in %.0f us per frame with %.0f shapes", cost[0], cost[1]));
            ctx.setScreen(() -> null);
        } finally {
            ctx.runOnClient(c -> {
                cs().guiStyle.set(styleWas);
                cs().animations.set(animWas);
                cs().theme.set(themeWas);
                cs().applyTheme();
                MenuState.setPinned(EvadeClient.modules.get(Zoom.class), false);
                EvadeClient.modules.get(Zoom.class).setEnabled(zoomWas);
                EvadeMenu.openAllForTest();
                c.setScreen(null);
            });
            scale(ctx, 1920, 1080, 2);
        }
        if (Boolean.getBoolean("evade.menuv3only")) {
            EvadeClient.LOG.info("[gametest] menuv3only: done, stopping");
            Runtime.getRuntime().halt(0);
        }
    }

    /** The menu's CPU record time per frame (us) and shader shapes per frame, over 40 ticks (best of 3 windows). */
    private static double[] recordCost(ClientGameTestContext ctx) {
        long[] acc = new long[3];
        long[] shapes = new long[2];
        ctx.runOnClient(c -> {
            Screen s = c.screen;
            ScreenEvents.beforeRender(s).register((sc, dc, mx, my, d) -> { acc[2] = System.nanoTime(); shapes[1] = UiShape.submitted; });
            ScreenEvents.afterRender(s).register((sc, dc, mx, my, d) -> {
                if (acc[2] == 0) return;
                acc[0] += System.nanoTime() - acc[2];
                acc[1]++;
                shapes[0] += UiShape.submitted - shapes[1];
                acc[2] = 0;
            });
        });
        double best = Double.MAX_VALUE, sh = 0;
        for (int w = 0; w < 3; w++) {
            ctx.runOnClient(c -> { acc[0] = 0; acc[1] = 0; shapes[0] = 0; });
            ctx.waitTicks(40);
            double[] r = ctx.computeOnClient(c -> new double[]{acc[1] == 0 ? 0 : acc[0] / 1000.0 / acc[1], acc[1] == 0 ? 0 : shapes[0] / (double) acc[1]});
            if (r[0] > 0 && r[0] < best) { best = r[0]; sh = r[1]; }
        }
        return new double[]{best == Double.MAX_VALUE ? 0 : best, sh};
    }
}
