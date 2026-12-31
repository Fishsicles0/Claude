package net.evadeclient.mixin;

import java.util.List;
import net.evadeclient.module.visuals.BetterTooltips;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * BetterTooltips shows a container's full contents itself (grid, list or compact row), so vanilla's short list (the
 * first five stacks and "and N more...") is left out instead of showing the same items twice. Only while Shulker
 * Display isn't Off and Hide Vanilla Summary is on. In this version the list is the shulker box's own.
 */
@Mixin(ShulkerBoxBlock.class)
public abstract class ContainerComponentMixin {
    @Inject(method = "appendHoverText", at = @At("HEAD"), cancellable = true)
    private void evade$replacedByBetterTooltips(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag type, CallbackInfo ci) {
        if (BetterTooltips.replacesContainerList()) ci.cancel();
    }
}
