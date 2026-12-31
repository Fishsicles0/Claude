package net.evadeclient.module.visuals;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.util.EntityVisualsDuck;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;

/**
 * Movements players make in first person that the plain game doesn't show on their bodies: eating and drinking,
 * reading a map, rowing a boat and climbing. Looks only: hitboxes, reach and what others see stay the same.
 *
 * <p>{@link #extract} works out what a player is doing while the frame is prepared; PlayerAnimationsMixin turns it into
 * arm and leg angles at the end of the model's own posing, on the body and on every armour layer alike. Emotes come
 * after it and win.
 */
public class PlayerAnimations extends Module {
    private final BooleanSetting eating = add(new BooleanSetting("Eating & Drinking", true)
            .describe("Food and drinks go up to the mouth, with a bite to the rhythm."));
    private final BooleanSetting maps = add(new BooleanSetting("Holding Maps", true)
            .describe("A map is held out in front with both hands, or one when the other is full."));
    private final BooleanSetting rowing = add(new BooleanSetting("Rowing", true)
            .describe("Whoever steers a boat moves their arms with the paddles."));
    private final BooleanSetting climbing = add(new BooleanSetting("Climbing", true)
            .describe("Hands and feet go rung by rung on ladders and vines."));

    private enum Kind { EAT, MAP, ROW, CLIMB }

    /** What a player is doing. {@code a} and {@code b}: ticks eaten; the two paddles' turn; how far up the ladder. */
    private record Pose(Kind kind, boolean right, boolean both, float a, float b) {}

    public PlayerAnimations() {
        super("Player Animations", "Players are seen eating, reading maps, rowing and climbing in third person.", Category.VISUALS);
    }

    private static PlayerAnimations active() {
        if (EvadeClient.modules == null) return null;
        PlayerAnimations m = EvadeClient.modules.get(PlayerAnimations.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** What {@code e} is doing this frame, kept on its render state (null for nothing special). */
    public static void extract(LivingEntity e, HumanoidRenderState state, float partial) {
        PlayerAnimations m = active();
        ((EntityVisualsDuck) state).evade$setPose(m == null ? null : m.poseOf(e, state, partial));
    }

    private Pose poseOf(LivingEntity e, HumanoidRenderState state, float partial) {
        if (state.swimAmount > 0 || state.isFallFlying) return null;
        boolean mainRight = e.getMainArm() == HumanoidArm.RIGHT;
        if (e.isUsingItem()) {
            ItemUseAnimation use = e.getUseItem().getUseAnimation();
            if (eating.get() && (use == ItemUseAnimation.EAT || use == ItemUseAnimation.DRINK))
                return new Pose(Kind.EAT, e.getUsedItemHand() == InteractionHand.MAIN_HAND == mainRight, false, e.getTicksUsingItem() + partial, 0);
            return null;
        }
        if (rowing.get() && e.getVehicle() instanceof AbstractBoat boat && boat.getControllingPassenger() == (Entity) e)
            return new Pose(Kind.ROW, false, true, boat.getRowingTime(0, partial), boat.getRowingTime(1, partial));
        if (climbing.get() && e.onClimbable() && !e.onGround() && !e.isPassenger())
            return new Pose(Kind.CLIMB, false, true, (float) Mth.lerp(partial, e.yo, e.getY()), 0);
        if (maps.get()) {
            ItemStack main = e.getMainHandItem(), off = e.getOffhandItem();
            if (main.is(Items.FILLED_MAP)) return new Pose(Kind.MAP, mainRight, off.isEmpty(), 0, 0);
            if (off.is(Items.FILLED_MAP)) return new Pose(Kind.MAP, !mainRight, false, 0, 0);
        }
        return null;
    }

    /** Poses a player's body or armour, after the game did. */
    public static void apply(HumanoidModel<?> model, HumanoidRenderState state) {
        if (!(((EntityVisualsDuck) state).evade$pose() instanceof Pose p)) return;
        ModelPart head = model.head, right = model.rightArm, left = model.leftArm;
        switch (p.kind) {
            case EAT -> {
                ModelPart arm = p.right ? right : left;
                float raise = Mth.clamp(p.a / 4, 0, 1);
                raise = raise * raise * (3 - 2 * raise);
                float bite = p.a > 4 ? Mth.abs(Mth.cos(p.a / 4 * Mth.PI)) * 0.12f : 0;
                arm.xRot = Mth.lerp(raise, arm.xRot, Mth.clamp(-1.5f + head.xRot * 0.8f, -2.4f, -0.9f) + bite);
                arm.yRot = Mth.lerp(raise, arm.yRot, (p.right ? -0.55f : 0.55f) + head.yRot);
                arm.zRot = Mth.lerp(raise, arm.zRot, p.right ? 0.08f : -0.08f);
            }
            case MAP -> {
                float x = Mth.clamp(-1.05f + head.xRot * 0.5f, -1.7f, -0.6f);
                if (p.both || p.right) pose(right, x, -0.32f, 0);
                if (p.both || !p.right) pose(left, x, 0.32f, 0);
            }
            case ROW -> {
                row(left, p.a, 1);
                row(right, p.b, -1);
            }
            case CLIMB -> {
                float rung = Mth.sin(p.a * Mth.PI);
                pose(right, -2.45f + rung * 0.45f, 0, 0.08f);
                pose(left, -2.45f - rung * 0.45f, 0, -0.08f);
                model.rightLeg.xRot = -0.35f - rung * 0.4f;
                model.leftLeg.xRot = -0.35f + rung * 0.4f;
            }
        }
    }

    /** Forward, down into the water and back, in step with the paddle on that side. */
    private static void row(ModelPart arm, float turn, int side) {
        pose(arm, -0.95f + Mth.sin(-turn) * 0.35f, side * (0.12f + Mth.sin(-turn + 1) * 0.2f), 0);
    }

    private static void pose(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }
}
