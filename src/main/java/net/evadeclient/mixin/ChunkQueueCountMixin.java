package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;

/**
 * The game's queue of chunk sections waiting to be built drops cancelled ones without counting them off, so after some
 * play it says there is work left for ever. A replay render and the benchmark scene wait for that queue to be empty
 * before they start: without this they could wait for good. Counted from the list itself each time a task is taken.
 * (Minecraft 26 builds its chunks another way.)
 */
//#if MC26
//$$ @Mixin(net.minecraft.client.Minecraft.class)
//$$ public abstract class ChunkQueueCountMixin {}
//#else
@Mixin(net.minecraft.client.renderer.chunk.CompileTaskDynamicQueue.class)
public abstract class ChunkQueueCountMixin {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private java.util.List<?> tasks;
    @org.spongepowered.asm.mixin.Shadow private volatile int size;

    @org.spongepowered.asm.mixin.injection.Inject(method = "poll", at = @org.spongepowered.asm.mixin.injection.At("RETURN"))
    private void evade$countWhatIsLeft(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<?> cir) {
        size = tasks.size();
    }
}
//#endif
