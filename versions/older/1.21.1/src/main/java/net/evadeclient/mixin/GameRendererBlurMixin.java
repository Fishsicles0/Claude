package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.module.visuals.InventoryBlur;
import net.evadeclient.module.visuals.MenuBlur;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Inventory Blur and Menu Blur: the menu blur's radius, which this version reads when it blurs. */
@Mixin(GameRenderer.class)
public abstract class GameRendererBlurMixin {
    @ModifyExpressionValue(method = "processBlurEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Options;getMenuBackgroundBlurriness()I"))
    private int evade$inventoryBlurRadius(int vanilla) {
        return MenuBlur.blurRadius(InventoryBlur.blurRadius(vanilla));
    }

    /** The blur copies the picture as it is; blending left on by what was drawn before would darken it with every pass. */
    @Inject(method = "processBlurEffect", at = @At("HEAD"))
    private void evade$copyNotBlend(float delta, CallbackInfo ci) { RenderSystem.disableBlend(); }
}
