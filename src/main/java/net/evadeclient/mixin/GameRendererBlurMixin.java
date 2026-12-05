package net.evadeclient.mixin;

import net.evadeclient.module.visuals.InventoryBlur;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Inventory Blur strength. The menu blur shader reads its radius from the per-frame global uniforms (MenuBlurRadius),
 * which vanilla fills from the Menu Background Blur option; while Inventory Blur is on and a container screen is open,
 * the module's Strength goes there instead; Menu Blur does the same for the other menus it covers. Every other
 * screen keeps the game's setting.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererBlurMixin {
    //#if MC26
    //$$ @ModifyArg(method = "render()V", at = @At(value = "INVOKE",
    //$$         target = "Lnet/minecraft/client/renderer/GlobalSettingsUniform;update(IIDJFILnet/minecraft/world/phys/Vec3;Z)V"), index = 5)
    //#else
    @ModifyArg(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GlobalSettingsUniform;update(IIDJLnet/minecraft/client/DeltaTracker;ILnet/minecraft/client/Camera;Z)V"),
            index = 5)
    //#endif
    private int evade$inventoryBlurRadius(int vanilla) {
        return net.evadeclient.module.visuals.MenuBlur.blurRadius(InventoryBlur.blurRadius(vanilla));
    }
}
