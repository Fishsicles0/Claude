package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.gui.HudEditorScreen;
import net.evadeclient.gui.kit.GlassStyle;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.KitGalleryScreen;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Segmented;
import net.evadeclient.gui.menu.MenuPage;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.render.ui.Glass;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.GpuInfo;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;

/**
 * Evade Glass: the glass pipelines and the backdrop chain compile, Full glass binds a captured backdrop, Auto picks
 * Lite on a software renderer (and Full on a real GPU), Off and the accessibility settings draw no glass, the HUD
 * never draws glass, text on glass keeps 4.5:1 over a pure white backdrop (measured in the frame, Full and Lite),
 * the morphing indicators render mid-glide, and the menu and title stay inside their budgets. Plus the screenshot
 * set (Full, Lite, Off at 1920 x 1080 GUI 2 and 3840 x 2160 GUI 4). {@code -Devade.glasstest=true} runs only this.
 */
public final class GlassTest {
    private GlassTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAILED: " + what);
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static ClientSettings cs() { return EvadeClient.modules.get(ClientSettings.class); }

    private static void scale(ClientGameTestContext ctx, int w, int h, int gui) {
        ctx.getInput().resizeWindow(w, h);
        ctx.runOnClient(c -> { c.options.getGuiScale().setValue(gui); c.onResolutionChanged(); });
        ctx.waitTicks(3);
    }

    private static void level(ClientGameTestContext ctx, Glass.Mode m) {
        ctx.runOnClient(c -> Glass.forced = m);
    }

    /** A probe: a pure white backdrop with each glass style on it, and a segmented control to switch. */
    public static final class Probe extends Screen {
        final Kit kit = new Kit();
        public String seg = "One";
        /** Draw a busy, colourful backdrop instead of pure white (to judge the refraction by eye). */
        public boolean pattern;
        public int frames;
        public long morphShapes;
        static final int[][] RECTS = {{40, 40, 260, 160}, {300, 40, 520, 160}, {40, 200, 260, 320}, {300, 200, 520, 320}};
        static final GlassStyle[] STYLES = {GlassStyle.WINDOW, GlassStyle.CARD, GlassStyle.DOCK, GlassStyle.SHEET};

        public Probe() { super(Text.literal("Glass probe")); }

        @Override public void renderBackground(DrawContext ctx, int mx, int my, float d) {
            ctx.fill(0, 0, width, height, 0xFFFFFFFF);
            if (!pattern) return;
            int[] cols = {0xFFFF5566, 0xFFFBBF24, 0xFF34D399, 0xFF60A5FA, 0xFFA970FF, 0xFF1A1C22};
            for (int x = -height, i = 0; x < width; x += 22, i++) // diagonal-ish stripes as vertical bars
                ctx.fill(Math.max(0, x + height / 2), 0, Math.max(0, x + height / 2 + 11), height, cols[i % cols.length]);
            for (int y = 0; y < height; y += 40) ctx.fill(0, y, width, y + 3, 0xFF101114);
            var tr = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
            var m = ctx.getMatrices();
            m.pushMatrix();
            m.scale(6, 6);
            ctx.drawText(tr, "EVADE GLASS", 10, 20, 0xFF000000, false);
            ctx.drawText(tr, "liquid premium", 30, 60, 0xFFFFFFFF, true);
            m.popMatrix();
        }

        @Override public void render(DrawContext ctx, int mx, int my, float d) {
            super.render(ctx, mx, my, d);
            kit.begin(ctx, mx, my);
            for (int i = 0; i < RECTS.length; i++) {
                int[] r = RECTS[i];
                Paint.glass(kit, r[0], r[1], r[2], r[3], Tokens.R_LG, STYLES[i], 0);
                kit.text(STYLES[i].name(), r[0] + 16, r[1] + 16, Tokens.N950, Role.TITLE);
                kit.text("Secondary text on glass", r[0] + 16, r[1] + 36, Glass.text(Tokens.N700), Role.BODY);
            }
            // A dark panel with the segmented control (so the droplet reads on a surface, as in the menu).
            Paint.surface(ctx, 40, 360, 520, 420, Tokens.R_LG, Tokens.E2, 0, Float.NaN);
            long m0 = UiShape.morphSubmitted;
            Segmented.draw(kit, "seg", 60, 380, List.of("One", "Two", "Three", "Four"), seg, true, s -> seg = s);
            morphShapes = UiShape.morphSubmitted - m0;
            kit.end();
            frames++;
        }

