package net.evadeclient.gametest;

import net.evadeclient.util.Keys;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.menu.SettingsPage;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.Module;
import net.evadeclient.module.hud.ClockHud;
import net.evadeclient.module.hud.FpsHud;
import net.evadeclient.module.misc.AutoGG;
import net.evadeclient.module.misc.PartyPing;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Keybinds;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;

/**
 * The broken-settings fixes: options that differ only by case survive a restart, scrolling a settings page doesn't
 * nudge the sliders it passes, the wheel never overwrites your own value with a server's cap, a mod's Reset can be
 * undone and leaves the HUD position alone, and a fresh install's keys don't clash with the game's own.
 */
public final class SettingsFixesTest {
    private SettingsFixesTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    @SuppressWarnings("unchecked")
    private static <S extends Setting<?>> S setting(Module m, String name) {
        for (Setting<?> s : m.getSettings()) if (s.getName().equals(name)) return (S) s;
        throw new AssertionError("No setting " + name + " on " + m.getName());
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        caseOnlyModes(ctx);
        resetUndo(ctx);
        freshKeys(ctx);
        sliderWheel(ctx);
    }

    // ------------------------------------------------------------------ "gg" stays "gg"

    /** Saves and loads a mode the way a restart does (through the config JSON). */
    private static String roundTrip(ModeSetting m, String value) {
        m.set(value);
        var json = m.toJson();
        m.reset();
        m.loadJson(json);
        return m.get();
    }

    private static void caseOnlyModes(ClientGameTestContext ctx) {
        String[] r = ctx.computeOnClient(c -> {
            ModeSetting gg = setting(EvadeClient.modules.get(AutoGG.class), "Message");
            ModeSetting ampm = setting(EvadeClient.modules.get(ClockHud.class), "AM/PM Style");
            String a = roundTrip(gg, "gg"), b = roundTrip(gg, "GG");
            gg.set("GG");
            boolean isLower = gg.is("gg"), isUpper = gg.is("GG");
            gg.reset();
            String d = roundTrip(ampm, "am/pm"), e = roundTrip(ampm, "AM/PM");
            ampm.reset();
            // Case-blind loading still works where the options don't differ only by case.
            ModeSetting zoomMode = setting(EvadeClient.modules.get(Zoom.class), "Mode");
            String before = zoomMode.get();
            zoomMode.loadJson(new com.google.gson.JsonPrimitive("toggle"));
            String loose = zoomMode.get();
            zoomMode.set(before);
            return new String[]{a, b, String.valueOf(isLower), String.valueOf(isUpper), d, e, loose};
        });
        check(r[0].equals("gg") && r[1].equals("GG"), "Auto GG's \"gg\" and \"GG\" each come back as saved (" + r[0] + ", " + r[1] + ")");
        check(r[2].equals("false") && r[3].equals("true"), "With \"GG\" picked, Auto GG doesn't also count as \"gg\"");
        check(r[4].equals("am/pm") && r[5].equals("AM/PM"), "Clock's \"am/pm\" and \"AM/PM\" each come back as saved (" + r[4] + ", " + r[5] + ")");
        check(r[6].equals("Toggle"), "A saved mode in other letter case still loads (\"toggle\" -> " + r[6] + ")");
    }

    // ------------------------------------------------------------------ Reset with undo

    private static void resetUndo(ClientGameTestContext ctx) {
        boolean[] r = ctx.computeOnClient(c -> {
            FpsHud fps = EvadeClient.modules.get(FpsHud.class);
            HudElementModule hud = fps;
            List<Setting<?>> changed = new ArrayList<>();
            NumberSetting scale = hud.scale;
            scale.set(scale.getDefault() + 0.5);
            changed.add(scale);
            int x0 = hud.x + 37, y0 = hud.y + 11;
            hud.x = x0;
            hud.y = y0;
            var saved = scale.toJson();
            Runnable undo = SettingsPage.resetSettings(fps);
            boolean wentBack = scale.isDefault();
            boolean keptPos = hud.x == x0 && hud.y == y0;
            undo.run();
            boolean undone = scale.toJson().equals(saved);
            scale.reset();
            hud.resetPosition();
            return new boolean[]{wentBack, keptPos, undone};
        });
        check(r[0], "A mod's Reset puts its settings back to the defaults");
        check(r[1], "A mod's Reset leaves its HUD position where you put it");
        check(r[2], "Undo after a mod's Reset brings back the settings it had");
    }

