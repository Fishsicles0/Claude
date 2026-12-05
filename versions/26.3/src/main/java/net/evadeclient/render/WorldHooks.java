package net.evadeclient.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;

/**
 * Evade's hooks into the world render pass, with a {@link RenderContext} to draw with: the 26.x copy. Minecraft 26
 * collects the world's drawing as submits, so Evade's drawing is recorded and submitted with the rest of the frame.
 */
public final class WorldHooks {
    private WorldHooks() {}

    /** {@code draw} runs once per frame while the world's drawing is collected. */
    public static void onWorld(Consumer<RenderContext> draw) {
        long[] lastFrame = {System.nanoTime()};
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            Buffers.Recording buffers = Buffers.recording();
            RenderContext ctx = new RenderContext(context.poseStack() != null ? context.poseStack() : new PoseStack(),
                    buffers, tickDelta(), frameTime(lastFrame));
            draw.accept(ctx);
            buffers.submit(context.submitNodeCollector());
        });
    }

    /** {@code draw} replaces vanilla's block outline when it returns false (true keeps vanilla's). */
    public static void onBlockOutline(BiPredicate<RenderContext, BlockOutlineRenderState> draw) {
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, state) -> {
            Buffers.Recording buffers = Buffers.recording();
            boolean keep = draw.test(new RenderContext(context.poseStack(), buffers, 0, 0), state);
            buffers.submit(context.submitNodeCollector());
            return keep;
        });
    }

    private static float tickDelta() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
    }

    /** Seconds since this hook's previous frame (clamped), for frame-rate independent smoothing. */
    private static float frameTime(long[] lastFrame) {
        long now = System.nanoTime();
        float t = Math.min(0.1f, (now - lastFrame[0]) / 1_000_000_000f);
        lastFrame[0] = now;
        return t;
    }
}
