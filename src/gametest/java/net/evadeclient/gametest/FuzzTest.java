package net.evadeclient.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.*;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.Module;
import net.evadeclient.module.ModuleManager;
import net.evadeclient.setting.*;
import net.evadeclient.util.Guard;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Throws nonsense at the client and expects it to shrug: every setting of every mod at its extremes and at random, on
 * odd window sizes (nothing may crash or be switched off), and a monkey that clicks, drags, scrolls and types all over
 * every Evade screen. Seeded, so a failure repeats. -Devade.fuzzonly=true runs only this; -Devade.fuzz.rounds=N and
 * -Devade.fuzz.events=N make it longer, -Devade.fuzz.seed=N changes what it does.
 */
final class FuzzTest {
    private FuzzTest() {}

    private static final long SEED = Long.getLong("evade.fuzz.seed", 20261230L);
    private static final String[] TEXTS = {"", " ", "%s %d %", "§kabc§", "{fps} {", "}}{{", "日本語テスト", "🔥🔥🔥", "a,b,,c", "||", "-1", "0",
            "99999999999999999999", "[(*+?\\", "x".repeat(300), "\u202Eabc", "yyyy-MM-dd'", "https://", "../../x"};
    /** Mods whose work reaches outside the game window (recording, other programs, the owner's clicker). */
    private static final Set<String> SKIP = Set.of("Evade Clips", "Clips", "Replay", "Discord Status", "Voice Chat", "Auto Reconnect");
    private static final int[][] SIZES = {{1920, 1080, 2}, {854, 480, 1}, {640, 480, 2}, {1280, 720, 3}, {3440, 1440, 2}, {1920, 1080, 4}, {500, 900, 1}};

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> c.setScreen(null));
        String[] config = new String[1];
        int[] scale = new int[1];
        ctx.runOnClient(c -> { config[0] = EvadeClient.config.current(); scale[0] = c.options.guiScale().get(); });
        String profile = ctx.computeOnClient(c -> { EvadeClient.config.save(); return EvadeClient.profiles.active(); });
        List<String> profiles = ctx.computeOnClient(c -> List.copyOf(EvadeClient.profiles.list()));
        try {
            settings(ctx);
        } finally {
            restore(ctx, config[0]);
        }
        try {
            monkey(ctx);
        } finally {
            // The monkey also clicks ready-made profiles, sorts the server list and stars things: the suites after this one start clean.
            ctx.runOnClient(c -> {
                c.setScreen(null);
                if (!EvadeClient.profiles.active().equals(profile)) EvadeClient.profiles.switchTo(profile);
                for (String p : List.copyOf(EvadeClient.profiles.list())) if (!profiles.contains(p)) EvadeClient.profiles.delete(p);
                ServerBrowserScreen.sortForTest("Your order");
            });
            restore(ctx, config[0]);
            size(ctx, 1920, 1080, scale[0]);
        }
    }

    /** Every mod and setting back to {@code config} (see ConfigManager.current). */
    static void restore(ClientGameTestContext ctx, String config) {
        ctx.runOnClient(c -> {
            try {
                Path p = Files.createTempFile("evade-fuzz", ".json");
                Files.writeString(p, config);
                EvadeClient.config.loadFrom(p);
                EvadeClient.config.save();
                Files.deleteIfExists(p);
            } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        });
        ctx.waitTicks(3);
    }

    private static void size(ClientGameTestContext ctx, int w, int h, int scale) {
        ctx.getInput().resizeWindow(w, h);
        ctx.runOnClient(c -> { c.options.guiScale().set(scale); c.resizeDisplay(); });
        ctx.waitTick();
    }

    // ------------------------------------------------------------------ settings

    /** Every setting's value for one round: 0 smallest, 1 largest, 2 empty text / clear colour, then random. */
    private static void scramble(Setting<?> s, Random r, int round) {
        if (s instanceof BooleanSetting b) {
            b.set(round == 0 ? false : round == 1 || r.nextBoolean());
        } else if (s instanceof NumberSetting n) {
            n.set(round == 0 ? n.getMin() : round == 1 ? n.getMax() : r.nextInt(4) == 0 ? (r.nextBoolean() ? n.getMin() : n.getMax()) : n.getMin() + r.nextDouble() * (n.getMax() - n.getMin()));
        } else if (s instanceof ModeSetting m) {
            List<String> l = m.getModes();
            m.fromJson(new com.google.gson.JsonPrimitive(l.get(round == 0 ? 0 : round == 1 ? l.size() - 1 : r.nextInt(l.size()))));
        } else if (s instanceof ColorSetting col) {
            col.set(round == 0 ? 0 : round == 1 ? 0xFFFFFFFF : r.nextInt());
        } else if (s instanceof StringSetting t) {
            t.set(TEXTS[round < 3 ? 0 : r.nextInt(TEXTS.length)]);
        }
    }

    private static void settings(ClientGameTestContext ctx) {
        int rounds = Integer.getInteger("evade.fuzz.rounds", 60);
        Random r = new Random(SEED);
        Set<String> bad = new LinkedHashSet<>();
        for (int i = 0; i < rounds; i++) {
            int round = i;
            if (i % 5 == 0) { int[] z = SIZES[(i / 5) % SIZES.length]; size(ctx, z[0], z[1], z[2]); }
            ctx.runOnClient(c -> {
                for (Module m : EvadeClient.modules.all()) {
                    if (SKIP.contains(m.getName())) continue;
                    for (Setting<?> s : m.getSettings()) {
                        if (s.isHidden() || s instanceof KeySetting || s instanceof StatusSetting) continue;
                        try { scramble(s, r, round); }
                        catch (net.evadeclient.command.CommandManager.CommandError refused) { /* a setting may refuse a value, with a message */ }
                        catch (RuntimeException e) { bad.add(m.getName() + " / " + s.getName() + " set: " + e); }
                    }
                    if (m instanceof HudElementModule h && round > 2) { h.x = r.nextInt(5000) - 2500; h.y = r.nextInt(3000) - 1500; }
                    m.setEnabled(round < 3 || r.nextInt(4) != 0);
                }
            });
            Set<String> before = failures(ctx);
            ctx.waitTicks(3);
            // The HUD editor draws every widget's preview, on or off.
            if (i % 4 == 0) { ctx.setScreen(() -> new HudEditorScreen(null)); ctx.waitTicks(2); ctx.setScreen(() -> null); ctx.waitTick(); }
            Set<String> now = failures(ctx);
            now.removeAll(before);
            for (String f : now) bad.add("round " + i + ": " + f);
        }
        for (String b : bad) EvadeClient.LOG.warn("[fuzz] {}", b);
        ctx.runOnClient(c -> { ModuleManager.CRASHED.clear(); Guard.CAUGHT.clear(); });
        check(bad.isEmpty(), "Fuzz: " + rounds + " rounds of extreme and random settings on every mod, nothing crashed " + bad);
    }

    private static Set<String> failures(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> { Set<String> s = new LinkedHashSet<>(ModuleManager.CRASHED); s.addAll(Guard.CAUGHT); return s; });
    }

    // ------------------------------------------------------------------ monkey

    static Map<String, Supplier<Screen>> screens() {
        Map<String, Supplier<Screen>> m = new LinkedHashMap<>();
        m.put("menu", EvadeMenu::new);
        m.put("hud editor", () -> new HudEditorScreen(null));
        m.put("keybinds", () -> new KeybindsScreen(null));
        m.put("wardrobe", () -> new net.evadeclient.cosmetics.WardrobeScreen(null));
        m.put("skins", () -> new net.evadeclient.skins.SkinLibraryScreen(null));
        m.put("screenshots", () -> new ScreenshotGalleryScreen(null));
        m.put("waypoints", () -> new WaypointManagerScreen(null));
        m.put("schematics", () -> new SchematicBrowserScreen(null));
        m.put("materials", () -> new MaterialListScreen(null));
        m.put("text hotkeys", () -> new TextHotkeysScreen(null));
        m.put("quick play", () -> new QuickPlayScreen(null));
        m.put("cloud backup", () -> new CloudBackupScreen(null));
        m.put("shader packs", () -> new ShaderPackScreen(null));
        m.put("pack features", () -> new PackFeaturesScreen(null));
        m.put("mod browser", () -> new ModBrowserScreen(null));
        m.put("server browser", () -> new ServerBrowserScreen(null));
        m.put("replays", () -> new net.evadeclient.replay.ReplayBrowserScreen(null));
        m.put("fps doctor", () -> new FpsDoctorScreen(null));
        m.put("setup", () -> new SetupWizardScreen(null));
        m.put("crosshair", () -> new CrosshairEditorScreen(null, EvadeClient.modules.get(net.evadeclient.module.mods.Crosshair.class)));
        m.put("friends", () -> new OpenToFriendsScreen(null));
        m.put("chat", () -> new net.minecraft.client.gui.screens.ChatScreen("", false));
        return m;
    }

    private static final int[] KEYS = {InputConstants.KEY_TAB, InputConstants.KEY_RETURN, InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE, InputConstants.KEY_UP,
            InputConstants.KEY_DOWN, InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_HOME, InputConstants.KEY_END, InputConstants.KEY_PAGEUP,
            InputConstants.KEY_PAGEDOWN, InputConstants.KEY_SPACE, InputConstants.KEY_ESCAPE, InputConstants.KEY_F, InputConstants.KEY_Z, InputConstants.KEY_Y, InputConstants.KEY_A, InputConstants.KEY_G};

    /** Screens the monkey is taken back out of: they leave the game, join something or belong to vanilla. */
    private static boolean outOfBounds(Screen s) {
        return s == null || !(s.getClass().getName().startsWith("net.evadeclient") || s instanceof net.minecraft.client.gui.screens.ChatScreen);
    }

    private static void monkey(ClientGameTestContext ctx) {
        int events = Integer.getInteger("evade.fuzz.events", 120);
        String only = System.getProperty("evade.fuzz.screen", "");
        List<String> bad = new ArrayList<>();
        int total = 0, seedN = 0;
        Set<String> seen = new LinkedHashSet<>();
        for (int[] z : new int[][]{SIZES[0], SIZES[2], SIZES[3], SIZES[6]}) {
            size(ctx, z[0], z[1], z[2]);
            for (var e : screens().entrySet()) {
                Random r = new Random(SEED + ++seedN);
                if (!only.isEmpty() && !only.equals(e.getKey())) continue;
                String where = e.getKey() + " at " + z[0] + "x" + z[1] + " scale " + z[2];
                EvadeClient.LOG.info("[fuzz] monkey: {}", where);
                try { ctx.setScreen(e.getValue()::get); } catch (Throwable t) { bad.add(where + " open: " + t); continue; }
                ctx.waitTicks(3);
                for (int i = 0; i < events / 10; i++) {
                    List<String> errs = ctx.computeOnClient(c -> {
                        List<String> out = new ArrayList<>();
                        for (int k = 0; k < 10; k++) {
                            if (outOfBounds(c.screen)) c.setScreen(e.getValue().get());
                            String name = c.screen.getClass().getSimpleName();
                            seen.add(name);
                            String did = "";
                            try { did = poke(c.screen, r); }
                            catch (Throwable t) {
                                EvadeClient.LOG.error("[fuzz] {} ({})", where, name, t);
                                StackTraceElement at = t.getStackTrace().length == 0 ? null : t.getStackTrace()[0];
                                for (StackTraceElement x : t.getStackTrace()) if (x.getClassName().startsWith("net.evadeclient") && !x.getClassName().contains("gametest")) { at = x; break; }
                                out.add(where + " in " + name + ": " + t + " at " + at + did);
                                c.setScreen(null);
                            }
                        }
                        return out;
                    });
                    bad.addAll(errs);
                    total += 10;
                    ctx.waitTick(); // a drawn frame
                }
                ctx.setScreen(() -> null);
                ctx.waitTick();
            }
        }
        for (String b : bad) EvadeClient.LOG.warn("[fuzz] {}", b);
        EvadeClient.LOG.info("[fuzz] screens reached: {}", seen);
        Set<String> crashed = failures(ctx);
        check(bad.isEmpty() && crashed.isEmpty(), "Fuzz: " + total + " random clicks, drags, scrolls and keys over " + seen.size() + " Evade screens, no error " + new LinkedHashSet<>(bad) + crashed);
    }

    private static String poke(Screen s, Random r) {
        double x = r.nextDouble() * s.width, y = r.nextDouble() * s.height;
        int button = switch (r.nextInt(8)) { case 0 -> InputConstants.MOUSE_BUTTON_RIGHT; case 1 -> InputConstants.MOUSE_BUTTON_MIDDLE; default -> InputConstants.MOUSE_BUTTON_LEFT; };
        switch (r.nextInt(10)) {
            case 0, 1, 2, 3, 4 -> {
                var info = new MouseButtonInfo(button, 0);
                s.mouseClicked(new MouseButtonEvent(x, y, info), r.nextInt(6) == 0);
                s.mouseReleased(new MouseButtonEvent(x, y, info));
            }
            case 5 -> {
                var info = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, r.nextInt(3) == 0 ? InputConstants.MOD_SHIFT : 0);
                s.mouseClicked(new MouseButtonEvent(x, y, info), false);
                for (int i = 0; i < 4; i++) {
                    double dx = (r.nextDouble() - 0.5) * s.width, dy = (r.nextDouble() - 0.5) * s.height;
                    x += dx; y += dy;
                    s.mouseMoved(x, y);
                    s.mouseDragged(new MouseButtonEvent(x, y, info), dx, dy);
                }
                s.mouseReleased(new MouseButtonEvent(x, y, info));
            }
            case 6, 7 -> s.mouseScrolled(x, y, 0, (r.nextInt(3) - 1) * (r.nextInt(5) + 1));
            case 8 -> s.keyPressed(new KeyEvent(KEYS[r.nextInt(KEYS.length)], 0, r.nextInt(4) == 0 ? InputConstants.MOD_CONTROL : r.nextInt(6) == 0 ? InputConstants.MOD_SHIFT : 0));
            default -> { for (int cp : TEXTS[r.nextInt(TEXTS.length)].codePoints().limit(20).toArray()) s.charTyped(typed(cp)); }
        }
        return "";
    }

    private static CharacterEvent typed(int codepoint) {
        //#if MC26
        //$$ return new CharacterEvent(codepoint);
        //#else
        return new CharacterEvent(codepoint, 0);
        //#endif
    }
}
