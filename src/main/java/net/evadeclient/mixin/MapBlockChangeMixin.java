package net.evadeclient.mixin;

import net.evadeclient.map.MapStore;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * World Map / Minimap: a block the client already has changed (any change the server sends, or your own), so the
 * explored map re-maps that chunk if the change is near its surface. Nothing is read beyond the changed position.
 */
@Mixin(ClientLevel.class)
public abstract class MapBlockChangeMixin {
    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void evade$mapBlockChanged(BlockPos pos, BlockState old, BlockState updated, CallbackInfo ci) {
        MapStore.onBlockChanged((ClientLevel) (Object) this, pos);
    }
}
