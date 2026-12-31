package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import net.evadeclient.module.mods.Performance;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public abstract class InactivityFpsLimiterMixin implements net.evadeclient.util.IdleClock {
    @Shadow private long latestInputTime;
    @Shadow private int framerateLimit;
    @Shadow @Final private Options options;
    @Shadow @Final private Minecraft minecraft;

    /**
     * A benchmark flies the camera with nobody touching the keys. The game's own cap (30 FPS after a minute without
     * input, 10 after ten) would then be what it measures, so a running benchmark counts as somebody playing.
     */
    @Inject(method = "getFramerateLimit", at = @At("HEAD"))
    private void evade$measuring(CallbackInfoReturnable<Integer> cir) {
        if (evade$benchmarking()) latestInputTime = Util.getMillis();
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean evade$benchmarking() {
        return net.evadeclient.util.Benchmark.running() || net.evadeclient.util.BenchmarkScene.running();
    }

    /**
     * Performance: idle at a low frame rate while the window isn't focused, or after a while with no input
     * (AFK), and even lower than the game's own 10 FPS while minimised. Nothing on screen needs a high frame rate
     * then, so this saves power and heat; it snaps back the moment you touch a key or the mouse.
     *
     * Every cap only ever lowers the frame rate. The tabbed-out and AFK caps work on top of the game's own "Reduce
     * FPS when" choice and never against it: with "Reduce FPS when: Minimized" (you want the game running smoothly
     * in the background, e.g. on a second screen) neither applies. The minimised cap applies either way, as the
     * game's own does, and in a world never goes below {@link Performance#MIN_WORLD_FPS}, so the game keeps
     * running all 20 ticks a second (it runs at most 10 per frame).
     */
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void evade$idleCap(CallbackInfoReturnable<Integer> cir) {
        Performance p = Performance.active();
        if (p == null) return;
        int vanilla = cir.getReturnValueI();
        int fps = vanilla;
        if (minecraft.getWindow().isIconified()) fps = Math.min(fps, p.minimisedCap(minecraft.level != null));
        // A benchmark flies the camera with nobody touching the keys: an AFK or tabbed-out cap there would measure
        // the cap, not the game (a 60 second .bench scene used to drop to the AFK frame rate for its last seconds).
        if (!evade$benchmarking() && options.inactivityFpsLimit().get() == InactivityFpsLimit.AFK) {
            if (p.unfocusedCap.get() && !minecraft.isWindowActive()) fps = Math.min(fps, p.unfocusedFps.getInt());
            if (p.afkCap.get() && Util.getMillis() - latestInputTime > p.afkSeconds.get() * 1000) fps = Math.min(fps, p.afkFps.getInt());
        }
        // Adaptive Quality ignores frames an idle cap holds down (the game's or Evade's).
        p.noteIdleCap(fps < framerateLimit);
        // Battery FPS Cap and Smooth Pacing: deliberate caps while you play (Adaptive Quality aims under them instead).
        int cap = p.frameCap(Integer.MAX_VALUE);
        if (cap < fps) {
            fps = cap;
            if (p.batteryCapNow() > 0 && cap == p.batteryCapNow()) p.noteBatteryCap();
        }
        if (fps != vanilla) cir.setReturnValue(fps);
    }

    @Override
    public long evade$idleMs() { return Util.getMillis() - latestInputTime; }

    /** Test hook: pretend the last input was {@code ms} ago. */
    public void evade$pretendIdle(long ms) { latestInputTime = Util.getMillis() - ms; }
}
