package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.older.FrameLimit;
import net.evadeclient.util.Benchmark;
import net.evadeclient.util.BenchmarkScene;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Performance: idle at a low frame rate while the window isn't focused, after a while with no input, and lower still
 * while minimised (in a world never below {@link Performance#MIN_WORLD_FPS}, so the game keeps running all 20 ticks a
 * second). Every cap only ever lowers the frame rate, and it snaps back the moment you touch a key or the mouse.
 */
@Mixin(Minecraft.class)
public abstract class InactivityFpsLimiterMixin {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void evade$idleCap(CallbackInfoReturnable<Integer> cir) {
        Minecraft mc = (Minecraft) (Object) this;
        int vanilla = cir.getReturnValueI();
        FrameLimit.set(vanilla);
        Performance p = Performance.active();
        if (p == null) return;
        int fps = vanilla;
        if (FrameLimit.iconified(mc)) fps = Math.min(fps, p.minimisedCap(mc.level != null));
        // A benchmark flies the camera with nobody touching the keys: a cap there would measure the cap, not the game.
        if (!Benchmark.running() && !BenchmarkScene.running()) {
            if (p.unfocusedCap.get() && !mc.isWindowActive()) fps = Math.min(fps, p.unfocusedFps.getInt());
            if (p.afkCap.get() && FrameLimit.idleMs() > p.afkSeconds.get() * 1000) fps = Math.min(fps, p.afkFps.getInt());
        }
        // Adaptive Quality ignores frames an idle cap holds down (the game's or Evade's).
        p.noteIdleCap(fps < mc.getWindow().getFramerateLimit());
        // Battery FPS Cap and Smooth Pacing: deliberate caps while you play (Adaptive Quality aims under them instead).
        int cap = p.frameCap(Integer.MAX_VALUE);
        if (cap < fps) {
            fps = cap;
            if (p.batteryCapNow() > 0 && cap == p.batteryCapNow()) p.noteBatteryCap();
        }
        FrameLimit.set(fps);
        if (fps != vanilla) cir.setReturnValue(fps);
    }
}
