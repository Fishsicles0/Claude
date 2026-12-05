package net.evadeclient.mixin;

import net.evadeclient.module.visuals.ShinyPots;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ShinyPots "Show On": the glint is decided while an item's model is prepared (hasGlint is asked inside
 * clearAndUpdate), so this tells ShinyPots where the item is being drawn (inventory, a hand, the ground...) and whose
 * hand holds it, for the duration of that call. Nested calls restore the outer values.
 */
@Mixin(ItemModelResolver.class)
public abstract class ItemModelManagerMixin {
    @Inject(method = "updateForTopItem", at = @At("HEAD"))
    private void evade$shinyPotsEnter(ItemStackRenderState renderState, ItemStack stack, ItemDisplayContext displayContext,
                                      @Nullable Level world, @Nullable ItemOwner heldItemContext, int seed, CallbackInfo ci) {
        ShinyPots.enterRender(displayContext, heldItemContext);
    }

    @Inject(method = "updateForTopItem", at = @At("RETURN"))
    private void evade$shinyPotsExit(ItemStackRenderState renderState, ItemStack stack, ItemDisplayContext displayContext,
                                     @Nullable Level world, @Nullable ItemOwner heldItemContext, int seed, CallbackInfo ci) {
        ShinyPots.exitRender();
    }
}
