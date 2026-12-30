package net.evadeclient.older;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.evadeclient.mixin.BufferBuilderAccessor;
import org.lwjgl.system.MemoryUtil;

/** Vertex formats of 1.21 and newer: a builder for them, and writing attributes the game doesn't know. */
public final class Formats {
    private Formats() {}

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private final ImmutableMap.Builder<String, VertexFormatElement> parts = ImmutableMap.builder();

        public Builder add(String name, VertexFormatElement e) { parts.put(name, e); return this; }

        public VertexFormat build() { return new VertexFormat(parts.build()); }
    }

    /** The address of the attribute that is due next in the vertex being written (they go in the format's order), and on to the one after it. */
    public static long next(BufferBuilderAccessor b) {
        long at = MemoryUtil.memAddress(b.evade$buffer(), b.evade$nextByte());
        ((BufferBuilder) b).nextElement();
        return at;
    }
}
