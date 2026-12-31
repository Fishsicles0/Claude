package net.evadeclient.module.visuals;

import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.RenderData;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.EntityVisualsDuck;
import net.minecraft.client.Camera;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Look down in first person and see yourself: your legs, your chest and the armour or outfit on them. The head and
 * arms are left out (your head is the camera, and your hands are the ones the game already draws), and the body
 * stands a little behind the camera so it never gets in the way. Looks only; aim and reach don't change.
 *
 * <p>FirstPersonBodyMixin lets the world draw you, {@link #prepare} trims what is drawn, {@link #trim} hides the parts.
 */
public class FirstPersonBody extends Module {
    private final NumberSetting back = add(new NumberSetting("Distance Behind", 0.24, 0.15, 0.6, 0.01)
            .describe("How far behind the camera your body stands, in blocks. More hides your chest sooner when you look down."));

    public FirstPersonBody() {
        super("First-Person Body", "Look down and see your own legs, armour and outfit.", Category.VISUALS);
    }

    private static FirstPersonBody active() {
        if (EvadeClient.modules == null) return null;
        FirstPersonBody m = EvadeClient.modules.get(FirstPersonBody.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** Whether the world should draw the player the camera sits in. Not where the body lies flat through the camera. */
    public static boolean shows(Camera camera) {
        if (active() == null || mc.player == null || camera.entity() != mc.player
                || net.evadeclient.gui.title.OwnPanorama.taking()) return false;
        var p = mc.player;
        return (p.getPose() == Pose.STANDING || p.getPose() == Pose.CROUCHING) && !p.isSpectator() && !p.isInvisible()
                && !p.isAutoSpinAttack() && p.getSwimAmount(1) == 0;
    }

    //#if MC1218
    //$$ /** The camera while the world's entities are drawn, else null: here a player's state is made just before it's drawn. */
    //$$ public static net.minecraft.client.Camera world;
    //#endif

    /** Leaves out what would cover the view. Only for the state the world draws, never the doll in the inventory. */
    public static void prepare(Entity entity, EntityRenderState drawn, Camera camera) {
        if (entity != mc.player || camera.isDetached() || !(drawn instanceof AvatarRenderState s)) return;
        ((EntityVisualsDuck) s).evade$setBodyOnly(true);
        s.headEquipment = ItemStack.EMPTY;
        s.headItem.clear();
        s.wornHeadType = null;
        s.heldOnHead.clear();
        s.rightHandItemState.clear();
        s.leftHandItemState.clear();
        s.parrotOnLeftShoulder = s.parrotOnRightShoulder = null;
        s.showCape = s.showHat = s.showLeftSleeve = s.showRightSleeve = false;
        //#if MC1218
        //#else
        s.showExtraEars = false;
        //#endif
        s.arrowCount = s.stingerCount = 0;
        s.nameTag = s.scoreText = null;
        s.displayFireAnimation = false; // the game already shows flames on your screen
        RenderData d = CosmeticsEngine.data(s);
        if (d != null) d.bodyOnly = true;
    }

    public static boolean bodyOnly(EntityRenderState s) { return ((EntityVisualsDuck) s).evade$bodyOnly(); }

    /** The body stands behind the camera, the way the body itself faces. */
    public static Vec3 offset(LivingEntityRenderState s, Vec3 offset) {
        FirstPersonBody m = bodyOnly(s) ? active() : null;
        if (m == null) return offset;
        double d = m.back.get() * s.scale, yaw = s.bodyRot * Mth.DEG_TO_RAD;
        return offset.add(Math.sin(yaw) * d, 0, -Math.cos(yaw) * d);
    }

    /** Hides the head and arms of a body or armour model; {@code hidden}: whether the last player drawn with it had them hidden. */
    public static boolean trim(HumanoidModel<?> model, HumanoidRenderState s, boolean hidden) {
        boolean hide = bodyOnly(s);
        if (hide) model.head.visible = model.rightArm.visible = model.leftArm.visible = false;
        else if (hidden) model.head.visible = model.rightArm.visible = model.leftArm.visible = true;
        return hide;
    }
}
