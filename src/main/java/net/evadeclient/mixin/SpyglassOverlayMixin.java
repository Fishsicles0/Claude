package net.evadeclient.mixin;

import net.evadeclient.module.visuals.PackTweaks;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pack Tweaks Spyglass Overlay %: the spyglass scope and the black around it drawn fainter (0 hides them). At 100 the
 * vanilla code runs untouched. The zoom itself is vanilla's either way.
 */
@Mixin(Gui.class)
public abstract class SpyglassOverlayMixin {
    @Shadow @Final private static Identifier SPYGLASS_SCOPE_LOCATION;

    @Inject(method = "renderSpyglassOverlay", at = @At("HEAD"), cancellable = true)
    private void evade$spyglass(GuiGraphics context, float scale, CallbackInfo ci) {
        int pct = PackTweaks.spyglassPercent();
        if (pct >= 100) return;
        ci.cancel();
        if (pct <= 0) return;
        // vanilla's layout, with every colour at pct opacity
        float a = pct / 100f;
        int w = context.guiWidth(), h = context.guiHeight();
        float side = Math.min(w, h);
        float k = Math.min(w / side, h / side) * scale;
        int sw = Mth.floor(side * k), sh = Mth.floor(side * k);
        int x1 = (w - sw) / 2, y1 = (h - sh) / 2, x2 = x1 + sw, y2 = y1 + sh;
        int black = ARGB.color(a, 0);
        context.blit(RenderPipelines.GUI_TEXTURED, SPYGLASS_SCOPE_LOCATION, x1, y1, 0f, 0f, sw, sh, sw, sh, ARGB.white(a));
        context.fill(RenderPipelines.GUI, 0, y2, w, h, black);
        context.fill(RenderPipelines.GUI, 0, 0, w, y1, black);
        context.fill(RenderPipelines.GUI, 0, y1, x1, y2, black);
        context.fill(RenderPipelines.GUI, x2, y1, w, y2, black);
    }
}
