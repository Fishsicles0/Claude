package net.evadeclient.gui;

import net.evadeclient.EvadeClient;
import net.evadeclient.config.MenuState;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.ArmorHud;
import net.evadeclient.module.client.CooldownHud;
import net.evadeclient.module.hud.*;
import net.evadeclient.module.misc.HypixelStats;
import net.evadeclient.module.misc.QuickPlay;
import net.evadeclient.module.mods.BlockOutline;
import net.evadeclient.module.mods.Crosshair;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.module.mods.ToggleSprint;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.module.visuals.BetterTooltips;
import net.evadeclient.module.visuals.HitColor;
import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.module.visuals.ShinyPots;
import net.evadeclient.module.visuals.Waypoints;
import net.evadeclient.util.Benchmark;
import net.evadeclient.util.Lang;
import net.evadeclient.util.Notifications;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import java.util.List;
import java.util.Locale;

/**
 * The first-run setup: shown once, the first time the Evade menu or the title screen opens (never during the
 * automated tests unless a test opens it), plus the play-style presets it applies and the "Tune for my PC" run,
 * which uses the FPS benchmark and waits for the next world when picked from the title screen.
 */
public final class FirstRun {
    private FirstRun() {}

    /** A play style: the mods it switches on and the HUD widgets it shows (other info widgets go off). */
    public record Style(String name, String blurb, List<Class<? extends Module>> mods) {}

    /** The info widgets a style may switch off when it doesn't use them. Other HUD elements are left alone. */
    private static final List<Class<? extends Module>> INFO_WIDGETS = List.of(FpsHud.class, CpsHud.class,
            KeystrokesHud.class, PingHud.class, ArmorHud.class, PotionHud.class, CoordsHud.class, CompassHud.class,
            MinimapHud.class, SaturationHud.class, BedWarsHud.class, ClockHud.class, ServerHud.class, ComboHud.class,
            SpeedHud.class, MemoryHud.class, ReachHud.class, JumpTimingHud.class, TotemCounterHud.class, ItemCounterHud.class, TargetHud.class, CooldownHud.class);

    public static final List<Style> STYLES = List.of(
            new Style("PvP", "Keystrokes, CPS, FPS and ping, armour and potions, Toggle Sprint, a clean crosshair and hit colour.",
                    List.of(ToggleSprint.class, KeystrokesHud.class, CpsHud.class, FpsHud.class, PingHud.class, ArmorHud.class,
                            PotionHud.class, Crosshair.class, HitColor.class)),
            new Style("Survival", "Coordinates, direction, minimap, waypoints, armour, saturation and better tooltips.",
                    List.of(ToggleSprint.class, CoordsHud.class, CompassHud.class, MinimapHud.class, Waypoints.class,
                            ArmorHud.class, PotionHud.class, SaturationHud.class, BetterTooltips.class)),
            new Style("Hypixel", "Quick Play, BedWars info, FPS and ping, armour and potions. Tab stats need your Hypixel API key.",
                    List.of(QuickPlay.class, HypixelStats.class, BedWarsHud.class, FpsHud.class, PingHud.class,
                            ArmorHud.class, PotionHud.class, ToggleSprint.class)),
            new Style("Building", "Coordinates and direction, a clear block outline, Zoom, the clock and Toggle Sprint.",
                    List.of(CoordsHud.class, CompassHud.class, BlockOutline.class, Zoom.class, ClockHud.class, ToggleSprint.class)),
            new Style("Minimal", "Just an FPS counter. Turn on more any time from the menu.",
                    List.of(FpsHud.class)));

    /** A ready-made profile: its name, what it is for, the mods it runs and Performance's FPS Mode ("" leaves it). */
    public record Starter(String label, String profile, String blurb, Style style, String fpsMode) {}

    /** The ready-made profiles on the Loadout Profiles page, one click each. */
    public static final List<Starter> STARTERS = List.of(
            new Starter("1.8 PotPvP", "1.8 PotPvP", "Keystrokes, CPS, reach, combos, potions and old animations.",
                    new Style("1.8 PotPvP", "", List.of(ToggleSprint.class, KeystrokesHud.class, CpsHud.class, FpsHud.class, PingHud.class,
                            ArmorHud.class, PotionHud.class, ReachHud.class, ComboHud.class, OldAnimations.class, ShinyPots.class,
                            Crosshair.class, HitColor.class)), ""),
            new Starter("Crystal / Modern", "Crystal Modern", "Totems, item counts, cooldowns, armour and your target.",
                    new Style("Crystal / Modern", "", List.of(ToggleSprint.class, KeystrokesHud.class, FpsHud.class, PingHud.class,
                            ArmorHud.class, PotionHud.class, CooldownHud.class, TotemCounterHud.class, ItemCounterHud.class, TargetHud.class,
                            Crosshair.class, HitColor.class)), ""),
            new Starter("Minimal FPS", "Minimal FPS", "Only an FPS counter, with Performance on Max FPS.",
                    new Style("Minimal FPS", "", List.of(FpsHud.class)), "Max FPS"));

