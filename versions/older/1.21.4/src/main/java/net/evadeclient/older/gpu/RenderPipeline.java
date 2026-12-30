package net.evadeclient.older.gpu;

import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** A shader pair with the state it is drawn with. {@link GpuDevice} compiles it on first use. */
public final class RenderPipeline {
    final ResourceLocation location, vertex, fragment;
    final Map<String, String> defines;
    final List<String> samplers;
    final BlendFunction blend;
    final DepthTestFunction depthTest;
    final boolean depthWrite, cull;
    private final VertexFormat format;
    private final VertexFormat.Mode mode;

    private RenderPipeline(Builder b) {
        location = b.location;
        vertex = b.vertex;
        fragment = b.fragment;
        defines = Map.copyOf(b.defines);
        samplers = List.copyOf(b.samplers);
        blend = b.blend;
        depthTest = b.depthTest;
        depthWrite = b.depthWrite;
        cull = b.cull;
        format = b.format;
        mode = b.mode;
    }

    public ResourceLocation getLocation() { return location; }
    public VertexFormat getVertexFormat() { return format; }
    public VertexFormat.Mode getVertexFormatMode() { return mode; }
    @Override public String toString() { return location.toString(); }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private ResourceLocation location, vertex, fragment;
        private final Map<String, String> defines = new LinkedHashMap<>();
        private final List<String> samplers = new ArrayList<>();
        private BlendFunction blend;
        private DepthTestFunction depthTest = DepthTestFunction.LEQUAL_DEPTH_TEST;
        private boolean depthWrite = true, cull = true;
        private VertexFormat format;
        private VertexFormat.Mode mode;

        public Builder withLocation(ResourceLocation id) { location = id; return this; }
        public Builder withVertexShader(ResourceLocation id) { vertex = id; return this; }
        public Builder withFragmentShader(ResourceLocation id) { fragment = id; return this; }
        public Builder withShaderDefine(String name) { defines.put(name, ""); return this; }
        public Builder withShaderDefine(String name, int value) { defines.put(name, Integer.toString(value)); return this; }
        public Builder withSampler(String name) { samplers.add(name); return this; }
        /** The standard uniforms are found by name in the compiled shader. */
        public Builder withUniform(String name, UniformType type) { return this; }
        public Builder withBlend(BlendFunction f) { blend = f; return this; }
        public Builder withDepthTestFunction(DepthTestFunction f) { depthTest = f; return this; }
        public Builder withDepthWrite(boolean on) { depthWrite = on; return this; }
        public Builder withCull(boolean on) { cull = on; return this; }
        public Builder withVertexFormat(VertexFormat f, VertexFormat.Mode m) { format = f; mode = m; return this; }
        public RenderPipeline build() { return new RenderPipeline(this); }
    }
}
