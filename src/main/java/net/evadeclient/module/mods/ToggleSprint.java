package net.evadeclient.module.mods;

import net.evadeclient.util.Keys;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.TextHudModule;
import net.evadeclient.module.hud.CompassHud;
import net.evadeclient.render.RenderContext;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.StringSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;

/**
 * Tap your sprint/sneak key to toggle instead of holding it. Shows the state on screen.
 *
 * <p>Nothing presses the game's keys: {@code ToggleSprintInputMixin} adds the toggled state to the movement input
 * the game builds each tick, exactly as if the key were held. So the key bindings always reflect the real keys,
 * turning the module off lets go at once, and the game's own "Sprint: Toggle" / "Sneak: Toggle" options win:
 * while one of them is on, this module leaves that key alone (and only shows its state). Only the input is held, so
 * the game's own rules (hunger, moving forward, blindness) still decide whether you actually sprint, at vanilla speed.
 */
public class ToggleSprint extends TextHudModule {
    /** Default x: centred on screen (see {@link #resolveX}); dragging it in the HUD editor stores a real position. */
    private static final int CENTRED = Integer.MIN_VALUE;
    /** Default y: just under the Direction HUD. */
    private static final int DEFAULT_Y = 26;
    private static final String REMEMBER = "Remember", ON = "On", OFF = "Off";

    // ---- Sprint
    private final ModeSetting sprintMode = add(new ModeSetting("Sprint Mode", "Toggle", "Toggle", "Hold", "Always")
            .describe("Toggle: tap to start or stop sprinting. Hold: sprint only while the key is held. Always: always sprint when you can."));
    private final KeySetting toggleKey = add(new KeySetting("Toggle Key", Keys.NONE, true)
            .describe("A separate key that toggles sprint, leaving the game’s sprint key as a normal hold. None uses the sprint key itself."));
    private final BooleanSetting keepRunning = add(new BooleanSetting("Keep Sprint While Running", true)
            .describe("Pressing the sprint key while you run forward never turns a toggled sprint off. Tap it while you’re not moving forward to turn it off. The separate Toggle Key always toggles."));
    private final ModeSetting sprintOnJoin = add(new ModeSetting("Sprint On Join", REMEMBER, REMEMBER, ON, OFF)
            .describe("Whether sprint starts toggled on when you join a world or server. Remember keeps it as you left it."));

    // ---- Sneak
    private final BooleanSetting sneak = add(new BooleanSetting("Toggle Sneak", false)
            .describe("Tap sneak to stay sneaking, tap again to stand. Off while the game’s own Sneak: Toggle is on."));
    private final ModeSetting sneakOnJoin = add(new ModeSetting("Sneak On Join", OFF, REMEMBER, ON, OFF)
            .describe("Whether a toggled sneak starts on when you join a world or server. Remember keeps it as you left it."));
    private final BooleanSetting releaseMounting = add(new BooleanSetting("Release Sneak When Mounting", true)
            .describe("Stand up when you get on a horse, boat or minecart, so a toggled sneak doesn’t get you straight off again."));
    private final BooleanSetting releaseFlying = add(new BooleanSetting("Release Sneak When Flying", true)
            .describe("Stand up when you start flying or gliding, so you don’t keep sinking. Tap sneak again to toggle it back."));
    private final BooleanSetting releaseWater = add(new BooleanSetting("Release Sneak In Water", false)
            .describe("Stand up when you go into water, so you don’t keep sinking. Tap sneak again to toggle it back."));
    private final BooleanSetting pauseInMenus = add(new BooleanSetting("Pause In Menus", true)
            .describe("Let go of a toggled sprint and sneak while a menu or chat is open; they come back when it closes. In inventories and chests they always let go."));

    // ---- Status line
    private final BooleanSetting showHud = add(new BooleanSetting("Show Status", true)
            .describe("Shows a line of text on screen saying whether you’re sprinting or sneaking, and why."));
    private final StringSetting sprintToggledText = add(label("Sprint Toggled Text", "Sprinting (Toggled)")
            .describe("What the status line says while sprint is toggled on. Leave blank to hide that line."));
    private final StringSetting sprintHeldText = add(label("Sprint Held Text", "Sprinting (Key Held)")
            .describe("What the status line says while you hold the sprint key. Leave blank to hide that line."));
    private final StringSetting sprintVanillaText = add(label("Sprint Vanilla Text", "Sprinting (Vanilla)")
            .describe("What the status line says while you sprint the normal way (double-tap forward). Leave blank to hide that line."));
    private final StringSetting sneakToggledText = add(label("Sneak Toggled Text", "Sneaking (Toggled)")
            .describe("What the status line says while sneak is toggled on. Leave blank to hide that line."));
    private final StringSetting sneakHeldText = add(label("Sneak Held Text", "Sneaking (Key Held)")
            .describe("What the status line says while you hold the sneak key. Leave blank to hide that line."));
    private final BooleanSetting showWhenIdle = add(new BooleanSetting("Show When Idle", false)
            .describe("Show a line even when you’re neither sprinting nor sneaking."));
    private final StringSetting idleText = add(label("Idle Text", "Walking")
            .describe("What the status line says while you’re neither sprinting nor sneaking, with Show When Idle on."));

