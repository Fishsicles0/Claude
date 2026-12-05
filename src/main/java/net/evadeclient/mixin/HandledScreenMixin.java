package net.evadeclient.mixin;

import net.evadeclient.module.visuals.InventoryBlur;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenMixin extends Screen {
    protected HandledScreenMixin(Component title) { super(title); }

    /**
     * Inventory Blur: vanilla never blurs behind container screens. This asks for the blur directly (not through
     * Screen.applyBlur, which skips it when Menu Background Blur is 0), for the screen groups the module covers; its
     * strength comes from GameRendererBlurMixin, and the dim over it from ScreenMixin.
     */
    //#if MC26
    //$$ /** 26.x: container screens use Screen's background, so this adds their own that blurs first. */
    //$$ @Override
    //$$ public void extractBackground(net.minecraft.client.gui.GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
    //$$     InventoryBlur.blurBehind(this, ctx);
    //$$     super.extractBackground(ctx, mouseX, mouseY, delta);
    //$$ }
    //#else
    @Inject(method = "renderBackground", at = @At("HEAD"))
    private void evade$blur(GuiGraphics ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        InventoryBlur.blurBehind(this, ctx);
    }
    //#endif
}
