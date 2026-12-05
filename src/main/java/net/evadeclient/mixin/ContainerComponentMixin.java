package net.evadeclient.mixin;

import net.evadeclient.module.visuals.BetterTooltips;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * BetterTooltips shows a container's full contents itself (grid, list or compact row), so vanilla's short list (the
 * first five stacks and "and N more...") is left out instead of showing the same items twice. Only while Shulker
 * Display isn't Off and Hide Vanilla Summary is on.
 */
@Mixin(ItemContainerContents.class)
public abstract class ContainerComponentMixin {
    @Inject(method = "addToTooltip", at = @At("HEAD"), cancellable = true)
    private void evade$replacedByBetterTooltips(Item.TooltipContext context, Consumer<Component> textConsumer, TooltipFlag type,
                                                DataComponentGetter components, CallbackInfo ci) {
        if (BetterTooltips.replacesContainerList()) ci.cancel();
    }
}
