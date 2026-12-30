package net.evadeclient.mixin;

import java.util.List;
import net.minecraft.client.renderer.chunk.CompileTaskDynamicQueue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft 1.21.6 to 1.21.8 keep a count of the chunk sections waiting to be built, and forget to count cancelled ones
 * off, so after some play it says there is work left for ever. A replay render and the benchmark scene wait for that
 * queue to be empty: they could wait for good. Read from the list itself, as the versions before and after do.
 */
@Mixin(CompileTaskDynamicQueue.class)
public abstract class ChunkQueueCountMixin {
    @Shadow @Final private List<?> tasks;

    @Inject(method = "size", at = @At("HEAD"), cancellable = true)
    private void evade$countWhatIsLeft(CallbackInfoReturnable<Integer> cir) { cir.setReturnValue(tasks.size()); }
}
