package net.evadeclient.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Where world drawing goes: a vertex buffer per render type. On 1.21.11 this is the world pass's buffer source; the
 * 26.x build has its own copy (Minecraft 26 has no buffer sources: drawing is recorded and submitted at the end).
 */
public interface Buffers {
    VertexConsumer getBuffer(RenderType type);

    /** Draws what is queued on {@code type} now, where these buffers can (an immediate buffer source can). */
    default void endBatch(RenderType type) {}

    static Buffers of(MultiBufferSource source) {
        if (source instanceof MultiBufferSource.BufferSource immediate) {
            return new Buffers() {
                @Override public VertexConsumer getBuffer(RenderType type) { return immediate.getBuffer(type); }
                @Override public void endBatch(RenderType type) { immediate.endBatch(type); }
            };
        }
        return source::getBuffer;
    }
}
