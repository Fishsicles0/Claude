package net.evadeclient.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.evadeclient.render.ui.Glass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Supplier;

/**
 * Evade Glass backdrop: splits a GUI render pass right before the first draw that uses a glass slot's pipeline, so
 * {@link Glass#capture} can blur the framebuffer as it is at that point into the slot's textures; the pass then
 * resumes. 26.x version (draw ranges take only the target and the transforms).
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererGlassMixin {
    @Shadow @Final private List<Object> draws;

    @Shadow
    private void executeDrawRange(Supplier<String> label, RenderTarget target, GpuBufferSlice dynamicTransforms, int from, int to) {}

    @Unique private boolean evade$splitting;

    @Inject(method = "executeDrawRange", at = @At("HEAD"), cancellable = true)
    private void evade$glassSplit(Supplier<String> name, RenderTarget fb, GpuBufferSlice dyn, int from, int to, CallbackInfo ci) {
        if (evade$splitting) return;
        int split = evade$next(from, to);
        if (split < 0) return;
        ci.cancel();
        evade$splitting = true;
        try {
            int start = from;
            while (split >= 0) {
                if (split > start) executeDrawRange(name, fb, dyn, start, split);
                Glass.capture(Glass.slotNeedingCapture(((GlassGuiDrawAccessor) draws.get(split)).evade$pipeline()), fb);
                start = split;
                split = evade$next(start + 1, to);
            }
            executeDrawRange(name, fb, dyn, start, to);
        } finally {
            evade$splitting = false;
        }
    }

    @Unique
    private int evade$next(int from, int to) {
        for (int i = from; i < to && i < draws.size(); i++)
            if (Glass.slotNeedingCapture(((GlassGuiDrawAccessor) draws.get(i)).evade$pipeline()) >= 0) return i;
        return -1;
    }

    @Inject(method = "render()V", at = @At("RETURN"))
    private void evade$glassFrame(CallbackInfo ci) {
        var gr = Minecraft.getInstance().gameRenderer;
        if (gr != null && ((GlassGameRendererAccessor) gr).evade$guiRenderer() == (Object) this) Glass.endFrame();
    }
}
