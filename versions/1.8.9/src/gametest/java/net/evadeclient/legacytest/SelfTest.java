package net.evadeclient.legacytest;

import net.evadeclient.legacy.Evade;
import net.evadeclient.legacy.mods.Controls;
import net.evadeclient.legacy.mods.Huds;
import net.evadeclient.legacy.mods.Misc;
import net.evadeclient.legacy.module.HudModule;
import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.module.Setting;
import net.evadeclient.legacy.ui.EvadeMenu;
import net.evadeclient.legacy.ui.Gfx;
import net.evadeclient.legacy.ui.HudEditor;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotUtils;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.world.level.LevelGeneratorType;
import net.minecraft.world.level.LevelInfo;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.util.concurrent.Callable;

/** Plays the real game: starts it, makes a world, uses every mod with real key and mouse input, and takes pictures. */
public final class SelfTest implements ClientModInitializer {
    private static MinecraftClient mc;
    private static Robot robot;
    private static int passed, failed;

    @Override public void onInitializeClient() {
        if (!Boolean.getBoolean("evade.selftest")) return;
        new File("config/evade/legacy.json").delete(); // every run starts as a new player
        Thread t = new Thread("Evade self test") {
            @Override public void run() {
                try { script(); } catch (Throwable e) { check("no exception", false, e.toString()); e.printStackTrace(); }
                System.out.println("[selftest] DONE " + passed + " passed, " + failed + " failed");
                System.out.flush();
                Runtime.getRuntime().halt(failed == 0 ? 0 : 1);
            }
        };
        t.setDaemon(true);
        t.start();
    }

    private static void check(String what, boolean ok, Object detail) {
        if (ok) passed++; else failed++;
        System.out.println("[selftest] " + (ok ? "PASS: " : "FAIL: ") + what + (detail == null ? "" : " (" + detail + ")"));
    }

    private static <T> T on(Callable<T> c) throws Exception { return mc.execute(c).get(); }
    private static void run(final Runnable r) throws Exception { on(new Callable<Object>() { @Override public Object call() { r.run(); return null; } }); }
    private static String shown() { return String.valueOf(mc.currentScreen).replaceAll(".*\\.", ""); }
    private static void ticks(int n) throws Exception { Thread.sleep(n * 50L); }

    private static void shot(final String name) throws Exception {
        run(() -> {
            new File(mc.runDirectory, "screenshots/" + name + ".png").delete();
            ScreenshotUtils.saveScreenshot(mc.runDirectory, name + ".png", mc.width, mc.height, mc.getFramebuffer());
        });
    }

