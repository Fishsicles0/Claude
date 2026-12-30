package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//#if MC26
//$$ import com.mojang.renderpearl.api.device.GpuSurface;
//#else
import com.mojang.blaze3d.TracyFrameCapture;
import com.mojang.blaze3d.platform.Window;
//#endif
import net.evadeclient.util.Benchmark;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** While a benchmark runs: times the parts of each frame, so slow frames can be put down to what took so long. */
@Mixin(Minecraft.class)
public abstract class FramePhasesMixin {
    //#if MC1218
    //#else
    @WrapOperation(method = "runTick(Z)V", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/PacketProcessor;processQueuedPackets()V"))
    private void evade$packets(PacketProcessor processor, Operation<Void> original) {
        long t = Benchmark.phaseStart();
        original.call(processor);
        Benchmark.phaseEnd(Benchmark.SERVER, t);
    }
    //#endif

    @WrapOperation(method = "runTick(Z)V", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;runAllTasks()V"))
    private void evade$tasks(Minecraft mc, Operation<Void> original) {
        long t = Benchmark.phaseStart();
        original.call(mc);
        Benchmark.phaseEnd(Benchmark.SERVER, t);
    }

    @WrapOperation(method = "runTick(Z)V", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;tick()V"))
    private void evade$tick(Minecraft mc, Operation<Void> original) {
        long t = Benchmark.phaseStart();
        original.call(mc);
        Benchmark.phaseEnd(Benchmark.TICK, t);
    }

    //#if MC26
    //$$ @WrapOperation(method = "renderFrame(Z)V", require = 0, at = {
    //$$         @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;acquireNextTexture()V"),
    //$$         @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;present()V")})
    //$$ private void evade$display(GpuSurface surface, Operation<Void> original) {
    //$$     long t = Benchmark.phaseStart();
    //$$     original.call(surface);
    //$$     Benchmark.phaseEnd(Benchmark.DISPLAY, t);
    //$$ }
    //#else
    @WrapOperation(method = "runTick(Z)V", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/Window;updateDisplay(Lcom/mojang/blaze3d/TracyFrameCapture;)V"))
    private void evade$display(Window window, TracyFrameCapture capture, Operation<Void> original) {
        long t = Benchmark.phaseStart();
        original.call(window, capture);
        Benchmark.phaseEnd(Benchmark.DISPLAY, t);
    }
    //#endif
}
