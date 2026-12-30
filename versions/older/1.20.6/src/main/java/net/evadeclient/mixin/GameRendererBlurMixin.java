package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.module.visuals.InventoryBlur;
import net.evadeclient.module.visuals.MenuBlur;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Menu Blur and Inventory Blur strength: the game's option runs from 0 to 1 here, which it makes a radius of 0 to 10. */
@Mixin(GameRenderer.class)
public abstract class GameRendererBlurMixin {
    @ModifyExpressionValue(method = "processBlurEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Options;getMenuBackgroundBlurriness()D"))
    private double evade$inventoryBlurRadius(double vanilla) {
        int was = (int) Math.round(vanilla * 10), now = MenuBlur.blurRadius(InventoryBlur.blurRadius(was));
        return now == was ? vanilla : now / 10.0;
    }
}