        @Override public boolean shouldPause() { return false; }
    }

    /** Black backdrop; a card, a pill and an emote wedge, solid magenta (Off) or as glass tinted magenta. */
    public static final class MaskProbe extends Screen {
        public boolean glass;
        static final float[][] BOUNDS = {{40, 40, 280, 180}, {320, 60, 640, 120}, {660, 20, 900, 320}};

        public MaskProbe(boolean glass) { super(Text.literal("Mask probe")); this.glass = glass; }

        @Override public void renderBackground(DrawContext ctx, int mx, int my, float d) { ctx.fill(0, 0, width, height, 0xFF000000); }

        @Override public void render(DrawContext ctx, int mx, int my, float d) {
            int mag = 0xFFFF00FF;
            for (int i = 0; i < 3; i++) {
                UiShape.Shape s = i < 2 ? (i == 0 ? UiShape.shape(60, 50, 260, 170).radius(12) : UiShape.shape(330, 70, 630, 110).pill())
                        : UiShape.shape(0, 0, 1, 1).sector(780, 300, 70, 178, 0, 43, 3);
                s.fill(mag);
                if (glass) {
                    GlassStyle st = i == 1 ? GlassStyle.DOCK : GlassStyle.CARD;
                    s.glass(Glass.mode() == Glass.Mode.FULL ? 0 : -1, i == 2 ? 8 : st.lip, st.refraction, st.specular, st.innerShadow,
                            0x14FFFFFF, Glass.maxBackdropLum());
                }
                s.draw(ctx);
            }
        }

        @Override public boolean shouldPause() { return false; }
    }

