package net.evadeclient.render;

import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.evadeclient.older.BlockOutlineRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Evade's hooks into the world render pass, with a {@link RenderContext} to draw with. */
public final class WorldHooks {
    private WorldHooks() {}

    /** {@code draw} runs once per frame after the world is drawn; the overlay layers are flushed after it. */
    public static void onWorld(Consumer<RenderContext> draw) {
        long[] lastFrame = {System.nanoTime()};
        WorldRenderEvents.LAST.register(context -> {
            if (context.matrixStack() == null || context.consumers() == null) return;
            RenderContext ctx = context(context, lastFrame);
            draw.accept(ctx);
            ctx.flushOverlay();
        });
    }

    /** {@code draw} replaces vanilla's block outline when it returns false (true keeps vanilla's). */
    public static void onBlockOutline(BiPredicate<RenderContext, BlockOutlineRenderState> draw) {
        WorldRenderEvents.BLOCK_OUTLINE.register((context, block) -> draw.test(new RenderContext(context.matrixStack(),
                Buffers.of(context.consumers()), 0, 0), new BlockOutlineRenderState(block.blockPos(),
                block.blockState().getShape(context.world(), block.blockPos(), CollisionContext.of(block.entity())))));
    }

    private static RenderContext context(WorldRenderContext context, long[] lastFrame) {
        long now = System.nanoTime();
        float frameTime = Math.min(0.1f, (now - lastFrame[0]) / 1_000_000_000f);
        lastFrame[0] = now;
        float tickDelta = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        return new RenderContext(context.matrixStack(), Buffers.of(context.consumers()), tickDelta, frameTime);
    }
}
