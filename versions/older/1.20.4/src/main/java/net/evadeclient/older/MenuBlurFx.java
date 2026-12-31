package net.evadeclient.older;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.evadeclient.module.visuals.InventoryBlur;
import net.evadeclient.module.visuals.MenuBlur;
import net.evadeclient.older.gpu.DepthTestFunction;
import net.evadeclient.older.gpu.GpuDevice;
import net.evadeclient.older.gpu.GpuTexture;
import net.evadeclient.older.gpu.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** The blur behind menus: this version has none of its own, so this is Evade's, with the later versions' recipe: across and then down, at the full, half and quarter radius. */
public final class MenuBlurFx {
    private MenuBlurFx() {}

    private static final int MAX = 15;
    /** What the game's own setting starts at where it has one; the title screen's frosted cards use it. */
    private static final int USUAL = 5;
    private static final RenderPipeline[][] PASSES = new RenderPipeline[2][MAX + 1];
    private static TextureTarget swap;

    private static RenderPipeline pass(int down, int radius) {
        RenderPipeline p = PASSES[down][radius];
        if (p == null) PASSES[down][radius] = p = RenderPipeline.builder()
                .withLocation(new ResourceLocation("evade", "pipeline/menu_blur_" + down + "_" + radius))
                .withVertexShader(new ResourceLocation("evade", "core/screen")).withFragmentShader(new ResourceLocation("evade", "post/menu_blur"))
                .withShaderDefine("RADIUS", radius).withShaderDefine("DOWN", down).withDepthWrite(false)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withVertexFormat(DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS)
                .withSampler("InSampler").build();
        return p;
    }

    public static void run() {
        int radius = Math.min(MAX, MenuBlur.blurRadius(InventoryBlur.blurRadius(USUAL)));
        if (radius < 1) return;
        RenderTarget fb = Minecraft.getInstance().getMainRenderTarget();
        if (swap == null) swap = new TextureTarget(fb.width, fb.height, false, false);
        else if (swap.width != fb.width || swap.height != fb.height) swap.resize(fb.width, fb.height, false);
        GpuTexture a = GpuTexture.color(fb), b = GpuTexture.color(swap);
        for (float share = 1f; share >= 0.25f; share /= 2) {
            int r = Math.round(radius * share);
            if (r < 1) break;
            GpuDevice.get().screen(pass(0, r), a, b);
            GpuDevice.get().screen(pass(1, r), b, a);
        }
    }
}
