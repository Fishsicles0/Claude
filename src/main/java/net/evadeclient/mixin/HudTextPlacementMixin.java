package net.evadeclient.mixin;

import net.evadeclient.module.hud.ActionBarHud;
import net.evadeclient.module.hud.TitlesHud;
import net.evadeclient.module.hud.VanillaTextHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Titles and Action Bar as HUD elements: while one is on, vanilla's own text is drawn at the element's spot and
 * scale (moved and scaled as a whole, so fades, colours and backgrounds stay vanilla's). Off, nothing changes.
 */
@Mixin(Gui.class)
public abstract class HudTextPlacementMixin {
    @Unique private boolean evade$titleMoved, evade$overlayMoved;

    @Inject(method = "renderTitle", at = @At("HEAD"), cancellable = true)
    private void evade$titleHead(GuiGraphics ctx, DeltaTracker tc, CallbackInfo ci) {
        int r = VanillaTextHud.begin(TitlesHud.class, ctx);
        if (r < 0) ci.cancel();
        evade$titleMoved = r > 0;
    }

    @Inject(method = "renderTitle", at = @At("RETURN"))
    private void evade$titleTail(GuiGraphics ctx, DeltaTracker tc, CallbackInfo ci) {
        if (evade$titleMoved) ctx.pose().popMatrix();
        evade$titleMoved = false;
    }

    @Inject(method = "renderOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void evade$overlayHead(GuiGraphics ctx, DeltaTracker tc, CallbackInfo ci) {
        int r = VanillaTextHud.begin(ActionBarHud.class, ctx);
        if (r < 0) ci.cancel();
        evade$overlayMoved = r > 0;
    }

    @Inject(method = "renderOverlayMessage", at = @At("RETURN"))
    private void evade$overlayTail(GuiGraphics ctx, DeltaTracker tc, CallbackInfo ci) {
        if (evade$overlayMoved) ctx.pose().popMatrix();
        evade$overlayMoved = false;
    }
}