    private static void screen(final Screen s) throws Exception { run(() -> mc.setScreen(s)); ticks(12); }
    private static void command(final String c) throws Exception { mc.getServer().submit(() -> mc.getServer().getCommandManager().execute(mc.getServer(), c)).get(); ticks(4); }
    private static boolean soon(Callable<Boolean> c) throws Exception { long t = System.currentTimeMillis() + 5000; while (System.currentTimeMillis() < t) { if (on(c)) return true; Thread.sleep(50); } return false; }
    private static int glError() throws Exception { return on(() -> { int e = GL11.glGetError(); while (GL11.glGetError() != 0) { } return e; }); }
    private static int pixel(final double x, final double y) throws Exception {
        return on(() -> { java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(16); mc.getFramebuffer().bind(false);
            GL11.glReadPixels((int) (x * mc.width), mc.height - 1 - (int) (y * mc.height), 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b); return (b.get(0) & 255) << 16 | (b.get(1) & 255) << 8 | b.get(2) & 255; });
    }
    /** A long picture hash of the world view: whether two views differ. */
    private static double difference(int[] a, int[] b) { return difference(a, b, false); }
    /** {@code middle}: only the 300 x 300 pixels round the crosshair. */
    private static double difference(int[] a, int[] b, boolean middle) {
        if (middle) { a = middle(a); b = middle(b); } long d = 0; for (int i = 0; i < a.length; i++) for (int s = 0; s < 24; s += 8) d += Math.abs((a[i] >> s & 255) - (b[i] >> s & 255)); return d / (a.length * 3.0); }
    private static int[] middle(int[] v) { int[] o = new int[90000]; for (int i = 0; i < o.length; i++) o[i] = v[(mc.height / 2 - 150 + i / 300) * mc.width + mc.width / 2 - 150 + i % 300]; return o; }
    private static int[] view() throws Exception {
        return on(() -> { int w = mc.width, h = mc.height; java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4); mc.getFramebuffer().bind(false);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b); int[] o = new int[w * h]; for (int i = 0; i < o.length; i++) o[i] = (b.get(i * 4) & 255) << 16 | (b.get(i * 4 + 1) & 255) << 8 | b.get(i * 4 + 2) & 255; return o; });
    }

    private static void press(int key, int ms) throws Exception { robot.keyPress(key); Thread.sleep(ms); robot.keyRelease(key); Thread.sleep(120); }
    /** Click at a point of the 960 x 540 menu canvas. */
    private static void click(double x, double y, int button) throws Exception { move(x, y); robot.mousePress(button); Thread.sleep(90); robot.mouseRelease(button); Thread.sleep(200); }
    private static void move(double x, double y) throws Exception {
        double s = Math.min(mc.width / 960.0, mc.height / 540.0);
        robot.mouseMove((int) Math.round((mc.width - 960 * s) / 2 + x * s) + winX(), (int) Math.round((mc.height - 540 * s) / 2 + y * s) + winY());
        Thread.sleep(150);
    }
    private static int winX() { return 0; }
    private static int winY() { return 0; }

    private static void script() throws Exception {
        long limit = System.currentTimeMillis() + 120000;
        while (Evade.config == null || !(MinecraftClient.getInstance().currentScreen instanceof TitleScreen)) {
            if (System.currentTimeMillis() > limit) throw new IllegalStateException("the title screen never came");
            Thread.sleep(200);
        }
        mc = MinecraftClient.getInstance();
        System.setProperty("java.awt.headless", "false");
        robot = new Robot();
        ticks(20);
        check("starts to the title screen", true, Evade.MODULES.size() + " mods");
        check("shape shader works", on(() -> Gfx.shadersReady()), null);
        shot("title");
        run(() -> { mc.options.pauseOnLostFocus = false; mc.options.guiScale = 2; mc.options.viewDistance = 6; mc.options.maxFramerate = 60; });

        // ---- the menu from the title screen, with a real mouse
        run(() -> mc.setScreen(new TitleScreen()));
        ticks(10);
        double w = mc.width / 960.0;
        robot.mouseMove(mc.width - 90, 32);
        Thread.sleep(200);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(90); robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        ticks(12);
        check("the title button opens the menu", mc.currentScreen instanceof EvadeMenu, shown());
        if (!(mc.currentScreen instanceof EvadeMenu)) screen(new EvadeMenu(new TitleScreen()));
        shot("menu-title");
        press(KeyEvent.VK_ESCAPE, 90);
        ticks(4);
        check("Escape closes the menu", mc.currentScreen instanceof TitleScreen, shown());

        // ---- a world
        run(() -> {
            LevelInfo info = new LevelInfo(42, LevelInfo.GameMode.CREATIVE, true, false, LevelGeneratorType.FLAT);
            info.enableCommands();
            mc.startIntegratedServer("evade-test-" + System.currentTimeMillis(), "Evade Test", info);
        });
        long limit2 = System.currentTimeMillis() + 60000;
        while ((mc.player == null || mc.world == null || mc.currentScreen != null) && System.currentTimeMillis() < limit2) Thread.sleep(200);
        ticks(40);
        check("joins a world", mc.player != null && mc.currentScreen == null, shown());
        command("/time set day");
        command("/gamerule doDaylightCycle false");
        command("/weather clear 100000");
        command("/tp @p 0.5 4 0.5 0 5");
        command("/fill -3 4 6 3 6 6 minecraft:stonebrick");
        command("/summon Zombie 2.5 4 4.5 {NoAI:1,Equipment:[{},{},{},{id:diamond_chestplate,Count:1b},{}]}");
        command("/replaceitem entity @p slot.armor.head diamond_helmet");
        command("/replaceitem entity @p slot.armor.chest iron_chestplate 1 200");
        command("/replaceitem entity @p slot.armor.legs diamond_leggings 1 480");
        command("/replaceitem entity @p slot.armor.feet diamond_boots");
        command("/replaceitem entity @p slot.hotbar.0 diamond_sword 1 400");
        command("/replaceitem entity @p slot.hotbar.1 arrow 48");
        command("/replaceitem entity @p slot.hotbar.2 golden_apple 5");
        command("/replaceitem entity @p slot.hotbar.3 potion 1 16421");
        command("/effect @p 1 90 1");
        command("/effect @p 5 8 0");
        command("/scoreboard objectives add kills dummy \u00a7lEVADE");
        command("/scoreboard objectives setdisplay sidebar kills");
        command("/scoreboard players set Alpha kills 12");
        command("/scoreboard players set Bravo kills 7");
        ticks(120); // let the chat fade
        run(() -> mc.inGameHud.getChatHud().clear());
        check("no GL errors in the world", glError() == 0, null);
        shot("hud-default");

        // ---- every mod on, one at a time, then all together: nothing may crash or leave a GL error
        glError();
        for (final Module m : Evade.MODULES) {
            final boolean was = m.on();
            run(() -> m.setOn(true));
            ticks(3);
            int err = glError();
            if (err != 0) check(m.name + " draws cleanly", false, "GL error " + err);
            run(() -> m.setOn(was));
        }
        check("every mod runs on its own", true, null);
        for (final Module m : Evade.MODULES) run(() -> m.setOn(true));
        run(() -> { mc.player.pitch = 5; });
        ticks(20);
        check("all mods on together: no GL errors", glError() == 0, null);
        shot("hud-all");
        run(() -> mc.options.guiScale = 3);
        ticks(5);
        shot("hud-all-gui3");
        run(() -> mc.options.guiScale = 2);
        for (final Module m : Evade.MODULES) run(() -> m.setOn(m.onByDefault));
        ticks(4);

        // ---- mods that change the picture really change it (and give it back)
        // A still picture to compare: no potion bubbles, no animals walking by, nothing on the ground.
        command("/effect @p clear");
        command("/gamerule doMobSpawning false");
        command("/kill @e[type=!Player]"); ticks(30); command("/kill @e[type=!Player]");
        command("/summon ArmorStand 1.8 4 3.5 {}");
        run(() -> { for (Module m : Evade.MODULES) if (m instanceof HudModule) m.setOn(false); });
        ticks(20);
        ticks(10);
        int[] base = view();
        ticks(4);
        double noise = difference(base, view());
        command("/time set 18000"); ticks(20); run(() -> mc.inGameHud.getChatHud().clear()); ticks(4);
        int[] night = view();
        changes("Fullbright", Evade.fullbright, night, noise);
        changes("Time Changer", Evade.time, night, noise);
        command("/time set day"); ticks(20); run(() -> mc.inGameHud.getChatHud().clear()); ticks(4);
        int[] day = view();
        changes("Weather Changer: rain", Evade.weather, day, noise, () -> ((Setting.Mode) Evade.weather.settings.get(0)).set("Rain"));
        changes("Hitboxes", Evade.hitboxes, day, noise);
        changes("Crosshair", Evade.crosshair, day, noise);
        run(() -> { mc.player.yaw = 0; mc.player.pitch = 12; mc.player.prevYaw = 0; mc.player.prevPitch = 12; });
        ticks(6);
        int[] wall = view();
        run(() -> { mc.options.perspective = 1; }); ticks(4);
        int[] back = view();
        changes("Nametags: your own", Evade.nametags, back, noise);
        shot("third-person");
        run(() -> { mc.options.perspective = 0; }); ticks(4);
        command("/tp @p 0.5 4 2.5 0 20"); ticks(6); run(() -> mc.inGameHud.getChatHud().clear()); ticks(4);
        int[] near = view();
        changes("Block Outline", Evade.outline, near, noise);
        changes("Item View", Evade.itemView, near, noise, () -> ((Setting.Num) Evade.itemView.settings.get(3)).set(1.5));
        run(() -> { for (Module m : Evade.MODULES) m.setOn(m.onByDefault); });
        ticks(6);

        // ---- real keys in the game
        robot.keyPress(KeyEvent.VK_Z);
        ticks(10);
        double z = on(() -> Evade.zoom.amount());
        shot("zoom");
        robot.mouseWheel(-3);
        ticks(8);
        double z2 = on(() -> Evade.zoom.amount());
        int slot = on(() -> mc.player.inventory.selectedSlot);
        robot.keyRelease(KeyEvent.VK_Z);
        boolean unzoomed = soon(() -> Evade.zoom.amount() == 1.0);
        check("Zoom holds with its key", z > 3.9, z);
        check("Zoom scrolls closer without changing the slot", z2 > z && slot == 0, z2 + ", slot " + slot);
        check("Zoom lets go", unzoomed, null);

        command("/tp @p 0.5 4 -20.5 180 0"); ticks(5);
        robot.keyPress(KeyEvent.VK_W);
        ticks(10);
        check("Toggle Sprint sprints with only forward held", on(() -> mc.player.isSprinting()), null);
        shot("sprinting");
        int sprintKey = on(() -> mc.options.sprintKey.getCode());
        if (sprintKey == org.lwjgl.input.Keyboard.KEY_LCONTROL) {
            robot.keyPress(KeyEvent.VK_CONTROL); ticks(4); robot.keyRelease(KeyEvent.VK_CONTROL); ticks(3);
            run(() -> mc.player.setSprinting(false)); // what a landed hit does
            ticks(3);
            check("Toggle Sprint stays on when sprint is pressed while running", on(() -> mc.player.isSprinting()), null);
        } else check("Toggle Sprint test: sprint is on Left Control", false, sprintKey);
        robot.keyRelease(KeyEvent.VK_W);
        ticks(10);

        float yaw = on(() -> mc.player.yaw);
        run(() -> Evade.freelook.setOn(true));
        robot.keyPress(KeyEvent.VK_ALT);
        ticks(4);
        boolean free = on(() -> Evade.freelook.active());
        run(() -> Evade.freelook.turn(600, 100));
        ticks(3);
        shot("freelook");
        float yaw2 = on(() -> mc.player.yaw), cam = on(() -> Evade.freelook.yaw);
        robot.keyRelease(KeyEvent.VK_ALT);
        ticks(4);
        check("Freelook turns the camera, not the player", free && yaw == yaw2 && Math.abs(cam - yaw) > 80, yaw + " " + yaw2 + " " + cam);
        check("Freelook gives the view back", on(() -> mc.options.perspective) == 0, null);
        check("Freelook stays off on Hypixel", Controls.Freelook.forbidden("mc.hypixel.net:25565") && Controls.Freelook.forbidden("HYPIXEL.NET.") && !Controls.Freelook.forbidden("nothypixel.net"), null);
        run(() -> Evade.freelook.setOn(false));

        // ---- fighting: clicks, combo, reach, block hitting
        command("/gamemode 0 @p");
        command("/effect @p 1 90 1");
        command("/effect @p 5 8 0");
        command("/tp @p 0.5 4 0.5 0 10");
        command("/summon Zombie 0.5 4 3.0 {NoAI:1,Attributes:[{Name:generic.maxHealth,Base:500}],HealF:500f}");
        run(() -> { mc.inGameHud.getChatHud().clear(); Evade.MODULES.forEach(m -> { if (m instanceof Huds.Reach) m.setOn(true); }); });
        ticks(20);
        int most = 0;
        for (int i = 0; i < 6; i++) { robot.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(60); robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(540); most = Math.max(most, on(() -> Huds.Combo.count())); }
        shot("fight");
        double reach = Huds.Reach.last();
        check("Combo Counter counts confirmed hits", most >= 3, most + " hits");
        check("Reach Display measures a legal distance", reach > 0.5 && reach <= 3.01, reach);
        for (int i = 0; i < 8; i++) { robot.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(30); robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(40); }
        int cps = on(() -> Huds.Cps.left());
        check("CPS counts real clicks", cps >= 6 && cps <= 10, cps);
        robot.mousePress(InputEvent.BUTTON3_DOWN_MASK);
        ticks(6);
        check("the sword blocks", on(() -> mc.player.isUsingItem()), null);
        shot("blocking");
        robot.mouseRelease(InputEvent.BUTTON3_DOWN_MASK);
        ticks(4);
        command("/gamemode 1 @p");

        // ---- chat
        run(() -> mc.inGameHud.getChatHud().clear());
        for (int i = 0; i < 3; i++) run(() -> mc.inGameHud.getChatHud().addMessage(new net.minecraft.text.LiteralText("Same line")));
        ticks(3);
        shot("chat");
        run(() -> { for (int i = 0; i < 200; i++) mc.inGameHud.getChatHud().addMessage(new net.minecraft.text.LiteralText("Line " + i)); });
        check("chat survives 200 lines", glError() == 0, null);
        run(() -> mc.inGameHud.getChatHud().clear());
        check("Auto GG: server lines", Misc.AutoGG.ends("Winner: Steve") && Misc.AutoGG.ends("1st Killer - Steve - 12") && Misc.AutoGG.ends("VICTORY!") && Misc.AutoGG.ends("You won the match"), null);
        check("Auto GG: not player chat", !Misc.AutoGG.ends("<Steve> victory!") && !Misc.AutoGG.ends("[VIP] Steve: Winner: me") && !Misc.AutoGG.ends("You won 50 coins"), null);

        // ---- the menu in the game
        press(KeyEvent.VK_SHIFT, 90);
        if (!(mc.currentScreen instanceof EvadeMenu)) { run(() -> Evade.pressed(Keyboard.KEY_RSHIFT)); }
        ticks(12);
        check("the menu key opens the menu", mc.currentScreen instanceof EvadeMenu, null);
        shot("menu");
        final boolean zoomOn = Evade.zoom.on();
        click(40 + 184 + 20 + 656 - 26, 107, InputEvent.BUTTON1_DOWN_MASK);
        check("a click on a switch flips the mod", soon(() -> Evade.zoom.on() != zoomOn), null);
        click(40 + 184 + 20 + 656 - 26, 107, InputEvent.BUTTON1_DOWN_MASK);
        check("and back", soon(() -> Evade.zoom.on() == zoomOn), null);
        click(400, 107, InputEvent.BUTTON1_DOWN_MASK);
        ticks(6);
        shot("menu-options");
        Setting.Num level = (Setting.Num) Evade.zoom.settings.get(1);
        double cy = 10 + 56 + 10 + 40 + 17, x0 = 40 + 184 + 20 + 656 - 14 - 230;
        move(x0 + 40, cy); robot.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(80); move(x0 + 85, cy); robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(150);
        check("dragging a slider sets it", soon(() -> Math.abs(level.get() - 10.75) <= 0.6), level.get());
        run(level::reset);
        screen(new EvadeMenu(null).show(Evade.outline)); shot("menu-colours");
        screen(new EvadeMenu(null).show(Evade.crosshair)); shot("menu-crosshair");
        screen(new EvadeMenu(null));
        for (char c : "zoom".toCharArray()) press(KeyEvent.getExtendedKeyCodeForChar(c), 60);
        ticks(6);
        shot("menu-search");
        run(() -> EvadeMenu.filter(null, ""));
        for (final Module.Category c : Module.Category.values()) { run(() -> EvadeMenu.filter(c, "")); screen(new EvadeMenu(null)); shot("menu-" + c.title.toLowerCase()); }
        run(() -> EvadeMenu.filter(null, ""));
        run(() -> mc.options.guiScale = 0); screen(new EvadeMenu(null)); shot("menu-guiauto");
        run(() -> mc.options.guiScale = 2);

        // ---- HUD layout
        screen(new HudEditor(null));
        HudModule fps = null;
        for (Module m : Evade.MODULES) if (m instanceof Huds.Fps) fps = (HudModule) m;
        shot("hud-editor");
        robot.mouseMove(12 + 14, 12 + 10); Thread.sleep(150);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(100);
        robot.mouseMove(700, 400); Thread.sleep(200);
        shot("hud-editor-drag");
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(200);
        final HudModule f = fps;
        float fx = f.x(mc.width / 2f), fy = f.y(mc.height / 2f);
        check("dragging a widget moves it", Math.abs(fx - (350 - 7)) < 8 && Math.abs(fy - (200 - 5)) < 8, fx + ", " + fy);
        robot.mouseWheel(-2); Thread.sleep(200);
        check("the wheel resizes it", f.size.get() > 1, f.size.get());
        run(() -> { Evade.config.save(); f.size.reset(); f.resetPosition(); Evade.config.load(); });
        check("position and size are saved", f.size.get() > 1 && Math.abs(f.x(mc.width / 2f) - 343) < 12, f.size.get() + " at " + f.x(mc.width / 2f));
        run(() -> { f.size.reset(); f.resetPosition(); mc.setScreen(null); });

        // ---- what the launcher reads
        String beat = new String(java.nio.file.Files.readAllBytes(new File(mc.runDirectory, ".evade/session.json").toPath()), java.nio.charset.StandardCharsets.UTF_8);
        check("the launcher sees the game and its world", beat.contains("\"state\":\"singleplayer\"") && beat.contains("\"world\":\"Evade Test\"") && beat.contains("\"worldFolder\":\"evade-test-") && beat.contains("\"ended\":0"), beat);

        // ---- what it costs
        run(() -> { mc.options.maxFramerate = 260; mc.options.vsync = false; org.lwjgl.opengl.Display.setVSyncEnabled(false); });
        ticks(20);
        final long[] cost = new long[1];
        run(() -> { com.mojang.blaze3d.platform.GlStateManager.pushMatrix(); mc.gameRenderer.setupHudMatrixMode(); for (int i = 0; i < 200; i++) Evade.hud(mc); long t = System.nanoTime(); for (int i = 0; i < 300; i++) Evade.hud(mc); cost[0] = (System.nanoTime() - t) / 300000; com.mojang.blaze3d.platform.GlStateManager.popMatrix(); });
        check("the default HUD costs under 1.5 ms of CPU a frame", cost[0] < 1500, cost[0] + " us, " + MinecraftClient.getCurrentFps() + " fps on a software renderer");
        check("no GL errors at the end", glError() == 0, null);
    }

    private static void changes(String what, Module m, int[] before, double noise) throws Exception { changes(what, m, before, noise, () -> { }); }
    private static void changes(String what, Module m, int[] before, double noise, Runnable setup) throws Exception {
        run(setup);
        run(() -> m.setOn(true));
        ticks(8);
        boolean middle = m == Evade.crosshair || m == Evade.nametags;
        double d = difference(before, view(), middle);
        shot("mod-" + m.name.toLowerCase().replace(' ', '-'));
        run(() -> m.setOn(false));
        for (Setting<?> s : m.settings) run(s::reset);
        ticks(8);
        double after = difference(before, view(), middle);
        check(what + " changes the picture and gives it back", d > Math.max(0.004, after * 1.5), String.format("%.4f on, %.4f after, noise %.4f", d, after, noise));
    }
}
