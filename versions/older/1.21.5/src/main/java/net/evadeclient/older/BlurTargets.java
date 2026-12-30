package net.evadeclient.older;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.ResourceHandle;
import java.util.Set;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;

/**
 * What Motion Blur draws with. A post effect of this version can't keep a picture for the next frame by itself, so
 * the last blurred frame is a texture of Evade's own, handed to the effect like the game's framebuffer.
 */
public final class BlurTargets implements PostChain.TargetBundle {
    private static final ResourceLocation PREVIOUS = ResourceLocation.withDefaultNamespace("previous");
    public static final Set<ResourceLocation> IDS = Set.of(PostChain.MAIN_TARGET_ID, PREVIOUS);

    private static TextureTarget last;

    private ResourceHandle<RenderTarget> main, previous;

    public BlurTargets(FrameGraphBuilder graph, RenderTarget fb) {
        if (last == null) last = new TextureTarget("Evade motion blur", fb.width, fb.height, false);
        else if (last.width != fb.width || last.height != fb.height) last.resize(fb.width, fb.height);
        main = graph.importExternal("main", fb);
        previous = graph.importExternal("previous", last);
    }

    /** Frees the kept frame (Motion Blur was switched off). */
    public static void release() {
        if (last != null) last.destroyBuffers();
        last = null;
    }

    @Override public void replace(ResourceLocation id, ResourceHandle<RenderTarget> handle) {
        if (id.equals(PREVIOUS)) previous = handle;
        else main = handle;
    }

    @Override public ResourceHandle<RenderTarget> get(ResourceLocation id) {
        return id.equals(PREVIOUS) ? previous : id.equals(PostChain.MAIN_TARGET_ID) ? main : null;
    }
}
