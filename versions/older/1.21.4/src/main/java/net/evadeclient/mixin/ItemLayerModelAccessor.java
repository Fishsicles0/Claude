package net.evadeclient.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The model of one of an item's layers, for Item Physics. */
@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface ItemLayerModelAccessor {
    @Accessor("model") BakedModel evade$model();
}
