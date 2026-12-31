package net.evadeclient.mixin;

import net.evadeclient.older.GuiState;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game draws a picture at once here, but text and Evade's shapes later: what waits is drawn first, so it stays under it. */
@Mixin(GuiGraphics.class)
public abstract class GuiOrderMixin {
    @Inject(method = {"innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V", "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFFFFFF)V"}, at = @At("HEAD"))
    private void evade$inOrder(CallbackInfo ci) { GuiState.flushKeeping((GuiGraphics) (Object) this); }

    /** What waits still belongs to the old clip area (a newer game draws it before the area changes). */
    @Inject(method = "applyScissor", at = @At("HEAD"))
    private void evade$beforeClip(CallbackInfo ci) { GuiState.flushKeeping((GuiGraphics) (Object) this); }
}
