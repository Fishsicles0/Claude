package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.util.Tokens;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The "best client in every category" rounds (Dec 2026): contrast floor, mod list filters, Basics / Advanced
 * settings, live slider preview, toasts at the bottom, profile cards. -Devade.bestonly=true runs only these.
 */
final class BestTest {
    private BestTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        contrastFloor(ctx);
        listFilters(ctx);
        basicsAdvanced(ctx);
        livePreview(ctx);
        toastsAtBottom(ctx);
        profileCards(ctx);
        freshHud(ctx);
        editorSize(ctx);
        chatSearch(ctx);
        requestPopups(ctx);
        joinedHud(ctx);
        emojiSearch(ctx);
        settingsHistory(ctx);
        fpsDoctor(ctx);
        emojiWords(ctx);
        compareProfiles(ctx);
        fpsWatch(ctx);
        onlyWhile(ctx);
        awayRecap(ctx);
    }

    /** With the menu open, toasts sit in the bottom-right of the window, clear of its title and header. */
    private static void toastsAtBottom(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> { net.evadeclient.util.Notifications.clear(); net.evadeclient.gui.EvadeMenu.openAllForTest(); c.setScreen(new net.evadeclient.gui.EvadeMenu()); });
        ctx.waitTicks(10);
        ctx.runOnClient(c -> net.evadeclient.util.Notifications.push("Profile saved", "Your settings were saved to PvP.",
                net.evadeclient.util.Notifications.Level.SUCCESS, net.evadeclient.util.Notifications.MAX_LIFE)); // long life: slow machines
        ctx.waitTicks(8);
        ctx.takeScreenshot("best-toast-bottom");
        String r = ctx.computeOnClient(c -> {
            var cards = net.evadeclient.util.Notifications.cardsForTest();
            if (cards.isEmpty()) return "no toast";
            float[] t = cards.get(cards.size() - 1);
            float k = net.evadeclient.hud.Hud.scale(); // cards and insets are both GUI px; the 16 px margin is in HUD units
            float bottom = net.evadeclient.util.Notifications.screenBottomInset, header = net.evadeclient.util.Notifications.screenTopInset;
            return (t[3] <= bottom - 8 * k && t[3] >= bottom - 32 * k && t[1] > header) + " toast=" + java.util.Arrays.toString(t) + " windowBottom=" + bottom + " header=" + header;
        });
        ctx.runOnClient(c -> { net.evadeclient.util.Notifications.clear(); c.setScreen(null); });
        check(r.startsWith("true"), "Toasts dock at the bottom of the open menu, below its header (" + r + ")");
        ctx.waitTicks(3);
    }

    /** Each profile card has a thumbnail of its HUD and a one-line summary read from its file. */
    private static void profileCards(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            EvadeClient.config.save();
            var info = net.evadeclient.gui.menu.ProfileSummary.of(EvadeClient.profiles.active());
            if (info == null) return "no summary";
            long hudOn = EvadeClient.modules.hudElements().stream().filter(net.evadeclient.module.Module::isEnabled).count();
            return (info.hudOn() == hudOn && info.boxes().size() == hudOn && info.modsOn() > 0) + " " + info.line() + " boxes=" + info.boxes().size() + " live=" + hudOn;
        });
        check(r.startsWith("true"), "Profile card summary matches the live setup (" + r + ")");
        ctx.runOnClient(c -> { net.evadeclient.gui.EvadeMenu.openProfilesForTest(); c.setScreen(new net.evadeclient.gui.EvadeMenu()); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("best-profile-cards");
        ctx.runOnClient(c -> c.setScreen(null));
        ctx.waitTicks(3);
    }

    /** Zoom (19 settings) opens on Basics with its main sliders, then Keys, then a closed Advanced fold. */
    private static void basicsAdvanced(ClientGameTestContext ctx) {
        var zoom = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class));
        ctx.runOnClient(c -> { net.evadeclient.gui.menu.SettingsPage.setAdvancedOpen(zoom, false); c.setScreen(net.evadeclient.gui.EvadeMenu.open(zoom)); });
        ctx.waitTicks(5);
        String closed = ctx.computeOnClient(c -> String.join(",", ((net.evadeclient.gui.EvadeMenu) c.screen).settingsForTest().rowLabelsForTest()));
        check(closed.startsWith("#Basics,Mode,Zoom level,Max zoom,Animation,Animation speed,#Keys,") && closed.contains("+Advanced")
                        && !closed.contains("Scroll to zoom") && closed.endsWith("#Share,Share settings"),
                "Zoom opens on Basics (main sliders first), Keys, then a closed Advanced fold (" + closed + ")");
        // A changed setting folded away is counted on the fold's row.
        String counted = ctx.computeOnClient(c -> {
            var page = ((net.evadeclient.gui.EvadeMenu) c.screen).settingsForTest();
            int before = page.advancedChangedForTest();
            @SuppressWarnings("unchecked")
            var st = (net.evadeclient.setting.Setting<Object>) zoom.getSettings().stream().filter(x -> x.getName().equals("Scroll Step %")).findFirst().orElseThrow();
            Object was = st.get();
            st.set(((Number) was).doubleValue() == 25.0 ? 30.0 : 25.0);
            int after = page.advancedChangedForTest();
            st.reset();
            return (after == before + 1 && page.advancedChangedForTest() == before) + " " + before + " " + after;
        });
        check(counted.startsWith("true"), "Advanced fold counts the changed settings it hides (" + counted + ")");
        // A search result inside the fold opens it and scrolls there.
        ctx.runOnClient(c -> {
            var menu = (net.evadeclient.gui.EvadeMenu) c.screen;
            var st = zoom.getSettings().stream().filter(x -> x.getName().equals("Scroll Step %")).findFirst().orElseThrow();
            menu.openSetting(zoom, st);
        });
        ctx.waitTicks(5);
        String open = ctx.computeOnClient(c -> String.join(",", ((net.evadeclient.gui.EvadeMenu) c.screen).settingsForTest().rowLabelsForTest()));
        check(open.contains("+Advanced,#Scrolling,Scroll to zoom,Scroll step %") && net.evadeclient.gui.menu.SettingsPage.advancedOpen(zoom),
                "Opening a setting inside Advanced opens the fold (" + open + ")");
        // A short page has no fold.
        var fog = ctx.computeOnClient(c -> EvadeClient.modules.all().stream().filter(m -> m.getName().equals("No Fog")).findFirst().orElseThrow());
        ctx.runOnClient(c -> c.setScreen(net.evadeclient.gui.EvadeMenu.open(fog)));
        ctx.waitTicks(5);
        String shortPage = ctx.computeOnClient(c -> String.join(",", ((net.evadeclient.gui.EvadeMenu) c.screen).settingsForTest().rowLabelsForTest()));
        check(!shortPage.contains("+Advanced") && !shortPage.contains("#Basics"), "Short pages keep their sections, no fold (" + shortPage + ")");
        ctx.runOnClient(c -> { net.evadeclient.gui.menu.SettingsPage.setAdvancedOpen(zoom, false); c.setScreen(null); });
        ctx.waitTicks(3);
    }

    /**
     * Live Preview: in a world, dragging Zoom Level fades the menu and zooms the camera; letting go brings both back.
     * Damage Tint previews its vignette at full health.
     */
    private static void livePreview(ClientGameTestContext ctx) {
        var zoom = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class));
        var tint = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.visuals.DamageTint.class));
        String api = ctx.computeOnClient(c -> {
            boolean lp = net.evadeclient.gui.menu.SettingsPage.livePreview(zoom) && net.evadeclient.gui.menu.SettingsPage.livePreview(tint);
            boolean before = zoom.zooming();
            zoom.menuPreview();
            return lp + " " + before + " " + zoom.zooming();
        });
        check(api.equals("true false true"), "Live Preview: Zoom and Damage Tint preview from the menu; Zoom zooms while previewed (" + api + ")");
        ctx.waitTicks(10);
        boolean expired = ctx.computeOnClient(c -> !zoom.zooming());
        check(expired, "Live Preview ends by itself a moment after the drag stops");

        // A real drag on the Zoom Level slider.
        ctx.runOnClient(c -> { net.evadeclient.gui.menu.SettingsPage.setAdvancedOpen(zoom, false); c.setScreen(net.evadeclient.gui.EvadeMenu.open(zoom)); });
        ctx.waitTicks(15);
        double[] at = ctx.computeOnClient(c -> {
            var menu = (net.evadeclient.gui.EvadeMenu) c.screen;
            var h = menu.kit().hitForTest("c:Zoom/Zoom Level");
            if (h == null) return null;
            double s = menu.viewScaleForTest() * c.getWindow().getGuiScale();
            return new double[]{(h.x1() + 8) * s, (h.y1() + h.y2()) / 2.0 * s, (h.x2() - 8) * s};
        });
        if (at == null) { check(false, "Live Preview: Zoom Level slider not found"); return; }
        double level0 = ctx.computeOnClient(c -> ((net.evadeclient.setting.NumberSetting) zoom.getSettings().stream().filter(x -> x.getName().equals("Zoom Level")).findFirst().orElseThrow()).get());
        ctx.getInput().setCursorPos(at[0], at[1]);
        ctx.waitTicks(2);
        // (The first button event after the world released the mouse is dropped by the test window; a harmless
        // right-click on the slider takes it.)
        ctx.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT);
        ctx.waitTicks(2);
        ctx.getInput().holdMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(2);
        for (int i = 1; i <= 12; i++) { ctx.getInput().setCursorPos(at[0] + (at[2] - at[0]) * i / 24.0, at[1]); ctx.waitTick(); }
        ctx.waitTicks(4);
        String during = ctx.computeOnClient(c -> ((net.evadeclient.gui.EvadeMenu) c.screen).seeThroughForTest() + " " + zoom.zooming());
        ctx.takeScreenshot("best-live-preview-zoom");
        ctx.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(15);
        String after = ctx.computeOnClient(c -> ((net.evadeclient.gui.EvadeMenu) c.screen).seeThroughForTest() + " " + zoom.zooming());
        ctx.runOnClient(c -> {
            ((net.evadeclient.setting.NumberSetting) zoom.getSettings().stream().filter(x -> x.getName().equals("Zoom Level")).findFirst().orElseThrow()).set(level0);
            c.setScreen(null);
        });
        ctx.getInput().setCursorPos(2, 2);
        check(during.equals("true true") && after.equals("false false"),
                "Live Preview: dragging Zoom level fades the menu and zooms; letting go brings the menu back (" + during + " / " + after + ")");
        ctx.waitTicks(3);
    }

    /** The mod list's filter shows exactly those mods. */
    private static void listFilters(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var menu = new net.evadeclient.gui.EvadeMenu();
            net.evadeclient.gui.EvadeMenu.openAllForTest();
            var zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
            boolean wasPinned = net.evadeclient.config.MenuState.isPinned(zoom);
            net.evadeclient.config.MenuState.setPinned(zoom, true);
            try {
                int all = menu.visibleModules().size();
                menu.filter("On");
                var on = menu.visibleModules();
                menu.filter("Off");
                var off = menu.visibleModules();
                menu.filter("Favourites");
                var pinned = menu.visibleModules();
                menu.filter("All");
                boolean ok = !on.isEmpty() && !off.isEmpty() && on.size() + off.size() == all
                        && on.stream().allMatch(net.evadeclient.module.Module::isEnabled)
                        && off.stream().noneMatch(net.evadeclient.module.Module::isEnabled)
                        && pinned.contains(zoom) && pinned.stream().allMatch(net.evadeclient.config.MenuState::isPinned);
                return ok + " all=" + all + " on=" + on.size() + " off=" + off.size() + " pinned=" + pinned.size();
            } finally {
                net.evadeclient.config.MenuState.setPinned(zoom, wasPinned);
            }
        });
        check(r.startsWith("true"), "Mod list filter: All = On + Off, Favourites shows starred mods only (" + r + ")");
    }

    /** Every status and accent colour drawn as menu text reaches 4.5:1 on n300 in each theme (7:1 with High Contrast). */
    private static void contrastFloor(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var cs = EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
            String theme = cs.theme.get();
            boolean hc = cs.highContrast.get();
            StringBuilder bad = new StringBuilder();
            try {
                for (String t : net.evadeclient.util.Theme.PRESETS) if (!t.equals("Classic")) for (boolean h : new boolean[]{false, true}) {
                    cs.theme.set(t);
                    cs.highContrast.set(h);
                    cs.applyTheme(); // surfaces and text first, as the game does: the tokens read them
                    Tokens.refresh();
                    float need = h ? Tokens.TEXT_CONTRAST_HIGH : Tokens.TEXT_CONTRAST;
                    int[] cols = {Tokens.DANGER, Tokens.WARN, Tokens.OK, Tokens.INFO, Tokens.A400, Tokens.A500, Tokens.A600,
                            Tokens.N600, Tokens.N700, Tokens.N800, Tokens.N900};
                    for (int col : cols) {
                        float cr = Tokens.contrast(Tokens.readable(col), Tokens.N300);
                        if (cr < need - 0.01f) bad.append(t).append(h ? "+HC " : " ").append(Integer.toHexString(col)).append('=').append(cr).append(' ');
                    }
                }
                // Before the floor the red label (danger on n300) was 4.28:1; now it is lifted but stays red.
                cs.theme.set("Modern"); cs.highContrast.set(false); cs.applyTheme(); Tokens.refresh();
                int d = Tokens.readable(Tokens.DANGER);
                boolean red = (d >> 16 & 255) > (d >> 8 & 255) + 60;
                if (!red) bad.append("danger lost its hue ").append(Integer.toHexString(d));
                // Dark text on a light fill is left alone.
                if (Tokens.readable(0xFF141418) != 0xFF141418) bad.append("dark text changed");
            } finally {
                cs.theme.set(theme); cs.highContrast.set(hc); cs.applyTheme(); Tokens.refresh();
            }
            return bad.toString();
        });
        check(r.isEmpty(), "Menu text reaches 4.5:1 (7:1 High Contrast) in every theme, red stays red (" + r + ")");
    }

    /** Fresh install: the Direction HUD starts off (Coordinates already names the heading); Toggle Sprint's label then sits at the top. */
    private static void freshHud(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            boolean freshOff = !new net.evadeclient.module.hud.CompassHud().isEnabled();
            var compass = EvadeClient.modules.get(net.evadeclient.module.hud.CompassHud.class);
            var sprint = EvadeClient.modules.get(net.evadeclient.module.mods.ToggleSprint.class);
            boolean was = compass.isEnabled();
            int sh = net.evadeclient.hud.HudDraw.screenHeight();
            compass.setEnabled(false);
            int alone = sprint.resolveY(sh);
            compass.setEnabled(true);
            int under = sprint.resolveY(sh);
            compass.setEnabled(was);
            return (freshOff && alone <= 4 && under > alone) + " freshOff=" + freshOff + " alone=" + alone + " under=" + under;
        });
        check(r.startsWith("true"), "Fresh HUD: Direction HUD off by default, Toggle Sprint label moves to the top without it (" + r + ")");
    }

    /** HUD editor widget menu: a Size row with − / + that scales the widget in 10% steps, one undo step, locked widgets left alone. */
    private static void editorSize(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            var fps = EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class);
            fps.setEnabled(true);
            fps.scale.reset();
            var ed = new net.evadeclient.gui.HudEditorScreen(null);
            c.setScreen(ed);
            ed.openMenuForTest(fps);
        });
        ctx.waitTicks(8);
        ctx.takeScreenshot("best-hud-size-row");
        String r = ctx.computeOnClient(c -> {
            var fps = EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class);
            var ed = (net.evadeclient.gui.HudEditorScreen) c.screen;
            int d0 = ed.undoDepth();
            ed.stepScaleForTest(fps, 0.1);
            ed.stepScaleForTest(fps, 0.1);
            double up = fps.scale.get();
            int d1 = ed.undoDepth();
            ed.undo();
            double back = fps.scale.get();
            fps.locked.set(true);
            ed.stepScaleForTest(fps, 0.1);
            double locked = fps.scale.get();
            fps.locked.set(false);
            fps.scale.reset();
            return (Math.abs(up - 1.2) < 1e-6 && d1 == d0 + 1 && Math.abs(back - 1.0) < 1e-6 && Math.abs(locked - 1.0) < 1e-6)
                    + " up=" + up + " undo " + d0 + "->" + d1 + " back=" + back + " locked=" + locked;
        });
        ctx.runOnClient(c -> c.setScreen(null));
        check(r.startsWith("true"), "HUD editor Size row: +10% steps, one undo step, locked widgets stay (" + r + ")");
        ctx.waitTicks(3);
    }

    private static String chatField(net.minecraft.client.gui.screens.ChatScreen s) {
        try {
            java.lang.reflect.Field f = net.minecraft.client.gui.screens.ChatScreen.class.getDeclaredField("input");
            f.setAccessible(true);
            return ((net.minecraft.client.gui.components.EditBox) f.get(s)).getValue();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** Chat search: Ctrl+F filters chat to matching messages, Enter doesn't send, Esc brings the half-typed message back. */
    private static void chatSearch(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var chat = c.gui.getChat();
            chat.addMessage(net.minecraft.network.chat.Component.literal("Dex found a Zqxmark pickaxe"));
            chat.addMessage(net.minecraft.network.chat.Component.literal("hello everyone"));
            chat.addMessage(net.minecraft.network.chat.Component.literal("selling ZQXMARK swords"));
            var screen = new net.minecraft.client.gui.screens.ChatScreen("", false);
            c.setScreen(screen);
            screen.insertText("half typed", false);
            int sent0 = chat.getRecentChat().size();
            screen.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_F, 0,
                    com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL));
            boolean started = net.evadeclient.chat.ChatSearch.active() && chatField(screen).isEmpty();
            screen.insertText("zqxmark", false);
            int shown = net.evadeclient.chat.ChatSearch.shown();
            var hello = new net.minecraft.client.GuiMessage(0, net.minecraft.network.chat.Component.literal("hello everyone"), null, null);
            boolean hidden = !net.evadeclient.module.misc.ChatTabs.shows(hello);
            screen.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
            boolean noSend = c.screen == screen && chat.getRecentChat().size() == sent0 && net.evadeclient.chat.ChatSearch.active();
            return started + " " + shown + " " + hidden + " " + noSend;
        });
        ctx.waitTicks(3);
        ctx.takeScreenshot("best-chat-search");
        String back = ctx.computeOnClient(c -> {
            var screen = (net.minecraft.client.gui.screens.ChatScreen) c.screen;
            screen.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 0, 0));
            var hello = new net.minecraft.client.GuiMessage(0, net.minecraft.network.chat.Component.literal("hello everyone"), null, null);
            String out = (c.screen == screen) + " " + net.evadeclient.chat.ChatSearch.active() + " " + chatField(screen) + " " + net.evadeclient.module.misc.ChatTabs.shows(hello);
            c.setScreen(null);
            return out;
        });
        check(r.equals("true 2 true true"), "Chat search: Ctrl+F shows only matching messages, any case; Enter doesn't send (" + r + ")");
        check(back.equals("true false half typed true"), "Chat search: Esc goes back to the half-typed message, every line shown, chat stays open (" + back + ")");
        ctx.waitTicks(3);
    }

    /** Round 5: a server's party invite with clickable [ACCEPT] / [DENY] pops up; only social / teleport commands count. */
    private static void requestPopups(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            net.evadeclient.util.Notifications.clear();
            var m = net.evadeclient.module.misc.ChatRequests.get();
            if (m == null || !m.isEnabled()) return "module off";
            var S = net.minecraft.network.chat.Style.EMPTY;
            var invite = net.minecraft.network.chat.Component.literal("-----------------------------\nSteve has invited you to join their party! ")
                    .append(net.minecraft.network.chat.Component.literal("[ACCEPT]").withStyle(S.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/party accept Steve"))))
                    .append(" ")
                    .append(net.minecraft.network.chat.Component.literal("[DENY]").withStyle(S.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/party deny Steve"))));
            c.gui.getChat().addMessage(invite);
            var req = m.latestForTest();
            String toast = String.join(";", net.evadeclient.util.Notifications.snapshot());
            // Not requests: a shop's "accept" that isn't a social command, a plain line, and a click that only suggests.
            net.evadeclient.util.Notifications.clear();
            c.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("[Buy now]").withStyle(S.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/shop accept 64 diamonds"))));
            c.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("[Party]").withStyle(S.withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/party accept Alex"))));
            c.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("accept my party pls"));
            boolean quiet = net.evadeclient.util.Notifications.snapshot().isEmpty() && m.latestForTest() == req;
            var tp = net.evadeclient.module.misc.ChatRequests.parse(net.minecraft.network.chat.Component.literal("Alex wants to teleport to you. ")
                    .append(net.minecraft.network.chat.Component.literal("[Yes]").withStyle(S.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/tpaccept")))), 0);
            net.evadeclient.util.Notifications.clear();
            return (req != null) + " " + (req == null ? "" : req.title() + "|" + req.accept() + "|" + req.deny() + "|" + req.body())
                    + " toast=" + toast.contains("Party invite") + toast.contains("Steve has invited you to join their party!|") + " quiet=" + quiet
                    + " tp=" + (tp == null ? "none" : tp.title() + "|" + tp.accept() + "|" + tp.deny());
        });
        check(r.equals("true Party invite|/party accept Steve|/party deny Steve|Steve has invited you to join their party! toast=truetrue quiet=true tp=Teleport request|/tpaccept|null"),
                "Request Popups: a party invite pops up with the server's own Accept / Deny; shop, suggest-only and plain lines don't (" + r + ")");
        // A picture of the popup in game.
        ctx.runOnClient(c -> {
            var S = net.minecraft.network.chat.Style.EMPTY;
            c.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("Steve has invited you to join their party! ")
                    .append(net.minecraft.network.chat.Component.literal("[ACCEPT]").withStyle(S.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/party accept Steve"))))
                    .append(" ")
                    .append(net.minecraft.network.chat.Component.literal("[DENY]").withStyle(S.withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/party deny Steve")))));
        });
        ctx.waitTicks(12);
        ctx.takeScreenshot("best-request-popup");
        ctx.runOnClient(c -> net.evadeclient.util.Notifications.clear());
    }

    /** Round 6: Join Stacked Widgets turns a column of text chips into one panel; off, each keeps its own box. */
    private static void joinedHud(ClientGameTestContext ctx) {
        String before = ctx.computeOnClient(c -> net.evadeclient.hud.HudLayout.snapshot());
        java.util.List<Object[]> kept = new java.util.ArrayList<>();
        var cs = EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
        Class<?>[] kinds = {net.evadeclient.module.hud.FpsHud.class, net.evadeclient.module.hud.PingHud.class, net.evadeclient.module.hud.MemoryHud.class};
        ctx.runOnClient(c -> {
            c.setScreen(null);
            int y = 40;
            for (Class<?> k : kinds) {
                var el = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) k);
                kept.add(new Object[]{el, el.isEnabled(), el.background.get(), el.backgroundStyle.get()});
                el.setEnabled(true);
                el.background.set(true);
                el.backgroundStyle.set("Evade");
                el.x = 6; el.y = y;
                y += 20;
            }
            cs.joinHud.set(false);
            net.evadeclient.hud.HudFlow.invalidate();
        });
        ctx.waitTicks(10);
        ctx.takeScreenshot("best-hud-separate");
        String off = ctx.computeOnClient(c -> {
            StringBuilder b = new StringBuilder();
            for (Class<?> k : kinds) { var el = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) k); b.append(el.joinUp + el.joinDown + el.joinColumn); }
            return b.toString();
        });
        ctx.runOnClient(c -> { cs.joinHud.set(true); net.evadeclient.hud.HudFlow.invalidate(); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("best-hud-joined");
        String on = ctx.computeOnClient(c -> {
            var a = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) kinds[0]);
            var b = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) kinds[1]);
            var d = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) kinds[2]);
            boolean top = a.joinUp == 0 && a.joinDown > 0 && a.joinColumn > 0;
            boolean mid = b.joinUp > 0 && b.joinDown > 0 && b.joinColumn == 0;
            boolean last = d.joinUp > 0 && d.joinDown == 0 && d.joinColumn == 0;
            return top + " " + mid + " " + last + " column=" + a.joinColumn + " " + a.joinDown + "/" + b.joinUp + " " + b.joinDown + "/" + d.joinUp;
        });
        // The HUD editor frames the joined column as one panel too.
        ctx.runOnClient(c -> c.setScreen(new net.evadeclient.gui.HudEditorScreen(null)));
        ctx.waitTicks(10);
        ctx.takeScreenshot("best-hud-joined-editor");
        String inEditor = ctx.computeOnClient(c -> {
            var a = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) kinds[0]);
            String r = String.valueOf(a.joinColumn > 0);
            c.setScreen(null);
            return r;
        });
        ctx.waitTicks(3);
        // A Glass widget doesn't join (its rim would show a seam): the column stops above it.
        String glass = ctx.computeOnClient(c -> {
            var d = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) kinds[2]);
            d.backgroundStyle.set("Glass");
            net.evadeclient.hud.HudFlow.invalidate();
            return "";
        });
        ctx.waitTicks(3);
        glass = ctx.computeOnClient(c -> {
            var b = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) kinds[1]);
            var d = (net.evadeclient.module.HudElementModule) EvadeClient.modules.get((Class) kinds[2]);
            return (b.joinDown == 0 && d.joinUp == 0) + "";
        });
        ctx.runOnClient(c -> { cs.joinHud.set(false); net.evadeclient.hud.HudLayout.restore(before);
            for (Object[] k : kept) {
                var el = (net.evadeclient.module.HudElementModule) k[0];
                el.setEnabled((Boolean) k[1]); el.background.set((Boolean) k[2]); el.backgroundStyle.set((String) k[3]);
            }
            net.evadeclient.hud.HudFlow.invalidate(); });
        check(off.equals("000") && on.startsWith("true true true") && glass.equals("true") && inEditor.equals("true"),
                "Join Stacked Widgets: a column of chips joins into one panel (top draws the shadow), off keeps boxes, Glass doesn't join (off=" + off + " on=" + on + " glass=" + glass + " editor=" + inEditor + ")");
    }

    /** Round 6: typing ":fi" in chat opens the grid with only matching emoji; a click puts one in place of ":fi". */
    private static void emojiSearch(ClientGameTestContext ctx) {
        // The picture first, in its own chat box; the checks then type and click in one go. Mouse buttons by name:
        // 26.3 numbers them from 1 (left 1, right 3), 1.21.11 from 0.
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.misc.ChatEmoji.class).setEnabled(true);
            var screen = new net.minecraft.client.gui.screens.ChatScreen("", false);
            c.setScreen(screen);
            screen.insertText("so hot :fir", false);
        });
        ctx.waitTicks(3);
        ctx.takeScreenshot("best-emoji-search");
        ctx.runOnClient(c -> c.setScreen(null));
        ctx.waitTicks(2);
        String[] both = ctx.computeOnClient(c -> {
            var screen = new net.minecraft.client.gui.screens.ChatScreen("", false);
            c.setScreen(screen);
            screen.insertText("so hot :fir", false);
            boolean open = net.evadeclient.chat.ChatScreenExtras.pickerOpen();
            var m = net.evadeclient.chat.ChatScreenExtras.matches("fir");
            String q = net.evadeclient.chat.ChatScreenExtras.query();
            String r0 = open + "|" + q + "|" + m.size() + "|" + (m.isEmpty() ? "" : m.get(0));
            int[] at = net.evadeclient.chat.ChatScreenExtras.firstCellForTest(screen.width, screen.height);
            screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(at[0], at[1], new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
            String v = chatField(screen);
            boolean closed = !net.evadeclient.chat.ChatScreenExtras.pickerOpen();
            // Not a search: a time like 12:30 and a word with no colon.
            screen.insertText(" at 12:30", false);
            boolean timeQuiet = !net.evadeclient.chat.ChatScreenExtras.pickerOpen();
            return new String[]{r0, v + "|" + closed + "|" + timeQuiet};
        });
        String r = both[0], picked = both[1];
        // Right-click in the full grid adds a favourite; it then leads the top row.
        String fav = ctx.computeOnClient(c -> {
            var e = EvadeClient.modules.get(net.evadeclient.module.misc.ChatEmoji.class);
            var screen = new net.minecraft.client.gui.screens.ChatScreen("", false);
            c.setScreen(screen);
            int[] b = {screen.width - 8, screen.height - 8};
            screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(b[0], b[1], new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
            boolean open = net.evadeclient.chat.ChatScreenExtras.pickerOpen();
            int[] at = net.evadeclient.chat.ChatScreenExtras.firstCellForTest(screen.width, screen.height);
            int before = e.favourites().size();
            screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(at[0], at[1], new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT, 0)), false);
            int after = e.favourites().size();
            String first = after > 0 ? e.favourites().get(after - 1) : "";
            e.toggleFavourite(first); // put it back
            c.setScreen(null);
            return open + "|" + (after == before + 1) + "|" + (e.favourites().size() == before);
        });
        String fire = new String(Character.toChars(0x1F525));
        check(r.startsWith("true|fir|") && r.endsWith(fire) && picked.equals("so hot " + fire + "|true|true") && fav.equals("true|true|true"),
                "Emoji search: \":fir\" opens the grid with matches, a click puts the emoji in its place, 12:30 doesn't; right-click favourites (" + r + " / " + picked + " / " + fav + ")");
    }

    /**
     * Settings history: changes are listed with what they were, a dragged slider is one change, hidden state isn't
     * listed, Undo puts back just that setting, and the start-of-day copy restores everything (and can be undone).
     */
    private static void settingsHistory(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var cfg = EvadeClient.config;
            var h = cfg.history;
            String profile = EvadeClient.profiles.active();
            var zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
            var level = (net.evadeclient.setting.NumberSetting) zoom.getSettings().stream().filter(s -> s.getName().equals("Zoom Level")).findFirst().get();
            var scroll = (net.evadeclient.setting.BooleanSetting) zoom.getSettings().stream().filter(s -> s.getName().equals("Scroll To Zoom")).findFirst().get();
            double l0 = level.get();
            boolean s0 = scroll.get();
            cfg.save();
            h.clearForTest();
            // A slider dragged through three values in a moment: one change, from the first to the last value.
            level.set(l0 + 1); cfg.save();
            level.set(l0 + 2); cfg.save();
            level.set(l0 + 3); cfg.save();
            scroll.set(!s0); cfg.save();
            var list = h.changes(profile);
            String listed = list.size() + ":" + list.get(0).label() + "=" + list.get(0).beforeText() + ">" + list.get(0).afterText()
                    + "," + list.get(1).label() + "=" + list.get(1).beforeText() + ">" + list.get(1).afterText();
            boolean day = !h.snapshots(profile).isEmpty();
            // Undo the slider only: the switch stays changed.
            var slider = list.get(1);
            boolean undone = cfg.undo(slider);
            String afterUndo = (level.get() == l0) + " " + (scroll.get() == !s0) + " " + h.changes(profile).size();
            // Restore the start of today: everything back; then "Before last restore" swaps back again.
            level.set(l0 + 5); cfg.save();
            var today = h.snapshots(profile).get(0);
            boolean restored = cfg.restore(today);
            String back = (level.get() == l0) + " " + (scroll.get() == s0);
            var before = h.snapshots(profile).stream().filter(net.evadeclient.config.SettingsHistory.Snapshot::beforeRestore).findFirst().orElse(null);
            boolean redo = before != null && cfg.restore(before);
            String again = (level.get() == l0 + 5) + " " + (scroll.get() == !s0);
            return listed + "|" + day + "|" + undone + " " + afterUndo + "|" + restored + " " + back + "|" + redo + " " + again;
        });
        ctx.runOnClient(c -> { net.evadeclient.gui.EvadeMenu.openProfilesForTest(); net.evadeclient.gui.menu.ProfilesPage.openHistoryNext = true; c.setScreen(new net.evadeclient.gui.EvadeMenu()); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("best-settings-history");
        String put = ctx.computeOnClient(c -> {
            c.setScreen(null);
            var cfg = EvadeClient.config;
            var zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
            // Put Zoom back as the test found it (undo every listed change, newest first).
            for (var ch : cfg.history.changes(EvadeClient.profiles.active())) if (ch.module().equals(zoom.getName()) && cfg.history.latest(ch)) cfg.undo(ch);
            return String.valueOf(cfg.history.changes(EvadeClient.profiles.active()).stream().filter(ch -> ch.module().equals(zoom.getName())).count());
        });
        check(r.matches("2:Scroll To Zoom=(On>Off|Off>On),Zoom Level=\\d+(\\.\\d+)?>\\d+(\\.\\d+)?\\|true\\|true true true 1\\|true true true\\|true true true") && put.equals("0"),
                "Settings history: a dragged slider is one change, Undo puts back just that one, start of today restores everything and can be undone (" + r + " / left " + put + ")");
    }

    /**
     * FPS Doctor: a frame cap under the monitor is listed with Unlock FPS as its fix; the fix lands in Settings history
     * and Undo puts it back; Check my mods times each costly visual mod off and on and leaves it on.
     */
    private static void fpsDoctor(ClientGameTestContext ctx) {
        String known = ctx.computeOnClient(c -> {
            var p = EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
            p.setEnabled(true);
            p.unlockFps.set(false);
            return "";
        });
        ctx.waitTicks(3);
        known = ctx.computeOnClient(c -> {
            var p = EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
            c.options.enableVsync().set(false);
            c.options.framerateLimit().set(30);
            EvadeClient.config.save();
            EvadeClient.config.history.clearForTest();
            net.evadeclient.util.FpsDoctor.clearForTest();
            var f = net.evadeclient.util.FpsDoctor.findings().stream().filter(x -> x.id().equals("cap")).findFirst().orElse(null);
            if (f == null) return "no cap finding " + net.evadeclient.util.FpsDoctor.findings();
            net.evadeclient.util.FpsDoctor.fix(f);
            boolean fixed = p.unlockFps.get();
            var ch = EvadeClient.config.history.changes(EvadeClient.profiles.active());
            boolean listed = !ch.isEmpty() && ch.get(0).label().equals("Unlock FPS");
            boolean gone = net.evadeclient.util.FpsDoctor.findings().stream().noneMatch(x -> x.id().equals("cap"));
            boolean undone = listed && EvadeClient.config.undo(ch.get(0)) && !p.unlockFps.get();
            p.unlockFps.set(true);
            EvadeClient.config.save();
            return f.title() + "|" + fixed + " " + listed + " " + gone + " " + undone;
        });
        // The measured check, shortened: Motion Blur on, timed off and on, then left on.
        ctx.runOnClient(c -> {
            var mb = EvadeClient.modules.get("Motion Blur");
            mb.setEnabled(true);
            net.evadeclient.util.FpsDoctor.settleTicks = 3;
            net.evadeclient.util.FpsDoctor.measureTicks = 8;
            c.setScreen(null);
            net.evadeclient.util.FpsDoctor.start();
        });
        ctx.waitTicks(3 * 11 + 10);
        String check = ctx.computeOnClient(c -> {
            var mb = EvadeClient.modules.get("Motion Blur");
            double[] m = net.evadeclient.util.FpsDoctor.mediansForTest();
            boolean allTimed = m.length == 3 && java.util.Arrays.stream(m).allMatch(v -> v > 0);
            String r = net.evadeclient.util.FpsDoctor.running() + " " + allTimed + " " + mb.isEnabled() + " " + (c.screen instanceof net.evadeclient.gui.FpsDoctorScreen)
                    + " " + java.util.Arrays.toString(m);
            net.evadeclient.util.FpsDoctor.settleTicks = 20;
            net.evadeclient.util.FpsDoctor.measureTicks = 40;
            mb.setEnabled(false);
            // The card with a measured row, for the screenshot.
            net.evadeclient.util.FpsDoctor.addMeasuredForTest(new net.evadeclient.util.FpsDoctor.Finding("gc", "Java paused 9 times (240 ms) in 12 s",
                    "These pauses are the short freezes you feel. More memory in the Evade Launcher (Settings, Memory) makes them rarer.", true, null, null));
            c.setScreen(new net.evadeclient.gui.FpsDoctorScreen(null));
            return r;
        });
        ctx.waitTicks(8);
        ctx.takeScreenshot("best-fps-doctor");
        ctx.runOnClient(c -> { net.evadeclient.util.FpsDoctor.clearForTest(); c.setScreen(null); });
        check(known.equals("Frame rate capped at 30|true true true true") && check.startsWith("false true true true"),
                "FPS Doctor: a frame cap is listed with its fix, the fix shows in Settings history and undoes; Check my mods times Motion Blur off and on and leaves it on (" + known + " / " + check + ")");
    }

    /** Emoji search by meaning: ":sad" finds the crying faces, ":gg" the party ones; codes still come first. */
    private static void emojiWords(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var sad = net.evadeclient.chat.ChatScreenExtras.matches("sad");
            var gg = net.evadeclient.chat.ChatScreenExtras.matches("gg");
            var sk = net.evadeclient.chat.ChatScreenExtras.matches("sk");
            return sad.contains("\uD83D\uDE2D") + " " + sad.contains("\uD83D\uDE22") + " " + gg.contains("\uD83C\uDF89")
                    + " " + (!sk.isEmpty() && sk.get(0).equals("\uD83D\uDC80")) + " " + sad.size() + " " + gg.size();
        });
        check(r.startsWith("true true true true"), "Emoji search by meaning: :sad finds the crying faces, :gg the party ones, codes first (" + r + ")");
    }

    /** Compare profiles: what differs is listed; Take copies one value in, listed in Settings history and undoable. */
    private static void compareProfiles(ClientGameTestContext ctx) {
        String[] mineName = new String[1];
        String r = ctx.computeOnClient(c -> {
            var p = EvadeClient.profiles;
            var cfg = EvadeClient.config;
            mineName[0] = p.active();
            var zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
            var level = (net.evadeclient.setting.NumberSetting) zoom.getSettings().stream().filter(x -> x.getName().equals("Zoom Level")).findFirst().get();
            double l0 = level.get();
            cfg.save();
            if (p.exists("Compare Test")) p.delete("Compare Test");
            p.create("Compare Test");
            level.set(l0 + 6);
            cfg.save();
            p.switchTo(mineName[0]);
            boolean back = level.get() == l0;
            String theirs;
            try { theirs = java.nio.file.Files.readString(p.file("Compare Test"), java.nio.charset.StandardCharsets.UTF_8); } catch (Exception e) { return "read " + e; }
            var diffs = net.evadeclient.config.SettingsHistory.compare(cfg.current(), theirs);
            var z = diffs.stream().filter(d -> d.label().equals("Zoom Level")).findFirst().orElse(null);
            return back + " " + (z != null) + " " + diffs.size();
        });
        ctx.runOnClient(c -> { net.evadeclient.util.Notifications.clear(); net.evadeclient.gui.EvadeMenu.openProfilesForTest(); c.setScreen(new net.evadeclient.gui.EvadeMenu()); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("best-profiles-two");
        ctx.runOnClient(c -> { net.evadeclient.gui.EvadeMenu.openProfilesForTest(); net.evadeclient.gui.menu.ProfilesPage.compareNext = "Compare Test"; c.setScreen(new net.evadeclient.gui.EvadeMenu()); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("best-compare-profiles");
        String took = ctx.computeOnClient(c -> {
            c.setScreen(null);
            var p = EvadeClient.profiles;
            var cfg = EvadeClient.config;
            var zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
            var level = (net.evadeclient.setting.NumberSetting) zoom.getSettings().stream().filter(x -> x.getName().equals("Zoom Level")).findFirst().get();
            double l0 = level.get();
            String theirs;
            try { theirs = java.nio.file.Files.readString(p.file("Compare Test"), java.nio.charset.StandardCharsets.UTF_8); } catch (Exception e) { return "read " + e; }
            var z = net.evadeclient.config.SettingsHistory.compare(cfg.current(), theirs).stream().filter(d -> d.label().equals("Zoom Level")).findFirst().get();
            boolean taken = cfg.take(z) && level.get() == l0 + 6;
            var top = cfg.history.changes(p.active()).get(0);
            boolean listed = top.label().equals("Zoom Level");
            boolean undone = cfg.undo(top) && level.get() == l0;
            p.delete("Compare Test");
            return taken + " " + listed + " " + undone;
        });
        check(r.startsWith("true true") && took.equals("true true true"),
                "Compare profiles: a different Zoom Level is listed; Take copies it in, Settings history lists it and Undo puts it back (" + r + " / " + took + ")");
    }

    /**
     * FPS drop watch: a steady 140 that falls to 60 warns once, naming the setting changed just before (FPS Doctor
     * lists it with an Undo fix); a small dip, a drop still at the monitor's rate, and a second drop at once don't.
     */
    private static void fpsWatch(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var cfg = EvadeClient.config;
            var zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
            var scroll = (net.evadeclient.setting.BooleanSetting) zoom.getSettings().stream().filter(s -> s.getName().equals("Scroll To Zoom")).findFirst().get();
            boolean s0 = scroll.get();
            cfg.save();
            cfg.history.clearForTest();
            net.evadeclient.util.FpsDoctor.clearForTest();
            scroll.set(!s0);
            cfg.save();
            long now = System.currentTimeMillis();
            net.evadeclient.util.FpsWatch.resetCooldownForTest();
            boolean dip = net.evadeclient.util.FpsWatch.simulateForTest(140, 300, 110, 30, now, 60);
            boolean atMonitor = net.evadeclient.util.FpsWatch.simulateForTest(140, 300, 70, 30, now, 60);
            boolean drop = net.evadeclient.util.FpsWatch.simulateForTest(140, 300, 50, 30, now, 60);
            boolean again = net.evadeclient.util.FpsWatch.simulateForTest(140, 300, 50, 30, now + 1000, 60);
            var f = net.evadeclient.util.FpsDoctor.findings().stream().filter(x -> x.id().equals("drop")).findFirst().orElse(null);
            String toast = String.join(";", net.evadeclient.util.Notifications.snapshot());
            boolean undone = false;
            if (f != null) { net.evadeclient.util.FpsDoctor.fix(f); undone = scroll.get() == s0; }
            scroll.set(s0);
            cfg.save();
            net.evadeclient.util.FpsWatch.resetCooldownForTest();
            net.evadeclient.util.Notifications.clear();
            return dip + " " + atMonitor + " " + drop + " " + again + " " + (f != null) + " " + undone + " | " + toast;
        });
        check(r.startsWith("false false true false true true") && r.contains("Scroll To Zoom"),
                "FPS drop watch: 140 to 50 warns once and names the setting changed just before; FPS Doctor's fix undoes it; a dip or a rate still at the monitor's doesn't (" + r + ")");
    }

    /** HUD Only While: a widget set to "Holding A Weapon" shows with a sword out only; "Holding A Bow" with a bow. */
    private static void onlyWhile(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var fps = EvadeClient.modules.get(net.evadeclient.module.hud.FpsHud.class);
            var p = c.player;
            var keep = p.getMainHandItem().copy();
            String mode0 = fps.onlyWhile.get();
            fps.onlyWhile.set("Holding A Weapon");
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            boolean empty = fps.shouldShow();
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
            boolean sword = fps.shouldShow();
            fps.onlyWhile.set("Holding A Bow");
            boolean swordForBow = fps.shouldShow();
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
            boolean bow = fps.shouldShow();
            fps.onlyWhile.set("Always");
            boolean always = fps.shouldShow();
            fps.onlyWhile.set(mode0);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, keep);
            return empty + " " + sword + " " + swordForBow + " " + bow + " " + always;
        });
        check(r.equals("false true false true true"), "HUD Only While: Holding A Weapon shows with a sword only, Holding A Bow with a bow only (" + r + ")");
    }

    /** While You Were Away: missed mentions and requests come back as one toast after a minute away; a short break says nothing. */
    private static void awayRecap(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var A = net.evadeclient.util.AwayRecap.class;
            net.evadeclient.util.Notifications.clear();
            long t = 1_000_000;
            net.evadeclient.util.AwayRecap.focusForTest = false;
            net.evadeclient.util.AwayRecap.tickForTest(t);
            net.evadeclient.util.AwayRecap.note(net.evadeclient.util.AwayRecap.Kind.MENTION);
            net.evadeclient.util.AwayRecap.note(net.evadeclient.util.AwayRecap.Kind.MENTION);
            net.evadeclient.util.AwayRecap.note(net.evadeclient.util.AwayRecap.Kind.REQUEST);
            net.evadeclient.util.AwayRecap.focusForTest = true;
            net.evadeclient.util.AwayRecap.tickForTest(t + 90_000);
            String toast = String.join(";", net.evadeclient.util.Notifications.snapshot());
            net.evadeclient.util.Notifications.clear();
            // A short break (30 s) says nothing.
            net.evadeclient.util.AwayRecap.focusForTest = false;
            net.evadeclient.util.AwayRecap.tickForTest(t + 100_000);
            net.evadeclient.util.AwayRecap.note(net.evadeclient.util.AwayRecap.Kind.MENTION);
            net.evadeclient.util.AwayRecap.focusForTest = true;
            net.evadeclient.util.AwayRecap.tickForTest(t + 130_000);
            boolean quiet = net.evadeclient.util.Notifications.snapshot().isEmpty();
            // Nothing missed in focus: not counted.
            net.evadeclient.util.AwayRecap.note(net.evadeclient.util.AwayRecap.Kind.MENTION);
            net.evadeclient.util.AwayRecap.focusForTest = null;
            return toast + "|" + quiet;
        });
        check(r.contains("While you were away") && r.contains("2 mentions") && r.contains("1 request") && r.endsWith("|true"),
                "While You Were Away: 2 mentions and a request after 90 s away come back as one toast; 30 s away says nothing (" + r + ")");
    }
}