    // ------------------------------------------------------------------ fresh-install keys

    private static int code(InputConstants.Key k) {
        return switch (k.getType()) {
            case KEYSYM -> k.getValue();
            case MOUSE -> KeySetting.mouseCode(k.getValue());
            default -> Keys.NONE;
        };
    }

    private static void freshKeys(ClientGameTestContext ctx) {
        String clashes = ctx.computeOnClient(c -> {
            List<String> out = new ArrayList<>();
            for (Module m : EvadeClient.modules.all())
                for (Setting<?> s : m.getSettings()) {
                    if (!(s instanceof KeySetting ks)) continue;
                    int def = ks.getDefault();
                    if (def == Keys.NONE) continue;
                    for (KeyMapping kb : c.options.keyMappings) {
                        boolean vanilla;
                        try { vanilla = "minecraft".equals(kb.getCategory().id().getNamespace()); } catch (RuntimeException e) { vanilla = true; }
                        if (vanilla && !net.evadeclient.util.Keybinds.menuOnly(kb) && code(kb.getDefaultKey()) == def) out.add(m.getName() + "/" + s.getName() + " = " + kb.getName());
                    }
                }
            return String.join(", ", out);
        });
        check(clashes.isEmpty(), "No Evade key's default sits on a Minecraft control's default (" + clashes + ")");
        int[] keys = ctx.computeOnClient(c -> new int[]{
                ((KeySetting) setting(EvadeClient.modules.get(Zoom.class), "Zoom Key")).getDefault(),
                ((KeySetting) setting(EvadeClient.modules.get(PartyPing.class), "Ping Key")).getDefault()});
        check(keys[0] == InputConstants.KEY_Z && keys[1] == InputConstants.KEY_R,
                "Fresh install: Zoom on Z (not Save Hotbar's C), Party Ping on R (not pick block's middle click)");
        check(ctx.computeOnClient(c -> Keybinds.gameCode(c.options.keyPickItem) == KeySetting.mouseCode(InputConstants.MOUSE_BUTTON_MIDDLE)),
                "Pick block is still the game's middle click");
    }

    // ------------------------------------------------------------------ the wheel on settings pages

    /** Moves the real cursor to the middle of the left half of a hit's area on the open menu. */
    private static boolean pointAt(ClientGameTestContext ctx, String id) {
        double[] p = ctx.computeOnClient(c -> {
            if (!(c.screen instanceof EvadeMenu m)) return null;
            Kit.Hit h = m.kit().hitForTest(id);
            if (h == null) return null;
            double s = m.viewScaleForTest() * c.getWindow().getGuiScale();
            return new double[]{(h.x1() + (h.x2() - h.x1()) * 0.3) * s, (h.y1() + h.y2()) / 2.0 * s};
        });
        if (p == null) return false;
        ctx.getInput().setCursorPos(p[0], p[1]);
        ctx.waitTicks(2);
        return true;
    }

    /** Whether the hit is drawn and wholly inside the settings list (between its top and bottom edges). */
    private static boolean inList(ClientGameTestContext ctx, String id) {
        return ctx.computeOnClient(c -> {
            if (!(c.screen instanceof EvadeMenu m)) return false;
            Kit.Hit h = m.kit().hitForTest(id), top = m.kit().hitForTest("set#top"), bottom = m.kit().hitForTest("set#bottom");
            return h != null && top != null && bottom != null && h.y1() >= top.y2() + 4 && h.y2() <= bottom.y1() - 4;
        });
    }

    /** Scrolls the list with the pointer on a row's label (never a slider) until {@code id} is in view. */
    private static void scrollTo(ClientGameTestContext ctx, String id, String labelRow) {
        for (int i = 0; i < 20 && !inList(ctx, id); i++) {
            double[] p = ctx.computeOnClient(c -> {
                EvadeMenu m = (EvadeMenu) c.screen;
                Kit.Hit h = m.kit().hitForTest(labelRow);
                if (h == null) h = m.kit().hitForTest("setbar");
                double s = m.viewScaleForTest() * c.getWindow().getGuiScale();
                return new double[]{(h.x1() + 12) * s, (h.y1() + h.y2()) / 2.0 * s};
            });
            ctx.getInput().setCursorPos(p[0], p[1]);
            ctx.waitTicks(1);
            boolean below = ctx.computeOnClient(c -> {
                EvadeMenu m = (EvadeMenu) c.screen;
                Kit.Hit h = m.kit().hitForTest(id), top = m.kit().hitForTest("set#top");
                return h == null || top == null || h.y1() >= top.y2();
            });
            ctx.getInput().scroll(below ? -1 : 1);
            ctx.waitTicks(4);
        }
    }

