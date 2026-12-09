package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Performance "Sign Text Distance": far signs are drawn without their text (laid out and turned into glyph quads for
 * every sign, every frame, in vanilla). The sign board itself is drawn as usual. Hanging signs share this renderer.
 */
@Mixin(AbstractSignRenderer.class)
public abstract class SignTextDistanceMixin {
    @Inject(method = "submitSignText", at = @At("HEAD"), cancellable = true, require = 0)
    //#if MC26
    //$$ private void evade$farSignText(SignRenderState state, PoseStack pose, SubmitNodeCollector collector, net.minecraft.world.level.block.entity.SignText text, CallbackInfo ci) {
    //#else
    private void evade$farSignText(SignRenderState state, PoseStack pose, SubmitNodeCollector collector, boolean front, CallbackInfo ci) {
    //#endif
        try {
            Performance p = Performance.active();
            if (p != null && p.skipSignText(state.blockPos)) ci.cancel();
        } catch (RuntimeException e) {
            net.evadeclient.util.Guard.failed(Performance.class, "sign text distance", e);
        }
    }
}
