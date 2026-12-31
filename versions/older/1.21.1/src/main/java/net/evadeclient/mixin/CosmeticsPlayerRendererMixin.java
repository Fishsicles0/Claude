package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.FirstPersonBody;
import net.evadeclient.older.DrawnMob;
import net.evadeclient.older.state.PlayerRenderState;
import net.evadeclient.older.state.States;
import net.evadeclient.util.Guard;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cosmetics and 3D Skin Layers: work out what each player shows this frame, and leave off the skin parts they replace. */
@Mixin(PlayerRenderer.class)
public abstract class CosmeticsPlayerRendererMixin {
    @Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"))
    private void evade$state(AbstractClientPlayer who, float yaw, float tick, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        DrawnMob.now = DrawnMob.posed != null && DrawnMob.posed.entity == who ? DrawnMob.posed : States.of(who, tick);
        var world = FirstPersonBody.world;
        if (world != null) Guard.run(FirstPersonBody.class, "own body", () -> FirstPersonBody.prepare(who, DrawnMob.now, world));
    }

    /** First-Person Body stands behind the camera. The game asks for this before {@link #evade$state}. */
    @ModifyReturnValue(method = "getRenderOffset(Lnet/minecraft/client/player/AbstractClientPlayer;F)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"))
    private Vec3 evade$behindCamera(Vec3 offset, AbstractClientPlayer who, float tick) {
        var world = FirstPersonBody.world;
        if (world == null || world.isDetached() || who != net.minecraft.client.Minecraft.getInstance().player) return offset;
        PlayerRenderState s = new PlayerRenderState();
        s.evade$setBodyOnly(true);
        s.scale = who.getScale();
        s.bodyRot = Mth.rotLerp(tick, who.yBodyRotO, who.yBodyRot);
        return FirstPersonBody.offset(s, offset);
    }

    @Inject(method = "setModelProperties", at = @At("TAIL"))
    private void evade$shownParts(AbstractClientPlayer who, CallbackInfo ci) {
        if (who.isSpectator() || !(DrawnMob.of(who) instanceof PlayerRenderState s)) return;
        PlayerModel<?> m = ((PlayerRenderer) (Object) this).getModel();
        m.hat.visible = s.showHat;
        m.jacket.visible = s.showJacket;
        m.leftSleeve.visible = s.showLeftSleeve;
        m.rightSleeve.visible = s.showRightSleeve;
        m.leftPants.visible = s.showLeftPants;
        m.rightPants.visible = s.showRightPants;
    }
}