    private static void sliderWheel(ClientGameTestContext ctx) {
        Zoom zoom = ctx.computeOnClient(c -> EvadeClient.modules.get(Zoom.class));
        NumberSetting level = ctx.computeOnClient(c -> setting(zoom, "Zoom Level"));
        ctx.runOnClient(c -> level.set(10.0));
        ctx.setScreen(() -> EvadeMenu.open(zoom));
        ctx.waitTicks(12);
        String slider = "c:Zoom/Zoom Level", label = "row:Zoom/Zoom Level";
        // Zoom Level sits below the first screenful: scroll down to it with the pointer on labels, like a player.
        scrollTo(ctx, slider, "row:Zoom/Mode");
        if (!inList(ctx, slider)) scrollTo(ctx, slider, label);
        check(inList(ctx, slider), "Scrolling the Zoom page brings the Zoom Level slider into view");
        double still = ctx.computeOnClient(c -> level.getOwn());
        check(still == 10.0, "Scrolling down to a slider with the wheel leaves the sliders alone (" + still + ")");
        ctx.waitTicks(15);
        pointAt(ctx, slider);
        ctx.waitTicks(15);

        // A deliberate notch with the pointer resting on the track still adjusts it.
        ctx.getInput().scroll(1);
        ctx.waitTicks(2);
        double up = ctx.computeOnClient(c -> level.getOwn());
        check(up == 10.5, "One wheel notch on a slider's track moves it one step (10 -> " + up + ")");

        // Scrolling the list, then passing over the slider mid-gesture, keeps scrolling the list.
        ctx.runOnClient(c -> level.set(10.0));
        double[] row = ctx.computeOnClient(c -> {
            EvadeMenu m = (EvadeMenu) c.screen;
            Kit.Hit h = m.kit().hitForTest(label);
            double s = m.viewScaleForTest() * c.getWindow().getGuiScale();
            return new double[]{(h.x1() + 20) * s, (h.y1() + h.y2()) / 2.0 * s};
        });
        ctx.getInput().setCursorPos(row[0], row[1]); // the row's label, not the slider
        ctx.waitTicks(2);
        ctx.runOnClient(c -> { // both notches belong to one gesture, however few frames a second this machine draws
            double now = EvadeMenu.SYSTEM_CLOCK.getAsDouble();
            EvadeMenu.clock = () -> now;
        });
        ctx.getInput().scroll(1);
        pointAt(ctx, slider);
        ctx.getInput().scroll(1);
        ctx.waitTicks(2);
        ctx.runOnClient(c -> EvadeMenu.clock = EvadeMenu.SYSTEM_CLOCK);
        double passed = ctx.computeOnClient(c -> level.getOwn());
        check(passed == 10.0, "Scrolling the settings list doesn't change a slider it passes (" + passed + ")");

        // A server holds Zoom Level at 8 at most; your own 20 stays saved whatever the wheel does outward.
        ctx.waitTicks(15);
        ctx.runOnClient(c -> { level.set(20.0); level.limit(Double.NaN, 8); });
        scrollTo(ctx, slider, label);
        ctx.waitTicks(15);
        check(pointAt(ctx, slider), "The Zoom Level slider is still on screen");
        ctx.waitTicks(15);
        ctx.getInput().scroll(1);
        ctx.waitTicks(2);
        double[] capped = ctx.computeOnClient(c -> new double[]{level.getOwn(), level.get()});
        check(capped[0] == 20 && capped[1] == 8,
                "A wheel notch past a server's cap keeps your own value saved (own " + capped[0] + ", in effect " + capped[1] + ")");
        ctx.getInput().scroll(-1);
        ctx.waitTicks(2);
        double down = ctx.computeOnClient(c -> level.getOwn());
        check(down == 7.5, "A notch back inside the server's cap steps from what you see (8 -> " + down + ")");
        ctx.runOnClient(c -> { level.clearLimit(); level.reset(); });
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }
}
