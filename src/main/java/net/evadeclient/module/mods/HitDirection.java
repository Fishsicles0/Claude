package net.evadeclient.module.mods;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.GameUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A short arc around the crosshair on the side you were just hit from.
 *
 * <p>It shows the one angle the server sends for the game's own camera tilt, which No Hurt Cam takes away, and nothing
 * more: no name, no distance, and it marks where the hit came from, never where the attacker is now.
 */
public class HitDirection extends Module {
    /** Hits on screen at once, the newest ones. */
    private static final int MAX = 4;
    /** The arc is drawn in this many slices, fading towards both ends. */
    private static final int SLICES = 12;

    private final ColorSetting color = add(new ColorSetting("Color", 0xFFE11D2E).describe("Colour of the arc."));
    private final NumberSetting radius = add(new NumberSetting("Radius", 38, 16, 100, 2)
            .describe("How far from the crosshair the arc sits, in pixels."));
    private final NumberSetting thickness = add(new NumberSetting("Thickness", 3, 1, 8, 0.5)
            .describe("How thick the arc is, in pixels."));
    private final NumberSetting width = add(new NumberSetting("Width", 50, 20, 120, 5)
            .describe("How far round the crosshair the arc reaches, in degrees."));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", 85, 20, 100, 5)
            .describe("How solid the arc is at its strongest."));
    private final NumberSetting duration = add(new NumberSetting("Duration", 1.0, 0.3, 3.0, 0.1)
            .describe("Seconds the arc takes to fade away."));

    /** A hit you took: the compass angle it came from (0 is +x, clockwise seen from above) and when. */
    private record Taken(float angle, long at) {}

    private final List<Taken> taken = new ArrayList<>();

    /** Ticks after a hit from an unknown side in which knockback still belongs to it, and how strong it must be. */
    private static final int KNOCKBACK_WINDOW = 3;
    private static final double MIN_KNOCKBACK = 0.15;
    /** The client tick you were last hit in without being told the side. */
    private long unknownAt = -1000;

    public HitDirection() {
        super("Hit Direction", "Shows which side you were just hit from, with an arc around the crosshair.", Category.VISUALS);
    }

    @Override
    protected void onDisable() { taken.clear(); }

    @Override
    public void onServerPacket(Packet<?> packet) {
        if (!isEnabled() || mc.player == null) return;
        if (packet instanceof ClientboundHurtAnimationPacket p && p.id() == mc.player.getId()) {
            if (p.yaw() != 0f) add(p.yaw() + mc.player.getYRot());
        } else if (packet instanceof ClientboundDamageEventPacket p && p.entityId() == mc.player.getId()) {
            // Servers before 1.19.4 only say that you were hurt, not by whom or from where.
            if (p.sourceCauseId() < 0 && p.sourceType().is(DamageTypes.GENERIC)) unknownAt = EvadeClient.ticks;
        } else if (packet instanceof ClientboundSetEntityMotionPacket p && p.getId() == mc.player.getId()
                && EvadeClient.ticks - unknownAt <= KNOCKBACK_WINDOW) {
            // The knockback that comes with the hit throws you away from whoever hit you.
            Vec3 push = mc.player.getDeltaMovement();
            if (push.horizontalDistanceSqr() < MIN_KNOCKBACK * MIN_KNOCKBACK) return; // a fall, fire, poison
            unknownAt = -1000;
            add((float) Math.toDegrees(Math.atan2(-push.z, -push.x)));
        }
    }

    private void add(float angle) {
        taken.add(new Taken(angle, System.currentTimeMillis()));
        while (taken.size() > MAX) taken.removeFirst();
    }

    /** Where {@code angle} is on screen while you look towards {@code yaw}: degrees clockwise from straight up. */
    public static float onScreen(float angle, float yaw) { return angle - yaw - 90f; }

    @Override
    public void onHud(GuiGraphics ctx, float tickDelta) {
        if (mc.player == null || GameUi.hudHidden()) return;
        long now = System.currentTimeMillis(), life = Math.round(duration.get() * 1000);
        taken.removeIf(t -> now - t.at > life);
        float yaw = mc.player.getViewYRot(tickDelta);
        if (previewing()) arc(ctx, 90, 1f); // the menu's live preview: a hit from the right
        for (Taken t : taken) arc(ctx, onScreen(t.angle, yaw), 1f - (now - t.at) / (float) life);
    }

    private void arc(GuiGraphics ctx, float middle, float strength) {
        float cx = ctx.guiWidth() / 2 + 0.5f, cy = ctx.guiHeight() / 2 + 0.5f; // the crosshair's own centre pixel
        float in = radius.getFloat(), out = in + thickness.getFloat(), sweep = width.getFloat(), step = sweep / SLICES;
        float top = (color.get() >>> 24) * opacity.getFloat() / 100f * Math.max(0, Math.min(1, strength));
        for (int i = 0; i < SLICES; i++) {
            double off = Math.abs((i + 0.5) / SLICES * 2 - 1); // 0 in the middle, 1 at the ends
            int a = Math.round((float) (top * Math.cos(off * Math.PI / 2)));
            if (a <= 0) continue;
            Crosshair.Batch b = new Crosshair.Batch();
            b.arc(cx, cy, in, out, middle - sweep / 2 + i * step, step);
            b.submit(ctx, RenderPipelines.GUI, a << 24 | color.get() & 0xFFFFFF);
        }
    }

    /** Test hook: where the newest arc is on screen right now, in degrees clockwise from the top (NaN: none). */
    public float newestForTest() {
        if (taken.isEmpty() || mc.player == null) return Float.NaN;
        return net.minecraft.util.Mth.positiveModulo(onScreen(taken.getLast().angle, mc.player.getYRot()), 360f);
    }
}
