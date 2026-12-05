package net.evadeclient.render;

import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.BlockOutlineRenderState;

/**
 * Evade's hooks into the world render pass, with a {@link RenderContext} to draw with. The 26.x build has its own copy
 * (Minecraft 26 collects world drawing as submits).
 */
public final class WorldHooks {
    private WorldHooks() {}

    /** {@code draw} runs once per frame after the world is drawn; the overlay layers are flushed after it. */
    public static void onWorld(Consumer<RenderContext> draw) {
        long[] lastFrame = {System.nanoTime()};
        WorldRenderEvents.END_MAIN.register(context -> {
            RenderContext ctx = context(context, lastFrame);
            draw.accept(ctx);
            ctx.flushOverlay();
        });
    }

    /** {@code draw} replaces vanilla's block outline when it returns false (true keeps vanilla's). */
    public static void onBlockOutline(BiPredicate<RenderContext, BlockOutlineRenderState> draw) {
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, state) -> draw.test(new RenderContext(context.matrices(),
                Buffers.of(context.consumers()), 0, 0), state));
    }

    private static RenderContext context(WorldRenderContext context, long[] lastFrame) {
        long now = System.nanoTime();
        float frameTime = Math.min(0.1f, (now - lastFrame[0]) / 1_000_000_000f);
        lastFrame[0] = now;
        float tickDelta = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        return new RenderContext(context.matrices(), Buffers.of(context.consumers()), tickDelta, frameTime);
    }
}
