package net.evadeclient.older;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.evadeclient.util.HudCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;

/**
 * A 3D picture drawn into its own texture and shown as one quad, like 1.21.6 and newer do it: the texture is only
 * drawn again when {@link #textureIsReadyToBlit} says so or its size changed.
 */
public abstract class PictureInPictureRenderer<T extends PictureInPictureRenderState> {
    private static final Map<Class<?>, PictureInPictureRenderer<?>> RENDERERS = new HashMap<>();

    static void register(PictureInPictureRenderer<?> r) { RENDERERS.put(r.getRenderStateClass(), r); }

    protected final MultiBufferSource.BufferSource bufferSource;
    private TextureTarget target;
    private int lastW, lastH;

    protected PictureInPictureRenderer(MultiBufferSource.BufferSource buffers) { this.bufferSource = buffers; }

    /** Shows {@code state} at its place on the screen, on top of what is drawn so far. */
    @SuppressWarnings("unchecked")
    public static <S extends PictureInPictureRenderState> void submit(GuiGraphics ctx, S state) {
        SpecialGuiElementRegistry.ready();
        var r = (PictureInPictureRenderer<S>) RENDERERS.get(state.getClass());
        if (r != null) r.draw(ctx, state);
    }

    private void draw(GuiGraphics ctx, T st) {
        int k = (int) Minecraft.getInstance().getWindow().getGuiScale();
        int w = (st.x1() - st.x0()) * k, h = (st.y1() - st.y0()) * k;
        if (w <= 0 || h <= 0) return;
        ctx.flush();
        boolean fits = target != null && target.width >= w && target.height >= h;
        if (!fits || w != lastW || h != lastH || !textureIsReadyToBlit(st)) {
            // The texture only grows: pictures of many sizes share it, and a new texture for each would be slow.
            int tw = target == null ? w : Math.max(w, target.width), th = target == null ? h : Math.max(h, target.height);
            if (target == null) target = new TextureTarget("UI " + getTextureLabel(), tw, th, true);
            else if (!fits) target.resize(tw, th);
            target.setFilterMode(FilterMode.NEAREST);
            render(st, k, w, h);
            lastW = w;
            lastH = h;
        }
        var clip = st.scissorArea();
        if (clip != null) { // already in screen coordinates, and the context would apply its own scale to it
            ctx.pose().pushPose();
            ctx.pose().setIdentity();
            ctx.enableScissor(clip.left(), clip.top(), clip.right(), clip.bottom());
            ctx.pose().popPose();
        }
        GuiDraw.quad(ctx, GuiDraw.PREMULTIPLIED, target.getColorTexture(), st.x0(), st.y0(), st.x1(), st.y1(),
                0f, 1f, (float) w / target.width, 1f - (float) h / target.height);
        ctx.flush(); // the texture may be drawn again for the next picture
        if (clip != null) ctx.disableScissor();
    }

    private void render(T st, int k, int w, int h) {
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(target.getColorTexture(), 0, target.getDepthTexture(), 1.0);
        var view = RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0f, target.width, target.height, 0f, -1000f, 1000f), ProjectionType.ORTHOGRAPHIC);
        view.pushMatrix();
        view.identity();
        try (var ignored = GuiDraw.noScissor()) {
            HudCache.into(target, () -> {
                PoseStack pose = new PoseStack();
                pose.translate(w / 2f, getTranslateY(h, k), 0f);
                float f = k * st.scale();
                pose.scale(f, f, -f);
                renderToTexture(st, pose);
                bufferSource.endBatch();
            });
        } finally {
            view.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        }
    }

    protected float getTranslateY(int height, int scale) { return height; }

    protected boolean textureIsReadyToBlit(T state) { return false; }

    public abstract Class<T> getRenderStateClass();

    protected abstract String getTextureLabel();

    protected abstract void renderToTexture(T state, PoseStack pose);
}
