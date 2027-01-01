package net.evadeclient.module.mods;

import net.evadeclient.util.Keys;
import net.evadeclient.EvadeClient;
import net.evadeclient.mixin.KeyBindingAccessor;
import net.evadeclient.module.Category;
import net.evadeclient.module.TextHudModule;
import net.evadeclient.render.RenderContext;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.ClickTracker;
import net.evadeclient.util.Notifications;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Util;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Clicks the attack and/or use button for you at a steady rate, never faster than {@link #MAX_CPS} clicks per second.
 *
 * <p>How it clicks: right before the game reads its input each tick ({@code AutoClickerInputMixin}), this adds one
 * press to the Attack or Use key binding, exactly like a real click. The game then does what it always does with a
 * click (attack cooldown, swinging, using items), so nothing here goes around vanilla's own rules. It never clicks
 * while a menu, chat or the loading overlay is open, while the window is in the background, or in spectator mode.
 *
 * <p>Made for PvP. Auto clicks behave like clicks by hand, where the button goes up between clicks: in survival, vanilla
 * locks attacks for half a second after a swing at nothing, but only while the attack button is held down, so holding
 * the button for Hold Mouse used to lock the clicker after every miss while you turned from one player to the next.
 * Now the button counts as let go between auto clicks (exactly what 12 real clicks a second do), so a miss costs
 * nothing extra. A click the game would throw away anyway (eating, drinking, blocking, just after a menu) is never
 * spent: it waits and clicks the moment the game takes clicks again. Pause On Blocks only
 * pauses once you keep aiming at the same block (you're mining), so sweeping over the ground from one player to the
 * next keeps the rhythm.
 *
 * <p>Left Mode "Cooldown" is for 1.21 combat: instead of spamming, it swings only once your attack is charged (to the
 * Cooldown Charge percent) and you're aiming at a mob or player, so every hit lands at full damage and a swing at air
 * never resets your charge. It's the vanilla cooldown read straight off your own player; nothing is sent to the server
 * and nothing is faked.
 *
 * <p>The 12 CPS cap is enforced three ways, so no config edit, share code or server can raise it: the CPS sliders
 * stop at 12 (and a saved value above that loads as 12), {@link Pacer} clamps whatever rate it is given to 12, and a
 * rolling one-second window refuses any click that would make more than 12 presses of that button (your own clicks
 * included) within the last second. A server can switch the mod off ({@code evade:rules}) or lower the CPS further
 * through the Evade Server API, like any other mod.
 *
 * <p>Timed Hit (off by default) is for standing AFK at a grinder: once every Hit Interval seconds (30 by default) it
 * presses attack once, with no button held, exactly like one real click, so whatever you face (a mob in a grinder)
 * gets one normal hit. It is never randomised and never faster than once every {@link #MIN_TIMED_S} seconds, and the
 * 12 CPS cap still counts it. It only works on Evade Network and EvadeCraft (the two servers where the owner has
 * been told AFK hits are allowed) and in singleplayer; anywhere else it stays off. It keeps going while the game
 * window is in the background, as long as no menu is open (turn off Pause On Lost Focus with F3 + P to AFK
 * alt-tabbed). A server's Evade Server API rules switch it off with the rest of the module.
 */
public class AutoClicker extends TextHudModule {
    /** The hard cap: never more than this many presses of a button in any one second. */
    public static final int MAX_CPS = 12;
    /** Timed Hit: the shortest gap between two timed hits, in seconds. */
    public static final int MIN_TIMED_S = 5;
    /** The rolling window the cap is counted over. */
    static final long WINDOW_MS = 1000;

    /** Default x: centred on screen (see {@link #resolveX}); dragging it in the HUD editor stores a real position. */
    private static final int CENTRED = Integer.MIN_VALUE;
    private static final String HOLD_MOUSE = "Hold Mouse", TOGGLE_KEY = "Toggle Key", HOLD_KEY = "Hold Key";
    private static final String SPAM = "Spam", COOLDOWN = "Cooldown";

    // ---- Left click
    private final BooleanSetting left = add(new BooleanSetting("Left Click", true).group("Buttons")
            .describe("Auto click the attack button (left click)."));
    private final ModeSetting leftMode = add(new ModeSetting("Left Mode", SPAM, SPAM, COOLDOWN).group("Buttons").dependsOn(left)
            .describe("Spam: click at Left CPS. Cooldown: swing only when your attack is charged and you aim at a mob or player, for full-damage 1.21 combat hits."));
    private final NumberSetting leftCps = add(new NumberSetting("Left CPS", 10, 1, MAX_CPS, 0.5).group("Buttons").dependsOn(left)
            .describe("Left clicks per second, up to 12."));
    private final NumberSetting charge = add(new NumberSetting("Cooldown Charge", 100, 80, 100, 1).group("Buttons").dependsOn(left)
            .describe("Cooldown mode: how charged the attack must be before it swings, in percent. 100 is full damage; crits and sweeps need over 90."));
    private final BooleanSetting targetOnly = add(new BooleanSetting("Only On Target", false).group("Buttons").dependsOn(left)
            .describe("Spam mode: only click while you aim at a mob or player, never at air or blocks. Cooldown mode always does this."));
    private final BooleanSetting pauseOnBlocks = add(new BooleanSetting("Pause On Blocks", true).group("Buttons").dependsOn(left)
            .describe("Stop left clicking when you're mining: at once with a pickaxe, shovel, hoe or shears in hand, otherwise once you keep aiming at the same block for a quarter second."));
    private final BooleanSetting weaponsOnly = add(new BooleanSetting("Weapons Only", false).group("Buttons").dependsOn(left)
            .describe("Only left click while you hold a sword, axe, mace, spear or trident."));

    // ---- Right click
    private final BooleanSetting right = add(new BooleanSetting("Right Click", false).group("Buttons")
            .describe("Auto click the use button (right click): placing blocks, throwing, using items."));
    private final NumberSetting rightCps = add(new NumberSetting("Right CPS", 12, 1, MAX_CPS, 0.5).group("Buttons").dependsOn(right)
            .describe("Right clicks per second, up to 12."));
    private final BooleanSetting blocksOnly = add(new BooleanSetting("Blocks Only", false).group("Buttons").dependsOn(right)
            .describe("Only right click while you hold a block (for bridging and building)."));

    // ---- Activation
    private final ModeSetting activation = add(new ModeSetting("Activation", HOLD_MOUSE, HOLD_MOUSE, TOGGLE_KEY, HOLD_KEY).group("Activation")
            .describe("Hold Mouse: clicks while you hold left, right or both. Toggle Key: tap the Clicker Key to start or stop. Hold Key: clicks while you hold the Clicker Key."));
    private final KeySetting clickerKey = add(new KeySetting("Clicker Key", Keys.NONE, true).group("Activation")
            .describe("The key (or side mouse button) for Toggle Key and Hold Key. It clicks every button that is switched on above."));
    private final BooleanSetting announce = add(new BooleanSetting("Show Toggle Message", true).group("Activation")
            .describe("Show a message when the Toggle Key starts or stops clicking."));

    // ---- Timed Hit (AFK grinders)
    private final BooleanSetting timedHit = add(new BooleanSetting("Timed Hit", false).group("Timed Hit")
            .describe("Hit once every Hit Interval seconds with no button held, for standing AFK at a mob grinder. Only works on Evade Network, EvadeCraft and in singleplayer."));
    private final NumberSetting timedInterval = add(new NumberSetting("Hit Interval", 30, MIN_TIMED_S, 300, 1).group("Timed Hit").dependsOn(timedHit)
            .describe("Seconds between timed hits, 5 to 300. Every gap is the same; nothing is randomised."));

    // ---- Status line
    private final ModeSetting status = add(new ModeSetting("Show Status", "While Clicking", "While Clicking", "While Ready", "Off").group("Status")
            .describe("A line on screen showing your live clicks per second (and charge in Cooldown mode). While Ready also shows it when Toggle Key is on but you aren't clicking yet."));

    private final Pacer leftPacer = new Pacer(), rightPacer = new Pacer();
    /** Toggle Key: whether clicking is switched on. */
    private boolean toggledOn;
    /** Toggle Key edge detection (polled every frame and every tick). */
    private boolean keyWasDown, keyPrimed;
    /** Hold Mouse: whether each button was held at the last tick (a new hold lets the real click count first). */
    private boolean leftWasHeld, rightWasHeld;
    /** Whether each button was being auto clicked at the last tick (for the status line). */
    private boolean leftClicking, rightClicking;
    /** Aiming at the same block for this many ticks counts as mining (Pause On Blocks, non-tool items). */
    public static final int MINING_TICKS = 5;
    /** Pause On Blocks: the block aimed at and for how many ticks in a row. */
    private BlockPos aimedBlock;
    private int aimedTicks;
    /** Tests: treat the window as focused (the test window under xvfb may not be). */
    private static boolean ignoreFocusForTest;
    /** Tests: clicks this module has made since it was last reset. */
    private int leftMade, rightMade;
    /** Timed Hit: when the next hit is due (game clock, ns; MIN_VALUE = start the wait now), and hits made (tests). */
    private long nextTimedHit = Long.MIN_VALUE;
    private int timedMade;
    /** Timed Hit: whether it is waiting for its next hit right now (for the status line), and whether the server refused it. */
    private boolean timedActive, timedWarned;
    /** Tests: pretend to be connected to this address (null = use the real connection). */
    private static String serverForTest;

    /**
     * Minecraft accounts the Auto Clicker is registered for: jxmp (Evade's owner), 1qbra and notpacker. For every
     * other account the module is never registered, so it isn't in the menu, search, configs, profiles or share
     * codes, and can't click.
     */
    public static final java.util.UUID OWNER = java.util.UUID.fromString("af45d274-ea90-451c-9e1e-ca97dd3f4afa");
    /** 1qbra */
    public static final java.util.UUID ACCOUNT_1QBRA = java.util.UUID.fromString("bd369aa2-2db9-4566-ba6e-8072c5c9ed9a");
    /** notpacker */
    public static final java.util.UUID ACCOUNT_NOTPACKER = java.util.UUID.fromString("acb67c6b-da1a-49a4-b5c2-11635890f5f6");

    private static final Set<java.util.UUID> ALLOWED = Set.of(OWNER, ACCOUNT_1QBRA, ACCOUNT_NOTPACKER);

    /** Whether {@code id} is one of the accounts the Auto Clicker is registered for. */
    public static boolean allowed(java.util.UUID id) {
        return id != null && ALLOWED.contains(id);
    }

    /** Whether the signed-in account may use the Auto Clicker (false while the account isn't known yet). */
    public static boolean forThisAccount() {
        try {
            var mc = net.minecraft.client.Minecraft.getInstance();
            var user = mc == null ? null : mc.getUser();
            return user != null && allowed(user.getProfileId());
        } catch (RuntimeException e) {
            return false;
        }
    }

    public AutoClicker() {
        super("Auto Clicker", "Clicks for you at up to 12 CPS. Hold left or right, or use a key.", Category.MODS, CENTRED, 40);
    }

    @Override
    protected void onEnable() { resetState(); }

    @Override
    protected void onDisable() {
        resetState();
        toggledOn = false;
    }

    private void resetState() {
        leftPacer.reset();
        rightPacer.reset();
        keyPrimed = false;
        leftWasHeld = false;
        rightWasHeld = false;
        leftClicking = false;
        rightClicking = false;
        aimedBlock = null;
        aimedTicks = 0;
        nextTimedHit = Long.MIN_VALUE;
        timedActive = false;
        timedWarned = false;
    }

    /** The Toggle Key is also polled every frame, so a tap shorter than a tick still counts. */
    @Override
    public void onRender(RenderContext ctx) {
        if (activation.is(TOGGLE_KEY)) pollToggleKey();
    }

    @Override
    public String getSuffix() {
        if (!left.get() && !right.get()) return null;
        String l = left.get() ? (leftMode.is(COOLDOWN) ? "L CD" : "L " + fmt(leftCps.get())) : null;
        String r = right.get() ? "R " + fmt(rightCps.get()) : null;
        return l != null && r != null ? l + " · " + r : l != null ? l : r;
    }

    /** A CPS value, as a whole number where it is one (10) or one decimal otherwise (10.5). */
    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    // ------------------------------------------------------------------ the click

    /**
     * Called by the input mixin at the start of {@code MinecraftClient.handleInputEvents}, once per tick, right before
     * vanilla turns key presses into attacks and item uses.
     */
    public static void beforeInput() {
        AutoClicker a = EvadeClient.modules == null ? null : EvadeClient.modules.get(AutoClicker.class);
        if (a != null && a.isEnabled() && a.hooksActive()) a.tickInput();
    }

    private void tickInput() {
        LocalPlayer p = mc.player;
        if (activation.is(TOGGLE_KEY)) pollToggleKey();
        tickTimedHit(p);
        if (p == null || mc.gameMode == null || !canClickNow() || p.isSpectator() || !p.isAlive()) {
            // Paused: a click is never saved up to fire later, and a held button starts over when the pause ends.
            leftPacer.reset();
            rightPacer.reset();
            leftWasHeld = false;
            rightWasHeld = false;
            leftClicking = false;
            rightClicking = false;
            return;
        }
        long now = Util.getNanos();
        boolean leftHeld = mc.options.keyAttack.isDown(), rightHeld = mc.options.keyUse.isDown();
        boolean leftActive, rightActive;
        if (activation.is(HOLD_MOUSE)) {
            leftActive = leftHeld;
            rightActive = rightHeld;
            // A fresh hold: that press was a real click, so the first auto click comes one interval after it.
            if (leftHeld && !leftWasHeld) leftPacer.startAfter(now, leftCps.get());
            if (rightHeld && !rightWasHeld) rightPacer.startAfter(now, rightCps.get());
        } else {
            boolean on = activation.is(TOGGLE_KEY) ? toggledOn : physicallyDown(clickerKey.get());
            leftActive = on;
            rightActive = on;
        }
        leftWasHeld = leftHeld;
        rightWasHeld = rightHeld;
        updateAim();

        leftClicking = left.get() && leftActive && leftAllowed(p);
        rightClicking = right.get() && rightActive && rightAllowed(p);
        if (leftClicking) {
            // The game would swallow this click (miss lockout, or eating/blocking): wait, and click the moment it
            // takes clicks again instead of spending one of the 12 on nothing.
            if (attackLocked(p)) {
                leftPacer.ready();
            } else if (leftMode.is(COOLDOWN)) {
                // Cooldown mode: only swing once your own attack has charged to the set percent (read off the player,
                // never sent or faked), and still within the pacer and the 12 cap.
                if (charged(p) && leftPacer.due(now, leftCps.get()) && underCap(true)) click(mc.options.keyAttack, true);
            } else if (leftPacer.due(now, leftCps.get()) && underCap(true)) {
                click(mc.options.keyAttack, true);
            }
        } else {
            leftPacer.reset();
        }
        if (rightClicking) {
            if (p.isUsingItem()) rightPacer.ready();
            else if (rightPacer.due(now, rightCps.get()) && underCap(false)) click(mc.options.keyUse, false);
        } else {
            rightPacer.reset();
        }
    }

    /** In game, with the cursor captured: no menu, chat or loading overlay, and the window in front. */
    private boolean canClickNow() {
        if (mc.screen != null || mc.getOverlay() != null) return false;
        return ignoreFocusForTest || (mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed());
    }

    /** Whether an attack press right now would do nothing: vanilla's miss lockout, or an item in use. */
    private static boolean attackLocked(LocalPlayer p) {
        return mc.missTime > 0 || p.isUsingItem();
    }

    /** Cooldown mode: your own attack is charged to at least the set percent (vanilla's value, read-only). */
    private boolean charged(LocalPlayer p) {
        return p.getAttackStrengthScale(0.5f) >= charge.get() / 100.0;
    }

    /** Aiming at a mob or player. */
    private static boolean onEntity() {
        return mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY;
    }

    /** Pause On Blocks: counts the ticks the crosshair has stayed on the same block. */
    private void updateAim() {
        if (mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = b.getBlockPos();
            if (pos.equals(aimedBlock)) aimedTicks++;
            else {
                aimedBlock = pos.immutable();
                aimedTicks = 1;
            }
        } else {
            aimedBlock = null;
            aimedTicks = 0;
        }
    }

    /** Mining: a mining tool on any block at once, anything else after {@link #MINING_TICKS} ticks on one block. */
    private boolean mining(LocalPlayer p) {
        if (aimedTicks <= 0) return false;
        return isMiningTool(p.getMainHandItem()) || aimedTicks >= MINING_TICKS;
    }

    private boolean leftAllowed(LocalPlayer p) {
        if (pauseOnBlocks.get() && mining(p)) return false;
        if (weaponsOnly.get() && !isWeapon(p.getMainHandItem())) return false;
        // Cooldown mode (and Only On Target) never swing at air or blocks: in 1.21 a swing at air resets your charge.
        // Not clicking there also hands the attack button back to vanilla, so holding left on a block still mines.
        if ((leftMode.is(COOLDOWN) || targetOnly.get()) && !onEntity()) return false;
        return true;
    }

    private boolean rightAllowed(LocalPlayer p) {
        if (!blocksOnly.get()) return true;
        return p.getMainHandItem().getItem() instanceof BlockItem || p.getOffhandItem().getItem() instanceof BlockItem;
    }

    private static boolean isWeapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(Items.MACE) || s.is(Items.TRIDENT) || isSpear(s);
    }

    /** Spears, matched by id so this compiles whether or not a spear item or tag exists in these mappings. */
    private static boolean isSpear(ItemStack s) {
        return !s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith("_spear");
    }

    private static boolean isMiningTool(ItemStack s) {
        return s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS) || s.is(ItemTags.HOES) || s.is(Items.SHEARS);
    }

    /**
     * The hard cap: a click is only allowed while fewer than {@link #MAX_CPS} presses of that button (yours and this
     * mod's) happened in the last second. Checked on top of the pacing, whatever the settings say.
     */
    private static boolean underCap(boolean isLeft) {
        return ClickTracker.cps(isLeft, WINDOW_MS) < MAX_CPS;
    }

    /** One press of {@code bind}, exactly as a real click: vanilla handles it later in the same input pass. */
    private void click(KeyMapping bind, boolean isLeft) {
        KeyBindingAccessor acc = (KeyBindingAccessor) bind;
        acc.evade$setTimesPressed(acc.evade$getTimesPressed() + 1);
        // Counted like a real click, so the CPS counter shows the true rate and the cap sees it.
        ClickTracker.press(isLeft);
        if (isLeft) leftMade++; else rightMade++;
    }

    // ------------------------------------------------------------------ Timed Hit

    /**
     * Timed Hit: one attack press every Hit Interval seconds while the module is on, with no button needed. Waits (and
     * starts the gap over) while a menu is open, while dead or in spectator, and on servers it isn't for.
     */
    private void tickTimedHit(LocalPlayer p) {
        boolean inWorld = p != null && mc.gameMode != null && mc.screen == null && mc.getOverlay() == null
                && !p.isSpectator() && p.isAlive();
        if (!timedHit.get() || !inWorld) {
            nextTimedHit = Long.MIN_VALUE;
            timedActive = false;
            return;
        }
        if (!timedHitAllowedHere()) {
            nextTimedHit = Long.MIN_VALUE;
            timedActive = false;
            if (!timedWarned) {
                timedWarned = true;
                Notifications.push(getName(), "Timed Hit only works on Evade Network, EvadeCraft and singleplayer", false);
            }
            return;
        }
        timedWarned = false;
        timedActive = true;
        long now = Util.getNanos();
        long gap = timedIntervalNs(timedInterval.get());
        if (nextTimedHit == Long.MIN_VALUE) {
            nextTimedHit = now + gap;
            return;
        }
        if (now < nextTimedHit) return;
        // Eating or vanilla's miss lockout would swallow the press: wait for the next tick instead of losing the hit.
        if (attackLocked(p) || !underCap(true)) return;
        click(mc.options.keyAttack, true);
        timedMade++;
        nextTimedHit = now + gap; // a fixed gap from this hit: a late tick never makes two hits close together
    }

    /** The gap for {@code seconds}, never under {@link #MIN_TIMED_S} (NaN counts as the minimum). */
    static long timedIntervalNs(double seconds) {
        double s = Double.isNaN(seconds) ? MIN_TIMED_S : Math.max(MIN_TIMED_S, Math.min(300, seconds));
        return Math.round(s * 1_000_000_000L);
    }

    /** Timed Hit works in singleplayer and on Evade Network and EvadeCraft only. */
    private static boolean timedHitAllowedHere() {
        if (serverForTest != null) return timedHitAllowedOn(serverForTest);
        if (mc.isLocalServer()) return true;
        var entry = mc.getCurrentServer();
        return entry != null && timedHitAllowedOn(entry.ip);
    }

    /**
     * Whether Timed Hit is allowed on a server address: Evade Network (evadenetwork.com, the old evadeclient.com
     * address, or its IP) or EvadeCraft (evadecraft.com), with any subdomain or port.
     */
    public static boolean timedHitAllowedOn(String address) {
        if (address == null) return false;
        String host = address.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) return false;
        int colon = host.indexOf(':');
        if (colon >= 0) host = host.substring(0, colon);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.equals("104.193.178.28")) return true;
        for (String d : new String[]{"evadenetwork.com", "evadeclient.com", "evadecraft.com"})
            if (host.equals(d) || host.endsWith("." + d)) return true;
        return false;
    }

    // ------------------------------------------------------------------ Clicker Key

    /** Rising edge of the Clicker Key made in game flips Toggle Key clicking on or off. */
    private void pollToggleKey() {
        boolean inGame = mc.screen == null;
        boolean down = physicallyDown(clickerKey.get());
        if (keyPrimed && inGame && !keyWasDown && down) {
            toggledOn = !toggledOn;
            if (!toggledOn) {
                leftPacer.reset();
                rightPacer.reset();
            }
            if (announce.get()) Notifications.push(getName(), toggledOn ? "Clicking on" : "Clicking off", toggledOn);
        }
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

    // ------------------------------------------------------------------ status line

    @Override
    public int resolveX(int screenW) {
        if (x != CENTRED) return super.resolveX(screenW);
        return Math.max(0, (screenW - scaledWidth()) / 2);
    }

    /** "Auto Clicker: 11 CPS", "Auto Clicker: L 10 · R 11 CPS", or with Cooldown "Auto Clicker: 2 CPS · 87%". */
    @Override
    protected List<String> lines(boolean preview) {
        List<String> out = new ArrayList<>(1);
        if (preview) {
            out.add("Auto Clicker: " + fmt(leftCps.get()) + " CPS");
            return out;
        }
        if (status.is("Off") || !isEnabled() || !hooksActive()) return out;
        if (leftClicking || rightClicking) {
            String l = leftClicking ? live(true) : null, r = rightClicking ? live(false) : null;
            String line = l != null && r != null ? "Auto Clicker: L " + l + " · R " + r + " CPS" : "Auto Clicker: " + (l != null ? l : r) + " CPS";
            if (leftClicking && leftMode.is(COOLDOWN) && mc.player != null)
                line += " · " + Math.round(mc.player.getAttackStrengthScale(0.5f) * 100) + "%";
            out.add(line);
        } else if (status.is("While Ready") && activation.is(TOGGLE_KEY) && toggledOn) {
            out.add("Auto Clicker: Ready");
        } else if (timedActive && nextTimedHit != Long.MIN_VALUE) {
            long left = Math.max(0, (nextTimedHit - Util.getNanos() + 999_999_999L) / 1_000_000_000L);
            out.add("Auto Clicker: next hit in " + left + "s");
        }
        return out;
    }

    private static String live(boolean isLeft) {
        return String.format(Locale.ROOT, "%d", Math.round(ClickTracker.cps(isLeft, WINDOW_MS)));
    }

    // ------------------------------------------------------------------ test hooks

    /** Whether it is auto clicking left this tick (the input mixin then treats the attack button as let go). */
    public static boolean clickingLeft() {
        AutoClicker a = EvadeClient.modules == null ? null : EvadeClient.modules.get(AutoClicker.class);
        return a != null && a.isEnabled() && a.hooksActive() && a.leftClicking;
    }

    /** Test hook: whether either button is being auto clicked right now. */
    public boolean clickingForTest() { return leftClicking || rightClicking; }

    /** Test hook: switch Toggle Key clicking on or off without a key. */
    public void setToggledForTest(boolean on) { toggledOn = on; }

    /** Test hook: ignore window focus and cursor capture (the test window may not have them). */
    public static void ignoreFocusForTest(boolean ignore) { ignoreFocusForTest = ignore; }

    /** Test hook: clicks made since the last {@link #resetCountsForTest}. */
    public int leftMadeForTest() { return leftMade; }
    public int rightMadeForTest() { return rightMade; }
    public void resetCountsForTest() { leftMade = 0; rightMade = 0; timedMade = 0; }

    /** Test hook: timed hits made since the last {@link #resetCountsForTest}. */
    public int timedMadeForTest() { return timedMade; }

    /** Test hook: act as if connected to {@code address} (null = the real connection). */
    public static void serverForTest(String address) { serverForTest = address; }

    // ------------------------------------------------------------------ pacing

    /**
     * Spaces clicks evenly at a given rate on the game's monotonic clock, at most one per call. The rate is always
     * clamped to 1..{@link #MAX_CPS}, and a rolling one-second log refuses a click that would make more than
     * {@link #MAX_CPS} in any second, so no input can make it faster. Missed time is never made up in a burst.
     */
    public static final class Pacer {
        private static final long SECOND_NS = 1_000_000_000L;
        private long next = Long.MIN_VALUE;
        private final Deque<Long> log = new ArrayDeque<>();

        /** The interval for {@code cps}, clamped to 1..MAX_CPS (NaN counts as 1). */
        static long intervalNs(double cps) {
            double c = Double.isNaN(cps) ? 1 : Math.max(1, Math.min(MAX_CPS, cps));
            return Math.round(SECOND_NS / c);
        }

        /** Whether a click is due at {@code now} (nanoseconds); if so it is recorded as made. */
        public boolean due(long now, double cps) {
            long interval = intervalNs(cps);
            if (next != Long.MIN_VALUE && now < next) return false;
            while (!log.isEmpty() && now - log.peekFirst() >= SECOND_NS) log.pollFirst();
            if (log.size() >= MAX_CPS) return false;
            // Keep an even rhythm across ticks, but never owe more than one interval (no catch-up bursts).
            next = next == Long.MIN_VALUE || now - next > interval ? now + interval : next + interval;
            log.addLast(now);
            return true;
        }

        /** The first click comes one interval after {@code now} (the real click that started a hold). */
        public void startAfter(long now, double cps) {
            next = now + intervalNs(cps);
            while (!log.isEmpty() && now - log.peekFirst() >= SECOND_NS) log.pollFirst();
            log.addLast(now);
        }

        /** The next call may click at once (the game is ready again); the one-second cap still applies. */
        public void ready() { next = Long.MIN_VALUE; }

        /** Forget the rhythm (paused or released); the second-long log stays, so the cap still holds across pauses. */
        public void reset() { next = Long.MIN_VALUE; }
    }
}
