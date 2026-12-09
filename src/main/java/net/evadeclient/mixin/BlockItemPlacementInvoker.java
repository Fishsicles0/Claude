package net.evadeclient.mixin;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Schematic printer: asks an item which block state it <i>would</i> place for a click, without placing anything, so
 * the printer only clicks where the result matches the schematic (torches and signs pick wall or standing here).
 */
@Mixin(BlockItem.class)
public interface BlockItemPlacementInvoker {
    @Invoker("getPlacementState")
    BlockState evade$placementState(BlockPlaceContext ctx);
}
