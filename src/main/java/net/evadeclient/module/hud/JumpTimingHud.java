package net.evadeclient.module.hud;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;

import java.util.ArrayList;
import java.util.List;

/**
 * Jump-reset practice: how well your jump was timed against the last hit you took. Jumping in the very tick a hit
 * lands cuts its knockback, and this says afterwards whether you did, or how early or late you were.
 *
 * <p>It only looks back at jumps you made. It never jumps, never tells you when to, and needs a hit to have landed first.
 */
public class JumpTimingHud extends TextHudModule {
    /** A jump more than this many ticks before the hit was an ordinary one, and one this long after it had nothing to do with it. */
    private static final int EARLY = 5, WINDOW = 10;
    private static final int NONE = Integer.MIN_VALUE;

    private final ModeSetting show = add(new ModeSetting("Show", "Every Hit", "Every Hit", "Only Jumps")
            .describe("Every Hit also says \"No jump\" when you didn’t jump. Only Jumps keeps the last timing on screen instead."));
    private final ModeSetting unit = add(new ModeSetting("Unit", "Ticks", "Ticks", "Milliseconds")
            .describe("How far off you were. The game runs in ticks of 50 milliseconds, so it can’t be measured any finer."));
    private final BooleanSetting showScore = add(new BooleanSetting("Show Score", false)
            .describe("A second line with how many hits you timed perfectly since you joined this world."));
    private final BooleanSetting hideIdle = add(new BooleanSetting("Hide When Idle", false)
            .describe("Hide the widget a while after your last hit."));
    private final NumberSetting hideAfter = add(new NumberSetting("Hide After (s)", 8, 2, 60, 1)
            .describe("With Hide When Idle: how many seconds after the last hit the widget disappears."));
    private final ColorSetting goodColor = add(new ColorSetting("Good Color", 0xFF55E07A)
            .describe("Colour of a perfectly timed jump."));
    private final ColorSetting offColor = add(new ColorSetting("Off Color", 0xFFFFB020)
            .describe("Colour of a jump that was early or late."));

    /** The tick of your last real jump, of the last press of the jump key, and of the hit still being judged. */
    private long jumped = -1000, pressed = -1000, hit = -1;
    private boolean keyWasDown;
    /** The last result: ticks off (negative is early, 0 perfect), or {@link #NONE} for no jump. */
    private int off;
    private boolean judged;
    private long judgedAt;
    private int perfect, total;
    private final net.evadeclient.util.Held<ClientLevel> world = new net.evadeclient.util.Held<>();

    private static JumpTimingHud instance;

    public JumpTimingHud() {
        super("Jump Timing", "How early or late you jumped for the last hit you took.", 4, 168);
        instance = this;
    }

    @Override
    protected void onEnable() { reset(); }

    private void reset() {
        jumped = pressed = -1000;
        hit = -1;
        judged = false;
        perfect = total = 0;
        world.set(mc.level);
        keyWasDown = mc.options.keyJump.isDown();
    }

    /** Your player really jumped (from LivingEntityJumpMixin). Hits and jumps of one tick share the same tick number. */
    public static void onJump() {
        if (instance != null && instance.isEnabled()) instance.jumped = EvadeClient.ticks;
    }

    /** Someone hit you. Falls, fire and the like have no knockback to time a jump for. */
    @Override
    public void onServerPacket(Packet<?> packet) {
        if (!(packet instanceof ClientboundDamageEventPacket p) || !isEnabled() || mc.player == null || p.entityId() != mc.player.getId()) return;
        boolean named = p.sourceCauseId() >= 0 && p.sourceCauseId() != p.entityId();
        boolean nameless = p.sourceCauseId() < 0 && p.sourceType().is(net.minecraft.world.damagesource.DamageTypes.GENERIC);
        if (!named && !nameless) return; // nameless: a server before 1.19.4, which can't say
        // Knocked about in the air already: no jump could have helped, so it isn't held against you.
        if (!mc.player.onGround() && EvadeClient.ticks - jumped > EARLY) return;
        hit = EvadeClient.ticks;
    }

    /** Runs before the tick number moves on for the next tick's packets, so {@code now} is the tick just played. */
    @Override
    public void onTick() {
        if (world.get() != mc.level) reset();
        long now = EvadeClient.ticks - 1;
        boolean down = mc.options.keyJump.isDown() && mc.screen == null;
        if (down && !keyWasDown) pressed = now;
        keyWasDown = down;
        if (hit < 0) return;
        if (jumped == hit) judge(0);
        else if (jumped < hit && hit - jumped <= EARLY) judge((int) (jumped - hit));
        else if (jumped > hit || pressed > hit) judge((int) (now - hit)); // looked at every tick, so this is the first one
        else if (now - hit >= WINDOW) judge(NONE);
    }

    private void judge(int ticksOff) {
        hit = -1;
        total++;
        if (ticksOff == 0) perfect++;
        if (ticksOff == NONE && show.is("Only Jumps")) return;
        off = ticksOff;
        judged = true;
        judgedAt = System.currentTimeMillis();
    }

    private String text(int ticksOff) {
        if (ticksOff == NONE) return "No jump";
        if (ticksOff == 0) return "Perfect jump";
        int n = Math.abs(ticksOff);
        String side = ticksOff < 0 ? " early" : " late";
        return unit.is("Milliseconds") ? n * 50 + " ms" + side : n + (n == 1 ? " tick" : " ticks") + side;
    }

    @Override
    protected List<String> lines(boolean preview) {
        List<String> out = new ArrayList<>(2);
        if (!preview && hideIdle.get() && (!judged || System.currentTimeMillis() - judgedAt > hideAfter.get() * 1000)) return out;
        out.add(judged ? text(off) : preview ? text(0) : "No hit yet");
        if (showScore.get()) out.add(preview && total == 0 ? "3 of 5 perfect" : perfect + " of " + total + " perfect");
        return out;
    }

    @Override
    protected int lineColor(int index, int base) {
        if (index > 0 || judged && off == NONE) return base;
        if (!judged) return mc.screen instanceof net.evadeclient.gui.HudEditorScreen ? goodColor.get() : base;
        return off == 0 ? goodColor.get() : offColor.get();
    }
}
