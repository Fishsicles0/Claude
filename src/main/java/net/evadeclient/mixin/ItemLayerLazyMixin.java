package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.module.mods.Performance;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Performance: every entity's render state is rebuilt each frame, and each one holds several item states (hands, head,
 * body...) that each made a first item layer up front. With Sodium, every layer also allocates a mesh buffer, so a
 * crowd of mobs with empty hands allocated hundreds of KB per frame for layers nobody drew (the biggest single
 * source of per-frame garbage in Evade's profile). Here the first layer is a shared, never-written placeholder until
 * the item state actually adds a layer; then a real one takes its place. Reading an empty state (its first layer's
 * defaults) still works, as vanilla does.
 */
// priority 500: another mod that takes over the same call wins, instead of failing to start.
@Mixin(value = ItemStackRenderState.class, priority = 500)
public abstract class ItemLayerLazyMixin {
    @Shadow private ItemStackRenderState.LayerRenderState[] layers;
    @Shadow private int activeLayerCount;

    @Unique private static ItemStackRenderState.LayerRenderState evade$placeholder;
    @Unique private static boolean evade$making;

    @Redirect(method = "<init>", at = @At(value = "NEW",
            target = "net/minecraft/client/renderer/item/ItemStackRenderState$LayerRenderState"), require = 0)
    private ItemStackRenderState.LayerRenderState evade$firstLayer(ItemStackRenderState outer) {
        // 26.4 makes one while registries load, before the game object: touching Performance then would break every mod.
        if (evade$making || net.minecraft.client.Minecraft.getInstance() == null || Performance.active() == null) return outer.new LayerRenderState();
        ItemStackRenderState.LayerRenderState p = evade$placeholder;
        if (p == null) {
            evade$making = true;
            try {
                p = new ItemStackRenderState().new LayerRenderState();
            } finally {
                evade$making = false;
            }
            evade$placeholder = p;
        }
        Performance.itemLayersSkipped++;
        return p;
    }

    /** The layer handed out to be filled in is never the shared placeholder. */
    @ModifyReturnValue(method = "newLayer", at = @At("RETURN"), require = 1) // must apply whenever the placeholder can
    private ItemStackRenderState.LayerRenderState evade$realLayer(ItemStackRenderState.LayerRenderState layer) {
        if (layer == null || layer != evade$placeholder) return layer;
        ItemStackRenderState.LayerRenderState real = ((ItemStackRenderState) (Object) this).new LayerRenderState();
        layers[activeLayerCount - 1] = real;
        return real;
    }
}
