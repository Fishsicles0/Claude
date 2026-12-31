package net.evadeclient.mixin;

import net.evadeclient.render.ui.Glass;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The end of the frame's GUI: Evade Glass captures its backdrop anew next frame. */
@Mixin(GameRenderer.class)
public abstract class GuiFrameEndMixin {
    @Inject(method = "render", at = @At("RETURN"))
    private void evade$guiDone(DeltaTracker ticks, boolean world, CallbackInfo ci) {
        Glass.endFrame();
        net.evadeclient.older.gpu.GpuDevice.endFrame();
    }
}
