package net.evadeclient.legacy;

import net.evadeclient.legacy.mods.Controls;
import net.evadeclient.legacy.mods.Huds;
import net.evadeclient.legacy.mods.Misc;
import net.evadeclient.legacy.mods.Visuals;
import net.evadeclient.legacy.module.HudModule;
import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.ui.EvadeMenu;
import net.evadeclient.legacy.ui.Gfx;
import net.evadeclient.legacy.ui.HudEditor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.Window;
import org.apache.logging.log4j.LogManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Evade for Minecraft 1.8.9. The mixins call in here; everything else lives in the modules. */
public final class Evade {
    private Evade() {}

    public static final List<Module> MODULES = new ArrayList<Module>();
    public static Config config;
    public static String version = "";

    public static Controls.Zoom zoom;
    public static Controls.Freelook freelook;
    public static Controls.Crosshair crosshair;
    public static Controls.FovChanger fov;
    public static Controls.BlockOutline outline;
    public static Controls.TimeChanger time;
    public static Controls.WeatherChanger weather;
    public static Controls.NoHurtCam hurtCam;
    public static Controls.Performance performance;
    public static Huds.ToggleSprint toggleSprint;
    public static Visuals.Fullbright fullbright;
    public static Visuals.OldAnimations animations;
    public static Visuals.HitColour hitColour;
    public static Visuals.Hitboxes hitboxes;
    public static Visuals.NoRender noRender;
    public static Visuals.NoFog noFog;
    public static Visuals.Nametags nametags;
    public static Visuals.Particles particles;
    public static Visuals.ItemView itemView;
    public static Visuals.MotionBlur motionBlur;
    public static Visuals.DamageTint damageTint;
    public static Visuals.Scoreboard scoreboard;
    public static Misc.Client client;
    public static Misc.BetterChat chat;
    public static Misc.TabTweaks tab;
    public static Misc.NickHider nick;
    public static Misc.AutoGG autoGG;

    private static int saveTimer;

    /** Once, when the game's window and renderer exist. */
    public static void start(MinecraftClient mc) {
        if (config != null) return;
        version = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("evade").get().getMetadata().getVersion().getFriendlyString();
        Collections.addAll(MODULES, Controls.all());
        Collections.addAll(MODULES, Huds.all());
        Collections.addAll(MODULES, Visuals.all());
        Collections.addAll(MODULES, Misc.all());
        zoom = of(Controls.Zoom.class); freelook = of(Controls.Freelook.class); crosshair = of(Controls.Crosshair.class); fov = of(Controls.FovChanger.class);
        outline = of(Controls.BlockOutline.class); time = of(Controls.TimeChanger.class); weather = of(Controls.WeatherChanger.class);
        hurtCam = of(Controls.NoHurtCam.class); performance = of(Controls.Performance.class); toggleSprint = of(Huds.ToggleSprint.class);
        fullbright = of(Visuals.Fullbright.class); animations = of(Visuals.OldAnimations.class); hitColour = of(Visuals.HitColour.class);
        hitboxes = of(Visuals.Hitboxes.class); noRender = of(Visuals.NoRender.class); noFog = of(Visuals.NoFog.class); nametags = of(Visuals.Nametags.class);
        particles = of(Visuals.Particles.class); itemView = of(Visuals.ItemView.class); motionBlur = of(Visuals.MotionBlur.class);
        damageTint = of(Visuals.DamageTint.class); scoreboard = of(Visuals.Scoreboard.class);
        client = of(Misc.Client.class); chat = of(Misc.BetterChat.class); tab = of(Misc.TabTweaks.class); nick = of(Misc.NickHider.class); autoGG = of(Misc.AutoGG.class);
        Config c = new Config(mc.runDirectory);
        c.load();
        config = c;
        LauncherBridge.start(mc.runDirectory);
        LogManager.getLogger("Evade").info("Evade {} for Minecraft 1.8.9: {} mods", version, MODULES.size());
    }

    private static <M extends Module> M of(Class<M> type) {
        for (Module m : MODULES) if (type.isInstance(m)) return type.cast(m);
        throw new IllegalStateException(type.getName());
    }

    /** Whether {@code m} exists and is on (mixins may run before {@link #start}). */
    public static boolean on(Module m) { return m != null && m.on(); }

    public static void tick(MinecraftClient mc) {
        if (config == null) return;
        if (mc.player != null && mc.world != null && !mc.isPaused()) for (Module m : MODULES) if (m.on()) m.tick();
        if (++saveTimer >= 100) { saveTimer = 0; config.save(); }
        if (saveTimer % 20 == 0) LauncherBridge.update(mc);
    }

    /** The game is closing normally. */
    public static void stop() {
        if (config == null) return;
        config.save();
        LauncherBridge.closing();
    }

    /** A key or button went down in the game (no screen open). */
    public static void pressed(int code) {
        if (config == null || code == 0) return;
        if (code < 0) Huds.Cps.click(code);
        if (client.menu.get() == code) { MinecraftClient.getInstance().setScreen(new EvadeMenu(null)); return; }
        for (Module m : MODULES) if (m.toggleKey.get() == code) m.setOn(!m.on());
    }

    public static void hud(MinecraftClient mc) {
        if (config == null || mc.player == null || mc.options.debugEnabled) { if (scoreboard != null) scoreboard.show(null); return; }
        if (mc.currentScreen instanceof HudEditor) return;
        Window w = new Window(mc);
        Gfx.begin(w.getScaleFactor());
        float sw = (float) w.getScaledWidth(), sh = (float) w.getScaledHeight();
        if (damageTint.on()) damageTint.draw(sw, sh);
        for (Module m : MODULES) if (m.on() && m instanceof HudModule && ((HudModule) m).visible()) ((HudModule) m).render(sw, sh, false);
        Gfx.end();
    }
}
