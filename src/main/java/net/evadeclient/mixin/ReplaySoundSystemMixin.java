package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.evadeclient.replay.ReplayAudio;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/** Keeps the game from switching back to your speakers in the middle of a render. */
@Mixin(SoundEngine.class)
public abstract class ReplaySoundSystemMixin {
    @Inject(method = "shouldChangeDevice", at = @At("HEAD"), cancellable = true)
    private void evade$keepLoopback(CallbackInfoReturnable<Boolean> cir) {
        if (ReplayAudio.device() != 0L) cir.setReturnValue(false);
    }

    /**
     * A sound only starts once its file has loaded (in the background). While rendering, keep hold of that so the
     * render can wait for it: the sound then starts on the frame it was played on, not a few frames late.
     */
    @ModifyExpressionValue(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;thenAccept(Ljava/util/function/Consumer;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> evade$trackLoad(CompletableFuture<Void> f) {
        if (ReplayAudio.device() != 0L) ReplayAudio.pending(f);
        return f;
    }
}
