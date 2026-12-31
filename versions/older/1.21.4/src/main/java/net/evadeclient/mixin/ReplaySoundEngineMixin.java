package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.replay.ReplayAudio;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.mojang.blaze3d.audio.Library;
import java.nio.IntBuffer;

/** While a replay renders with sound, the game's audio goes to a virtual (loopback) device the render reads from. */
@Mixin(Library.class)
public abstract class ReplaySoundEngineMixin {
    @Shadow private long currentDevice;
    @Shadow private long context;
    @Shadow private boolean supportsDisconnections;

    @Inject(method = "openDeviceOrFallback", at = @At("HEAD"), cancellable = true)
    private static void evade$loopback(String specifier, CallbackInfoReturnable<Long> cir) {
        long device = ReplayAudio.openLoopback();
        if (device != 0L) cir.setReturnValue(device);
    }

    @WrapOperation(method = "init", at = @At(value = "INVOKE", target = "Lorg/lwjgl/openal/ALC10;alcCreateContext(JLjava/nio/IntBuffer;)J"))
    private long evade$loopbackFormat(long device, IntBuffer attributes, Operation<Long> original) {
        if (ReplayAudio.device() == 0L) return original.call(device, attributes);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            return original.call(device, ReplayAudio.attributes(stack, attributes));
        }
    }

    /**
     * Forget the closed device. Otherwise, if the next one fails to open (no speakers plugged in), the game keeps
     * asking the closed device whether it's still connected, and restarts the sound engine every tick.
     */
    @Inject(method = "cleanup", at = @At("TAIL"))
    private void evade$forgetDevice(CallbackInfo ci) {
        ReplayAudio.engineStopped();
        currentDevice = 0L;
        context = 0L;
        supportsDisconnections = false;
    }
}
