package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.visuals.InventoryBlur;
import net.evadeclient.module.visuals.MenuBlur;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Inventory Blur and Menu Blur: the menu blur's radius, which this version reads when it blurs. */
@Mixin(GameRenderer.class)
public abstract class GameRendererBlurMixin {
    @ModifyExpressionValue(method = "processBlurEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Options;getMenuBackgroundBlurriness()I"))
    private int evade$inventoryBlurRadius(int vanilla) {
        return MenuBlur.blurRadius(InventoryBlur.blurRadius(vanilla));
    }
}
