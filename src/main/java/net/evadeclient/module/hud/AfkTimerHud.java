package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.IdleClock;
import net.evadeclient.util.Lang;
import net.evadeclient.util.Notifications;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How long you've been away from the keyboard, and what happened meanwhile: hits you took, your lowest health, a death,
 * and when the server dropped you. It only watches: it never moves, clicks or keeps you connected.
 */
public class AfkTimerHud extends TextHudModule {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final long ALERT_EVERY_MS = 5_000;

    private final NumberSetting startAfter = add(new NumberSetting("Start After (s)", 60, 10, 600, 10)
            .describe("Seconds without a key, click or mouse movement before you count as away."));
    private final BooleanSetting showEvents = add(new BooleanSetting("Show What Happened", true)
            .describe("Under the time: hits you took, your lowest health and whether you died."));
    private final ModeSetting damageAlert = add(new ModeSetting("Damage Alert", "Sound", "Off", "Sound", "Sound & Taskbar")
            .describe("When something hurts you while you’re away: play a sound, and flash the game in your taskbar if you’re in another window."));
    private final BooleanSetting summary = add(new BooleanSetting("Welcome Back", true)
            .describe("When you come back, one pop-up says how long you were away and what you missed."));
    private final BooleanSetting disconnects = add(new BooleanSetting("Disconnect Time", true)
            .describe("If the server drops you while you’re away, a pop-up says when, and how long you’d been gone."));

    private boolean away;
    private long awaySince, lastAlert;
    private int hits;
    private float lowest;
    private boolean died;

    public AfkTimerHud() {
        super("AFK Timer", "How long you’ve been away from the keyboard, and what happened meanwhile.", 4, 118);
    }

    /** Whether you count as away right now (tests and other mods). */
    public boolean away() { return away; }

    @Override
    public void onTick() {
        long idle = IdleClock.idleMs(), now = System.currentTimeMillis();
        boolean isAway = idle >= startAfter.getInt() * 1000L;
        if (isAway && !away) {
            away = true;
            awaySince = now - idle;
            hits = 0;
            lowest = health();
            died = false;
        } else if (!isAway && away) {
            away = false;
            if (summary.get()) Notifications.push("Welcome back", String.join("  ·  ", report(now)),
                    hits > 0 || died ? Notifications.Level.WARN : Notifications.Level.INFO, 7000);
        }
        if (!away) return;
        lowest = Math.min(lowest, health());
        if (mc.player.isDeadOrDying()) died = true;
    }

    private static float health() { return mc.player.getHealth() + mc.player.getAbsorptionAmount(); }

    /** "Away 12:05", then what happened. */
    private List<String> report(long now) {
        List<String> out = new ArrayList<>();
        out.add(Lang.fmt("Away for {0}", clock(now - awaySince)));
        out.addAll(events());
        return out;
    }

    private List<String> events() {
        List<String> out = new ArrayList<>(2);
        if (hits > 0) {
            String hearts = String.format(Locale.ROOT, "%.1f", lowest / 2).replace(".0", "");
            out.add((hits == 1 ? Lang.tr("Hit once") : Lang.fmt("Hit {0} times", hits)) + ", " + Lang.fmt("lowest {0} hearts", hearts));
        }
        if (died) out.add(Lang.tr("You died"));
        return out;
    }

    /** 4:05, or 1:04:05 from an hour on. */
    public static String clock(long ms) {
        long s = Math.max(0, ms / 1000), h = s / 3600;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    @Override
    public void onServerPacket(Packet<?> packet) {
        if (!away || !isEnabled() || mc.player == null || !(packet instanceof ClientboundDamageEventPacket hurt) || hurt.entityId() != mc.player.getId()) return;
        hits++;
        long now = System.currentTimeMillis();
        if (damageAlert.is("Off") || now - lastAlert < ALERT_EVERY_MS) return;
        lastAlert = now;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.2f, 1f));
        //#if MC26
        //$$ if (damageAlert.is("Sound & Taskbar") && !mc.isWindowActive()) org.lwjgl.sdl.SDLVideo.SDL_FlashWindow(mc.getWindow().handle(), org.lwjgl.sdl.SDLVideo.SDL_FLASH_UNTIL_FOCUSED);
        //#else
        if (damageAlert.is("Sound & Taskbar") && !mc.isWindowActive()) GLFW.glfwRequestWindowAttention(mc.getWindow().handle());
        //#endif
    }

    /** Leaving on purpose takes a click, so a world that goes while you're away is the server dropping you. */
    @Override
    protected void onWorldLeft() {
        if (away && isEnabled() && disconnects.get()) {
            long now = System.currentTimeMillis();
            List<String> parts = new ArrayList<>(List.of(Lang.fmt("At {0}, after {1} away", LocalTime.now().format(TIME), clock(now - awaySince))));
            parts.addAll(events());
            Notifications.push("Disconnected while you were away", String.join("  ·  ", parts), Notifications.Level.WARN, 15_000);
        }
        away = false;
    }

    @Override
    protected void onDisable() { away = false; }

    @Override
    protected List<String> lines(boolean preview) {
        if (!away) return preview ? List.of("AFK: 12:05") : List.of();
        List<String> out = new ArrayList<>();
        out.add("AFK: " + clock(System.currentTimeMillis() - awaySince));
        if (showEvents.get()) out.addAll(events());
        return out;
    }
}