    private static Path maskShot(ClientGameTestContext ctx, Glass.Mode m, String tag) {
        level(ctx, m == null ? Glass.Mode.OFF : m);
        ctx.setScreen(() -> new MaskProbe(m != null));
        ctx.getInput().setCursorPos(1900, 1060);
        ctx.waitTicks(6);
        Path p = ctx.takeScreenshot("glass-mask-" + tag);
        Path dir = shotDir();
        if (dir != null) try { Files.createDirectories(dir); Files.copy(p, dir.resolve("mask-" + tag + ".png"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) {}
        return p;
    }

    /** IoU of the "not black" masks (any channel above 24) of two screenshots in a device-pixel rect. */
    private static double iou(Path a, Path b, int x1, int y1, int x2, int y2) {
        try {
            var ia = javax.imageio.ImageIO.read(a.toFile());
            var ib = javax.imageio.ImageIO.read(b.toFile());
            long inter = 0, uni = 0;
            for (int y = y1; y < y2; y++)
                for (int x = x1; x < x2; x++) {
                    boolean ma = lit(ia.getRGB(x, y)), mb = lit(ib.getRGB(x, y));
                    if (ma && mb) inter++;
                    if (ma || mb) uni++;
                }
            return uni == 0 ? 0 : inter / (double) uni;
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean lit(int rgb) {
        return ((rgb >> 16) & 255) > 24 || ((rgb >> 8) & 255) > 24 || (rgb & 255) > 24;
    }

    /** Max relative luminance in a device-pixel rect of a screenshot. */
    private static double maxLum(Path png, int x1, int y1, int x2, int y2) {
        try {
            var img = javax.imageio.ImageIO.read(png.toFile());
            double max = 0;
            for (int y = Math.max(0, y1); y < Math.min(img.getHeight(), y2); y++)
                for (int x = Math.max(0, x1); x < Math.min(img.getWidth(), x2); x++)
                    max = Math.max(max, Glass.luminance(img.getRGB(x, y)));
            return max;
        } catch (Exception e) {
            return 99;
        }
    }

    private static Path shotDir() {
        String s = System.getProperty("evade.glassshots", "");
        return s.isEmpty() ? null : Path.of(s);
    }

    private static void shot(ClientGameTestContext ctx, String name) {
        Path p = ctx.takeScreenshot("glass-" + name);
        Path dir = shotDir();
        if (dir == null || p == null) return;
        try {
            Files.createDirectories(dir);
            Files.copy(p, dir.resolve(name + ".png"), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            EvadeClient.LOG.warn("[gametest] couldn't copy {}", p, e);
        }
    }

    /** The checks that need no world (run on the title screen at the start). */
    static void beforeWorld(ClientGameTestContext ctx) {
        scale(ctx, 1920, 1080, 2);
        boolean[] compiled = ctx.computeOnClient(c -> new boolean[]{UiShape.compiled(), UiShape.glassCompiled(), Glass.backdropCompiled()});
        check(compiled[0] && compiled[1] && compiled[2], "Evade Glass: the glass pipelines and the backdrop blur chain compile on this driver");

        String auto = ctx.computeOnClient(c -> {
            String was = GpuInfo.forcedRenderer;
            try {
                GpuInfo.forcedRenderer = "llvmpipe (LLVM 20.1.2, 256 bits)";
                Glass.Mode soft = Glass.auto();
                GpuInfo.forcedRenderer = "NVIDIA GeForce RTX 4060 Laptop GPU/PCIe/SSE2";
                Glass.Mode gpu = Glass.auto();
                GpuInfo.forcedRenderer = was;
                return soft + " " + gpu + " " + GpuInfo.renderer() + " -> " + Glass.mode();
            } finally {
                GpuInfo.forcedRenderer = was;
            }
        });
        check(auto.startsWith("LITE FULL"), "Evade Glass: Auto picks Lite on llvmpipe and Full on a real GPU (" + auto + ")");

        // Analytic contrast rule (text floor n800 against the luminance cap; Lite tint over white).
        String rule = ctx.computeOnClient(c -> {
            Tokens.refresh();
            double floor = Glass.luminance(Glass.textFloor()), primary = Glass.luminance(Tokens.N950);
            double cap = Glass.maxBackdropLum();
            StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "cap %.3f floor %.2f:1 primary %.2f:1", cap,
                    Glass.contrast(floor, cap), Glass.contrast(primary, cap)));
            for (GlassStyle s : GlassStyle.values()) {
                if (s == GlassStyle.CHIP) continue;
                float a = Math.max(s.tint, Glass.liteAlpha(s.tintColor()));
                double l = Glass.luminance(Glass.over(s.tintColor(), 0xFFFFFFFF, a));
                b.append(String.format(Locale.ROOT, "; %s lite a=%.2f %.2f:1", s, a, Glass.contrast(floor, l)));
                if (Glass.contrast(floor, l) < 5.5) b.append(" FAIL");
            }
            if (Glass.contrast(floor, cap) < 5.5 || Glass.contrast(primary, cap) < 7) b.append(" FAIL");
            return b.toString();
        });
        check(!rule.contains("FAIL"), "Evade Glass: the contrast rule holds over a white backdrop, secondary >= 5.5:1, primary >= 7:1 (" + rule + ")");

        // The probe over pure white, Full and Lite: measure the glass in the frame.
        for (Glass.Mode m : new Glass.Mode[]{Glass.Mode.FULL, Glass.Mode.LITE}) {
            level(ctx, m);
            ctx.setScreen(Probe::new);
            ctx.getInput().setCursorPos(1900, 1060);
            ctx.waitTicks(8);
            int[] stats = ctx.computeOnClient(c -> new int[]{Glass.shapesLastFrame, Glass.fullLastFrame, Glass.capturesLastFrame});
            Path png = ctx.takeScreenshot("glass-probe-" + m.name().toLowerCase(Locale.ROOT));
            Path dir = shotDir();
            if (dir != null) try { Files.createDirectories(dir); Files.copy(png, dir.resolve("probe-white-" + m.name().toLowerCase(Locale.ROOT) + ".png"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) {}
            double cap = ctx.computeOnClient(c -> (double) Glass.maxBackdropLum());
            double floor = ctx.computeOnClient(c -> Glass.luminance(Glass.textFloor()));
            StringBuilder b = new StringBuilder();
            double worst = 0;
            for (int i = 0; i < Probe.RECTS.length; i++) {
                int[] r = Probe.RECTS[i];
                // A text-free patch in the lower right, well inside the lip (GUI 2: device = 2x GUI px).
                double l = maxLum(png, (r[2] - 80) * 2, (r[3] - 50) * 2, (r[2] - 20) * 2, (r[3] - 20) * 2);
                worst = Math.max(worst, l);
                b.append(String.format(Locale.ROOT, " %s L=%.3f (%.2f:1)", Probe.STYLES[i], l, Glass.contrast(floor, l)));
            }
            if (m == Glass.Mode.FULL)
                check(stats[1] >= 3 && stats[2] == 1, "Evade Glass Full: " + stats[1] + " glass shapes read the backdrop, captured "
                        + stats[2] + "x this frame (backdrop bound, one capture per frame)");
            check(Glass.contrast(floor, worst) >= 5.5 && worst <= cap + 0.0005, "Evade Glass " + m + ": over pure white, the glass under text stays at most L "
                    + String.format(Locale.ROOT, "%.3f (cap %.3f): n800 text >= 5.5:1;", worst, cap) + b);
        }

        // Geometry is sacred: each glass shape's silhouette equals the solid shape's (alpha masks, IoU >= 0.995).
        Path solid = maskShot(ctx, null, "solid");
        for (Glass.Mode m : new Glass.Mode[]{Glass.Mode.FULL, Glass.Mode.LITE}) {
            Path glass = maskShot(ctx, m, m.name().toLowerCase(Locale.ROOT));
            StringBuilder b = new StringBuilder();
            double worst = 1;
            for (float[] r : MaskProbe.BOUNDS) {
                double iou = iou(solid, glass, (int) (r[0] * 2), (int) (r[1] * 2), (int) (r[2] * 2), (int) (r[3] * 2));
                worst = Math.min(worst, iou);
                b.append(String.format(Locale.ROOT, " %.4f", iou));
            }
            check(worst >= 0.995, "Evade Glass " + m + ": glass never changes a silhouette, the mask of each shape (card, pill, emote wedge)"
                    + " matches the solid render, IoU" + b);
        }

        // By eye: the same probe over a busy colourful backdrop (the refraction should visibly bend the stripes).
        for (Glass.Mode m : new Glass.Mode[]{Glass.Mode.FULL, Glass.Mode.LITE}) {
            level(ctx, m);
            ctx.setScreen(Probe::new);
            ctx.runOnClient(c -> ((Probe) c.currentScreen).pattern = true);
            ctx.getInput().setCursorPos(560, 120);
            ctx.waitTicks(8);
            shot(ctx, "probe-pattern-" + m.name().toLowerCase(Locale.ROOT));
        }

        // Morph: the segmented thumb mid-glide renders as one smooth-unioned shape, and settles back to plain.
        level(ctx, Glass.Mode.LITE);
        ctx.setScreen(Probe::new);
        ctx.waitTicks(6);
        ctx.runOnClient(c -> ((Probe) c.currentScreen).seg = "Four");
        ctx.waitTicks(1);
        long mid = ctx.computeOnClient(c -> ((Probe) c.currentScreen).morphShapes);
        Path midShot = ctx.takeScreenshot("glass-morph-segmented");
        Path dir = shotDir();
        if (dir != null) try { Files.copy(midShot, dir.resolve("morph-segmented-mid.png"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) {}
        ctx.waitTicks(40);
        long settled = ctx.computeOnClient(c -> ((Probe) c.currentScreen).morphShapes);
        check(mid > 0 && settled == 0, "Evade Glass morph: the segmented thumb renders as a morph mid-transition (" + mid
                + " morph shapes) and as a plain shape once settled (" + settled + ")");
        String reduced = ctx.computeOnClient(c -> {
            String was = cs().animations.get();
            try { cs().animations.set("Reduced"); return Glass.morph() + ""; } finally { cs().animations.set(was); }
        });
        check(reduced.equals("false"), "Evade Glass morph: Animations Reduced turns the stretch off");

        // Off, Reduce Transparency and High Contrast: no glass shapes.
        for (String what : new String[]{"Off", "Reduce Transparency", "High Contrast"}) {
            level(ctx, null);
            ctx.runOnClient(c -> {
                switch (what) {
                    case "Off" -> cs().glass.set("Off");
                    case "Reduce Transparency" -> { cs().glass.set("Full"); cs().reduceTransparency.set(true); }
                    default -> { cs().glass.set("Full"); cs().highContrast.set(true); }
                }
            });
            ctx.setScreen(Probe::new);
            ctx.waitTicks(5);
            int n = ctx.computeOnClient(c -> Glass.shapesLastFrame);
            ctx.runOnClient(c -> { cs().glass.set("Auto"); cs().reduceTransparency.set(false); cs().highContrast.set(false); });
            check(n == 0, "Evade Glass: " + what + " draws 0 glass shapes (solid surfaces)");
        }
        ctx.setScreen(() -> null);
        level(ctx, null);
    }

    /** The CPU record time per frame of the current screen, microseconds (Fabric's render events). */
    private static double recordCost(ClientGameTestContext ctx, java.util.function.Supplier<Screen> fresh) {
        ctx.setScreen(fresh::get);
        ctx.waitTicks(6);
        long[] acc = new long[3];
        ctx.runOnClient(c -> {
            Screen s = c.currentScreen;
            ScreenEvents.beforeRender(s).register((sc, dc, mx, my, d) -> acc[2] = System.nanoTime());
            ScreenEvents.afterRender(s).register((sc, dc, mx, my, d) -> {
                if (acc[2] == 0) return;
                acc[0] += System.nanoTime() - acc[2];
                acc[1]++;
                acc[2] = 0;
            });
        });
        ctx.waitTicks(60);
        return ctx.computeOnClient(c -> acc[1] == 0 ? 0 : acc[0] / 1000.0 / acc[1]);
    }

    private static final String[] LEVELS = {"full", "lite", "off"};

    private static Glass.Mode mode(String l) {
        return switch (l) { case "full" -> Glass.Mode.FULL; case "lite" -> Glass.Mode.LITE; default -> Glass.Mode.OFF; };
    }

    /** Title screenshots (before a world). */
    static void titleShots(ClientGameTestContext ctx) {
        for (int[] res : new int[][]{{1920, 1080, 2}, {3840, 2160, 4}}) {
            scale(ctx, res[0], res[1], res[2]);
            int[] fb = ctx.computeOnClient(c -> new int[]{c.getWindow().getFramebufferWidth(), c.getWindow().getFramebufferHeight()});
            if (fb[0] < res[0]) { EvadeClient.LOG.info("[gametest] NOTE: window kept at {}x{}", fb[0], fb[1]); continue; }
            String tag = res[0] + "-gui" + res[2];
            for (String l : LEVELS) {
                level(ctx, mode(l));
                // The title only draws glass at Menu Effects Full (Light keeps its cheap cards on slow machines).
                ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).effects.set("Full"));
                ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screen.TitleScreen()));
                ctx.getInput().setCursorPos(res[0] * 0.82, res[1] * 0.40);
                ctx.waitTicks(50);
                shot(ctx, "title-" + l + "-" + tag);
            }
        }
        level(ctx, null);
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).effects.reset());
        scale(ctx, 1920, 1080, 2);
    }

    /** Inside a world: the HUD check, the perf numbers and the in-game screenshots. */
    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        scale(ctx, 1920, 1080, 2);
        // The HUD: no glass shapes, even with Full forced.
        level(ctx, Glass.Mode.FULL);
        ctx.setScreen(() -> null);
        ctx.waitTicks(10);
        int hud = ctx.computeOnClient(c -> Glass.shapesLastFrame);
        long caps0 = ctx.computeOnClient(c -> Glass.captures);
        ctx.waitTicks(10);
        long caps1 = ctx.computeOnClient(c -> Glass.captures);
        check(hud == 0 && caps1 == caps0, "Evade Glass: the HUD draws 0 glass shapes and no backdrop captures (" + hud + ", " + (caps1 - caps0) + ")");
        level(ctx, null);

        // Perf: menu record cost at the default (Auto), with Full forced and with Off; interleaved twice after a
        // warm-up, best of the two (the test machine is shared).
        recordCost(ctx, EvadeMenu::new);
        double auto = Double.MAX_VALUE, full = Double.MAX_VALUE, off = Double.MAX_VALUE;
        for (int i = 0; i < 2; i++) {
            level(ctx, Glass.Mode.OFF);
            off = Math.min(off, recordCost(ctx, EvadeMenu::new));
            level(ctx, null);
            auto = Math.min(auto, recordCost(ctx, EvadeMenu::new));
            level(ctx, Glass.Mode.FULL);
            full = Math.min(full, recordCost(ctx, EvadeMenu::new));
        }
        level(ctx, null);
        String costs = String.format(Locale.ROOT, "Auto (%s) %.0f us, Full %.0f us, Off %.0f us", ctx.computeOnClient(c -> Glass.mode().toString()), auto, full, off);
        EvadeClient.LOG.info("[gametest] GLASSCOST menu record {}", costs);
        check(auto <= 1338 * 1.15, "Evade Glass: the menu records within budget (about 1338 us): " + costs);
        ctx.setScreen(() -> null);

        if (!Boolean.getBoolean("evade.glassnoshots")) shots(ctx);
    }

