package net.evadeclient.mixin;

import net.evadeclient.module.mods.FasterCraft;
import net.evadeclient.util.Guard;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Faster Craft: remembers the recipe the recipe book placed, so Craft All can repeat it. */
@Mixin(MultiPlayerGameMode.class)
public abstract class FasterCraftRecipeMixin {
    @Inject(method = "handlePlaceRecipe", at = @At("HEAD"))
    private void evade$notePlaced(int containerId, RecipeDisplayId id, boolean useMaxItems, CallbackInfo ci) {
        Guard.run(FasterCraft.class, "recipe", () -> FasterCraft.notePlaced(containerId, id));
    }
}