    // ---- Remembered between sessions (never shown)
    private final BooleanSetting lastSprint = add(new BooleanSetting("Last Sprint", true).hidden());
    private final BooleanSetting lastSneak = add(new BooleanSetting("Last Sneak", false).hidden());

    private boolean sprinting = true, sneaking;
    private final Tap sprintTap = new Tap(), sneakTap = new Tap();
    /** The sprint key turned sprint off and is still down: going forward before letting go of it turns sprint back on. */
    private boolean offByHeldKey;

    /** The separate Toggle Key's state at the last poll (it's polled every frame and every tick). */
    private boolean keyWasDown, keyPrimed;
    /** Context for "Release Sneak When ...": what the player was doing at the last check. */
    private boolean wasRiding, wasFlying, wasInWater, contextPrimed;
    /** The connection the join state was last applied for (a new one is a new world or server). */
    private final net.evadeclient.util.Held<ClientPacketListener> joinedHandler = new net.evadeclient.util.Held<>();
    /** Client tick at which to save the remembered state (-1: nothing pending). Saving is batched, not per tap. */
    private long saveAt = -1;

    public ToggleSprint() {
        super("Toggle Sprint", "Tap sprint or sneak to toggle them.", Category.MODS, CENTRED, DEFAULT_Y);
        setEnabled(true);
    }

