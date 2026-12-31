package net.evadeclient.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What an item is drawn from, for Item Physics (newer versions tell the model's size themselves). */
@Mixin(ItemStackRenderState.class)
public interface ItemLayersAccessor {
    @Accessor("layers") ItemStackRenderState.LayerRenderState[] evade$layers();
    @Accessor("activeLayerCount") int evade$count();
}
