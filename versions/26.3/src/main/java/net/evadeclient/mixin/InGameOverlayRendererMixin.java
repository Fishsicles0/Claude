package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.NoRender;
import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Screen overlays (26.x: submitted to the node collector, which takes the pose at submit time). */
@Mixin(ScreenEffectRenderer.class)
public abstract class InGameOverlayRendererMixin {
    /** NoRender Fire Overlay (with Fire: Only When Immune, only while fire can't hurt you), or the PvP Essentials pack. */
    @Inject(method = "submitFire", at = @At("HEAD"), cancellable = true)
    private static void evade$noFire(PoseStack matrices, SubmitNodeCollector queue, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (NoRender.hideFire() || net.evadeclient.util.PvpPack.hidesFire()) ci.cancel();
    }

    @Unique private static boolean evade$fireLowered;

    /** Pack Tweaks: draw the first-person fire overlay lower on screen. */
    @Inject(method = "submitFire", at = @At("HEAD"))
    private static void evade$lowFireHead(PoseStack matrices, SubmitNodeCollector queue, TextureAtlasSprite sprite, CallbackInfo ci) {
        evade$fireLowered = false;
        PackTweaks pt = PackTweaks.active();
        if (pt == null || !pt.lowFire.get() || NoRender.hideFire()) return;
        matrices.pushPose();
        matrices.translate(0, -pt.fireHeight.get(), 0);
        evade$fireLowered = true;
    }

    @Inject(method = "submitFire", at = @At("RETURN"))
    private static void evade$lowFireTail(PoseStack matrices, SubmitNodeCollector queue, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (evade$fireLowered) { matrices.popPose(); evade$fireLowered = false; }
    }

    /** Pack Tweaks Fire Opacity %: fade the first-person fire (vanilla draws the flames at 90%). */
    @ModifyArg(method = "buildFireQuad", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;buildSpriteQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;FFFFFI)V"),
            index = 8)
    private static int evade$fireOpacity(int color) {
        PackTweaks pt = PackTweaks.active();
        if (pt == null) return color;
        int a = Math.round(Math.max(0f, Math.min(1f, pt.fireOpacity.getFloat() / 100f)) * 255f);
        return a << 24 | (color & 0xFFFFFF);
    }

    /** NoRender Totem Size %: shrink the totem pop animation, right after vanilla's own scale. */
    @Inject(method = "renderItemActivationAnimation", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V", shift = At.Shift.AFTER))
    private void evade$totemSize(PlayerRenderState state, PoseStack matrices, float tickProgress, SubmitNodeCollector queue, CallbackInfo ci) {
        float k = NoRender.totemScale();
        if (k < 0.999f) matrices.scale(k, k, k);
    }

    /** Clear Water: skip the blue underwater screen overlay. */
    @Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
    private static void evade$noWaterOverlay(PlayerRenderState.WaterOverlay overlay, PoseStack matrices, SubmitNodeCollector queue, CallbackInfo ci) {
        if (net.evadeclient.module.visuals.ClearWater.hideOverlay()) ci.cancel();
    }
}