    private static StringSetting label(String name, String text) {
        return new StringSetting(name, text, "text, blank hides it").maxLength(48);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.options == null) return;
        applyJoinState();
        updateContext();
        boolean screen = mc.screen != null;
        if (managesSprint() && sprintMode.is("Toggle")) {
            if (separateKey()) {
                sprintTap.reset();
                pollToggleKey();
            } else {
                keyPrimed = false;
                pollSprintKey(screen);
            }
        } else {
            sprintTap.reset();
            keyPrimed = false;
        }
        if (managesSneak()) {
            if (sneakTap.poll(mc.options.keyShift, screen)) {
                sneaking = !sneaking;
                remember();
            }
        } else {
            sneakTap.reset();
            // Turning Toggle Sneak off (or the game's own toggle on) stands you up.
            sneaking = false;
        }
        if (saveAt >= 0 && EvadeClient.ticks >= saveAt) flushSave();
    }

    /** The separate Toggle Key is also polled every frame, so a tap shorter than a tick still counts. */
    @Override
    public void onRender(RenderContext ctx) {
        if (mc.player != null && managesSprint() && sprintMode.is("Toggle") && separateKey()) pollToggleKey();
    }

    @Override
    protected void onEnable() {
        sprintTap.reset();
        sneakTap.reset();
        keyPrimed = false;
        contextPrimed = false;
    }

    @Override
    protected void onDisable() {
        // Nothing to release: the keys were never pressed for you, so the real keys take over at once.
        sneaking = false;
        sprintTap.reset();
        sneakTap.reset();
        keyPrimed = false;
        contextPrimed = false;
        if (saveAt >= 0) flushSave();
    }

    /** Whether this module toggles sprint (not while the game's own Sprint: Toggle option is on). */
    private boolean managesSprint() {
        return !mc.options.toggleSprint().get();
    }

    /** Whether this module toggles sneak (Toggle Sneak on, and the game's own Sneak: Toggle option off). */
    private boolean managesSneak() {
        return sneak.get() && !mc.options.toggleCrouch().get();
    }

    /** Whether a separate Toggle Key is bound (otherwise the game's sprint key toggles). */
    private boolean separateKey() {
        return toggleKey.get() != Keys.NONE;
    }

    /**
     * Pause In Menus: toggled states are let go while a screen is open, and apply again as soon as it closes.
     * Inventories and chests always let go, whatever the setting: holding sprint or sneak while you move items isn't
     * something a player can do by hand, and servers can see it (the movement input is sent to them).
     */
    private boolean pausedForMenu() {
        if (mc.screen instanceof AbstractContainerScreen<?>) return true;
        return pauseInMenus.get() && mc.screen != null;
    }

    /** Sprint held for you this tick: toggled on (Toggle) or always (Always); never in Hold mode. */
    private boolean holdsSprint() {
        if (!isEnabled() || !hooksActive() || !managesSprint() || pausedForMenu()) return false;
        return sprintMode.is("Always") || (sprintMode.is("Toggle") && sprinting);
    }

    private boolean holdsSneak() {
        return isEnabled() && hooksActive() && sneaking && managesSneak() && !pausedForMenu();
    }

    /** Sprint is toggled on, by this module or by the game's own toggle option. */
    private boolean sprintToggled() {
        if (!managesSprint()) return mc.options.keySprint.isDown();
        return sprintMode.is("Always") || (sprintMode.is("Toggle") && sprinting);
    }

    /** Sneak is toggled on, by this module or by the game's own toggle option. */
    private boolean sneakToggled() {
        if (mc.options.toggleCrouch().get()) return mc.options.keyShift.isDown();
        return sneak.get() && sneaking;
    }

    /**
     * The sprint key as the toggle. Keep Sprint While Running: with sprint on, pressing it while going forward changes
     * nothing, and neither does pressing it just before forward. Otherwise a press out of habit in a fight turned the
     * toggle off unnoticed: you ran on until the next hit ended the sprint, then walked.
     */
    private void pollSprintKey(boolean screen) {
        boolean forward = mc.options.keyUp.isDown();
        boolean keep = keepRunning.get();
        if (sprintTap.poll(mc.options.keySprint, screen) && !(keep && sprinting && forward)) {
            flipSprint();
            offByHeldKey = !sprinting;
        }
        if (!mc.options.keySprint.isDown() || screen) offByHeldKey = false;
        else if (keep && offByHeldKey && forward) {
            offByHeldKey = false;
            if (!sprinting) flipSprint();
        }
    }

    private void flipSprint() {
        sprinting = !sprinting;
        remember();
    }

    /** Test hook: the module's own sprint toggle (what Toggle mode holds), whatever the mode. */
    public boolean sprintingForTest() { return sprinting; }

    /** Test hook: the module's own sneak toggle. */
    public boolean sneakingForTest() { return sneaking; }

    // ------------------------------------------------------------------ remembered state and join

    /** Note the current toggles as the ones to Remember, and save them shortly (taps in a row save once). */
    private void remember() {
        lastSprint.set(sprinting);
        lastSneak.set(sneaking);
        if (saveAt < 0) saveAt = EvadeClient.ticks + 20;
    }

    private void flushSave() {
        saveAt = -1;
        if (EvadeClient.config == null) return;
        try {
            EvadeClient.config.save();
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("ToggleSprint: couldn't save the toggle state", e);
        }
    }

    /**
     * On joining a world or server (a new connection, not a dimension change), start sprint and sneak as Sprint On
     * Join / Sneak On Join say: as you left them, on, or off.
     */
    private void applyJoinState() {
        ClientPacketListener handler = mc.getConnection();
        if (handler == null || mc.level == null || mc.player == null || handler == joinedHandler.get()) return;
        joinedHandler.set(handler);
        sprinting = startState(sprintOnJoin, lastSprint.get());
        sneaking = startState(sneakOnJoin, lastSneak.get());
        sprintTap.reset();
        sneakTap.reset();
        keyPrimed = false;
        contextPrimed = false;
    }

    private static boolean startState(ModeSetting mode, boolean last) {
        if (mode.is(ON)) return true;
        if (mode.is(OFF)) return false;
        return last;
    }

    // ------------------------------------------------------------------ context release

    /**
     * Release Sneak When Mounting / Flying / In Water: a toggled sneak is let go the moment you get on something,
     * start flying or gliding, or go into water. Only on that edge, so tapping sneak again toggles it back on.
     */
    private void updateContext() {
        LocalPlayer p = mc.player;
        if (p == null) {
            contextPrimed = false;
            return;
        }
        boolean riding = p.isPassenger();
        boolean flying = p.getAbilities().flying || p.isFallFlying();
        boolean water = p.isInWater();
        if (contextPrimed && sneaking && managesSneak()
                && ((releaseMounting.get() && riding && !wasRiding)
                || (releaseFlying.get() && flying && !wasFlying)
                || (releaseWater.get() && water && !wasInWater))) {
            sneaking = false;
            remember();
        }
        wasRiding = riding;
        wasFlying = flying;
        wasInWater = water;
        contextPrimed = true;
    }

    // ------------------------------------------------------------------ separate toggle key

    /** Rising edge of the Toggle Key made in game: a key held while a screen closes is not a tap. */
    private void pollToggleKey() {
        boolean screen = mc.screen != null;
        boolean down = physicallyDown(toggleKey.get());
        if (keyPrimed && !screen && !keyWasDown && down) flipSprint();
        keyWasDown = down;
        keyPrimed = true;
    }

    /** The real state of a key or mouse button, whatever screen is open. */
    private static boolean physicallyDown(int code) {
        if (code == Keys.NONE) return false;
        try {
            if (KeySetting.isMouse(code))
                return Keys.mouseDown(KeySetting.mouseButton(code));
            return Keys.keyDown(code);
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ input hook

    private static ToggleSprint instance() {
        return EvadeClient.modules == null ? null : EvadeClient.modules.get(ToggleSprint.class);
    }

    /** The sprint input for this tick: the real key, or held for you while toggled on. Called by the input mixin. */
    public static boolean sprintInput(boolean keyDown) {
        if (keyDown) return true;
        ToggleSprint t = instance();
        return t != null && mc.player != null && t.holdsSprint();
    }

    /**
     * The sneak input for this tick: the real key, or held for you while toggled on. Called by the input mixin,
     * right before the game uses the input, so a toggled sneak is already let go in the tick you mount or take off.
     */
    public static boolean sneakInput(boolean keyDown) {
        ToggleSprint t = instance();
        if (t != null && t.isEnabled() && t.hooksActive() && mc.player != null) {
            t.applyJoinState();
            t.updateContext();
        }
        if (keyDown) return true;
        return t != null && mc.player != null && t.holdsSneak();
    }

    /**
     * Turns one key binding into taps: one per press made in game, however short. A tap shorter than a tick still
     * counts (the binding's press counter catches it), holding the key down counts once (key repeat is ignored),
     * and a key already held when a screen closes is not a tap.
     */
    private static final class Tap {
        private boolean wasDown, screenWas, primed;

        /** @return true once for each new press since the last poll */
        boolean poll(KeyMapping bind, boolean screen) {
            int presses = 0;
            while (bind.consumeClick()) presses++;
            boolean down = bind.isDown();
            boolean tap = primed && !screen && !screenWas && !wasDown && (down || presses > 0);
            wasDown = down;
            screenWas = screen;
            primed = true;
            return tap;
        }

        /** Forget the key's history: the next poll only catches up with it (stale presses aren't taps). */
        void reset() {
            primed = false;
        }
    }

    // ------------------------------------------------------------------ HUD

    @Override
    public int resolveX(int screenW) {
        // Centred by default; once dragged it behaves like any element.
        if (x != CENTRED) return super.resolveX(screenW);
        return Math.max(0, (screenW - scaledWidth()) / 2);
    }

    @Override
    public int resolveY(int screenH) {
        // At its default spot it stays under a centred Direction HUD, wherever that is pushed (e.g. by boss bars).
        if (x == CENTRED && y == DEFAULT_Y && EvadeClient.modules != null) {
            CompassHud compass = EvadeClient.modules.get(CompassHud.class);
            if (compass != null && compass.isEnabled() && compass.shouldShow()) {
                int below = compass.resolveY(screenH) + compass.scaledHeight() + 2;
                if (below < screenH / 3) return Math.max(DEFAULT_Y, below);
            } else {
                // No Direction HUD: sit near the top, below any boss bars.
                return clampY(2 + net.evadeclient.hud.HudDraw.bossBarBottom(), screenH);
            }
        }
        return super.resolveY(screenH);
    }

    /**
     * One line, by priority: sneak toggled, sneak held, sprint toggled, sprint key held, sprinting the vanilla way
     * (double-tap forward), then idle (only with Show When Idle). A state whose text is blank shows nothing.
     */
    @Override
    protected List<String> lines(boolean preview) {
        if (!showHud.get() && !preview) return new ArrayList<>();
        String text = statusText(preview);
        List<String> out = new ArrayList<>(1);
        if (text != null && !text.isBlank()) out.add(text);
        else if (preview) out.add(sprintToggledText.getDefault()); // every label blanked: still something to place
        return out;
    }

    private String statusText(boolean preview) {
        if (mc.options == null) return preview ? sprintToggledText.get() : null;
        LocalPlayer p = mc.player;
        if (sneakToggled()) return sneakToggledText.get();
        if (p != null && p.isShiftKeyDown()) return sneakHeldText.get();
        if (sprintToggled()) return sprintToggledText.get();
        if (mc.options.keySprint.isDown()) return sprintHeldText.get();
        if (p != null && p.isSprinting()) return sprintVanillaText.get();
        if (showWhenIdle.get()) return idleText.get();
        // The editor's sample when nothing is active: the line you'll usually see.
        return preview ? sprintToggledText.get() : null;
    }
}
