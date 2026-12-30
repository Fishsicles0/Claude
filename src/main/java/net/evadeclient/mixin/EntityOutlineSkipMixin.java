package net.evadeclient.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
//#if MC26
//#else
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.ResourceHandle;
import net.evadeclient.module.mods.Performance;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#endif

/**
 * Performance: the game keeps a screen-sized picture for the outlines of glowing entities. Every frame it clears it and
 * blends it over the whole screen, also when nothing glows and it is empty. Both are left out then: the image is
 * identical, and graphics that share the PC's memory (laptops) are spared one full-screen blend per frame. Minecraft
 * 26 does this itself, so nothing is changed there.
 */
@Mixin(LevelRenderer.class)
public abstract class EntityOutlineSkipMixin {
    //#if MC26
    //#else
    /** The outline picture wasn't cleared this frame, so it mustn't be drawn either. */
    @Unique private boolean evade$noOutlines;

    /** The last read of the outline picture in addMainPass is the one the clear uses. */
    @ModifyExpressionValue(method = "addMainPass", require = 0, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, ordinal = 2,
            target = "Lnet/minecraft/client/renderer/LevelTargetBundle;entityOutline:Lcom/mojang/blaze3d/resource/ResourceHandle;"))
    private ResourceHandle<RenderTarget> evade$skipClear(ResourceHandle<RenderTarget> outline, @Local(argsOnly = true) LevelRenderState state) {
        evade$noOutlines = Performance.skipEmptyOutlines && !state.haveGlowingEntities && Performance.active() != null;
        return evade$noOutlines ? null : outline;
    }

    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true, require = 0)
    private void evade$skipBlend(CallbackInfo ci) {
        if (!evade$noOutlines) return;
        evade$noOutlines = false;
        Performance.outlinePassesSkipped++;
        ci.cancel();
    }
    //#endif
}