    /**
     * Switch to the starter's profile, making it first when it isn't there yet: a copy of what you have now with the
     * starter's mods and widgets. Your own profile stays as it was. Returns whether the profile is in use now.
     */
    public static boolean use(Starter s) {
        var profiles = EvadeClient.profiles;
        if (profiles == null) return false;
        if (s.profile().equals(profiles.active())) return true;
        if (profiles.exists(s.profile())) return profiles.switchTo(s.profile());
        EvadeClient.config.save(); // the profile being left keeps everything changed so far
        if (!profiles.create(s.profile())) return false;
        apply(s.style());
        Performance p = EvadeClient.modules.get(Performance.class);
        if (p != null && !s.fpsMode().isEmpty()) { p.setEnabled(true); p.fpsMode.set(s.fpsMode()); }
        EvadeClient.config.save();
        return true;
    }

    /** Switch on the style's mods and show its widgets (other info widgets go off), then save. */
    public static void apply(Style style) {
        if (EvadeClient.modules == null) return;
        for (Class<? extends Module> c : INFO_WIDGETS) {
            Module m = EvadeClient.modules.get(c);
            if (m != null && !style.mods().contains(c)) m.setEnabled(false);
        }
        for (Class<? extends Module> c : style.mods()) {
            Module m = EvadeClient.modules.get(c);
            if (m != null) m.setEnabled(true);
        }
        EvadeClient.config.save();
    }

    public static Style style(String name) {
        for (Style s : STYLES) if (s.name().equalsIgnoreCase(name)) return s;
        return null;
    }

    // ------------------------------------------------------------------ hooks

