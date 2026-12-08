package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.WardrobeScreen;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.gui.ServerBrowserScreen;
import net.evadeclient.config.MenuState;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.evadeclient.gui.menu.MenuHistory;
import net.evadeclient.gui.menu.SettingsPage;
import net.evadeclient.module.client.ModuleListHud;
import net.evadeclient.module.hud.FpsHud;
import net.evadeclient.module.misc.TitleScreenModule;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.module.visuals.Fullbright;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The "better than every client" GUI rounds (Dec 2026): the live HUD preview on a HUD widget's settings page,
 * Ctrl+Z / Ctrl+Y across everything changed in the menu, the Wardrobe's search, and the Module List leaving out
 * the mods that are on in a fresh install. Screenshots are named guiplus-*. {@code -Devade.guiplusonly=true}
 * runs only this.
 */
public final class GuiPlusTest {
    private GuiPlusTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static void shot(ClientGameTestContext ctx, String name) {
        ctx.runOnClient(c -> { c.getToastManager().clear(); Notifications.clear(); });
        ctx.takeScreenshot("guiplus-" + name);
    }

    private static void ctrl(ClientGameTestContext ctx, int key, boolean shift) {
        ctx.getInput().holdKey(InputConstants.KEY_LCONTROL);
        if (shift) ctx.getInput().holdKey(InputConstants.KEY_LSHIFT);
        ctx.getInput().pressKey(key);
        if (shift) ctx.getInput().releaseKey(InputConstants.KEY_LSHIFT);
        ctx.getInput().releaseKey(InputConstants.KEY_LCONTROL);
        ctx.waitTicks(2);
    }

