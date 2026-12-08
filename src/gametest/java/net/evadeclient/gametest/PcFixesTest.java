package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.gui.EvadeTitleScreen;
import net.evadeclient.gui.title.TitleButton;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The bugs found play-testing 3.5.1 on a real PC (Radeon 780M laptop, Dec 2026), driven with real key and mouse
 * input where the bug was about input. -Devade.pcfixesonly=true runs only these.
 */
public final class PcFixesTest {
    private PcFixesTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    /** The checks that need a world (and its title screen afterwards). */
    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (Boolean.getBoolean("evade.pcfixes.alloc")) allocation(ctx, sp);
        menuSearchKeys(ctx);
        hudOffScoreboard(ctx, sp);
        benchmarkLabels(ctx);
        pauseMenuButton(ctx);
    }

    /** The pause menu has an Evade Menu button (Right Shift was the only way in). */
    private static void pauseMenuButton(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
        ctx.waitTicks(3);
        String r = ctx.computeOnClient(c -> {
            for (var b : net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(c.screen))
                if (b.getMessage().getString().equals("Evade Menu")) {
                    b.onClick(new net.minecraft.client.input.MouseButtonEvent(b.getX() + 2, b.getY() + 2,
                            new net.minecraft.client.input.MouseButtonInfo(0, 0)), false);
                    return c.screen == null ? "null" : c.screen.getClass().getSimpleName();
                }
            return "no button";
        });
        check(r.equals("EvadeMenu"), "Pause menu: an Evade Menu button opens the Evade menu (" + r + ")");
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    /** After the world has closed: the title screen we came back to. */
    static void afterWorld(ClientGameTestContext ctx) {
        // The Evade title screen (the full run turns it off early): on for these, then as it was.
        boolean was = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).isEnabled());
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(true);
            if (!(c.screen instanceof EvadeTitleScreen)) c.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
        });
        ctx.waitTicks(5);
        titleWardrobeAfterWorld(ctx);
        hudLayoutFromTitle(ctx);
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).setEnabled(was);
            c.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
        });
        ctx.waitTicks(5);
    }

    // ------------------------------------------------------------------ 1. menu search keys

    private static String search(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> c.screen instanceof EvadeMenu m ? m.search() : "<closed>");
    }

    private static void menuSearchKeys(ClientGameTestContext ctx) {
        ctx.setScreen(EvadeMenu::new);
        ctx.waitTicks(6);
        ctx.runOnClient(c -> EvadeMenu.openAllForTest());
        ctx.waitTicks(4);
        // Type without clicking the box first (typing on the list goes to the search).
        ctx.getInput().typeChars("zoom");
        ctx.waitTicks(2);
        String typed = search(ctx);
        ctx.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        ctx.waitTicks(2);
        String back = search(ctx);
        check("zoom".equals(typed) && "zoo".equals(back), "Search box: Backspace deletes a letter (" + typed + " -> " + back + ")");

        ctx.getInput().holdControl();
        ctx.getInput().pressKey(InputConstants.KEY_A);
        ctx.getInput().releaseControl();
        ctx.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        ctx.waitTicks(2);
        String all = search(ctx);
        check(all.isEmpty(), "Search box: Ctrl+A then Backspace clears it ('" + all + "')");

        ctx.getInput().typeChars("fps");
        ctx.getInput().holdControl();
        ctx.getInput().pressKey(InputConstants.KEY_A);
        ctx.getInput().releaseControl();
        ctx.getInput().typeChars("zo");
        ctx.waitTicks(2);
        String replaced = search(ctx);
        check("zo".equals(replaced), "Search box: typing after Ctrl+A replaces the text ('" + replaced + "')");

        // Ctrl+F with text already there selects it, so typing starts a new search.
        ctx.getInput().holdControl();
        ctx.getInput().pressKey(InputConstants.KEY_F);
        ctx.getInput().releaseControl();
        ctx.getInput().typeChars("sprint");
        ctx.waitTicks(2);
        String ctrlF = search(ctx);
        check("sprint".equals(ctrlF), "Search box: Ctrl+F then typing starts a new search ('" + ctrlF + "')");

        // With the box unfocused (a click on the list), Backspace still edits the search.
        ctx.runOnClient(c -> ((EvadeMenu) c.screen).kit().focus(null, false));
        ctx.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        ctx.waitTicks(2);
        String unf = search(ctx);
        check("sprin".equals(unf), "Search box: Backspace works after the box lost focus ('" + unf + "')");

        // The x clears it (a real click on it).
        double[] x = ctx.computeOnClient(c -> {
            EvadeMenu m = (EvadeMenu) c.screen;
            var h = m.kit().hitForTest(EvadeMenu.SEARCH + "#clear");
            double s = c.getWindow().getGuiScale() * m.viewScaleForTest();
            return h == null ? new double[]{-1, -1} : new double[]{(h.x1() + h.x2()) / 2.0 * s, (h.y1() + h.y2()) / 2.0 * s};
        });
        ctx.getInput().setCursorPos(x[0], x[1]);
        ctx.waitTicks(2);
        ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(2);
        String cleared = search(ctx);
        check(x[0] >= 0 && cleared.isEmpty(), "Search box: the × button clears it ('" + cleared + "' at " + x[0] + "," + x[1] + ")");
        ctx.getInput().setCursorPos(2, 2);
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }

    // ------------------------------------------------------------------ 2. title Wardrobe after a world

    private static void titleWardrobeAfterWorld(ClientGameTestContext ctx) {
        ctx.waitTicks(40); // the title's short fade
        double[] at = ctx.computeOnClient(c -> {
            if (!(c.screen instanceof EvadeTitleScreen t)) return new double[]{-2, -2};
            double s = c.getWindow().getGuiScale() * t.zoomForTest();
            for (var w : t.children())
                if (w instanceof TitleButton b && b.getMessage().getString().equals("Wardrobe") && b.visible)
                    return new double[]{(b.getX() + b.getWidth() / 2.0) * s, (b.getY() + b.getHeight() / 2.0) * s};
            return new double[]{-1, -1};
        });
        String screen0 = ctx.computeOnClient(c -> String.valueOf(c.screen == null ? null : c.screen.getClass().getSimpleName()));
        if (at[0] < 0) { check(false, "Title Wardrobe button after a world: no button on " + screen0 + " (" + at[0] + ")"); return; }
        ctx.getInput().setCursorPos(at[0], at[1]);
        ctx.waitTicks(3);
        ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(5);
        String screen = ctx.computeOnClient(c -> c.screen == null ? "null" : c.screen.getClass().getSimpleName());
        check(screen.equals("WardrobeScreen"), "Title Wardrobe button works after leaving a world (" + screen0 + " -> " + screen + ")");
        ctx.getInput().setCursorPos(2, 2);
        ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
        ctx.waitTicks(5);
    }

    // ------------------------------------------------------------------ 5. HUD widgets off the server's sidebar

    private static void hudOffScoreboard(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("scoreboard objectives add evadeT dummy \"EvadeCraft\"");
        server.runCommand("scoreboard objectives setdisplay sidebar evadeT");
        String[] lines = {"Rank:Member", "Coins:1240", "Kills:12", "Deaths:3", "Level:7", "Online:190", "Mode:Hub", "play.example.net"};
        for (int i = 0; i < lines.length; i++) server.runCommand("scoreboard players set " + lines[i] + " evadeT " + (lines.length - i));
        ctx.getInput().resizeWindow(1389, 868);
        ctx.runOnClient(c -> {
            c.options.guiScale().set(3);
            c.resizeDisplay();
            var ks = EvadeClient.modules.get(net.evadeclient.module.hud.KeystrokesHud.class);
            ks.setEnabled(true);
        });
        ctx.waitTicks(5);
        // Keystrokes on the right edge, at the sidebar's own height (where it sat on top of it on the server).
        ctx.runOnClient(c -> {
            var ks = EvadeClient.modules.get(net.evadeclient.module.hud.KeystrokesHud.class);
            int[] o = EvadeClient.modules.get(net.evadeclient.module.visuals.Scoreboard.class).flowObstacle();
            ks.x = -4;
            ks.y = o == null ? 160 : o[1] + 4;
            net.evadeclient.hud.HudFlow.invalidate();
        });
        ctx.waitTicks(10);
        String r = ctx.computeOnClient(c -> {
            var ks = EvadeClient.modules.get(net.evadeclient.module.hud.KeystrokesHud.class);
            int[] o = EvadeClient.modules.get(net.evadeclient.module.visuals.Scoreboard.class).flowObstacle();
            if (o == null) return "no sidebar";
            float k = net.evadeclient.hud.Hud.scale();
            int sw = Math.round(c.getWindow().getGuiScaledWidth() / k), sh = Math.round(c.getWindow().getGuiScaledHeight() / k);
            int x = ks.resolveX(sw) + ks.flowDx, y = ks.resolveY(sh) + ks.flowDy, w = ks.scaledWidth(), h = ks.scaledHeight();
            boolean overlap = x < o[0] + o[2] && o[0] < x + w && y < o[1] + o[3] && o[1] < y + h;
            return (overlap ? "OVERLAP " : "clear ") + x + "," + y + " " + w + "x" + h + " vs sidebar " + o[0] + "," + o[1] + " " + o[2] + "x" + o[3];
        });
        ctx.takeScreenshot("pcfix-hud-scoreboard");
        check(r.startsWith("clear"), "HUD: Keystrokes moves off the server's sidebar at 1389x868, GUI 3 (" + r + ")");
        ctx.runOnClient(c -> {
            var ks = EvadeClient.modules.get(net.evadeclient.module.hud.KeystrokesHud.class);
            for (var st : ks.getSettings()) st.reset();
            ks.setEnabled(false);
        });
        server.runCommand("scoreboard objectives remove evadeT");
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { c.options.guiScale().set(2); c.resizeDisplay(); });
        ctx.waitTicks(3);
    }

    // ------------------------------------------------------------------ 7. Benchmark scene

    private static void benchmarkLabels(ClientGameTestContext ctx) {
        String h = net.evadeclient.util.BenchmarkScene.parseHistory("2026-12-07 18:02  avg 94.3  1%low 61.0  0.1%low 40.2  min 30.0  frames 5000  (x)");
        check("Last run 12-07: 94 FPS average, 61 1% low".equals(h), "Benchmark scene: the last run is read back from bench.txt (" + h + ")");
        boolean names = net.evadeclient.util.BenchmarkScene.isSceneName("Evade Benchmark") && net.evadeclient.util.BenchmarkScene.isSceneName("Evade Benchmark (7)")
                && !net.evadeclient.util.BenchmarkScene.isSceneName("Evade Benchmark copy") && !net.evadeclient.util.BenchmarkScene.isSceneName("My world");
        check(names, "Benchmark scene: only its own world folders are cleaned up");
        String label = ctx.computeOnClient(c -> net.evadeclient.util.BenchmarkScene.status());
        check(!label.contains("Not run yet"), "Benchmark scene: the row offers a run, never \"Not run yet\" (" + label + ")");
        // In a world, the first click arms it, it doesn't leave the world.
        String armed = ctx.computeOnClient(c -> { net.evadeclient.util.BenchmarkScene.clickFromMenu(); return net.evadeclient.util.BenchmarkScene.status() + "|" + net.evadeclient.util.BenchmarkScene.running(); });
        check(armed.startsWith("Click again") && armed.endsWith("false"), "Benchmark scene: a click in a world asks for a second click first (" + armed + ")");
        ctx.waitTicks(1);
    }

    // ------------------------------------------------------------------ 6. HUD layout from the title screen

    private static void hudLayoutFromTitle(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> c.setScreen(new net.evadeclient.gui.HudEditorScreen(c.screen)));
        ctx.waitTicks(10);
        String s = ctx.computeOnClient(c -> c.screen == null ? "null" : c.screen.getClass().getSimpleName() + "/" + (c.level == null));
        ctx.takeScreenshot("pcfix-hud-layout-no-world");
        check(s.equals("HudEditorScreen/true"), "HUD layout opens from the title screen with a backdrop and a hint (" + s + ")");
        ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
        ctx.waitTicks(3);
    }

    // ------------------------------------------------------------------ 11. memory churn (profiling aid)

    /** Bytes allocated by every live thread so far (HotSpot). */
    private static long allocatedNow() {
        var mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long sum = 0;
        for (long id : mx.getAllThreadIds()) { long b = mx.getThreadAllocatedBytes(id); if (b > 0) sum += b; }
        return sum;
    }

    /** MB/s allocated while standing in a world with the default HUD (logged; -Devade.pcfixes.alloc=true). */
    private static double allocation(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.setScreen(() -> null);
        measure(ctx, "default modules");
        ctx.runOnClient(c -> {
            for (Class<? extends net.evadeclient.module.Module> m : java.util.List.of(net.evadeclient.module.hud.FpsHud.class, net.evadeclient.module.hud.KeystrokesHud.class,
                    net.evadeclient.module.hud.CpsHud.class, net.evadeclient.module.hud.CoordsHud.class, net.evadeclient.module.hud.PotionHud.class,
                    net.evadeclient.module.hud.PingHud.class, net.evadeclient.module.hud.ComboHud.class, net.evadeclient.module.hud.ReachHud.class,
                    net.evadeclient.module.hud.InventoryHud.class, net.evadeclient.module.hud.CompassHud.class, net.evadeclient.module.hud.ServerHud.class))
                EvadeClient.modules.get(m).setEnabled(true);
        });
        measure(ctx, "11 common HUD widgets on");
        ctx.runOnClient(c -> { for (var m : EvadeClient.modules.hudElements()) m.setEnabled(false); });
        return measure(ctx, "every HUD widget off");
    }

    private static double measure(ClientGameTestContext ctx, String what) {
        ctx.waitTicks(100);
        long a0 = allocatedNow(), t0 = System.nanoTime();
        ctx.waitTicks(200);
        long a1 = allocatedNow(), t1 = System.nanoTime();
        double mbs = (a1 - a0) / 1e6 / ((t1 - t0) / 1e9);
        EvadeClient.LOG.info("[gametest] ALLOC: {} MB/s standing in a world, {} ({} FPS)", String.format(java.util.Locale.ROOT, "%.1f", mbs), what,
                ctx.computeOnClient(c -> c.getFps()));
        return mbs;
    }
}