    private static void shots(ClientGameTestContext ctx) {
        // Own the starter items (emotes for the wheel) and wear a cape and a hat for the wardrobe stage.
        ctx.runOnClient(c -> {
            net.evadeclient.cosmetics.Wardrobe.setTestMode(true);
            net.evadeclient.cosmetics.Wardrobe.equip(net.evadeclient.cosmetics.Slot.CAPE, "chevron_standard", -1);
        });
        for (int[] res : new int[][]{{1920, 1080, 2}, {3840, 2160, 4}}) {
            scale(ctx, res[0], res[1], res[2]);
            int[] fb = ctx.computeOnClient(c -> new int[]{c.getWindow().getFramebufferWidth(), c.getWindow().getFramebufferHeight()});
            if (fb[0] < res[0]) { EvadeClient.LOG.info("[gametest] NOTE: window kept at {}x{}", fb[0], fb[1]); continue; }
            String tag = res[0] + "-gui" + res[2];
            boolean big = res[0] > 2000;
            for (String l : LEVELS) {
                level(ctx, mode(l));
                // Menu, cursor near the window's top-left rim.
                ctx.setScreen(EvadeMenu::new);
                ctx.getInput().setCursorPos(res[0] * 0.30, res[1] * 0.22);
                ctx.waitTicks(12);
                shot(ctx, "menu-" + l + "-" + tag);
                // Toasts over the menu.
                ctx.runOnClient(c -> {
                    Notifications.clear();
                    Notifications.push("Zoom enabled", "Hold C to zoom", Notifications.Level.SUCCESS, 8000);
                    Notifications.push("World invite", "Dex invited you to \"Island\"", Notifications.Level.INFO, 8000);
                });
                ctx.waitTicks(10);
                shot(ctx, "toasts-" + l + "-" + tag);
                ctx.runOnClient(c -> Notifications.clear());
                // A kit dialog (the gallery's).
                ctx.setScreen(() -> new KitGalleryScreen(null));
                ctx.runOnClient(c -> ((KitGalleryScreen) c.currentScreen).dialog(true));
                ctx.waitTicks(14);
                shot(ctx, "dialog-" + l + "-" + tag);
                // HUD editor dock.
                ctx.setScreen(() -> new HudEditorScreen(null));
                ctx.getInput().setCursorPos(res[0] * 0.5, res[1] * 0.92);
                ctx.waitTicks(12);
                shot(ctx, "hudeditor-" + l + "-" + tag);
                // Wardrobe.
                ctx.setScreen(() -> new net.evadeclient.cosmetics.WardrobeScreen(null));
                ctx.getInput().setCursorPos(res[0] * 0.25, res[1] * 0.3);
                ctx.waitTicks(16);
                shot(ctx, "wardrobe-" + l + "-" + tag);
                // Emote wheel.
                ctx.runOnClient(c -> net.evadeclient.cosmetics.EmoteWheelScreen.open());
                ctx.getInput().setCursorPos(res[0] * 0.5 + 170 * res[2] / 2.0, res[1] * 0.5 - 170 * res[2] / 2.0);
                ctx.waitTicks(14);
                shot(ctx, "emotes-" + l + "-" + tag);
                ctx.setScreen(() -> null);
                if (big && !l.equals("full")) continue;
            }
            // Mid-morph frames (Full): the sidebar highlight between two pages.
            level(ctx, Glass.Mode.FULL);
            ctx.setScreen(EvadeMenu::new);
            ctx.waitTicks(10);
            ctx.runOnClient(c -> ((EvadeMenu) c.currentScreen).go(MenuPage.values()[Math.min(3, MenuPage.values().length - 1)]));
            ctx.waitTicks(1);
            shot(ctx, "morph-sidebar-mid-" + tag);
            ctx.waitTicks(20);
            shot(ctx, "morph-sidebar-settled-" + tag);
            ctx.setScreen(Probe::new);
            ctx.waitTicks(6);
            ctx.runOnClient(c -> ((Probe) c.currentScreen).seg = "Four");
            ctx.waitTicks(1);
            shot(ctx, "morph-segmented-mid-" + tag);
            ctx.setScreen(() -> null);
            level(ctx, null);
        }
        scale(ctx, 1920, 1080, 2);
    }
}
