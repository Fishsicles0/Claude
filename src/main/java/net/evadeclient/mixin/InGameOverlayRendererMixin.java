package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.NoRender;
import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public abstract class InGameOverlayRendererMixin {
    /** NoRender Fire Overlay (with Fire: Only When Immune, only while fire can't hurt you), or the PvP Essentials pack. */
    @Inject(method = "renderFire", at = @At("HEAD"), cancellable = true)
    private static void evade$noFire(PoseStack matrices, MultiBufferSource consumers, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (NoRender.hideFire() || net.evadeclient.util.PvpPack.hidesFire()) ci.cancel();
    }

    @Unique private static boolean evade$fireLowered;

    /** Pack Tweaks: draw the first-person fire overlay lower on screen. */
    @Inject(method = "renderFire", at = @At("HEAD"))
    private static void evade$lowFireHead(PoseStack matrices, MultiBufferSource consumers, TextureAtlasSprite sprite, CallbackInfo ci) {
        evade$fireLowered = false;
        PackTweaks pt = PackTweaks.active();
        if (pt == null || !pt.lowFire.get() || NoRender.hideFire()) return;
        matrices.pushPose();
        matrices.translate(0, -pt.fireHeight.get(), 0);
        evade$fireLowered = true;
    }

    @Inject(method = "renderFire", at = @At("RETURN"))
    private static void evade$lowFireTail(PoseStack matrices, MultiBufferSource consumers, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (evade$fireLowered) { matrices.popPose(); evade$fireLowered = false; }
    }

    /** Pack Tweaks Fire Opacity %: fade the first-person fire (vanilla draws both flames at 90%). Combines with Low Fire. */
    @ModifyArg(method = "renderFire", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setColor(FFFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), index = 3)
    private static float evade$fireOpacity(float alpha) {
        PackTweaks pt = PackTweaks.active();
        return pt == null ? alpha : pt.fireOpacity.getFloat() / 100f;
    }

    /**
     * NoRender Totem Size %: shrink the totem pop animation. Right after vanilla's own (only) scale, 0.8, so it shrinks
     * in place along its whole flight. Totem Animation (hide) wins: a hidden pop never gets here.
     */
    @Inject(method = "renderItemActivationAnimation", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V", shift = At.Shift.AFTER))
    private void evade$totemSize(PoseStack matrices, float tickProgress, SubmitNodeCollector queue, CallbackInfo ci) {
        float k = NoRender.totemScale();
        if (k < 0.999f) matrices.scale(k, k, k);
    }

    /** Clear Water: skip the blue underwater screen overlay (it stays under Blindness/Darkness, like the fog). */
    @Inject(method = "renderWater", at = @At("HEAD"), cancellable = true)
    private static void evade$noWaterOverlay(net.minecraft.client.Minecraft client, PoseStack matrices, MultiBufferSource consumers, CallbackInfo ci) {
        if (net.evadeclient.module.visuals.ClearWater.hideOverlay()) ci.cancel();
    }
}