    public static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { c.options.guiScale().set(2); c.resizeDisplay(); });
        ctx.waitTicks(3);
        hudPreview(ctx);
        undoRedo(ctx);
        wardrobeSearch(ctx);
        moduleList(ctx);
        narration(ctx);
        newBadge(ctx);
        quickToggles(ctx);
        servers(ctx);
        peek(ctx);
        listPicker(ctx);
        surprise(ctx);
        sharpText(ctx);
        languages(ctx);
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void hudPreview(ClientGameTestContext ctx) {
        FpsHud fps = ctx.computeOnClient(c -> EvadeClient.modules.get(FpsHud.class));
        boolean was = ctx.computeOnClient(c -> fps.isEnabled());
        ctx.runOnClient(c -> fps.setEnabled(true));
        ctx.setScreen(() -> EvadeMenu.open(fps));
        ctx.getInput().setCursorPos(200, 900);
        ctx.waitTicks(8);
        boolean[] r = ctx.computeOnClient(c -> new boolean[]{SettingsPage.lastPreviewShown, SettingsPage.lastPreviewDrawn});
        check(r[0] && r[1], "A HUD widget's settings page shows a live preview of the widget (shown " + r[0] + ", drawn " + r[1] + ")");
        shot(ctx, "hud-preview");
        ctx.runOnClient(c -> fps.scale.set(2.5));
        ctx.waitTicks(3);
        shot(ctx, "hud-preview-big");
        ctx.runOnClient(c -> { fps.scale.reset(); fps.setEnabled(false); });
        ctx.waitTicks(3);
        shot(ctx, "hud-preview-off");
        ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
        ctx.waitTicks(4);
        boolean zoomShown = ctx.computeOnClient(c -> SettingsPage.lastPreviewShown);
        check(!zoomShown, "A mod that is not a HUD widget gets no preview column");
        // Small window: the preview steps aside so the settings keep their width.
        ctx.getInput().resizeWindow(1280, 720);
        ctx.runOnClient(c -> { c.options.guiScale().set(3); c.resizeDisplay(); });
        ctx.setScreen(() -> EvadeMenu.open(fps));
        ctx.waitTicks(6);
        shot(ctx, "hud-preview-1280");
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { c.options.guiScale().set(2); c.resizeDisplay(); fps.setEnabled(was); });
        ctx.waitTicks(3);
    }

    @SuppressWarnings("unchecked")
    private static void undoRedo(ClientGameTestContext ctx) {
        Fullbright fb = ctx.computeOnClient(c -> EvadeClient.modules.get(Fullbright.class));
        Zoom zoom = ctx.computeOnClient(c -> EvadeClient.modules.get(Zoom.class));
        NumberSetting n = ctx.computeOnClient(c -> {
            for (Setting<?> s : zoom.getSettings()) if (s instanceof NumberSetting ns && !s.isHidden()) return ns;
            return null;
        });
        boolean fbWas = ctx.computeOnClient(c -> fb.isEnabled());
        double nWas = ctx.computeOnClient(c -> n.get());
        ctx.setScreen(EvadeMenu::new);
        ctx.waitTicks(4);
        ctx.runOnClient(c -> MenuHistory.clearForTest());
        ctx.runOnClient(c -> fb.toggle());
        ctx.waitTicks(8); // past the 250 ms check and the merge window
        ctx.runOnClient(c -> n.set(n.getMax()));
        ctx.waitTicks(8);
        int steps = ctx.computeOnClient(c -> { MenuHistory.check(); return MenuHistory.size(); });
        String top = ctx.computeOnClient(c -> MenuHistory.topForTest());
        check(steps == 2, "Menu history records a mod switched and a setting changed as separate steps (" + steps + ", newest " + top + ")");
        ctrl(ctx, InputConstants.KEY_Z, false);
        double afterOne = ctx.computeOnClient(c -> n.get());
        String toasts = ctx.computeOnClient(c -> String.valueOf(Notifications.snapshot()));
        EvadeClient.LOG.info("[gametest] after Ctrl+Z: {} toasts {}", afterOne, toasts);
        check(afterOne == nWas && ctx.computeOnClient(c -> fb.isEnabled()) != fbWas,
                "Ctrl+Z puts back the last change only (" + n.getName() + " " + afterOne + ", was " + nWas + ")");
        shot(ctx, "undo-toast");
        ctrl(ctx, InputConstants.KEY_Z, false);
        check(ctx.computeOnClient(c -> fb.isEnabled()) == fbWas, "A second Ctrl+Z switches Fullbright back");
        ctrl(ctx, InputConstants.KEY_Y, false);
        check(ctx.computeOnClient(c -> fb.isEnabled()) != fbWas, "Ctrl+Y redoes it");
        ctrl(ctx, InputConstants.KEY_Z, true);
        ctx.runOnClient(c -> { fb.setEnabled(fbWas); n.set(nWas); EvadeClient.config.save(); });
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void wardrobeSearch(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            net.evadeclient.cosmetics.Wardrobe.setTestMode(true);
            net.evadeclient.cosmetics.CosmeticsCatalog.loadBundled();
            net.evadeclient.module.misc.Cosmetics.get().setEnabled(true);
            WardrobeScreen.openFromCurrent();
        });
        ctx.getInput().setCursorPos(40, 1000);
        ctx.waitTicks(6);
        ctx.getInput().typeChars("fire");
        ctx.waitTicks(6);
        int n = ctx.computeOnClient(c -> c.screen instanceof WardrobeScreen w ? w.lastResults : -2);
        check(n > 0, "Typing on the Wardrobe searches every slot (\"fire\": " + n + " items)");
        shot(ctx, "wardrobe-search");
        ctx.getInput().typeChars("zzqx");
        ctx.waitTicks(4);
        int none = ctx.computeOnClient(c -> c.screen instanceof WardrobeScreen w ? w.lastResults : -2);
        check(none == 0, "A search with no match says so (" + none + ")");
        shot(ctx, "wardrobe-search-none");
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        ctx.waitTicks(3);
        boolean still = ctx.computeOnClient(c -> c.screen instanceof WardrobeScreen w && w.lastResults == -1);
        check(still, "Esc clears the search first and keeps the Wardrobe open");
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void moduleList(ClientGameTestContext ctx) {
        boolean[] r = ctx.computeOnClient(c -> {
            ModuleListHud list = EvadeClient.modules.get(ModuleListHud.class);
            TitleScreenModule title = EvadeClient.modules.get(TitleScreenModule.class);
            Fullbright fb = EvadeClient.modules.get(Fullbright.class);
            boolean fbWas = fb.isEnabled(), titleWas = title.isEnabled();
            title.setEnabled(true);
            fb.setEnabled(true);
            boolean hidesTitle = !list.listsForTest(title), listsFb = list.listsForTest(fb);
            boolean builtInWas = list.listBuiltIn.get();
            list.listBuiltIn.set(true);
            boolean showsTitleWhenAsked = list.listsForTest(title);
            list.listBuiltIn.set(builtInWas);
            fb.setEnabled(fbWas);
            title.setEnabled(titleWas);
            return new boolean[]{hidesTitle, listsFb, showsTitleWhenAsked};
        });
        check(r[0] && r[1] && r[2], "Module List leaves out always-on mods like Title Screen but lists Fullbright (and shows both when asked)");
    }

    private static void newBadge(ClientGameTestContext ctx) {
        Fullbright fb = ctx.computeOnClient(c -> EvadeClient.modules.get(Fullbright.class));
        ctx.runOnClient(c -> { net.evadeclient.config.MenuState.forgetForTest(fb); EvadeMenu.openAllForTest(); });
        ctx.setScreen(EvadeMenu::new);
        ctx.getInput().setCursorPos(200, 900);
        ctx.waitTicks(6);
        check(ctx.computeOnClient(c -> net.evadeclient.config.MenuState.isNew(fb)), "A mod an update added shows as New");
        ctx.runOnClient(c -> { if (c.screen instanceof EvadeMenu m) m.searchForTest("fullbright"); });
        ctx.waitTicks(6);
        shot(ctx, "new-badge");
        ctx.runOnClient(c -> { if (c.screen instanceof EvadeMenu m) m.openModule(fb); });
        ctx.waitTicks(3);
        check(!ctx.computeOnClient(c -> net.evadeclient.config.MenuState.isNew(fb)), "Opening its page clears the New badge");
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void narration(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> net.evadeclient.gui.kit.Kit.lastSpoken = null);
        ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
        ctx.waitTicks(4);
        for (int i = 0; i < 4; i++) { ctx.getInput().pressKey(InputConstants.KEY_TAB); ctx.waitTicks(2); }
        String said = ctx.computeOnClient(c -> net.evadeclient.gui.kit.Kit.lastSpoken);
        String foc = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m ? m.focusedForTest() : "not menu");
        EvadeClient.LOG.info("[gametest] narration: focus {} said {}", foc, said);
        check(said != null && !said.isBlank(), "Keyboard focus on a menu control gives the narrator its name and state (\"" + said + "\")");
        shot(ctx, "keyboard-focus");
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void quickToggles(ClientGameTestContext ctx) {
        Fullbright fb = ctx.computeOnClient(c -> EvadeClient.modules.get(Fullbright.class));
        boolean fbWas = ctx.computeOnClient(c -> fb.isEnabled());
        java.util.List<String> pinsWas = ctx.computeOnClient(c -> {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (var m : net.evadeclient.config.MenuState.pinnedModules()) out.add(m.getName());
            return out;
        });
        ctx.runOnClient(c -> {
            for (var m : EvadeClient.modules.all()) net.evadeclient.config.MenuState.setPinned(m, false);
            String[] names = {"Fullbright", "Zoom", "Toggle Sprint", "No Fog", "FPS", "Keystrokes", "Hitboxes", "Waypoints"};
            for (String n : names) for (var m : EvadeClient.modules.all()) if (m.getName().equals(n)) net.evadeclient.config.MenuState.setPinned(m, true);
        });
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
        ctx.runOnClient(c -> net.evadeclient.gui.QuickToggleScreen.open());
        ctx.getInput().setCursorPos(960, 300); // point at the top wedge (slot 1)
        ctx.waitTicks(8);
        int n = ctx.computeOnClient(c -> c.screen instanceof net.evadeclient.gui.QuickToggleScreen q ? q.mods().size() : -1);
        check(n == 8, "The quick toggle wheel holds the first eight pinned mods (" + n + ")");
        shot(ctx, "quick-toggles");
        ctx.runOnClient(c -> { if (c.screen instanceof net.evadeclient.gui.QuickToggleScreen q) q.pick(0); });
        ctx.waitTicks(3);
        boolean flipped = ctx.computeOnClient(c -> fb.isEnabled() != fbWas && c.screen == null);
        check(flipped, "Picking a wedge switches that mod and closes the wheel");
        ctx.runOnClient(c -> {
            fb.setEnabled(fbWas);
            for (var m : EvadeClient.modules.all()) net.evadeclient.config.MenuState.setPinned(m, pinsWas.contains(m.getName()));
            EvadeClient.config.save();
        });
    }

    private static void servers(ClientGameTestContext ctx) {
        // Three servers that answer nothing (refused at once), in a list saved like the game's.
        ctx.runOnClient(c -> {
            ServerList l = new ServerList(c);
            l.load();
            while (l.size() > 0) l.remove(l.get(0));
            l.add(new ServerData("Zeta Survival", "127.0.0.1:1", ServerData.Type.OTHER), false);
            l.add(new ServerData("Alpha PvP", "127.0.0.1:2", ServerData.Type.OTHER), false);
            l.add(new ServerData("Mid Skyblock", "127.0.0.1:3", ServerData.Type.OTHER), false);
            l.save();
            if (MenuState.isFavouriteServer("127.0.0.1:3")) MenuState.toggleFavouriteServer("127.0.0.1:3");
        });
        ServerBrowserScreen.sortForTest("Your order");
        ctx.setScreen(() -> new ServerBrowserScreen(null));
        ctx.getInput().setCursorPos(960, 470);
        ctx.waitTicks(30);
        java.util.List<String> order = ctx.computeOnClient(c -> ((ServerBrowserScreen) c.screen).shownForTest());
        check(order.equals(java.util.List.of("127.0.0.1:1", "127.0.0.1:2", "127.0.0.1:3")), "The server list shows servers.dat in your order (" + order + ")");
        ctx.runOnClient(c -> MenuState.toggleFavouriteServer("127.0.0.1:3"));
        ServerBrowserScreen.sortForTest("Name");
        ctx.waitTicks(3);
        order = ctx.computeOnClient(c -> ((ServerBrowserScreen) c.screen).shownForTest());
        check(order.equals(java.util.List.of("127.0.0.1:3", "127.0.0.1:2", "127.0.0.1:1")), "A starred server stays on top, the rest sort by name (" + order + ")");
        ctx.runOnClient(c -> {
            ((ServerBrowserScreen) c.screen).selectForTest("127.0.0.1:2");
            ((ServerBrowserScreen) c.screen).lanForTest("Steve's world", "192.168.1.20:51234");
            if (EvadeClient.profiles.list().isEmpty() || !EvadeClient.profiles.exists("PvP")) EvadeClient.profiles.create("PvP");
            EvadeClient.profiles.linkServer("127.0.0.1:2", "PvP");
        });
        String linked = ctx.computeOnClient(c -> EvadeClient.profiles.linkedProfile("127.0.0.1:2"));
        check("PvP".equals(linked), "A server row links an Evade profile to switch to on join (" + linked + ")");
        ctx.waitTicks(3);
        shot(ctx, "servers");
        ctx.getInput().typeChars("sky");
        ctx.waitTicks(3);
        int n = ctx.computeOnClient(c -> ((ServerBrowserScreen) c.screen).shownForTest().size());
        check(n == 1, "Typing searches the server list (\"sky\": " + n + ")");
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        ctx.waitTicks(2);
        ctx.runOnClient(c -> { if (!(c.screen instanceof ServerBrowserScreen)) c.setScreen(new ServerBrowserScreen(null)); });
        ctx.waitTicks(5);
        // Delete with the Undo toast: gone from servers.dat, then back in its place.
        ctx.runOnClient(c -> { ((ServerBrowserScreen) c.screen).selectForTest("127.0.0.1:2"); ((ServerBrowserScreen) c.screen).deleteForTest(); });
        ctx.waitTicks(2);
        int left = ctx.computeOnClient(c -> { ServerList l = new ServerList(c); l.load(); return l.size(); });
        check(left == 2, "Delete removes the server from the list (" + left + " left)");
        boolean undone = ctx.computeOnClient(c -> {
            for (String s : Notifications.snapshot()) if (s.contains("Deleted Alpha PvP")) return true;
            return false;
        });
        shot(ctx, "servers-deleted");
        ctx.runOnClient(c -> Notifications.clear());
        check(undone, "Deleting says so in a toast with Undo");
        ctx.runOnClient(c -> { MenuState.toggleFavouriteServer("127.0.0.1:3"); EvadeClient.profiles.linkServer("127.0.0.1:2", null); });
        ServerBrowserScreen.sortForTest("Your order");
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void listPicker(ClientGameTestContext ctx) {
        ModuleListHud list = ctx.computeOnClient(c -> EvadeClient.modules.get(ModuleListHud.class));
        String was = ctx.computeOnClient(c -> list.hiddenModules.get());
        ctx.runOnClient(c -> list.hiddenModules.set(""));
        ctx.setScreen(() -> EvadeMenu.open(list));
        ctx.getInput().setCursorPos(40, 1000);
        ctx.waitTicks(5);
        ctx.runOnClient(c -> ((EvadeMenu) c.screen).openSetting(list, list.hiddenModules));
        ctx.waitTicks(30);
        ctx.runOnClient(c -> ((EvadeMenu) c.screen).settingsForTest().openPickForTest(list.hiddenModules));
        ctx.waitTicks(4);
        java.util.List<String> all = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).settingsForTest().pickOptionsForTest());
        check(all.contains("Zoom") && all.contains("Fullbright") && all.size() > 30,
                "Hidden Modules opens a picker listing every mod (" + all.size() + ")");
        shot(ctx, "list-picker");
        ctx.getInput().typeChars("full");
        ctx.waitTicks(3);
        java.util.List<String> f = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).settingsForTest().pickOptionsForTest());
        check(!f.isEmpty() && f.get(0).equals("Fullbright"), "Typing in the picker narrows it (\"full\": " + f + ")");
        ctx.getInput().pressKey(InputConstants.KEY_RETURN);
        ctx.waitTicks(3);
        shot(ctx, "list-picker-ticked");
        check(ctx.computeOnClient(c -> list.hiddenModules.has("Fullbright")), "Enter ticks the top match into the list (" + ctx.computeOnClient(c -> list.hiddenModules.get()) + ")");
        // A name the picker doesn't know: typed in, offered as Add.
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE); // clears the search, keeps the picker
        ctx.waitTicks(2);
        boolean open = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).settingsForTest().pickOpenForTest() != null);
        ctx.getInput().typeChars("My Addon");
        ctx.waitTicks(2);
        ctx.getInput().pressKey(InputConstants.KEY_RETURN);
        ctx.waitTicks(2);
        String v = ctx.computeOnClient(c -> list.hiddenModules.get());
        check(open && v.equals("Fullbright, My Addon"), "A typed name can be added too, and Esc clears the search first (" + v + ")");
        ctx.runOnClient(c -> ((EvadeMenu) c.screen).settingsForTest().pickChooseForTest(0));
        ctx.waitTicks(2);
        String v2 = ctx.computeOnClient(c -> list.hiddenModules.get());
        check(v2.equals("My Addon"), "Clicking a ticked name takes it out (" + v2 + ")");
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        ctx.waitTicks(2);
        boolean closed = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m && m.settingsForTest().pickOpenForTest() == null);
        check(closed, "Esc with an empty search closes the picker and keeps the menu open");
        ctx.runOnClient(c -> list.hiddenModules.set(was));
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void surprise(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            net.evadeclient.cosmetics.Wardrobe.setTestMode(true);
            net.evadeclient.cosmetics.CosmeticsCatalog.loadBundled();
        });
        boolean[] r = ctx.computeOnClient(c -> {
            boolean any = false, both = false;
            for (long seed = 1; seed <= 40; seed++) {
                var l = WardrobeScreen.surpriseLookForTest(seed);
                any |= !l.isEmpty();
                both |= l.get(net.evadeclient.cosmetics.Slot.CAPE) != null && l.get(net.evadeclient.cosmetics.Slot.WINGS) != null;
            }
            return new boolean[]{any, both};
        });
        check(r[0] && !r[1], "Surprise me makes looks from owned items, never a cape and wings at once");
        var before = ctx.computeOnClient(c -> net.evadeclient.cosmetics.Wardrobe.equipped());
        ctx.runOnClient(c -> WardrobeScreen.openFromCurrent());
        ctx.getInput().setCursorPos(40, 1000);
        ctx.waitTicks(5);
        ctx.runOnClient(c -> ((WardrobeScreen) c.screen).surprise());
        ctx.waitTicks(6);
        var after = ctx.computeOnClient(c -> net.evadeclient.cosmetics.Wardrobe.equipped());
        ctx.takeScreenshot("guiplus-wardrobe-surprise");
        check(!after.isEmpty() && !after.equals(before), "Surprise me puts on a new look");
        ctx.runOnClient(c -> net.evadeclient.cosmetics.Wardrobe.wear(before));
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void sharpText(ClientGameTestContext ctx) {
        ctx.getInput().resizeWindow(1280, 720);
        ctx.runOnClient(c -> { c.options.guiScale().set(3); c.resizeDisplay(); });
        ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
        ctx.getInput().setCursorPos(40, 700);
        ctx.waitTicks(8);
        float vs = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).viewScaleForTest());
        int q = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).drawQForTest());
        shot(ctx, "sharp-1280");
        check(Math.abs(vs * 3 - 1.25f) < 0.01f && q == 5, "At 1280x720 the menu's text is made for its exact 1.25x size (scale " + vs * 3 + ", font " + q + "/4)");
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { c.options.guiScale().set(2); c.resizeDisplay(); });
        ctx.setScreen(() -> null);
        ctx.waitTicks(3);
    }

    private static void languages(ClientGameTestContext ctx) {
        String[][] expect = {{"es", "Ajustes del cliente"}, {"pt", "Configurações do cliente"}, {"de", "Client-Einstellungen"},
                {"fr", "Paramètres du client"}, {"pl", "Ustawienia klienta"}, {"ru", "Настройки клиента"}};
        for (String[] e : expect) {
            ctx.runOnClient(c -> net.evadeclient.util.Lang.forceForTest(e[0]));
            String got = ctx.computeOnClient(c -> net.evadeclient.util.Lang.tr("Client Settings"));
            int n = ctx.computeOnClient(c -> net.evadeclient.util.Lang.sizeForTest());
            check(got.equals(e[1]) && n > 1000, "The menus speak " + e[0] + " (" + n + " strings, \"" + got + "\")");
            ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
            ctx.getInput().setCursorPos(40, 1000);
            ctx.waitTicks(6);
            shot(ctx, "lang-" + e[0]);
            if (e[0].equals("de") || e[0].equals("ru")) {
                ctx.setScreen(EvadeMenu::new);
                ctx.runOnClient(c -> EvadeMenu.openAllForTest());
                ctx.waitTicks(6);
                shot(ctx, "lang-" + e[0] + "-mods");
            }
            // The other big screens, one language each (the longest words: German, French, Polish, Russian).
            java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> other = switch (e[0]) {
                case "de" -> () -> new net.evadeclient.gui.KeybindsScreen(null);
                case "pl" -> () -> new net.evadeclient.gui.HudEditorScreen(null);
                default -> null;
            };
            if (other != null) {
                ctx.setScreen(other);
                ctx.waitTicks(10);
                shot(ctx, "lang-" + e[0] + "-screen");
            }
            if (e[0].equals("ru")) {
                ctx.setScreen(() -> null);
                ctx.waitTicks(2);
                ctx.runOnClient(c -> WardrobeScreen.openFromCurrent());
                ctx.waitTicks(10);
                shot(ctx, "lang-ru-wardrobe");
            }
        }
        // Search finds a mod by its translated name as well as its English one.
        ctx.runOnClient(c -> net.evadeclient.util.Lang.forceForTest("de"));
        int hits = ctx.computeOnClient(c -> net.evadeclient.gui.menu.MenuSearch.scoreModule(EvadeClient.modules.get(ModuleListHud.class), "modliste"));
        check(hits > 0, "Searching \"modliste\" in German finds Module List (" + hits + ")");
        ctx.runOnClient(c -> net.evadeclient.util.Lang.forceForTest("en"));
        String en = ctx.computeOnClient(c -> net.evadeclient.util.Lang.tr("Client Settings"));
        ctx.runOnClient(c -> net.evadeclient.util.Lang.forceForTest(""));
        check(en.equals("Client Settings"), "English stays English");
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    private static void peek(ClientGameTestContext ctx) {
        ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(Zoom.class)));
        ctx.waitTicks(5);
        ctx.getInput().holdKey(InputConstants.KEY_LALT);
        ctx.waitTicks(4);
        boolean held = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).peekingForTest());
        ctx.takeScreenshot("guiplus-peek");
        ctx.getInput().releaseKey(InputConstants.KEY_LALT);
        ctx.waitTicks(3);
        boolean back = ctx.computeOnClient(c -> !((EvadeMenu) c.screen).peekingForTest());
        check(held && back, "Holding Alt hides the menu to show the game, letting go brings it back");
        ctx.runOnClient(c -> ((EvadeMenu) c.screen).peek());
        ctx.waitTicks(2);
        boolean on = ctx.computeOnClient(c -> ((EvadeMenu) c.screen).peekingForTest());
        ctx.getInput().pressKey(InputConstants.KEY_SPACE);
        ctx.waitTicks(2);
        boolean off = ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m && !m.peekingForTest());
        check(on && off, "Peek stays until a key, and that key only brings the menu back");
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }
}