    /** Whether the automated in-game tests are running (the setup never opens by itself then). */
    public static boolean inGameTest() {
        return net.evadeclient.util.SafeStart.testing();
    }

    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (MenuState.setupDone() || inGameTest()) return;
            boolean menu = screen instanceof EvadeMenu;
            boolean title = screen instanceof TitleScreen || screen instanceof EvadeTitleScreen;
            if (!menu && !title) return;
            MenuState.setSetupDone(true); // shown once, however it is left
            client.schedule(() -> {
                if (client.screen == screen) client.setScreen(new SetupWizardScreen(screen));
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(FirstRun::tickTune);
        // The graphics are known once the window exists: integrated graphics start on the laptop profile.
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            try {
                autoProfile(false);
                // Integrated graphics: Evade Shaders (when it's the active pack) starts on its Low level, unless its settings were changed.
                if (!inGameTest()) net.evadeclient.util.ShaderSwitch.laptopProfile();
            } catch (RuntimeException e) {
                net.evadeclient.EvadeClient.LOG.warn("First run: graphics check failed", e);
            }
        });
    }

    // ------------------------------------------------------------------ graphics-aware start

    /**
     * Reads the OpenGL renderer once per GPU (first start, an update to this version, or a new graphics card or
     * driver name) and, for integrated graphics, applies Performance's laptop profile and says so. A PC with a
     * graphics card keeps its settings. Never runs by itself during the automated tests ({@code force} = test hook).
     *
     * @return what was done: "laptop", "kept" (not integrated, or already set for this GPU), or "skipped"
     */
    public static String autoProfile(boolean force) {
        if (EvadeClient.modules == null) return "skipped";
        Performance p = EvadeClient.modules.get(Performance.class);
        String gpu = net.evadeclient.util.GpuInfo.renderer();
        if (p == null || gpu.isEmpty()) return "skipped";
        if (!force && (inGameTest() || gpu.equals(p.tunedGpu.get()))) return "kept";
        boolean upgrade = !force && p.tunedGpu.get().isEmpty() && MenuState.setupDone();
        p.tunedGpu.set(gpu);
        var kind = net.evadeclient.util.GpuInfo.classify(gpu);
        // Someone updating Evade who already picked an FPS Mode other than the default keeps their choice.
        boolean ownChoice = upgrade && !p.fpsMode.get().equals("Balanced");
        if (kind != net.evadeclient.util.GpuInfo.Kind.INTEGRATED || ownChoice) {
            EvadeClient.config.save();
            return "kept";
        }
        p.applyLaptopProfile();
        EvadeClient.config.save();
        Notifications.push("Tuned for integrated graphics",
                "Max FPS, Render Scale " + Performance.LAPTOP_RENDER_SCALE + "% with Evade’s upscaler. Measure it: Performance > Benchmark Scene",
                Notifications.Level.SUCCESS, 9000);
        EvadeClient.LOG.info("First run: {} is integrated graphics, laptop profile applied", gpu);
        return "laptop";
    }

    // ------------------------------------------------------------------ the menu key hint

    /** The key that opens the menu, as the player set it. */
    public static String menuKey() {
        var cs = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
        return net.evadeclient.setting.KeySetting.keyName(cs == null ? com.mojang.blaze3d.platform.InputConstants.KEY_RSHIFT : cs.menuKey.get());
    }

    /**
     * Skipping the setup used to leave a new player with nothing that says how to open Evade: tells them once, if
     * they have never opened the menu. Returns whether it did.
     */
    public static boolean menuHint() {
        if (MenuState.menuOpened() || MenuState.hintSeen("menuKey")) return false;
        MenuState.markHintSeen("menuKey");
        Notifications.push(Lang.fmt("Press {0} for the Evade menu", menuKey()), "Mods, HUD, cosmetics and settings are all in there.",
                Notifications.Level.INFO, 10_000);
        return true;
    }

    // ------------------------------------------------------------------ Tune for my PC

    private static Benchmark.Result before;
    private static boolean tuning;
    private static int joinedTicks;

    /** True while a tune run is going. */
    public static boolean tuning() { return tuning; }

    /**
     * Start the tune now if in a world (a 10 second benchmark), else when the next world has loaded. Returns a line
     * for the setup screen to show.
     */
    public static String startTune() {
        Minecraft mc = Minecraft.getInstance();
        if (tuning) return "Already measuring…";
        if (mc.player == null || mc.level == null) {
            MenuState.setTunePending(true);
            return "We’ll measure for 10 seconds the next time you join a world.";
        }
        return beginRun() ? "Measuring for 10 seconds... keep the game in view." : "Couldn’t start: a benchmark is already running.";
    }

    private static boolean beginRun() {
        Performance p = EvadeClient.modules.get(Performance.class);
        if (p != null && !p.isEnabled()) p.setEnabled(true);
        if (p != null) p.fpsMode.set("Balanced"); // measure from the middle preset
        before = Benchmark.last();
        if (!Benchmark.start(10)) return false;
        tuning = true;
        MenuState.setTunePending(false);
        return true;
    }

    private static void tickTune(Minecraft mc) {
        if (mc.player == null || mc.level == null) { joinedTicks = 0; return; }
        joinedTicks++;
        if (joinedTicks == 100 && !inGameTest()) menuHint();
        // A tune picked outside a world starts a few seconds into the next one, once nothing is open.
        if (!tuning && MenuState.tunePending() && joinedTicks > 100 && mc.screen == null && !Benchmark.running()) {
            Notifications.push("Tune for my PC", "Measuring your FPS for 10 seconds…", true);
            beginRun();
        }
        if (!tuning || Benchmark.running()) return;
        tuning = false;
        Benchmark.Result r = Benchmark.last();
        if (r == null || r == before) return; // cancelled
        String mode = pick(r.avgFps(), r.low1());
        Performance p = EvadeClient.modules.get(Performance.class);
        if (p != null) {
            p.setEnabled(true);
            p.fpsMode.set(mode);
            EvadeClient.config.save();
        }
        lastPick = mode;
        Notifications.push("Tuned for your PC", String.format(Locale.ROOT, "%.0f FPS: FPS Mode set to %s", r.avgFps(), mode), true);
    }

    private static String lastPick;

    /** The FPS Mode the last tune picked this session, or null. */
    public static String lastPick() { return lastPick; }

    /** The FPS Mode for a measured average and 1% low (at Balanced). */
    public static String pick(double avg, double low1) {
        if (avg >= 160 && low1 >= 70) return "Quality";
        if (avg >= 75 && low1 >= 35) return "Balanced";
        return "Max FPS";
    }

    /** Test hook: open the setup over {@code parent}. */
    public static Screen wizard(Screen parent) { return new SetupWizardScreen(parent); }
}
