package net.evadeclient.module.hud;

import net.evadeclient.module.HudElementModule;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * Your own player model, small, on the HUD: skin, armour, held items and cape, turned to face you, at a fixed angle
 * or spinning, in your live pose or standing still. Only ever your own player.
 */
public class PaperDollHud extends HudElementModule {
    public final NumberSetting size = add(new NumberSetting("Doll Size", 30, 16, 80, 2)
            .describe("How tall the model is drawn (the widget’s Scale enlarges the whole box too)."));
    public final ModeSetting rotation = add(new ModeSetting("Rotation", "Follow Camera", "Follow Camera", "Fixed", "Spin")
            .describe("Follow Camera: the model looks where you look. Fixed: it stays at Angle. Spin: it turns slowly."));
    public final NumberSetting angle = add(new NumberSetting("Angle", 25, -180, 180, 5)
            .describe("Which way the model faces with Rotation Fixed: 0 faces you, 90 shows its side."));
    public final NumberSetting spinSpeed = add(new NumberSetting("Spin Speed", 30, 5, 180, 5)
            .describe("Degrees per second with Rotation Spin."));
    public final ModeSetting pose = add(new ModeSetting("Pose", "Live", "Live", "Standing")
            .describe("Live copies what you’re doing (walking, sneaking, swinging). Standing keeps the model still and upright."));

    @Override
    protected int extraPad() { return 2; }

    public PaperDollHud() {
        super("Paper Doll", "Your own player model on the HUD, facing you, fixed or spinning.", -1, 330);
    }

    @Override
    protected boolean defaultBackground() { return false; }

    /** The yaw offset (degrees, 0 = facing the viewer) for this frame. */
    public float bodyAngle() {
        return switch (rotation.get()) {
            case "Fixed" -> angle.getFloat();
            case "Spin" -> (float) ((System.currentTimeMillis() / 1000.0 * spinSpeed.get()) % 360.0);
            default -> 0f;
        };
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        int s = size.getInt();
        width = Math.round(s * 1.6f) + 4;
        height = Math.round(s * 2.3f) + 4;
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);
        LivingEntity player = mc.player;
        if (player == null) return;

        // The model is drawn into its own picture on screen, outside the HUD's matrix: map the box to screen pixels.
        Matrix3x2f m = new Matrix3x2f(ctx.pose());
        Vector2f a = m.transformPosition(new Vector2f(left + 2, top + 2));
        Vector2f b = m.transformPosition(new Vector2f(left + width - 2, top + height - 2));
        float k = (float) Math.sqrt(Math.abs(m.m00() * m.m11() - m.m01() * m.m10()));
        int x1 = Math.round(Math.min(a.x, b.x)), y1 = Math.round(Math.min(a.y, b.y));
        int x2 = Math.round(Math.max(a.x, b.x)), y2 = Math.round(Math.max(a.y, b.y));
        if (x2 - x1 < 2 || y2 - y1 < 2) return;

        float tickDelta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        var renderer = mc.getEntityRenderDispatcher().getRenderer(player);
        EntityRenderState state = renderer.createRenderState(player, tickDelta);
        state.lightCoords = 0xF000F0;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (state instanceof LivingEntityRenderState l) {
            boolean still = pose.is("Standing");
            float headYaw = Mth.wrapDegrees(player.getYHeadRot() - player.getVisualRotationYInDegrees());
            float turn = bodyAngle();
            l.bodyRot = 180f + turn;
            l.yRot = still ? 0 : rotation.is("Follow Camera") ? headYaw : 0;
            l.xRot = still ? 0 : Mth.clamp(player.getViewXRot(tickDelta), -60, 60);
            if (rotation.is("Follow Camera") && !still) l.bodyRot = 180f - headYaw;
            l.boundingBoxWidth = l.boundingBoxWidth / l.scale;
            l.boundingBoxHeight = l.boundingBoxHeight / l.scale;
            l.scale = 1f;
            if (still) {
                l.pose = Pose.STANDING;
                l.walkAnimationSpeed = 0;
                l.walkAnimationPos = 0;
                if (l instanceof HumanoidRenderState bs) {
                    bs.isCrouching = false;
                    //#if MC26
                    //$$ bs.swingAnimation = 0;
                    //#else
                    bs.attackTime = 0;
                    //#endif
                    bs.isUsingItem = false;
                    bs.swimAmount = 0;
                    bs.isVisuallySwimming = false;
                    bs.isFallFlying = false;
                }
            }
        }
        Quaternionf rot = new Quaternionf().rotateZ((float) Math.PI);
        Vector3f translation = new Vector3f(0, state.boundingBoxHeight / 2f + 0.0625f, 0);
        ctx.submitEntityRenderState(state, s * k, translation, rot, null, x1, y1, x2, y2);
    }
}
