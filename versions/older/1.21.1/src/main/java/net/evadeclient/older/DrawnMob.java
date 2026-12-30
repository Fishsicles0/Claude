package net.evadeclient.older;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.Map;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.Emotes;
import net.evadeclient.older.state.LivingEntityRenderState;
import net.evadeclient.older.state.PlayerRenderState;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;

/** The mob or player that is being drawn right now. Render thread only. */
public final class DrawnMob {
    private DrawnMob() {}

    public static LivingEntityRenderState now;
    /** Set while {@link GuiDraw#entity} draws: this state's pose is shown instead of the player's own. */
    public static LivingEntityRenderState posed;
    /** An emote's turn and jump of the whole figure; player models have no root of their own on this version. */
    public static final ModelPart ROOT = new ModelPart(List.of(), Map.of());

    /** What {@code e} is drawn from, if it is the one being drawn. */
    public static LivingEntityRenderState of(Entity e) { return now != null && now.entity == e ? now : null; }

    public static void resetRoot() {
        ROOT.x = ROOT.y = ROOT.z = ROOT.xRot = ROOT.yRot = ROOT.zRot = 0f;
    }

    public static void rest(PlayerModel<?> model) {
        for (ModelPart p : new ModelPart[]{model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg}) p.resetPose();
    }

    /** The second skin layer follows the body (its parts are separate ones here). */
    public static void follow(PlayerModel<?> model) {
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
    }

    /** A standing figure without a player behind it (the Wardrobe and the title screen), with its emote. */
    public static void pose(PlayerModel<?> model, PlayerRenderState s, PoseStack m) {
        model.young = false;
        rest(model);
        model.leftArm.y = model.rightArm.y = 2f;
        AnimationUtils.bobArms(model.rightArm, model.leftArm, s.ageInTicks);
        resetRoot();
        var d = CosmeticsEngine.data(s);
        if (d != null && d.emote != null) Emotes.apply(model, d.emote);
        follow(model);
        ROOT.translateAndRotate(m);
        resetRoot();
    }
}
