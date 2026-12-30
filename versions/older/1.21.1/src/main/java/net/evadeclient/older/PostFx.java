package net.evadeclient.older;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.evadeclient.older.gpu.DepthTestFunction;
import net.evadeclient.older.gpu.GpuDevice;
import net.evadeclient.older.gpu.GpuTexture;
import net.evadeclient.older.gpu.RenderPipeline;
import net.evadeclient.older.gpu.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;

/** Color Grading and Motion Blur over the finished world: this version's own post effects can't be given a texture that changes. */
public final class PostFx {
    private PostFx() {}

    public static final RenderPipeline GRADE = effect("color_grading", "InSampler", "ControlSampler");
    public static final RenderPipeline BLUR = effect("motion_blur", "InSampler", "PrevSampler", "ControlSampler");

    private static TextureTarget swap, last;

    private static RenderPipeline effect(String name, String... samplers) {
        var b = RenderPipeline.builder().withLocation(id("pipeline/" + name)).withVertexShader(id("core/screen")).withFragmentShader(id("post/" + name))
                .withDepthWrite(false).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withVertexFormat(DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS);
        for (String s : samplers) b.withSampler(s);
        return b.build();
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("evade", path); }

    /** The compiled effect, another one after each resource reload; null when it can't run. */
    public static Object ready(RenderPipeline p) {
        var c = GpuDevice.get().precompilePipeline(p);
        return c.isValid() ? c : null;
    }

    private static TextureTarget sized(TextureTarget t, RenderTarget like) {
        if (t == null) return new TextureTarget(like.width, like.height, false, false);
        if (t.width != like.width || t.height != like.height) t.resize(like.width, like.height, false);
        return t;
    }

    public static void grade(RenderTarget fb, AbstractTexture control) {
        swap = sized(swap, fb);
        GpuDevice.get().pass(GRADE, GpuTexture.color(swap), GpuTexture.color(fb), GpuTexture.of(control));
        GpuDevice.get().screen(RenderPipelines.TRACY_BLIT, GpuTexture.color(swap), GpuTexture.color(fb));
    }

    public static void blur(RenderTarget fb, AbstractTexture control) {
        swap = sized(swap, fb);
        last = sized(last, fb);
        GpuDevice.get().pass(BLUR, GpuTexture.color(swap), GpuTexture.color(fb), GpuTexture.color(last), GpuTexture.of(control));
        GpuDevice.get().screen(RenderPipelines.TRACY_BLIT, GpuTexture.color(swap), GpuTexture.color(last));
        GpuDevice.get().screen(RenderPipelines.TRACY_BLIT, GpuTexture.color(swap), GpuTexture.color(fb));
    }

    static void release() {
        if (last != null) last.destroyBuffers();
        last = null;
    }
}
