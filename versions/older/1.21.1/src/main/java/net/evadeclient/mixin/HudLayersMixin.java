package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.evadeclient.older.HudElementRegistry;
import net.evadeclient.older.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where Evade's HUD goes between the game's own layers (Fabric's API for that is newer than this version). */
@Mixin(Gui.class)
public abstract class HudLayersMixin {
    @WrapMethod(method = "renderCrosshair")
    private void evade$crosshair(GuiGraphics ctx, DeltaTracker ticks, Operation<Void> original) {
        HudElementRegistry.draw(VanillaHudElements.CROSSHAIR, ctx, ticks, (c, t) -> original.call(c, t));
    }

    @WrapMethod(method = "renderEffects")
    private void evade$effects(GuiGraphics ctx, DeltaTracker ticks, Operation<Void> original) {
        HudElementRegistry.draw(VanillaHudElements.STATUS_EFFECTS, ctx, ticks, (c, t) -> original.call(c, t));
    }

    @WrapMethod(method = "renderHotbarAndDecorations")
    private void evade$hotbar(GuiGraphics ctx, DeltaTracker ticks, Operation<Void> original) {
        HudElementRegistry.before(VanillaHudElements.HOTBAR, ctx, ticks);
        original.call(ctx, ticks);
        HudElementRegistry.after(VanillaHudElements.HOTBAR, ctx, ticks);
    }

    @WrapMethod(method = "renderTitle")
    private void evade$title(GuiGraphics ctx, DeltaTracker ticks, Operation<Void> original) {
        original.call(ctx, ticks);
        HudElementRegistry.after(VanillaHudElements.TITLE_AND_SUBTITLE, ctx, ticks);
    }

    @WrapMethod(method = "renderChat")
    private void evade$chat(GuiGraphics ctx, DeltaTracker ticks, Operation<Void> original) {
        HudElementRegistry.before(VanillaHudElements.CHAT, ctx, ticks);
        original.call(ctx, ticks);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void evade$last(GuiGraphics ctx, DeltaTracker ticks, CallbackInfo ci) { HudElementRegistry.last(ctx, ticks); }
}
