package net.evadeclient.mixin;

import net.evadeclient.util.Fast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sodium looks up how to convert between two vertex formats for every part of every entity, behind a lock. The answer
 * for a pair of formats never changes and is nearly always one of the last two, so those are kept.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.vertex.serializers.VertexSerializerRegistryImpl", remap = false)
public abstract class SodiumSerializerMixin {
    /** Never changes once made, so any thread may use whichever it finds. */
    @Unique private record Known(long key, Object serializer) {}

    @Unique private Known evade$last, evade$before;

    @Inject(method = "find", at = @At("HEAD"), cancellable = true, require = 0)
    private void evade$known(long key, CallbackInfoReturnable<Object> cir) {
        if (!Fast.SERIALIZERS) return;
        Known k = evade$last;
        if (k == null || k.key != key) k = evade$before;
        if (k != null && k.key == key) cir.setReturnValue(k.serializer);
    }

    @Inject(method = "find", at = @At("RETURN"), require = 0)
    private void evade$remember(long key, CallbackInfoReturnable<Object> cir) {
        if (!Fast.SERIALIZERS) return;
        Object found = cir.getReturnValue();
        Known last = evade$last;
        if (found == null || last != null && last.key == key || evade$before != null && evade$before.key == key) return;
        evade$before = last;
        evade$last = new Known(key, found);
    }
}
