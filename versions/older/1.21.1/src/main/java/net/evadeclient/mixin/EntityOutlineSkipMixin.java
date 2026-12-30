package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 
 * Performance: the picture for the outlines of glowing entities is blended over the whole screen every frame, also when
 * nothing glows and it is empty. That blend is left out then: the image is identical.
  */
@Mixin(LevelRenderer.class)
public abstract class EntityOutlineSkipMixin {
    @Unique private boolean evade$outlines;

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/PostChain;process(F)V", ordinal = 0))
    private void evade$glowing(CallbackInfo ci) { evade$outlines = true; }

    @Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
    private void evade$skipBlend(CallbackInfo ci) {
        boolean any = evade$outlines;
        evade$outlines = false;
        if (any || !Performance.skipEmptyOutlines || Performance.active() == null) return;
        Performance.outlinePassesSkipped++;
        ci.cancel();
    }
}
