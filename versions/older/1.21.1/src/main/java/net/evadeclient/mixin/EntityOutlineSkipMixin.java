package net.evadeclient.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.module.mods.Performance;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Performance: the game blends the picture with the outlines of glowing entities over the whole screen every frame, also
 * when nothing glows and it is empty. That is left out then: the image is identical, and graphics that share the PC's
 * memory (laptops) are spared one full-screen blend per frame.
 */
@Mixin(LevelRenderer.class)
public abstract class EntityOutlineSkipMixin {
    @Unique private boolean evade$outlines;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void evade$none(CallbackInfo ci) { evade$outlines = false; }

    /** The first effect of the frame is the outlines', and only runs when something glows. */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/renderer/PostChain;process(F)V"))
    private void evade$some(CallbackInfo ci) { evade$outlines = true; }

    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
    private void evade$skipBlend(CallbackInfo ci) {
        if (evade$outlines || !Performance.skipEmptyOutlines || Performance.active() == null) return;
        Performance.outlinePassesSkipped++;
        // What the blend leaves behind for the interface
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        ci.cancel();
    }
}
