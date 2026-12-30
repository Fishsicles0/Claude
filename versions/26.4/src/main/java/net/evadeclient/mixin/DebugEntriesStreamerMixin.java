package net.evadeclient.mixin;

import net.evadeclient.module.misc.StreamerMode;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collection;

/**
 * Streamer Mode's "Hide F3 Coordinates": while it is on, the F3 screen leaves out the lines that give away where you
 * are (your position, chunk, the block, fluid or entity you look at, heightmap and noise values). Nothing is changed
 * in your saved F3 setup: the lines come back the moment Streamer Mode is off.
 */
@Mixin(DebugScreenEntryList.class)
public abstract class DebugEntriesStreamerMixin {
    @Inject(method = "getCurrentlyEnabled", at = @At("RETURN"), cancellable = true, require = 0)
    private void evade$hideCoordinates(CallbackInfoReturnable<Collection<ResourceKey<DebugScreenEntry>>> cir) {
        if (!StreamerMode.hidesF3Coordinates()) return;
        Collection<ResourceKey<DebugScreenEntry>> all = cir.getReturnValue();
        if (all == null || all.isEmpty()) return;
        boolean any = false;
        for (ResourceKey<DebugScreenEntry> id : all) if (StreamerMode.revealsLocation(id.identifier())) { any = true; break; }
        if (!any) return;
        ArrayList<ResourceKey<DebugScreenEntry>> kept = new ArrayList<>(all.size());
        for (ResourceKey<DebugScreenEntry> id : all) if (!StreamerMode.revealsLocation(id.identifier())) kept.add(id);
        cir.setReturnValue(kept);
    }

    @Inject(method = "isCurrentlyEnabled", at = @At("HEAD"), cancellable = true, require = 0)
    private void evade$hideCoordinatesCheck(ResourceKey<DebugScreenEntry> id, CallbackInfoReturnable<Boolean> cir) {
        if (StreamerMode.hidesF3Coordinates() && StreamerMode.revealsLocation(id.identifier())) cir.setReturnValue(false);
    }
}
